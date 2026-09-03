package handlers

import (
	"archive/zip"
	"context"
	"crypto/rand"
	"fmt"
	"io"
	"math/big"
	"mime"
	"net/http"
	"net/url"
	"path/filepath"
	"strconv"
	"strings"
	"time"

	"brandybackend/db"
	"brandybackend/models"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/tencentyun/cos-go-sdk-v5"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/bson/primitive"
	"go.mongodb.org/mongo-driver/mongo"
	"go.mongodb.org/mongo-driver/mongo/options"
)

// ============================================================
// 对外分享 (Share Link)
// 公开页: GET /api/share/:code 、 GET /api/share/:code/items
// 需登录: POST /api/disk/share/create 、GET /api/disk/share/mine
//         DELETE /api/disk/share/:id 、POST /api/disk/share/:code/transfer
// ============================================================

// code 字符集(去除易混淆字符 0/O/1/I/l)
var shareCodeChars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"

func generateShareCode(length int) (string, error) {
	max := big.NewInt(int64(len(shareCodeChars)))
	b := make([]byte, length)
	for i := range b {
		idx, err := rand.Int(rand.Reader, max)
		if err != nil {
			return "", err
		}
		b[i] = shareCodeChars[idx.Int64()]
	}
	return string(b), nil
}

// 查询指定 code 的分享(不校验 status, 由调用方决定)
func getShareByCode(ctx context.Context, code string) (*models.Share, error) {
	var share models.Share
	err := db.MongoDB.Collection(db.CollShares).FindOne(ctx, bson.M{"code": code}).Decode(&share)
	if err == mongo.ErrNoDocuments {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &share, nil
}

// isItemWithinShare 判断 itemID 是否属于该分享的树内(owner 一致且是根节点或其子孙)
// 返回查到的磁盘条目
func isItemWithinShare(ctx context.Context, share *models.Share, itemID primitive.ObjectID) (models.DiskItem, bool) {
	collection := db.MongoDB.Collection(db.CollDiskItems)
	var item models.DiskItem
	err := collection.FindOne(ctx, bson.M{"_id": itemID, "is_deleted": bson.M{"$ne": true}}).Decode(&item)
	if err != nil {
		return item, false
	}
	if item.UserID != share.OwnerID {
		return item, false
	}
	if item.ID == share.ItemID {
		return item, true
	}
	// 向上遍历父级链, 确认属于分享根节点
	cur := item.ParentID
	for cur != nil {
		if *cur == share.ItemID {
			return item, true
		}
		var parent models.DiskItem
		if err := collection.FindOne(ctx, bson.M{"_id": *cur}).Decode(&parent); err != nil {
			return item, false
		}
		cur = parent.ParentID
	}
	return item, false
}

// shareOwnerView 公开的分享者信息
func shareOwnerView(ctx context.Context, ownerID primitive.ObjectID) gin.H {
	view := gin.H{"id": ownerID.Hex(), "nickname": "", "avatar": ""}
	var user models.User
	if err := db.MongoDB.Collection(db.CollUsers).FindOne(ctx, bson.M{"_id": ownerID}).Decode(&user); err == nil {
		name := user.Nickname
		if name == "" {
			name = user.Username
		}
		view["nickname"] = name
		view["avatar"] = user.Avatar
	}
	return view
}

// GetShareInfo 公开: 分享元信息 (GET /api/share/:code)
func GetShareInfo(c *gin.Context) {
	code := strings.TrimSpace(c.Param("code"))
	if code == "" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "缺少分享码"})
		return
	}

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	share, err := getShareByCode(ctx, code)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询分享失败"})
		return
	}
	if share == nil || share.Status != "active" {
		c.JSON(http.StatusNotFound, gin.H{"error": "分享不存在或已取消"})
		return
	}

	// 分享的根节点必须仍然存在且未被删除
	collection := db.MongoDB.Collection(db.CollDiskItems)
	var root models.DiskItem
	if err := collection.FindOne(ctx, bson.M{"_id": share.ItemID, "user_id": share.OwnerID, "is_deleted": bson.M{"$ne": true}}).Decode(&root); err != nil {
		c.JSON(http.StatusNotFound, gin.H{"error": "分享内容已失效(原文件可能已被删除)"})
		return
	}

	resp := gin.H{
		"code":       share.Code,
		"type":       share.Type,
		"name":       share.Name,
		"size":       share.Size,
		"item_id":    share.ItemID.Hex(),
		"owner":      shareOwnerView(ctx, share.OwnerID),
		"created_at": share.CreatedAt,
	}
	if share.Type == "file" {
		resp["url"] = root.URL
	}
	c.JSON(http.StatusOK, resp)
}

