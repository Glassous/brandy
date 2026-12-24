package handlers

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"time"

	"brandybackend/db"
	"brandybackend/models"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/tencentyun/cos-go-sdk-v5"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/bson/primitive"
	"go.mongodb.org/mongo-driver/mongo/options"
)

func normalizeAppPlatform(raw string) string {
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case "desktop", "windows":
		return "desktop"
	default:
		return "android"
	}
}

func versionFilterByPlatform(platform string) bson.M {
	if platform == "desktop" {
		return bson.M{"platform": "desktop"}
	}
	// Legacy Android documents may omit platform or leave it empty.
	return bson.M{
		"$or": []bson.M{
			{"platform": "android"},
			{"platform": bson.M{"$exists": false}},
			{"platform": ""},
		},
	}
}

func versionFileName(platform string) string {
	if platform == "desktop" {
		return "version_desktop.json"
	}
	return "version.json"
}

// PublishVersionReq defines the schema for publishing a new app version
type PublishVersionReq struct {
	Platform                string `json:"platform"`
	VersionCode             int    `json:"version_code" binding:"required"`
	VersionName             string `json:"version_name" binding:"required"`
	DownloadURL             string `json:"download_url" binding:"required"`
	Description             string `json:"description"`
	ForceUpdate             bool   `json:"force_update"`
	MinSupportedVersionCode int    `json:"min_supported_version_code"`
}

// UploadApk handles uploading Android (.apk) or Desktop (.exe/.zip) packages to COS.
func UploadApk(c *gin.Context) {
	file, header, err := c.Request.FormFile("file")
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "未找到上传的文件"})
		return
	}
	defer file.Close()

	ext := strings.ToLower(filepath.Ext(header.Filename))
	platformParam := strings.TrimSpace(c.Query("platform"))
	if platformParam == "" {
		platformParam = strings.TrimSpace(c.PostForm("platform"))
	}
	var platform string
	if platformParam != "" {
		platform = normalizeAppPlatform(platformParam)
	} else if ext == ".exe" || ext == ".zip" {
		platform = "desktop"
	} else {
		platform = "android"
	}

	if platform == "desktop" {
		if ext != ".exe" && ext != ".zip" {
			c.JSON(http.StatusBadRequest, gin.H{"error": "桌面端仅支持上传 .exe 或 .zip 格式的安装包"})
			return
		}
	} else if ext != ".apk" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "Android 端仅支持上传 .apk 格式的安装包"})
		return
	}

	client, _, _, customDomain, err := getCOSClient()
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "对象存储配置不完整: " + err.Error()})
		return
	}

	fileNameWithoutExt := header.Filename[:len(header.Filename)-len(ext)]
	fileNameWithoutExt = strings.ReplaceAll(fileNameWithoutExt, " ", "_")
	prefix := "apk"
	if platform == "desktop" {
		prefix = "desktop"
	}
	cosKey := fmt.Sprintf("%s/brandy-%s-%s%s", prefix, uuid.New().String()[:8], fileNameWithoutExt, ext)

	ctx, cancel := context.WithTimeout(context.Background(), 180*time.Second)
	defer cancel()

	putOpts := &cos.ObjectPutOptions{
		ObjectPutHeaderOptions: &cos.ObjectPutHeaderOptions{
			ContentDisposition: buildContentDisposition(header.Filename),
		},
	}
	_, err = client.Object.Put(ctx, cosKey, file, putOpts)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "上传至对象存储失败: " + err.Error()})
		return
	}

	domain := strings.TrimRight(customDomain, "/")
	if !strings.HasPrefix(domain, "http://") && !strings.HasPrefix(domain, "https://") {
		domain = "https://" + domain
	}
	fileURL := fmt.Sprintf("%s/%s", domain, cosKey)

	c.JSON(http.StatusOK, gin.H{
		"url":      fileURL,
		"filename": header.Filename,
		"platform": platform,
	})
}

