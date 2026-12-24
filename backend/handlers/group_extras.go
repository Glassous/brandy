package handlers

import (
	"context"
	"net/http"
	"strings"
	"time"

	"brandybackend/db"
	"brandybackend/models"

	"github.com/gin-gonic/gin"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/bson/primitive"
	"go.mongodb.org/mongo-driver/mongo/options"
)

func loadGroupAndCheckMember(ctx context.Context, groupIDStr, userIDStr string) (*models.Group, primitive.ObjectID, primitive.ObjectID, int, string) {
	groupID, err := primitive.ObjectIDFromHex(groupIDStr)
	if err != nil {
		return nil, primitive.NilObjectID, primitive.NilObjectID, http.StatusBadRequest, "无效的群组 ID"
	}
	userID, err := primitive.ObjectIDFromHex(userIDStr)
	if err != nil {
		return nil, primitive.NilObjectID, primitive.NilObjectID, http.StatusBadRequest, "无效的用户 ID"
	}
	var group models.Group
	if err := db.MongoDB.Collection(db.CollGroups).FindOne(ctx, bson.M{"_id": groupID, "members": userID}).Decode(&group); err != nil {
		return nil, groupID, userID, http.StatusForbidden, "您不是该群成员"
	}
	return &group, groupID, userID, 0, ""
}

func isGroupOwnerOrAdmin(group *models.Group, userID primitive.ObjectID) bool {
	if group.OwnerID == userID {
		return true
	}
	for _, a := range group.Admins {
		if a == userID {
			return true
		}
	}
	return false
}

// ============================================================
// 1. 群消息置顶 / 精华 (Pinned Messages)
// ============================================================

func GetPinnedMessages(c *gin.Context) {
	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()
	group, _, _, code, msg := loadGroupAndCheckMember(ctx, c.Param("group_id"), c.GetString("userID"))
	if code != 0 {
		c.JSON(code, gin.H{"error": msg})
		return
	}
	if len(group.PinnedMessageIDs) == 0 {
		c.JSON(http.StatusOK, gin.H{"messages": []models.Message{}})
		return
	}
	objIDs := make([]primitive.ObjectID, 0, len(group.PinnedMessageIDs))
	for _, s := range group.PinnedMessageIDs {
		if oid, err := primitive.ObjectIDFromHex(s); err == nil {
			objIDs = append(objIDs, oid)
		}
	}
	cur, err := db.MongoDB.Collection(db.CollMessages).Find(ctx, bson.M{"_id": bson.M{"$in": objIDs}, "group_id": group.ID})
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询置顶消息失败"})
		return
	}
	defer cur.Close(ctx)
	msgs := make([]models.Message, 0)
	_ = cur.All(ctx, &msgs)
	c.JSON(http.StatusOK, gin.H{"messages": msgs})
}