// GetShareItems 公开: 分享文件夹的内容列表 (GET /api/share/:code/items?parent_id=)
// 仅 folder 分享可用; parent_id 缺省列出分享根节点下的内容
func GetShareItems(c *gin.Context) {
	code := strings.TrimSpace(c.Param("code"))
	if code == "" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "缺少分享码"})
		return
	}

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	share, err := getShareByCode(ctx, code)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询分享失败"})
		return
	}
	if share == nil || share.Status != "active" {
		c.JSON(http.StatusNotFound, gin.H{"error": "分享不存在或已取消"})
		return
	}
	if share.Type != "folder" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "该分享为文件分享, 无法浏览目录"})
		return
	}

	var parentID primitive.ObjectID
	parentStr := c.Query("parent_id")
	if parentStr == "" || parentStr == "root" {
		parentID = share.ItemID
	} else {
		pid, err := primitive.ObjectIDFromHex(parentStr)
		if err != nil {
			c.JSON(http.StatusBadRequest, gin.H{"error": "无效的 parent_id"})
			return
		}
		// 越权校验: 必须处于分享树内
		parentItem, ok := isItemWithinShare(ctx, share, pid)
		if !ok || parentItem.Type != "folder" {
			c.JSON(http.StatusForbidden, gin.H{"error": "无权访问该目录"})
			return
		}
		parentID = pid
	}

	// 分享根节点本身被删则视为失效
	var root models.DiskItem
	if err := db.MongoDB.Collection(db.CollDiskItems).FindOne(ctx, bson.M{"_id": share.ItemID, "user_id": share.OwnerID, "is_deleted": bson.M{"$ne": true}}).Decode(&root); err != nil {
		c.JSON(http.StatusNotFound, gin.H{"error": "分享内容已失效(原文件可能已被删除)"})
		return
	}

	opts := options.Find().SetSort(bson.D{
		{Key: "type", Value: -1},
		{Key: "created_at", Value: -1},
	})
	cursor, err := db.MongoDB.Collection(db.CollDiskItems).Find(ctx, bson.M{
		"user_id":    share.OwnerID,
		"parent_id":  parentID,
		"is_deleted": bson.M{"$ne": true},
	}, opts)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询失败"})
		return
	}
	defer cursor.Close(ctx)

	var items []models.DiskItem = make([]models.DiskItem, 0)
	if err := cursor.All(ctx, &items); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询失败"})
		return
	}

	c.JSON(http.StatusOK, items)
}

