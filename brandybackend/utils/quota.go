package utils

import (
	"context"
	"time"

	"brandybackend/db"
	"brandybackend/models"

	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/mongo"
	"go.mongodb.org/mongo-driver/mongo/options"
)

// 默认配额 (字节) 与回收站保留天数 — 代码兜底值, 可由管理员在 system_settings 中覆盖
const (
	DefaultFreeMainQuotaBytes    int64 = 30 * 1024 * 1024 * 1024 // 30 GB
	DefaultVIPMainQuotaBytes     int64 = 50 * 1024 * 1024 * 1024 // 50 GB
	DefaultFreeRecycleQuotaBytes int64 = 30 * 1024 * 1024 * 1024 // 30 GB
	DefaultVIPRecycleQuotaBytes  int64 = 50 * 1024 * 1024 * 1024 // 50 GB
	DefaultFreeRecycleDays            = 15
	DefaultVIPRecycleDays             = 30
)

// 单位换算工具
const BytesPerMB int64 = 1024 * 1024
const BytesPerGB int64 = 1024 * 1024 * 1024

func MBToBytes(mb float64) int64 { return int64(mb * float64(BytesPerMB)) }
func GBToBytes(gb float64) int64 { return int64(gb * float64(BytesPerGB)) }

// EffectiveSettings 返回管理员自定义值（缺则回退到代码默认值）
type EffectiveSettings struct {
	FreeMainQuotaBytes    int64 `json:"free_main_quota_bytes"`
	VIPMainQuotaBytes     int64 `json:"vip_main_quota_bytes"`
	FreeRecycleQuotaBytes int64 `json:"free_recycle_quota_bytes"`
	VIPRecycleQuotaBytes  int64 `json:"vip_recycle_quota_bytes"`
	FreeRecycleDays       int   `json:"free_recycle_days"`
	VIPRecycleDays        int   `json:"vip_recycle_days"`
	HasCustomMainFree     bool  `json:"-"`
	HasCustomMainVIP      bool  `json:"-"`
	HasCustomRecycleFree  bool  `json:"-"`
	HasCustomRecycleVIP   bool  `json:"-"`
	HasCustomDaysFree     bool  `json:"-"`
	HasCustomDaysVIP      bool  `json:"-"`
}

// LoadEffectiveSettings 从 db 读取管理员配置 + 缺失项填充默认值
func LoadEffectiveSettings(ctx context.Context) (*EffectiveSettings, error) {
	out := &EffectiveSettings{
		FreeMainQuotaBytes:    DefaultFreeMainQuotaBytes,
		VIPMainQuotaBytes:     DefaultVIPMainQuotaBytes,
		FreeRecycleQuotaBytes: DefaultFreeRecycleQuotaBytes,
		VIPRecycleQuotaBytes:  DefaultVIPRecycleQuotaBytes,
		FreeRecycleDays:       DefaultFreeRecycleDays,
		VIPRecycleDays:        DefaultVIPRecycleDays,
	}
	var s models.SystemSetting
	err := db.MongoDB.Collection(db.CollSystemSettings).
		FindOne(ctx, bson.M{}).Decode(&s)
	if err != nil {
		// 没有配置文档时使用默认值(不视为错误)
		if err == mongo.ErrNoDocuments {
			return out, nil
		}
		return nil, err
	}
	if s.FreeMainQuotaBytes > 0 {
		out.FreeMainQuotaBytes = s.FreeMainQuotaBytes
		out.HasCustomMainFree = true
	}
	if s.VIPMainQuotaBytes > 0 {
		out.VIPMainQuotaBytes = s.VIPMainQuotaBytes
		out.HasCustomMainVIP = true
	}
	if s.FreeRecycleQuotaBytes > 0 {
		out.FreeRecycleQuotaBytes = s.FreeRecycleQuotaBytes
		out.HasCustomRecycleFree = true
	}
	if s.VIPRecycleQuotaBytes > 0 {
		out.VIPRecycleQuotaBytes = s.VIPRecycleQuotaBytes
		out.HasCustomRecycleVIP = true
	}
	if s.FreeRecycleDays > 0 {
		out.FreeRecycleDays = s.FreeRecycleDays
		out.HasCustomDaysFree = true
	}
	if s.VIPRecycleDays > 0 {
		out.VIPRecycleDays = s.VIPRecycleDays
		out.HasCustomDaysVIP = true
	}
	return out, nil
}

// GetRawSetting 读取原始文档(管理员接口使用)
// 注意: 该文档是单例，id 首次访问时会自动创建
func GetOrInitRawSetting(ctx context.Context) (*models.SystemSetting, error) {
	coll := db.MongoDB.Collection(db.CollSystemSettings)
	var s models.SystemSetting
	err := coll.FindOne(ctx, bson.M{}).Decode(&s)
	if err == nil {
		return &s, nil
	}
	if err != mongo.ErrNoDocuments {
		return nil, err
	}
	// Initialize a fresh document (all zero means "use defaults")
	s = models.SystemSetting{
		UpdatedAt: time.Now(),
	}
	_, err = coll.InsertOne(ctx, s)
	if err != nil {
		return nil, err
	}
	// Read back with ID assigned
	if err2 := coll.FindOne(ctx, bson.M{}).Decode(&s); err2 != nil {
		return nil, err2
	}
	return &s, nil
}

// UpsertRawSetting 写入管理员配置(任意字段; 0 表示"使用默认值"会被外部剔除)
func UpsertRawSetting(ctx context.Context, patch map[string]interface{}, updatedBy string) error {
	now := time.Now()
	patch["updated_at"] = now
	if updatedBy != "" {
		patch["updated_by"] = updatedBy
	}
	_, err := db.MongoDB.Collection(db.CollSystemSettings).
		UpdateOne(ctx, bson.M{}, bson.M{"$set": patch}, options.Update().SetUpsert(true))
	return err
}

// CurrentLimits 返回当前生效的主盘/回收站上限(基于当前用户的VIP状态与管理员/默认配置)
func CurrentLimits(ctx context.Context, u *models.User, now time.Time) (mainLimit, recycleLimit int64, err error) {
	s, err := LoadEffectiveSettings(ctx)
	if err != nil {
		return 0, 0, err
	}
	if IsUserVipEffective(u, now) {
		return s.VIPMainQuotaBytes, s.VIPRecycleQuotaBytes, nil
	}
	return s.FreeMainQuotaBytes, s.FreeRecycleQuotaBytes, nil
}

// RecycleDaysForUser 返回该用户当前等级的回收站保留天数
func RecycleDaysForUser(ctx context.Context, u *models.User, now time.Time) (int, error) {
	s, err := LoadEffectiveSettings(ctx)
	if err != nil {
		return 0, err
	}
	if IsUserVipEffective(u, now) {
		return s.VIPRecycleDays, nil
	}
	return s.FreeRecycleDays, nil
}