func PinGroupMessage(c *gin.Context) {
	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()
	group, groupID, userID, code, msg := loadGroupAndCheckMember(ctx, c.Param("group_id"), c.GetString("userID"))
	if code != 0 {
		c.JSON(code, gin.H{"error": msg})
		return
	}
	if !isGroupOwnerOrAdmin(group, userID) {
		c.JSON(http.StatusForbidden, gin.H{"error": "仅群主或管理员可置顶消息"})
		return
	}
	var req struct {
		MessageID string `json:"message_id" binding:"required"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}
	msgID, err := primitive.ObjectIDFromHex(req.MessageID)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无效的消息 ID"})
		return
	}
	cnt, _ := db.MongoDB.Collection(db.CollMessages).CountDocuments(ctx, bson.M{"_id": msgID, "group_id": groupID})
	if cnt == 0 {
		c.JSON(http.StatusNotFound, gin.H{"error": "消息不存在"})
		return
	}
	_, err = db.MongoDB.Collection(db.CollGroups).UpdateOne(ctx, bson.M{"_id": groupID}, bson.M{"$addToSet": bson.M{"pinned_message_ids": req.MessageID}})
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "置顶失败"})
		return
	}
	for _, mID := range group.Members {
		publishUserEvent(mID.Hex(), "group_pins_update", gin.H{"group_id": groupID.Hex(), "action": "pin", "message_id": req.MessageID})
	}
	c.JSON(http.StatusOK, gin.H{"message": "已置顶消息"})
}

func UnpinGroupMessage(c *gin.Context) {
	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()
	group, groupID, userID, code, msg := loadGroupAndCheckMember(ctx, c.Param("group_id"), c.GetString("userID"))
	if code != 0 {
		c.JSON(code, gin.H{"error": msg})
		return
	}
	if !isGroupOwnerOrAdmin(group, userID) {
		c.JSON(http.StatusForbidden, gin.H{"error": "仅群主或管理员可取消置顶"})
		return
	}
	msgIDStr := c.Param("msg_id")
	_, err := db.MongoDB.Collection(db.CollGroups).UpdateOne(ctx, bson.M{"_id": groupID}, bson.M{"$pull": bson.M{"pinned_message_ids": msgIDStr}})
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "取消置顶失败"})
		return
	}
	for _, mID := range group.Members {
		publishUserEvent(mID.Hex(), "group_pins_update", gin.H{"group_id": groupID.Hex(), "action": "unpin", "message_id": msgIDStr})
	}
	c.JSON(http.StatusOK, gin.H{"message": "已取消置顶"})
}

// ============================================================
// 2. 群级 AI 配置 (模型、上下文长度、总开关)
// ============================================================

func GetGroupAIConfig(c *gin.Context) {
	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()
	group, _, _, code, msg := loadGroupAndCheckMember(ctx, c.Param("group_id"), c.GetString("userID"))
	if code != 0 {
		c.JSON(code, gin.H{"error": msg})
		return
	}
	enabled := true
	if group.AIEnabled != nil {
		enabled = *group.AIEnabled
	}
	ctxSize := group.AIContextSize
	if ctxSize <= 0 {
		ctxSize = 30
	}
	c.JSON(http.StatusOK, gin.H{
		"ai_enabled":      enabled,
		"ai_model":        group.AIModel,
		"ai_context_size": ctxSize,
	})
}

func UpdateGroupAIConfig(c *gin.Context) {
	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()
	group, groupID, userID, code, msg := loadGroupAndCheckMember(ctx, c.Param("group_id"), c.GetString("userID"))
	if code != 0 {
		c.JSON(code, gin.H{"error": msg})
		return
	}
	if !isGroupOwnerOrAdmin(group, userID) {
		c.JSON(http.StatusForbidden, gin.H{"error": "仅群主或管理员可修改群 AI 配置"})
		return
	}
	var req struct {
		AIEnabled     *bool   `json:"ai_enabled"`
		AIModel       *string `json:"ai_model"`
		AIContextSize *int    `json:"ai_context_size"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}
	setFields := bson.M{}
	if req.AIEnabled != nil {
		setFields["ai_enabled"] = *req.AIEnabled
	}
	if req.AIModel != nil {
		setFields["ai_model"] = strings.TrimSpace(*req.AIModel)
	}
	if req.AIContextSize != nil {
		sz := *req.AIContextSize
		if sz < 5 || sz > 100 {
			c.JSON(http.StatusBadRequest, gin.H{"error": "上下文消息数量需在 5 到 100 之间"})
			return
		}
		setFields["ai_context_size"] = sz
	}
	if len(setFields) > 0 {
		_, err := db.MongoDB.Collection(db.CollGroups).UpdateOne(ctx, bson.M{"_id": groupID}, bson.M{"$set": setFields})
		if err != nil {
			c.JSON(http.StatusInternalServerError, gin.H{"error": "更新群 AI 配置失败"})
			return
		}
	}
	c.JSON(http.StatusOK, gin.H{"message": "群 AI 配置已更新"})
}

// ============================================================
// 3. 群共享空间 / 群文件夹 (复用 DiskItem.GroupID)
// ============================================================

func GetGroupSpaceFiles(c *gin.Context) {
	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()
	_, groupID, _, code, msg := loadGroupAndCheckMember(ctx, c.Param("group_id"), c.GetString("userID"))
	if code != 0 {
		c.JSON(code, gin.H{"error": msg})
		return
	}
	filter := bson.M{
		"group_id":   groupID,
		"is_deleted": bson.M{"$ne": true},
	}
	parentStr := strings.TrimSpace(c.Query("parent_id"))
	if parentStr == "" || parentStr == "root" {
		filter["parent_id"] = nil
	} else {
		pid, err := primitive.ObjectIDFromHex(parentStr)
		if err != nil {
			c.JSON(http.StatusBadRequest, gin.H{"error": "无效的 parent_id"})
			return
		}
		filter["parent_id"] = pid
	}

	opts := options.Find().SetSort(bson.D{{Key: "type", Value: -1}, {Key: "created_at", Value: -1}})
	cur, err := db.MongoDB.Collection(db.CollDiskItems).Find(ctx, filter, opts)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询群文件失败"})
		return
	}
	defer cur.Close(ctx)
	items := make([]models.DiskItem, 0)
	_ = cur.All(ctx, &items)
	c.JSON(http.StatusOK, gin.H{"items": items})
}