// CreateDiskShare 登录: 创建分享 (POST /api/disk/share/create) {item_id}
// 若该条目已有进行中的分享, 直接复用并返回(不重复生成链接)
func CreateDiskShare(c *gin.Context) {
	userIDStr := c.GetString("userID")
	userID, _ := primitive.ObjectIDFromHex(userIDStr)

	var req struct {
		ItemID string `json:"item_id" binding:"required"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}
	itemID, err := primitive.ObjectIDFromHex(req.ItemID)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无效的文件 ID"})
		return
	}

	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()

	collection := db.MongoDB.Collection(db.CollDiskItems)
	var item models.DiskItem
	err = collection.FindOne(ctx, bson.M{"_id": itemID, "user_id": userID, "is_deleted": bson.M{"$ne": true}}).Decode(&item)
	if err == mongo.ErrNoDocuments {
		c.JSON(http.StatusNotFound, gin.H{"error": "文件或文件夹不存在或已被删除"})
		return
	} else if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询条目失败"})
		return
	}
	if item.Type != "file" && item.Type != "folder" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "不支持的条目类型"})
		return
	}

	// 已有进行中的分享直接复用
	shareColl := db.MongoDB.Collection(db.CollShares)
	var existing models.Share
	err = shareColl.FindOne(ctx, bson.M{"owner_id": userID, "item_id": itemID, "status": "active"}).Decode(&existing)
	if err == nil {
		c.JSON(http.StatusOK, gin.H{"share": existing, "reused": true})
		return
	}

	// 计算大小(文件夹为子树全部文件大小)
	size := item.Size
	if item.Type == "folder" {
		size = getFolderSize(ctx, userID, item.ID)
	}

	now := time.Now()
	// 生成唯一 code, 冲突时重试
	var shareRecord models.Share
	inserted := false
	for attempt := 0; attempt < 5; attempt++ {
		code, err := generateShareCode(8)
		if err != nil {
			c.JSON(http.StatusInternalServerError, gin.H{"error": "生成分享码失败"})
			return
		}
		shareRecord = models.Share{
			ID:        primitive.NewObjectID(),
			OwnerID:   userID,
			ItemID:    item.ID,
			Type:      item.Type,
			Code:      code,
			Name:      item.Name,
			Size:      size,
			Status:    "active",
			CreatedAt: now,
			UpdatedAt: now,
		}
		if _, err := shareColl.InsertOne(ctx, shareRecord); err != nil {
			if mongo.IsDuplicateKeyError(err) {
				continue // code 碰撞, 换一个再试
			}
			c.JSON(http.StatusInternalServerError, gin.H{"error": "保存分享失败: " + err.Error()})
			return
		}
		inserted = true
		break
	}
	if !inserted {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "生成分享码失败, 请重试"})
		return
	}

	c.JSON(http.StatusOK, gin.H{"share": shareRecord, "reused": false})
}

// GetMyShares 登录: 我的分享列表 (GET /api/disk/share/mine)
func GetMyShares(c *gin.Context) {
	userIDStr := c.GetString("userID")
	userID, _ := primitive.ObjectIDFromHex(userIDStr)

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	opts := options.Find().SetSort(bson.D{{Key: "created_at", Value: -1}})
	cursor, err := db.MongoDB.Collection(db.CollShares).Find(ctx, bson.M{"owner_id": userID}, opts)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询失败"})
		return
	}
	defer cursor.Close(ctx)

	var shares []models.Share = make([]models.Share, 0)
	if err := cursor.All(ctx, &shares); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询失败"})
		return
	}

	c.JSON(http.StatusOK, shares)
}

// DeleteDiskShare 登录: 取消分享 (DELETE /api/disk/share/:id)
func DeleteDiskShare(c *gin.Context) {
	userIDStr := c.GetString("userID")
	userID, _ := primitive.ObjectIDFromHex(userIDStr)

	idStr := c.Param("id")
	id, err := primitive.ObjectIDFromHex(idStr)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无效的分享 ID"})
		return
	}

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	res, err := db.MongoDB.Collection(db.CollShares).DeleteOne(ctx, bson.M{"_id": id, "owner_id": userID})
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "取消失败"})
		return
	}
	if res.DeletedCount == 0 {
		c.JSON(http.StatusNotFound, gin.H{"error": "分享不存在或无权操作"})
		return
	}

	c.JSON(http.StatusOK, gin.H{"message": "分享已取消"})
}

// TransferShareItems 登录: 从公开分享转存到自己的云盘 (POST /api/disk/share/:code/transfer)
// body: { item_ids: [...], target_parent_id: 可选(为空/root 存根目录) }
// 文件或文件夹(递归)都会物理复制成独立文件
func TransferShareItems(c *gin.Context) {
	userIDStr := c.GetString("userID")
	userID, _ := primitive.ObjectIDFromHex(userIDStr)
	code := strings.TrimSpace(c.Param("code"))

	var req struct {
		ItemIDs        []string `json:"item_ids" binding:"required"`
		TargetParentID string   `json:"target_parent_id"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}
	if len(req.ItemIDs) == 0 {
		c.JSON(http.StatusBadRequest, gin.H{"error": "请选择要转存的内容"})
		return
	}

	ctx, cancel := context.WithTimeout(context.Background(), 120*time.Second)
	defer cancel()

	share, err := getShareByCode(ctx, code)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询分享失败"})
		return
	}
	if share == nil || share.Status != "active" {
		c.JSON(http.StatusNotFound, gin.H{"error": "分享不存在或已取消"})
		return
	}

	// 目标文件夹校验
	var targetParent *primitive.ObjectID = nil
	if req.TargetParentID != "" && req.TargetParentID != "root" {
		tpid, err := primitive.ObjectIDFromHex(req.TargetParentID)
		if err != nil {
			c.JSON(http.StatusBadRequest, gin.H{"error": "无效的 target_parent_id"})
			return
		}
		var parent models.DiskItem
		err = db.MongoDB.Collection(db.CollDiskItems).FindOne(ctx, bson.M{"_id": tpid, "user_id": userID, "type": "folder", "is_deleted": bson.M{"$ne": true}}).Decode(&parent)
		if err != nil {
			c.JSON(http.StatusBadRequest, gin.H{"error": "目标文件夹不存在"})
			return
		}
		targetParent = &tpid
	}

	// 1. 校验所有条目都在分享树内, 并统计总大小
	type srcItem struct {
		item models.DiskItem
		size int64
	}
	var srcs []srcItem
	var totalSize int64 = 0
	for _, idStr := range req.ItemIDs {
		itemID, err := primitive.ObjectIDFromHex(idStr)
		if err != nil {
			continue
		}
		item, ok := isItemWithinShare(ctx, share, itemID)
		if !ok {
			c.JSON(http.StatusForbidden, gin.H{"error": "存在无权转存的内容"})
			return
		}
		sz := item.Size
		if item.Type == "folder" {
			sz = getFolderSize(ctx, share.OwnerID, item.ID)
		}
		srcs = append(srcs, srcItem{item: item, size: sz})
		totalSize += sz
	}
	if len(srcs) == 0 {
		c.JSON(http.StatusBadRequest, gin.H{"error": "没有可转存的内容"})
		return
	}

	// 2. 配额校验
	usedSpace, err := calculateUsedSpace(ctx, userID)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "校验空间失败"})
		return
	}
	mainLimit, _, _, _, _ := resolveMainLimits(ctx, userID)
	if usedSpace+totalSize > mainLimit {
		if usedSpace > mainLimit {
			c.JSON(http.StatusBadRequest, gin.H{"error": "您当前已超出当前等级配额，请删除部分文件或重新激活VIP"})
			return
		}
		c.JSON(http.StatusBadRequest, gin.H{"error": "您的云盘空间不足"})
		return
	}

	// 3. COS 复制
	client, bucket, region, _, err := getCOSClient()
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "COS configuration error: " + err.Error()})
		return
	}

	collection := db.MongoDB.Collection(db.CollDiskItems)
	var transferred []gin.H
	var skipped []gin.H
	for _, s := range srcs {
		// 防重: 相同根条目且目标位置相同则跳过
		var dup models.DiskItem
		err = collection.FindOne(ctx, bson.M{
			"user_id":        userID,
			"parent_id":      targetParent,
			"origin_item_id": s.item.ID,
		}).Decode(&dup)
		if err == nil {
			skipped = append(skipped, gin.H{"id": s.item.ID.Hex(), "name": s.item.Name})
			continue
		} else if err != mongo.ErrNoDocuments {
			c.JSON(http.StatusInternalServerError, gin.H{"error": "查询转存状态失败"})
			return
		}

		var copyErr error
		if s.item.Type == "file" {
			copyErr = copyShareFileAsNew(ctx, collection, client, bucket, region, s.item, userID, targetParent)
		} else {
			copyErr = copyShareFolderAsNew(ctx, collection, client, bucket, region, s.item, userID, targetParent)
		}
		if copyErr != nil {
			c.JSON(http.StatusInternalServerError, gin.H{"error": "转存失败: " + copyErr.Error()})
			return
		}
		transferred = append(transferred, gin.H{"id": s.item.ID.Hex(), "name": s.item.Name})
	}

	c.JSON(http.StatusOK, gin.H{
		"message":     "转存成功",
		"transferred": transferred,
		"skipped":     skipped,
	})
}

