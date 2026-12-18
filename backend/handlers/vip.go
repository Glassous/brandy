package handlers

import (
	"context"
	"crypto/rand"
	"fmt"
	"math/big"
	"net/http"
	"strconv"
	"strings"
	"time"

	"brandybackend/db"
	"brandybackend/models"
	"brandybackend/utils"

	"github.com/gin-gonic/gin"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/bson/primitive"
	"go.mongodb.org/mongo-driver/mongo"
	"go.mongodb.org/mongo-driver/mongo/options"
)

// ===== 用户端 VIP 接口 =====

// GET /api/vip/status - 当前用户的 VIP 状态(无副作用)
func GetVipStatus(c *gin.Context) {
	userID, _ := primitive.ObjectIDFromHex(c.GetString("userID"))
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	var u models.User
	if err := db.MongoDB.Collection(db.CollUsers).FindOne(ctx, bson.M{"_id": userID}).Decode(&u); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询用户失败"})
		return
	}

	eff, _ := utils.LoadEffectiveSettings(ctx)
	mainLimit, recycleLimit := eff.FreeMainQuotaBytes, eff.FreeRecycleQuotaBytes
	recycleDays := eff.FreeRecycleDays
	level := "free"
	if utils.IsUserVipEffective(&u, time.Now()) {
		mainLimit = eff.VIPMainQuotaBytes
		recycleLimit = eff.VIPRecycleQuotaBytes
		recycleDays = eff.VIPRecycleDays
		level = "vip"
	}

	resp := gin.H{
		"is_vip":              u.IsVIP,
		"effective":           utils.IsUserVipEffective(&u, time.Now()),
		"level":               level,
		"vip_expires_at":      u.VIPExpiresAt,
		"main_quota_bytes":    mainLimit,
		"recycle_quota_bytes": recycleLimit,
		"recycle_days":        recycleDays,
	}

	// 老用户(IsVIP false, expires_at 字段忽略)时返回 nil
	if u.VIPExpiresAt != nil {
		resp["vip_expires_at"] = u.VIPExpiresAt
	}
	c.JSON(http.StatusOK, resp)
}

// POST /api/vip/redeem - 用邀请码升级 VIP
type RedeemReq struct {
	Code string `json:"code" binding:"required"`
}

func RedeemInviteCode(c *gin.Context) {
	var req RedeemReq
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}
	code := strings.TrimSpace(strings.ToUpper(req.Code))
	if code == "" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "邀请码不能为空"})
		return
	}

	userID, _ := primitive.ObjectIDFromHex(c.GetString("userID"))
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	var invite models.InviteCode
	err := db.MongoDB.Collection(db.CollInviteCodes).
		FindOne(ctx, bson.M{"code": code}).Decode(&invite)
	if err == mongo.ErrNoDocuments {
		c.JSON(http.StatusNotFound, gin.H{"error": "邀请码不存在", "code": "INVITE_CODE_INVALID"})
		return
	} else if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询邀请码失败"})
		return
	}

	if invite.Revoked {
		c.JSON(http.StatusGone, gin.H{"error": "邀请码已作废", "code": "INVITE_CODE_REVOKED"})
		return
	}
	if invite.UsedBy != nil {
		c.JSON(http.StatusConflict, gin.H{"error": "邀请码已被使用", "code": "INVITE_CODE_USED"})
		return
	}

	var user models.User
	if err = db.MongoDB.Collection(db.CollUsers).FindOne(ctx, bson.M{"_id": userID}).Decode(&user); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询用户失败"})
		return
	}

	now := time.Now()
	result, err := utils.ApplyRedeem(&user, invite.DurationMonths, now)
	if err != nil {
		if _, ok := err.(*utils.PermanentVipError); ok {
			c.JSON(http.StatusConflict, gin.H{"error": err.Error(), "code": "ALREADY_PERMANENT_VIP"})
			return
		}
		c.JSON(http.StatusInternalServerError, gin.H{"error": "应用邀请码失败"})
		return
	}

	// 持久化用户更新 + 标记邀请码已使用
	updateFields := bson.M{
		"is_vip":          user.IsVIP,
		"vip_expires_at":  user.VIPExpiresAt,
		"vip_updated_at":  user.VIPUpdatedAt,
	}
	_, err = db.MongoDB.Collection(db.CollUsers).UpdateOne(ctx, bson.M{"_id": userID}, bson.M{"$set": updateFields})
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "更新用户VIP失败"})
		return
	}

	invite.UsedBy = &userID
	invite.UsedAt = &now
	_, _ = db.MongoDB.Collection(db.CollInviteCodes).UpdateOne(ctx,
		bson.M{"_id": invite.ID, "used_by": nil, "revoked": false},
		bson.M{"$set": bson.M{"used_by": userID, "used_at": now}})

	resp := gin.H{
		"ok":              true,
		"is_vip":          user.IsVIP,
		"vip_expires_at":  user.VIPExpiresAt,
		"permanent":       user.VIPExpiresAt == nil,
		"added_months":    result.AddedMonths,
	}
	if !result.WasAlreadyActive {
		// 新开启, 简化文案
	}
	c.JSON(http.StatusOK, resp)
}

