package handlers

import (
	"context"
	"net/http"
	"time"

	"brandybackend/db"
	"brandybackend/models"
	"brandybackend/utils"

	"github.com/gin-gonic/gin"
	"go.mongodb.org/mongo-driver/bson"
)

// GET /api/system/settings - 已登录用户均可访问
// 返回当前生效值 + 默认值(用于前端展示)
func GetSystemSettingsPublic(c *gin.Context) {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	eff, err := utils.LoadEffectiveSettings(ctx)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "Failed to load settings"})
		return
	}

	c.JSON(http.StatusOK, gin.H{
		"effective": gin.H{
			"free_main_quota_bytes":     eff.FreeMainQuotaBytes,
			"vip_main_quota_bytes":      eff.VIPMainQuotaBytes,
			"free_recycle_quota_bytes":  eff.FreeRecycleQuotaBytes,
			"vip_recycle_quota_bytes":   eff.VIPRecycleQuotaBytes,
			"free_recycle_days":         eff.FreeRecycleDays,
			"vip_recycle_days":          eff.VIPRecycleDays,
		},
		"defaults": gin.H{
			"free_main_quota_bytes":     utils.DefaultFreeMainQuotaBytes,
			"vip_main_quota_bytes":      utils.DefaultVIPMainQuotaBytes,
			"free_recycle_quota_bytes":  utils.DefaultFreeRecycleQuotaBytes,
			"vip_recycle_quota_bytes":   utils.DefaultVIPRecycleQuotaBytes,
			"free_recycle_days":         utils.DefaultFreeRecycleDays,
			"vip_recycle_days":          utils.DefaultVIPRecycleDays,
		},
		"customized": gin.H{
			"free_main":    eff.HasCustomMainFree,
			"vip_main":     eff.HasCustomMainVIP,
			"free_recycle": eff.HasCustomRecycleFree,
			"vip_recycle":  eff.HasCustomRecycleVIP,
			"free_days":    eff.HasCustomDaysFree,
			"vip_days":     eff.HasCustomDaysVIP,
		},
	})
}

// GET /api/admin/system/settings - 管理员读完整配置(包含原值)
func GetAdminSystemSettings(c *gin.Context) {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	raw, err := utils.GetOrInitRawSetting(ctx)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "Failed to read settings"})
		return
	}

	c.JSON(http.StatusOK, gin.H{
		"raw": raw,
		"defaults": gin.H{
			"free_main_quota_bytes":    utils.DefaultFreeMainQuotaBytes,
			"vip_main_quota_bytes":     utils.DefaultVIPMainQuotaBytes,
			"free_recycle_quota_bytes": utils.DefaultFreeRecycleQuotaBytes,
			"vip_recycle_quota_bytes":  utils.DefaultVIPRecycleQuotaBytes,
			"free_recycle_days":        utils.DefaultFreeRecycleDays,
			"vip_recycle_days":         utils.DefaultVIPRecycleDays,
		},
	})
}

// PUT /api/admin/system/settings
// 接受 MB 单位(整数或小数) - 后端转 bytes; 也可传 bytes(>= 1024)
// 或者传 days(整数) - 直接用
type AdminSettingsPayload struct {
	FreeMainQuotaMB     *float64 `json:"free_main_quota_mb"`
	VIPMainQuotaMB      *float64 `json:"vip_main_quota_mb"`
	FreeRecycleQuotaMB  *float64 `json:"free_recycle_quota_mb"`
	VIPRecycleQuotaMB   *float64 `json:"vip_recycle_quota_mb"`
	FreeRecycleDays     *int     `json:"free_recycle_days"`
	VIPRecycleDays      *int     `json:"vip_recycle_days"`
	// Reset some field to default by sending 0
}