// copyShareFileAsNew COS 复制单个文件并写入目标用户记录(带 origin_item_id)
func copyShareFileAsNew(ctx context.Context, collection *mongo.Collection, client *cos.Client, bucket, region string, source models.DiskItem, targetUserID primitive.ObjectID, targetParent *primitive.ObjectID) error {
	ext := strings.ToLower(filepath.Ext(source.Name))
	uuidStr := uuid.New().String()
	destKey := fmt.Sprintf("disk/%s/%s%s", targetUserID.Hex(), uuidStr, ext)

	// Source URL: <bucket>.cos.<region>.myqcloud.com/<source-key>
	sourceURL := fmt.Sprintf("%s.cos.%s.myqcloud.com/%s", bucket, region, source.CosKey)
	if _, _, err := client.Object.Copy(ctx, destKey, sourceURL, nil); err != nil {
		return err
	}

	newURL := strings.Replace(source.URL, source.CosKey, destKey, 1)
	originID := source.ID
	now := time.Now()
	newItem := models.DiskItem{
		ID:           primitive.NewObjectID(),
		UserID:       targetUserID,
		ParentID:     targetParent,
		OriginItemID: &originID,
		Name:         source.Name,
		Type:         "file",
		Size:         source.Size,
		CosKey:       destKey,
		URL:          newURL,
		CreatedAt:    now,
		UpdatedAt:    now,
	}
	_, err := collection.InsertOne(ctx, newItem)
	return err
}