func CreateGroupSpaceFolder(c *gin.Context) {
	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()
	_, groupID, userID, code, msg := loadGroupAndCheckMember(ctx, c.Param("group_id"), c.GetString("userID"))
	if code != 0 {
		c.JSON(code, gin.H{"error": msg})
		return
	}
	var req struct {
		Name     string `json:"name" binding:"required,min=1,max=120"`
		ParentID string `json:"parent_id"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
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
	folder := models.DiskItem{
		ID:        primitive.NewObjectID(),
		UserID:    userID,
		GroupID:   &groupID,
		ParentID:  parentID,
		Name:      strings.TrimSpace(req.Name),
		Type:      "folder",
		CreatedAt: now,
		UpdatedAt: now,
	}
	if _, err := db.MongoDB.Collection(db.CollDiskItems).InsertOne(ctx, folder); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "创建群文件夹失败"})
		return
	}
	c.JSON(http.StatusCreated, folder)
}

func AddGroupSpaceFile(c *gin.Context) {
	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()
	group, groupID, userID, code, msg := loadGroupAndCheckMember(ctx, c.Param("group_id"), c.GetString("userID"))
	if code != 0 {
		c.JSON(code, gin.H{"error": msg})
		return
	}
	var req struct {
		Name     string `json:"name" binding:"required,max=255"`
		Size     int64  `json:"size"`
		URL      string `json:"url" binding:"required"`
		CosKey   string `json:"cos_key"`
		SHA256   string `json:"sha256"`
		MimeType string `json:"mime_type"`
		ParentID string `json:"parent_id"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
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
	item := models.DiskItem{
		ID:        primitive.NewObjectID(),
		UserID:    userID,
		GroupID:   &groupID,
		ParentID:  parentID,
		Name:      strings.TrimSpace(req.Name),
		Type:      "file",
		Size:      req.Size,
		URL:       strings.TrimSpace(req.URL),
		CosKey:    strings.TrimSpace(req.CosKey),
		SHA256:    strings.ToLower(strings.TrimSpace(req.SHA256)),
		MimeType:  strings.TrimSpace(req.MimeType),
		CreatedAt: now,
		UpdatedAt: now,
	}
	if _, err := db.MongoDB.Collection(db.CollDiskItems).InsertOne(ctx, item); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "保存群文件失败"})
		return
	}
	for _, mID := range group.Members {
		publishUserEvent(mID.Hex(), "group_space_update", gin.H{"group_id": groupID.Hex(), "action": "add", "item_id": item.ID.Hex(), "name": item.Name})
	}
	c.JSON(http.StatusCreated, item)
}

func DeleteGroupSpaceItem(c *gin.Context) {
	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()
	group, groupID, userID, code, msg := loadGroupAndCheckMember(ctx, c.Param("group_id"), c.GetString("userID"))
	if code != 0 {
		c.JSON(code, gin.H{"error": msg})
		return
	}
	itemID, err := primitive.ObjectIDFromHex(c.Param("item_id"))
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无效的文件 ID"})
		return
	}
	var item models.DiskItem
	if err := db.MongoDB.Collection(db.CollDiskItems).FindOne(ctx, bson.M{"_id": itemID, "group_id": groupID, "is_deleted": bson.M{"$ne": true}}).Decode(&item); err != nil {
		c.JSON(http.StatusNotFound, gin.H{"error": "文件不存在"})
		return
	}
	if item.UserID != userID && !isGroupOwnerOrAdmin(group, userID) {
		c.JSON(http.StatusForbidden, gin.H{"error": "仅上传者、群主或管理员可删除群文件"})
		return
	}
	now := time.Now()
	_, err = db.MongoDB.Collection(db.CollDiskItems).UpdateOne(ctx, bson.M{"_id": itemID}, bson.M{"$set": bson.M{"is_deleted": true, "deleted_at": now}})
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "删除群文件失败"})
		return
	}
	for _, mID := range group.Members {
		publishUserEvent(mID.Hex(), "group_space_update", gin.H{"group_id": groupID.Hex(), "action": "delete", "item_id": itemID.Hex()})
	}
	c.JSON(http.StatusOK, gin.H{"message": "已删除群文件"})
}