// ===== 管理员端 邀请码管理 =====

// POST /api/admin/invite-codes - 批量生成
type CreateInviteCodesReq struct {
	Count          int    `json:"count"`            // 1-500, 默认 5
	DurationMonths int    `json:"duration_months"`  // 0=永久, >0=N月
	Prefix         string `json:"prefix"`           // 可选, 拼到码前面
}

type InviteCodePublic struct {
	ID             string     `json:"id"`
	Code           string     `json:"code"`
	DurationMonths int        `json:"duration_months"`
	CreatedAt      time.Time  `json:"created_at"`
	UsedBy         *string    `json:"used_by,omitempty"`
	UsedAt         *time.Time `json:"used_at,omitempty"`
	Revoked        bool       `json:"revoked"`
}

func CreateInviteCodes(c *gin.Context) {
	adminID, _ := primitive.ObjectIDFromHex(c.GetString("userID"))

	var req CreateInviteCodesReq
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}
	if req.Count <= 0 {
		req.Count = 5
	}
	if req.Count > 500 {
		c.JSON(http.StatusBadRequest, gin.H{"error": "单次最多生成 500 个邀请码"})
		return
	}
	if req.DurationMonths < 0 {
		c.JSON(http.StatusBadRequest, gin.H{"error": "duration_months 不能为负数"})
		return
	}
	if req.Prefix != "" {
		req.Prefix = strings.ToUpper(strings.TrimSpace(req.Prefix))
		if len(req.Prefix) > 8 {
			c.JSON(http.StatusBadRequest, gin.H{"error": "前缀不能超过 8 个字符"})
			return
		}
	}

	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	now := time.Now()

	docs := make([]interface{}, 0, req.Count)
	plainCodes := make([]gin.H, 0, req.Count)
	for i := 0; i < req.Count; i++ {
		code := generateInviteCode(req.Prefix)
		docs = append(docs, models.InviteCode{
			ID:             primitive.NewObjectID(),
			Code:           code,
			DurationMonths: req.DurationMonths,
			CreatedBy:      adminID,
			CreatedAt:      now,
		})
		plainCodes = append(plainCodes, gin.H{
			"code":            code,
			"duration_months": req.DurationMonths,
			"created_at":      now,
		})
	}

	if _, err := db.MongoDB.Collection(db.CollInviteCodes).InsertMany(ctx, docs); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "生成邀请码失败: " + err.Error()})
		return
	}

	c.JSON(http.StatusOK, gin.H{
		"created": len(docs),
		"codes":   plainCodes, // 只有这一次会返回完整明文码
	})
}