// copyShareFolderAsNew 递归复制分享文件夹到目标用户(所有层级均带 origin_item_id, 供防重与转存状态查询)
func copyShareFolderAsNew(ctx context.Context, collection *mongo.Collection, client *cos.Client, bucket, region string, sourceFolder models.DiskItem, targetUserID primitive.ObjectID, targetParent *primitive.ObjectID) error {
	now := time.Now()
	originID := sourceFolder.ID
	newFolder := models.DiskItem{
		ID:           primitive.NewObjectID(),
		UserID:       targetUserID,
		ParentID:     targetParent,
		OriginItemID: &originID,
		Name:         sourceFolder.Name,
		Type:         "folder",
		Size:         0,
		CreatedAt:    now,
		UpdatedAt:    now,
	}
	if _, err := collection.InsertOne(ctx, newFolder); err != nil {
		return err
	}

	cursor, err := collection.Find(ctx, bson.M{
		"user_id":    sourceFolder.UserID,
		"parent_id":  sourceFolder.ID,
		"is_deleted": bson.M{"$ne": true},
	})
	if err != nil {
		return err
	}
	defer cursor.Close(ctx)

	for cursor.Next(ctx) {
		var child models.DiskItem
		if err := cursor.Decode(&child); err != nil {
			continue
		}
		if child.Type == "file" {
			if err := copyShareFileAsNew(ctx, collection, client, bucket, region, child, targetUserID, &newFolder.ID); err != nil {
				return err
			}
		} else if child.Type == "folder" {
			if err := copyShareFolderAsNew(ctx, collection, client, bucket, region, child, targetUserID, &newFolder.ID); err != nil {
				return err
			}
		}
	}
	return nil
}

// ============================================================
// 分享下载: 单文件(原名) / 整个文件夹(zip, 内部保留目录层级原名)
// GET /api/share/:code/download?item_id=xxx   (item_id 缺省 = 分享根节点)
// ============================================================

// sanitizeZipName 清洗 zip 条目名中的路径分隔符, 防止路径穿越/歧义
func sanitizeZipName(name string) string {
	name = strings.ReplaceAll(name, "\\", "_")
	name = strings.ReplaceAll(name, "/", "_")
	name = strings.TrimSpace(name)
	if name == "" {
		name = "未命名"
	}
	return name
}

// setAttachmentHeader 强制浏览器按指定文件名下载(中文/空格经 RFC5987 编码)
func setAttachmentHeader(c *gin.Context, filename string) {
	c.Header("Content-Disposition", `attachment; filename="download"; filename*=UTF-8''`+url.PathEscape(filename))
}