func UpdateAdminSystemSettings(c *gin.Context) {
	adminID := c.GetString("userID")

	var req AdminSettingsPayload
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	patch := bson.M{}
	if req.FreeMainQuotaMB != nil {
		if *req.FreeMainQuotaMB < 0 {
			c.JSON(http.StatusBadRequest, gin.H{"error": "free_main_quota_mb 不能为负数"})
			return
		}
		if *req.FreeMainQuotaMB == 0 {
			patch["free_main_quota_bytes"] = int64(0)
		} else {
			patch["free_main_quota_bytes"] = utils.MBToBytes(*req.FreeMainQuotaMB)
		}
	}
	if req.VIPMainQuotaMB != nil {
		if *req.VIPMainQuotaMB < 0 {
			c.JSON(http.StatusBadRequest, gin.H{"error": "vip_main_quota_mb 不能为负数"})
			return
		}
		if *req.VIPMainQuotaMB == 0 {
			patch["vip_main_quota_bytes"] = int64(0)
		} else {
			patch["vip_main_quota_bytes"] = utils.MBToBytes(*req.VIPMainQuotaMB)
		}
	}
	if req.FreeRecycleQuotaMB != nil {
		if *req.FreeRecycleQuotaMB < 0 {
			c.JSON(http.StatusBadRequest, gin.H{"error": "free_recycle_quota_mb 不能为负数"})
			return
		}
		if *req.FreeRecycleQuotaMB == 0 {
			patch["free_recycle_quota_bytes"] = int64(0)
		} else {
			patch["free_recycle_quota_bytes"] = utils.MBToBytes(*req.FreeRecycleQuotaMB)
		}
	}
	if req.VIPRecycleQuotaMB != nil {
		if *req.VIPRecycleQuotaMB < 0 {
			c.JSON(http.StatusBadRequest, gin.H{"error": "vip_recycle_quota_mb 不能为负数"})
			return
		}
		if *req.VIPRecycleQuotaMB == 0 {
			patch["vip_recycle_quota_bytes"] = int64(0)
		} else {
			patch["vip_recycle_quota_bytes"] = utils.MBToBytes(*req.VIPRecycleQuotaMB)
		}
	}
	if req.FreeRecycleDays != nil {
		if *req.FreeRecycleDays < 0 || *req.FreeRecycleDays > 3650 {
			c.JSON(http.StatusBadRequest, gin.H{"error": "free_recycle_days 范围 0-3650"})
			return
		}
		patch["free_recycle_days"] = *req.FreeRecycleDays
	}
	if req.VIPRecycleDays != nil {
		if *req.VIPRecycleDays < 0 || *req.VIPRecycleDays > 3650 {
			c.JSON(http.StatusBadRequest, gin.H{"error": "vip_recycle_days 范围 0-3650"})
			return
		}
		patch["vip_recycle_days"] = *req.VIPRecycleDays
	}

	if len(patch) == 0 {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无有效字段需要更新"})
		return
	}

	patch["updated_at"] = time.Now()
	patch["updated_by"] = adminID

	_, err := db.MongoDB.Collection(db.CollSystemSettings).
		UpdateOne(ctx, bson.M{}, bson.M{"$set": patch})
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "更新系统设置失败: " + err.Error()})
		return
	}

	// 返回最新 effective 用于前端回显
	eff, _ := utils.LoadEffectiveSettings(ctx)
	c.JSON(http.StatusOK, gin.H{
		"message": "系统设置已更新",
		"effective": gin.H{
			"free_main_quota_bytes":     eff.FreeMainQuotaBytes,
			"vip_main_quota_bytes":      eff.VIPMainQuotaBytes,
			"free_recycle_quota_bytes":  eff.FreeRecycleQuotaBytes,
			"vip_recycle_quota_bytes":   eff.VIPRecycleQuotaBytes,
			"free_recycle_days":         eff.FreeRecycleDays,
			"vip_recycle_days":          eff.VIPRecycleDays,
		},
	})
}

// 防止未使用 model 警告
var _ = models.SystemSetting{}
