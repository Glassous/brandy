package utils

import (
	"time"

	"brandybackend/models"
)

// IsUserVipEffective 检查用户当前的 VIP 状态是否生效
//   - 未设置 is_vip: false
//   - vip_expires_at 为 nil(永久卡): true
//   - vip_expires_at 在未来: true
//   - 已过期: false
func IsUserVipEffective(u *models.User, now time.Time) bool {
	if u == nil || !u.IsVIP {
		return false
	}
	if u.VIPExpiresAt == nil {
		return true
	}
	return u.VIPExpiresAt.After(now)
}

// ApplyRedeem 将邀请码时长叠加到用户 VIP 状态
//   - 永久卡用户尝试二次激活时函数返回 ErrPermanentVip（拒绝）
//   - VIP 仍在有效期内：在当前到期时间基础上叠加
//   - VIP 已过期或从未开通：从 now 起算
//   - 永久卡(DurationMonths==0): 直接设为永久，覆盖过期状态
//
// 该函数仅在内存中修改 user 对象。实际持久化由调用方写入 MongoDB。
type RedeemResult struct {
	User             *models.User
	NewExpiresAt     *time.Time
	AddedMonths      int
	WasAlreadyActive bool
}

// ErrPermanentVip 表示用户已经是永久 VIP, 无需再激活
type PermanentVipError struct{}

func (e *PermanentVipError) Error() string {
	return "您已是永久VIP, 无需再次激活"
}

// ApplyRedeem 叠加计算 VIP 时间
func ApplyRedeem(user *models.User, durationMonths int, now time.Time) (*RedeemResult, error) {
	if durationMonths < 0 {
		durationMonths = 0
	}

	nowT := now

	// 永久卡路径: 0 月 = 永久
	if durationMonths == 0 {
		// 已经是永久 VIP => 拒绝激活(幂等返回 nil, nil 也可; 我们选择友好提示)
		if user.IsVIP && user.VIPExpiresAt == nil {
			return nil, &PermanentVipError{}
		}
		user.IsVIP = true
		user.VIPExpiresAt = nil
		user.VIPUpdatedAt = &nowT
		return &RedeemResult{
			User:             user,
			NewExpiresAt:     nil,
			AddedMonths:      0,
			WasAlreadyActive: false,
		}, nil
	}

	// 限时卡路径
	var base time.Time
	if user.IsVIP && user.VIPExpiresAt != nil && user.VIPExpiresAt.After(nowT) {
		base = *user.VIPExpiresAt
	} else {
		base = nowT
	}
	newExpire := base.AddDate(0, durationMonths, 0)
	user.IsVIP = true
	user.VIPExpiresAt = &newExpire
	user.VIPUpdatedAt = &nowT
	return &RedeemResult{
		User:             user,
		NewExpiresAt:     &newExpire,
		AddedMonths:      durationMonths,
		WasAlreadyActive: user.IsVIP && base != nowT,
	}, nil
}

// CancelVip 取消一个用户的 VIP
func CancelVip(user *models.User, now time.Time) {
	user.IsVIP = false
	user.VIPExpiresAt = nil
	user.VIPUpdatedAt = &now
}

// SetPermanentVip 把用户强制设为永久 VIP
func SetPermanentVip(user *models.User, now time.Time) {
	user.IsVIP = true
	user.VIPExpiresAt = nil
	user.VIPUpdatedAt = &now
}