// GET /api/admin/invite-codes - 列表(分页+搜索+筛选)
func ListInviteCodes(c *gin.Context) {
	limit, _ := strconv.Atoi(c.DefaultQuery("limit", "20"))
	page, _ := strconv.Atoi(c.DefaultQuery("page", "1"))
	search := c.Query("search")
	status := c.Query("status") // all | unused | used | revoked

	if limit <= 0 || limit > 200 {
		limit = 20
	}
	if page <= 0 {
		page = 1
	}

	filter := bson.M{}
	if search != "" {
		filter["code"] = bson.M{"$regex": search, "$options": "i"}
	}
	switch status {
	case "unused":
		filter["used_by"] = nil
		filter["revoked"] = false
	case "used":
		filter["used_by"] = bson.M{"$ne": nil}
	case "revoked":
		filter["revoked"] = true
	}

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	total, _ := db.MongoDB.Collection(db.CollInviteCodes).CountDocuments(ctx, filter)

	opts := options.Find().
		SetLimit(int64(limit)).
		SetSkip(int64((page - 1) * limit)).
		SetSort(bson.D{{Key: "created_at", Value: -1}})

	cursor, err := db.MongoDB.Collection(db.CollInviteCodes).Find(ctx, filter, opts)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询邀请码失败"})
		return
	}
	defer cursor.Close(ctx)
	var rows []models.InviteCode
	if err := cursor.All(ctx, &rows); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "解析邀请码失败"})
		return
	}

	out := make([]gin.H, 0, len(rows))
	for _, r := range rows {
		masked := maskCode(r.Code)
		row := gin.H{
			"id":              r.ID.Hex(),
			"code_masked":     masked,
			"code":            r.Code, // admin 端可见完整码, 方便复制未使用过的码给用户
			"duration_months": r.DurationMonths,
			"created_at":      r.CreatedAt,
			"revoked":         r.Revoked,
		}
		if r.UsedBy != nil {
			s := r.UsedBy.Hex()
			row["used_by"] = &s
		}
		if r.UsedAt != nil {
			row["used_at"] = r.UsedAt
		}
		out = append(out, row)
	}

	c.JSON(http.StatusOK, gin.H{
		"codes": out,
		"total": total,
		"page":  page,
		"limit": limit,
	})
}

// POST /api/admin/invite-codes/:id/revoke - 作废一个未使用的邀请码
func RevokeInviteCode(c *gin.Context) {
	id, err := primitive.ObjectIDFromHex(c.Param("id"))
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "Invalid invite code id"})
		return
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	res, err := db.MongoDB.Collection(db.CollInviteCodes).UpdateOne(ctx,
		bson.M{"_id": id, "used_by": nil},
		bson.M{"$set": bson.M{"revoked": true}},
	)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "作废失败"})
		return
	}
	if res.MatchedCount == 0 {
		c.JSON(http.StatusBadRequest, gin.H{"error": "邀请码已被使用或不存在, 不可作废"})
		return
	}
	c.JSON(http.StatusOK, gin.H{"message": "邀请码已作废"})
}

// ===== 工具 =====

const inviteCodeAlphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // 去掉了易混淆字符 I O 0 1

func generateInviteCode(prefix string) string {
	// 格式: PREFIX-XXXX-XXXX 或 纯 XXXX-XXXX
	a, _ := randString(4)
	b, _ := randString(4)
	body := fmt.Sprintf("%s-%s", a, b)
	if prefix != "" {
		return fmt.Sprintf("%s-%s", prefix, body)
	}
	return body
}

func randString(n int) (string, error) {
	out := make([]byte, n)
	for i := 0; i < n; i++ {
		idx, err := randInt(0, int64(len(inviteCodeAlphabet)))
		if err != nil {
			return "", err
		}
		out[i] = inviteCodeAlphabet[idx]
	}
	return string(out), nil
}

func randInt(min, max int64) (int64, error) {
	if max <= min {
		return min, nil
	}
	n, err := rand.Int(rand.Reader, big.NewInt(max-min))
	if err != nil {
		return 0, err
	}
	return n.Int64() + min, nil
}

// 隐藏码: ABCD****1234 (前端展示给用户看时使用)
// 原样即可(完整码仅管理员可见, 此函数保留给其他场景)
func maskCode(code string) string {
	if len(code) <= 4 {
		return code
	}
	return code[:4] + "****" + code[len(code)-4:]
}