// PublishAppVersion saves new version info to MongoDB, history folder, and platform version file.
func PublishAppVersion(c *gin.Context) {
	var req PublishVersionReq
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}
	platform := normalizeAppPlatform(req.Platform)

	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()

	newVersion := models.AppVersion{
		ID:                      primitive.NewObjectID(),
		Platform:                platform,
		VersionCode:             req.VersionCode,
		VersionName:             strings.TrimSpace(req.VersionName),
		DownloadURL:             strings.TrimSpace(req.DownloadURL),
		Description:             strings.TrimSpace(req.Description),
		ForceUpdate:             req.ForceUpdate,
		MinSupportedVersionCode: req.MinSupportedVersionCode,
		CreatedAt:               time.Now(),
	}

	collection := db.MongoDB.Collection("app_versions")
	if _, err := collection.InsertOne(ctx, newVersion); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "保存版本信息到数据库失败: " + err.Error()})
		return
	}

	historyDir := "history"
	if err := os.MkdirAll(historyDir, 0755); err == nil {
		if jsonData, err := json.MarshalIndent(newVersion, "", "  "); err == nil {
			historyName := fmt.Sprintf("version_%s_%d.json", platform, req.VersionCode)
			_ = os.WriteFile(filepath.Join(historyDir, historyName), jsonData, 0644)
			_ = os.WriteFile(versionFileName(platform), jsonData, 0644)
		}
	}

	c.JSON(http.StatusOK, gin.H{
		"message": "版本发布成功",
		"version": newVersion,
	})
}

// GetAppVersion serves the latest active version for the requested platform (defaults to android).
func GetAppVersion(c *gin.Context) {
	platform := normalizeAppPlatform(c.Query("platform"))

	// Prefer MongoDB so version metadata stays consistent across container restarts.
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	if db.MongoDB != nil {
		collection := db.MongoDB.Collection("app_versions")
		opts := options.FindOne().SetSort(bson.D{{Key: "version_code", Value: -1}, {Key: "created_at", Value: -1}})
		var ver models.AppVersion
		if err := collection.FindOne(ctx, versionFilterByPlatform(platform), opts).Decode(&ver); err == nil {
			if ver.Platform == "" {
				ver.Platform = platform
			}
			c.JSON(http.StatusOK, ver)
			return
		}
	}

	// Fallback to local snapshot file if DB has no record.
	if data, err := os.ReadFile(versionFileName(platform)); err == nil {
		var ver models.AppVersion
		if err := json.Unmarshal(data, &ver); err == nil {
			if ver.Platform == "" {
				ver.Platform = platform
			}
			c.JSON(http.StatusOK, ver)
			return
		}
	}

	c.JSON(http.StatusNotFound, gin.H{"error": "暂无发布版本"})
}

// GetVersionHistory lists past versions for a platform (or all when platform=all).
func GetVersionHistory(c *gin.Context) {
	rawPlatform := strings.TrimSpace(c.Query("platform"))
	filter := bson.M{}
	if rawPlatform != "" && !strings.EqualFold(rawPlatform, "all") {
		filter = versionFilterByPlatform(normalizeAppPlatform(rawPlatform))
	} else if rawPlatform == "" {
		// Backward compatible default when query param omitted: return all versions.
		filter = bson.M{}
	}

	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()

	collection := db.MongoDB.Collection("app_versions")
	opts := options.Find().SetSort(bson.D{{Key: "created_at", Value: -1}})

	cursor, err := collection.Find(ctx, filter, opts)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询版本历史失败"})
		return
	}
	defer cursor.Close(ctx)

	history := make([]models.AppVersion, 0)
	if err := cursor.All(ctx, &history); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "解析历史版本失败"})
		return
	}
	for i := range history {
		if history[i].Platform == "" {
			history[i].Platform = "android"
		}
	}

	c.JSON(http.StatusOK, history)
}
