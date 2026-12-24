package handlers

import (
	"context"
	"net/http"
	"regexp"
	"strconv"
	"strings"
	"time"

	"brandybackend/db"
	"brandybackend/models"

	"github.com/gin-gonic/gin"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/bson/primitive"
	"go.mongodb.org/mongo-driver/mongo/options"
)

// InstantUploadDiskFile checks whether an identical SHA-256 + size file already exists.
// If found, it creates a new disk record immediately without re-uploading bytes.
func InstantUploadDiskFile(c *gin.Context) {
	userID, err := primitive.ObjectIDFromHex(c.GetString("userID"))
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无效的用户 ID"})
		return
	}
	var req struct {
		SHA256   string `json:"sha256" binding:"required,len=64"`
		Size     int64  `json:"size" binding:"required,gt=0"`
		Name     string `json:"name" binding:"required,max=255"`
		ParentID string `json:"parent_id"`
		MimeType string `json:"mime_type"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}

	hash := strings.ToLower(strings.TrimSpace(req.SHA256))
	ctx, cancel := context.WithTimeout(c.Request.Context(), 10*time.Second)
	defer cancel()

	// Find an existing live file matching SHA-256 and exact size
	var existing models.DiskItem
	err = db.MongoDB.Collection(db.CollDiskItems).FindOne(ctx, bson.M{
		"sha256":     hash,
		"size":       req.Size,
		"type":       "file",
		"is_deleted": bson.M{"$ne": true},
		"url":        bson.M{"$ne": ""},
	}).Decode(&existing)
	if err != nil {
		c.JSON(http.StatusOK, gin.H{"hit": false})
		return
	}

	// Quota check
	usedSpace, err := calculateUsedSpace(ctx, userID)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "校验配额失败"})
		return
	}
	mainLimit, _, _, _, _ := resolveMainLimits(ctx, userID)
	if usedSpace+req.Size > mainLimit {
		c.JSON(http.StatusBadRequest, gin.H{"error": "您的云盘空间不足"})
		return
	}

	var parentID *primitive.ObjectID
	if req.ParentID != "" && req.ParentID != "root" {
		pid, err := primitive.ObjectIDFromHex(req.ParentID)
		if err != nil {
			c.JSON(http.StatusBadRequest, gin.H{"error": "无效的 parent_id"})
			return
		}
		parentID = &pid
	}

	now := time.Now()
	newItem := models.DiskItem{
		ID:           primitive.NewObjectID(),
		UserID:       userID,
		ParentID:     parentID,
		Name:         strings.TrimSpace(req.Name),
		Type:         "file",
		Size:         existing.Size,
		SHA256:       hash,
		MimeType:     strings.TrimSpace(req.MimeType),
		CosKey:       "",
		SourceCosKey: existing.CosKey,
		URL:          existing.URL,
		CreatedAt:    now,
		UpdatedAt:    now,
	}
	if _, err := db.MongoDB.Collection(db.CollDiskItems).InsertOne(ctx, newItem); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "秒传记录创建失败"})
		return
	}

	c.JSON(http.StatusOK, gin.H{"hit": true, "item": newItem})
}

var typeExtRegexMap = map[string]string{
	"image":   `\.(jpe?g|png|gif|webp|bmp|svg|heic|avif)$`,
	"video":   `\.(mp4|mkv|webm|mov|avi|flv|m4v)$`,
	"audio":   `\.(mp3|wav|flac|aac|ogg|m4a|opus)$`,
	"doc":     `\.(pdf|docx?|xlsx?|pptx?|txt|md|csv|json|xml)$`,
	"archive": `\.(zip|rar|7z|tar|gz|bz2|xz)$`,
}

// SearchDiskItems performs global search + file-type filtering inside the user's cloud disk.
func SearchDiskItems(c *gin.Context) {
	userID, err := primitive.ObjectIDFromHex(c.GetString("userID"))
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无效的用户 ID"})
		return
	}
	q := strings.TrimSpace(c.Query("q"))
	fileType := strings.ToLower(strings.TrimSpace(c.Query("type")))
	limit, _ := strconv.Atoi(c.DefaultQuery("limit", "50"))
	page, _ := strconv.Atoi(c.DefaultQuery("page", "1"))
	if limit <= 0 || limit > 100 {
		limit = 50
	}
	if page <= 0 {
		page = 1
	}

	filter := bson.M{
		"user_id":    userID,
		"group_id":   bson.M{"$exists": false},
		"is_deleted": bson.M{"$ne": true},
	}
	if q != "" {
		if len([]rune(q)) > 100 {
			c.JSON(http.StatusBadRequest, gin.H{"error": "搜索关键词过长"})
			return
		}
		filter["name"] = bson.M{"$regex": regexp.QuoteMeta(q), "$options": "i"}
	}
	if fileType == "folder" {
		filter["type"] = "folder"
	} else if pattern, ok := typeExtRegexMap[fileType]; ok {
		filter["type"] = "file"
		if q != "" {
			filter["$and"] = []bson.M{
				{"name": bson.M{"$regex": regexp.QuoteMeta(q), "$options": "i"}},
				{"name": bson.M{"$regex": pattern, "$options": "i"}},
			}
			delete(filter, "name")
		} else {
			filter["name"] = bson.M{"$regex": pattern, "$options": "i"}
		}
	}

	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()

	coll := db.MongoDB.Collection(db.CollDiskItems)
	total, err := coll.CountDocuments(ctx, filter)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "搜索失败"})
		return
	}
	opts := options.Find().
		SetSort(bson.D{{Key: "type", Value: -1}, {Key: "updated_at", Value: -1}}).
		SetSkip(int64((page - 1) * limit)).
		SetLimit(int64(limit))
	cur, err := coll.Find(ctx, filter, opts)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "搜索失败"})
		return
	}
	defer cur.Close(ctx)

	items := make([]models.DiskItem, 0)
	_ = cur.All(ctx, &items)
	c.JSON(http.StatusOK, gin.H{"items": items, "total": total, "page": page, "limit": limit})
}

// GetDiskTransferTasks returns the current user's active/recent background URL transfer tasks.
func GetDiskTransferTasks(c *gin.Context) {
	userIDStr := c.GetString("userID")
	cleanExpiredTransferTasks()

	transferTasksMu.RLock()
	defer transferTasksMu.RUnlock()

	tasks := make([]*TransferTask, 0)
	for _, tk := range transferTasks {
		if tk.UserID == userIDStr {
			cp := *tk
			tasks = append(tasks, &cp)
		}
	}
	c.JSON(http.StatusOK, gin.H{"tasks": tasks})
}