// streamZipFolder 递归把 folder 下的内容写入 zip
// prefix 表示 zip 内当前目录路径(已包含分享根文件夹名, 例如 "照片")
func streamZipFolder(ctx context.Context, zw *zip.Writer, client *cos.Client, folder models.DiskItem, prefix string) error {
	// 目录条目(保留空目录结构)
	if prefix != "" {
		if _, err := zw.CreateHeader(&zip.FileHeader{Name: prefix + "/", Method: zip.Store}); err != nil {
			return err
		}
	}

	cursor, err := db.MongoDB.Collection(db.CollDiskItems).Find(ctx, bson.M{
		"user_id":    folder.UserID,
		"parent_id":  folder.ID,
		"is_deleted": bson.M{"$ne": true},
	})
	if err != nil {
		return err
	}
	defer cursor.Close(ctx)

	for cursor.Next(ctx) {
		var child models.DiskItem
		if err := cursor.Decode(&child); err != nil {
			continue
		}

		name := sanitizeZipName(child.Name)
		var entry string
		if prefix == "" {
			entry = name
		} else {
			entry = prefix + "/" + name
		}

		if child.Type == "folder" {
			if err := streamZipFolder(ctx, zw, client, child, entry); err != nil {
				return err
			}
			continue
		}
		if child.Type != "file" {
			continue
		}

		// 单个文件条目(原文件名, 保留相对路径)
		fh := &zip.FileHeader{Name: entry, Method: zip.Store}
		if !child.UpdatedAt.IsZero() {
			fh.SetModTime(child.UpdatedAt)
		}
		w, err := zw.CreateHeader(fh)
		if err != nil {
			return err
		}
		if child.Size > 0 {
			resp, err := client.Object.Get(ctx, child.CosKey, nil)
			if err != nil {
				// 单个对象读取失败则跳过, 不中断整个压缩包
				continue
			}
			_, _ = io.Copy(w, resp.Body)
			_ = resp.Body.Close()
		}
	}
	return nil
}

// serveShareFile 流式转发 COS 对象, 并以原文件名提示下载
func serveShareFile(ctx context.Context, c *gin.Context, client *cos.Client, item models.DiskItem) {
	resp, err := client.Object.Get(ctx, item.CosKey, nil)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "文件读取失败"})
		return
	}
	defer resp.Body.Close()

	ext := strings.ToLower(filepath.Ext(item.Name))
	ct := mime.TypeByExtension(ext)
	if ct == "" {
		ct = "application/octet-stream"
	}
	c.Header("Content-Type", ct)
	if item.Size > 0 {
		c.Header("Content-Length", strconv.FormatInt(item.Size, 10))
	}
	setAttachmentHeader(c, item.Name)
	c.Status(http.StatusOK)
	_, _ = io.Copy(c.Writer, resp.Body)
}

// DownloadShareItem 公开下载: 文件分享直接下载原名; 文件夹分享打包 zip(目录层级保留原名)
func DownloadShareItem(c *gin.Context) {
	code := strings.TrimSpace(c.Param("code"))
	if code == "" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "缺少分享码"})
		return
	}
	itemIDStr := c.Query("item_id")

	// 流式响应: 使用请求上下文, 客户端断开时自动中止
	ctx := c.Request.Context()

	share, err := getShareByCode(ctx, code)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询分享失败"})
		return
	}
	if share == nil || share.Status != "active" {
		c.JSON(http.StatusNotFound, gin.H{"error": "分享不存在或已取消"})
		return
	}

	collection := db.MongoDB.Collection(db.CollDiskItems)
	var root models.DiskItem
	if err := collection.FindOne(ctx, bson.M{"_id": share.ItemID, "user_id": share.OwnerID, "is_deleted": bson.M{"$ne": true}}).Decode(&root); err != nil {
		c.JSON(http.StatusNotFound, gin.H{"error": "分享内容已失效(原文件可能已被删除)"})
		return
	}

	var item models.DiskItem
	if itemIDStr != "" && itemIDStr != "root" {
		oid, err := primitive.ObjectIDFromHex(itemIDStr)
		if err != nil {
			c.JSON(http.StatusBadRequest, gin.H{"error": "无效的 item_id"})
			return
		}
		it, ok := isItemWithinShare(ctx, share, oid)
		if !ok {
			c.JSON(http.StatusForbidden, gin.H{"error": "无权下载该内容"})
			return
		}
		item = it
	} else {
		item = root
	}

	client, _, _, _, err := getCOSClient()
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "COS configuration error: " + err.Error()})
		return
	}

	// 单个文件: 以原名下载
	if item.Type == "file" {
		serveShareFile(ctx, c, client, item)
		return
	}

	// 文件夹: 打包 zip, 顶层为文件夹名, 内部按相对路径保留原名
	if item.Type != "folder" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "不支持的内容类型"})
		return
	}

	c.Header("Content-Type", "application/zip")
	setAttachmentHeader(c, sanitizeZipName(item.Name)+".zip")
	c.Status(http.StatusOK)

	zw := zip.NewWriter(c.Writer)
	_ = streamZipFolder(ctx, zw, client, item, sanitizeZipName(item.Name))
	_ = zw.Close()
}
