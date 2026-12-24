package models

import (
	"time"

	"go.mongodb.org/mongo-driver/bson/primitive"
)

type User struct {
	ID                 primitive.ObjectID `bson:"_id,omitempty" json:"id"`
	Username           string             `bson:"username" json:"username"`
	PasswordHash       string             `bson:"password_hash" json:"-"`
	Nickname           string             `bson:"nickname" json:"nickname"`
	Avatar             string             `bson:"avatar" json:"avatar"`
	Email              string             `bson:"email" json:"email"`
	CustomTransferPath string             `bson:"custom_transfer_path" json:"custom_transfer_path"`
	IsAI               bool               `bson:"is_ai,omitempty" json:"is_ai,omitempty"`
	Role               string             `bson:"role,omitempty" json:"role,omitempty"`
	CreatedAt          time.Time          `bson:"created_at" json:"created_at"`
	Bio                string             `bson:"bio" json:"bio"`
	Gender             string             `bson:"gender" json:"gender"`
	Birthday           string             `bson:"birthday" json:"birthday"`
	Country            string             `bson:"country" json:"country"`
	City               string             `bson:"city" json:"city"`
	Website            string             `bson:"website" json:"website"`
	Job                string             `bson:"job" json:"job"`
	// 新增 VIP 字段
	IsVIP         bool       `bson:"is_vip,omitempty" json:"is_vip,omitempty"`
	VIPExpiresAt  *time.Time `bson:"vip_expires_at,omitempty" json:"vip_expires_at,omitempty"`
	// VIP 操作审计（仅记最后一次变更时间）
	VIPUpdatedAt  *time.Time `bson:"vip_updated_at,omitempty" json:"vip_updated_at,omitempty"`
	// 安全中心：修改/重置密码或“下线所有设备”时递增，使旧 JWT 立即失效
	TokenVersion  int        `bson:"token_version,omitempty" json:"-"`
}

type Friend struct {
	ID        primitive.ObjectID `bson:"_id,omitempty" json:"id"`
	UserID    primitive.ObjectID `bson:"user_id" json:"user_id"`
	FriendID  primitive.ObjectID `bson:"friend_id" json:"friend_id"`
	Remark    string             `bson:"remark" json:"remark"`
	CreatedAt time.Time          `bson:"created_at" json:"created_at"`
}

type FriendRequest struct {
	ID         primitive.ObjectID `bson:"_id,omitempty" json:"id"`
	SenderID   primitive.ObjectID `bson:"sender_id" json:"sender_id"`
	ReceiverID primitive.ObjectID `bson:"receiver_id" json:"receiver_id"`
	Status     string             `bson:"status" json:"status"` // pending, accepted, rejected
	CreatedAt  time.Time          `bson:"created_at" json:"created_at"`
}

type Message struct {
	ID               primitive.ObjectID  `bson:"_id,omitempty" json:"id"`
	SenderID         primitive.ObjectID  `bson:"sender_id" json:"sender_id"`
	ReceiverID       primitive.ObjectID  `bson:"receiver_id,omitempty" json:"receiver_id,omitempty"`
	GroupID          primitive.ObjectID  `bson:"group_id,omitempty" json:"group_id,omitempty"`
	Content          string              `bson:"content" json:"content"`
	IsRead           bool                `bson:"is_read" json:"is_read"`
	SenderName       string              `bson:"sender_name,omitempty" json:"sender_name,omitempty"`
	SenderAvatar     string              `bson:"sender_avatar,omitempty" json:"sender_avatar,omitempty"`
	IsRecalled       bool                `bson:"is_recalled" json:"is_recalled"`
	RecalledAt       *time.Time          `bson:"recalled_at,omitempty" json:"recalled_at,omitempty"`
	IsEdited         bool                `bson:"is_edited" json:"is_edited"`
	QuoteID          *primitive.ObjectID `bson:"quote_id,omitempty" json:"quote_id,omitempty"`
	QuoteSenderName  string              `bson:"quote_sender_name,omitempty" json:"quote_sender_name,omitempty"`
	QuoteContent     string              `bson:"quote_content,omitempty" json:"quote_content,omitempty"`
	// 消息表情回应: emoji -> []user_id
	Reactions        map[string][]string `bson:"reactions,omitempty" json:"reactions,omitempty"`
	CreatedAt        time.Time           `bson:"created_at" json:"created_at"`
}

type MuteInfo struct {
	MutedBy string    `bson:"muted_by" json:"muted_by"` // "owner" or "admin"
	MutedAt time.Time `bson:"muted_at" json:"muted_at"`
}

type Group struct {
	ID               primitive.ObjectID   `bson:"_id,omitempty" json:"id"`
	Name             string               `bson:"name" json:"name"`
	OwnerID          primitive.ObjectID   `bson:"owner_id" json:"owner_id"`
	Admins           []primitive.ObjectID `bson:"admins" json:"admins"`
	Members          []primitive.ObjectID `bson:"members" json:"members"`
	Announcement     string               `bson:"announcement" json:"announcement"`
	MuteAll          bool                 `bson:"mute_all" json:"mute_all"`
	MutedMembers     map[string]MuteInfo  `bson:"muted_members,omitempty" json:"muted_members,omitempty"`
	PinnedMessageIDs []string             `bson:"pinned_message_ids,omitempty" json:"pinned_message_ids,omitempty"`
	AIEnabled        *bool                `bson:"ai_enabled,omitempty" json:"ai_enabled,omitempty"`
	AIModel          string               `bson:"ai_model,omitempty" json:"ai_model,omitempty"`
	AIContextSize    int                  `bson:"ai_context_size,omitempty" json:"ai_context_size,omitempty"`
	CreatedAt        time.Time            `bson:"created_at" json:"created_at"`
	Avatar           string               `bson:"avatar" json:"avatar"`
}

// REST request/response shapes helper
type UserResponse struct {
	ID                 string     `json:"id"`
	Username           string     `json:"username"`
	Nickname           string     `json:"nickname"`
	Avatar             string     `json:"avatar"`
	Email              string     `json:"email,omitempty"`
	CustomTransferPath string     `json:"custom_transfer_path,omitempty"`
	IsAI               bool       `json:"is_ai,omitempty"`
	Role               string     `json:"role,omitempty"`
	IsVIP              bool       `json:"is_vip,omitempty"`
	VIPExpiresAt       *time.Time `json:"vip_expires_at,omitempty"`
	DiskUsed           *int64     `json:"disk_used,omitempty"`
	DiskLimit          *int64     `json:"disk_limit,omitempty"`
	RecycleUsed        *int64     `json:"recycle_used,omitempty"`
	RecycleLimit       *int64     `json:"recycle_limit,omitempty"`
	CreatedAt          time.Time  `json:"created_at"`
	Bio                string     `json:"bio"`
	Gender             string     `json:"gender"`
	Birthday           string     `json:"birthday"`
	Country            string     `json:"country"`
	City               string     `json:"city"`
	Website            string     `json:"website"`
	Job                string     `json:"job"`
}

type GroupResponse struct {
	ID           string             `json:"id"`
	Name         string             `json:"name"`
	OwnerID      string             `json:"owner_id"`
	Admins       []string           `json:"admins"`
	Members      []UserResponse     `json:"members"`
	AIMembers    []AIMemberResponse `json:"ai_members,omitempty"`
	Announcement string             `json:"announcement"`
	MuteAll      bool               `json:"mute_all"`
	MutedMembers map[string]MuteInfo  `json:"muted_members,omitempty"`
	CreatedAt    time.Time          `json:"created_at"`
	Avatar       string             `json:"avatar"`
}

type ChatSession struct {
	FriendID      string    `json:"friend_id,omitempty"`
	FriendName    string    `json:"friend_name,omitempty"`
	FriendRemark  string    `json:"friend_remark,omitempty"`
	FriendAvatar  string    `json:"friend_avatar,omitempty"`
	GroupID       string    `json:"group_id,omitempty"`
	GroupName     string    `json:"group_name,omitempty"`
	GroupAvatar   string    `json:"group_avatar,omitempty"`
	IsGroup       bool      `json:"is_group"`
	LastMessage   string    `json:"last_message"`
	LastMsgTime   time.Time `json:"last_msg_time"`
	UnreadCount   int64     `json:"unread_count"`
}

type FriendResponse struct {
	ID        string    `json:"id"`
	Username  string    `json:"username"`
	Nickname  string    `json:"nickname"`
	Remark    string    `json:"remark"`
	Avatar    string    `json:"avatar"`
	CreatedAt time.Time `json:"created_at"`
}

type DiskItem struct {
	ID              primitive.ObjectID  `bson:"_id,omitempty" json:"id"`
	UserID          primitive.ObjectID  `bson:"user_id" json:"user_id"`
	ParentID        *primitive.ObjectID `bson:"parent_id,omitempty" json:"parent_id"`
	OriginItemID    *primitive.ObjectID `bson:"origin_item_id,omitempty" json:"origin_item_id"`
	Name            string              `bson:"name" json:"name"`
	Type            string              `bson:"type" json:"type"`
	Size            int64               `bson:"size,omitempty" json:"size"`
	SHA256          string              `bson:"sha256,omitempty" json:"sha256,omitempty"`
	MimeType        string              `bson:"mime_type,omitempty" json:"mime_type,omitempty"`
	CosKey          string              `bson:"cos_key,omitempty" json:"cos_key"`
	SourceCosKey    string              `bson:"source_cos_key,omitempty" json:"source_cos_key"`
	URL             string              `bson:"url,omitempty" json:"url"`
	IsDeleted       bool                `bson:"is_deleted" json:"is_deleted"`
	DirectlyDeleted bool                `bson:"directly_deleted" json:"directly_deleted"`
	DeletedAt       *time.Time          `bson:"deleted_at,omitempty" json:"deleted_at,omitempty"`
	CreatedAt       time.Time           `bson:"created_at" json:"created_at"`
	UpdatedAt       time.Time           `bson:"updated_at" json:"updated_at"`
	GroupID         *primitive.ObjectID `bson:"group_id,omitempty" json:"group_id,omitempty"`
}

type AIMember struct {
	ID          primitive.ObjectID `bson:"_id,omitempty" json:"id"`
	GroupID     primitive.ObjectID `bson:"group_id" json:"group_id"`
	Name        string             `bson:"name" json:"name"`
	Personality string             `bson:"personality" json:"personality"`
	Avatar      string             `bson:"avatar" json:"avatar"`
	Model       string             `bson:"model,omitempty" json:"model,omitempty"`
	ContextSize int                `bson:"context_size,omitempty" json:"context_size,omitempty"`
	Enabled     *bool              `bson:"enabled,omitempty" json:"enabled,omitempty"`
	UserID      primitive.ObjectID `bson:"user_id" json:"user_id"`
	CreatedAt   time.Time          `bson:"created_at" json:"created_at"`
}

type AIMemberResponse struct {
	ID          string    `json:"id"`
	Name        string    `json:"name"`
	Personality string    `json:"personality"`
	Avatar      string    `json:"avatar"`
	Model       string    `json:"model,omitempty"`
	ContextSize int       `json:"context_size,omitempty"`
	Enabled     bool      `json:"enabled"`
	UserID      string    `json:"user_id"`
	CreatedAt   time.Time `json:"created_at"`
}

type GroupAuditLog struct {
	ID         primitive.ObjectID `bson:"_id,omitempty" json:"id"`
	GroupID    primitive.ObjectID `bson:"group_id" json:"group_id"`
	OperatorID primitive.ObjectID `bson:"operator_id" json:"operator_id"`
	Action     string             `bson:"action" json:"action"`
	Details    string             `bson:"details" json:"details"`
	CreatedAt  time.Time          `bson:"created_at" json:"created_at"`
}

type GamePlayer struct {
	UserID   string `bson:"user_id" json:"user_id"`
	Nickname string `bson:"nickname" json:"nickname"`
	Avatar   string `bson:"avatar" json:"avatar"`
	Score    int    `bson:"score" json:"score"`
}

type GameRound struct {
	RoundNum int                    `bson:"round_num" json:"round_num"`
	Moves    map[string]interface{} `bson:"moves" json:"moves"` // user_id -> move (RPS: rock/paper/scissors, Dice: number 1-6)
	WinnerID string                 `bson:"winner_id" json:"winner_id"` // user_id or "draw"
}

type Game struct {
	ID                 primitive.ObjectID   `bson:"_id,omitempty" json:"id"`
	Type               string               `bson:"type" json:"type"` // "rps" or "dice"
	ChatID             string               `bson:"chat_id" json:"chat_id"`
	IsGroup            bool                 `bson:"is_group" json:"is_group"`
	CreatorID          string               `bson:"creator_id" json:"creator_id"`
	CreatorName        string               `bson:"creator_name" json:"creator_name"`
	Status             string               `bson:"status" json:"status"` // "pending", "active", "finished"
	Players            []GamePlayer         `bson:"players" json:"players"`
	Rounds             []GameRound          `bson:"rounds" json:"rounds"`
	MaxRounds          int                  `bson:"max_rounds" json:"max_rounds"`
	CurrentRound       int                  `bson:"current_round" json:"current_round"`
	WinnerID           string               `bson:"winner_id" json:"winner_id"`
	WinnerName         string               `bson:"winner_name" json:"winner_name"`
	MessageID          string               `bson:"message_id" json:"message_id"`
	RequireDecisiveWin bool                 `bson:"require_decisive_win" json:"require_decisive_win"`
	CreatedAt          time.Time            `bson:"created_at" json:"created_at"`
	UpdatedAt          time.Time            `bson:"updated_at" json:"updated_at"`
}

type Sticker struct {
	ID        primitive.ObjectID `bson:"_id,omitempty" json:"id"`
	UserID    primitive.ObjectID `bson:"user_id" json:"user_id"`
	URL       string             `bson:"url" json:"url"`
	CreatedAt time.Time          `bson:"created_at" json:"created_at"`
}

type AppVersion struct {
	ID                      primitive.ObjectID `bson:"_id,omitempty" json:"id"`
	Platform                string             `bson:"platform,omitempty" json:"platform,omitempty"` // "android" | "desktop"
	VersionCode             int                `bson:"version_code" json:"version_code"`
	VersionName             string             `bson:"version_name" json:"version_name"`
	DownloadURL             string             `bson:"download_url" json:"download_url"`
	Description             string             `bson:"description" json:"description"`
	ForceUpdate             bool               `bson:"force_update" json:"force_update"`
	MinSupportedVersionCode int                `bson:"min_supported_version_code" json:"min_supported_version_code"`
	CreatedAt               time.Time          `bson:"created_at" json:"created_at"`
}

// 邀请码(用户端 VIP 兑换使用)
type InviteCode struct {
	ID             primitive.ObjectID  `bson:"_id,omitempty" json:"id"`
	Code           string              `bson:"code" json:"code"`
	DurationMonths int                 `bson:"duration_months" json:"duration_months"` // 0=永久卡，>0 月数
	CreatedBy      primitive.ObjectID  `bson:"created_by" json:"created_by"`
	CreatedAt      time.Time           `bson:"created_at" json:"created_at"`
	UsedBy         *primitive.ObjectID `bson:"used_by,omitempty" json:"used_by,omitempty"`
	UsedAt         *time.Time          `bson:"used_at,omitempty" json:"used_at,omitempty"`
	Revoked        bool                `bson:"revoked" json:"revoked"`
}

// 对外分享记录(分享链接 /s/:code, 支持文件与文件夹、提取码、过期时间与统计)
type Share struct {
	ID            primitive.ObjectID `bson:"_id,omitempty" json:"id"`
	OwnerID       primitive.ObjectID `bson:"owner_id" json:"owner_id"`
	ItemID        primitive.ObjectID `bson:"item_id" json:"item_id"`
	Type          string             `bson:"type" json:"type"` // "file" | "folder"
	Code          string             `bson:"code" json:"code"`
	Name          string             `bson:"name" json:"name"`
	Size          int64              `bson:"size" json:"size"`
	Status        string             `bson:"status" json:"status"` // "active" | "disabled"
	PasswordHash  string             `bson:"password_hash,omitempty" json:"-"`
	HasPassword   bool               `bson:"has_password,omitempty" json:"has_password"`
	ExpiresAt     *time.Time         `bson:"expires_at,omitempty" json:"expires_at,omitempty"`
	ViewCount     int64              `bson:"view_count,omitempty" json:"view_count"`
	TransferCount int64              `bson:"transfer_count,omitempty" json:"transfer_count"`
	CreatedAt     time.Time          `bson:"created_at" json:"created_at"`
	UpdatedAt     time.Time          `bson:"updated_at" json:"updated_at"`
}

// 用户登录会话（多设备管理 & 异常登录检测）
type UserSession struct {
	ID         primitive.ObjectID `bson:"_id,omitempty" json:"id"`
	SessionID  string             `bson:"session_id" json:"session_id"`
	UserID     primitive.ObjectID `bson:"user_id" json:"user_id"`
	DeviceName string             `bson:"device_name" json:"device_name"`
	UserAgent  string             `bson:"user_agent" json:"user_agent"`
	IP         string             `bson:"ip" json:"ip"`
	Method     string             `bson:"method" json:"method"` // password | code | qr | register
	IsRevoked  bool               `bson:"is_revoked" json:"is_revoked"`
	LastSeenAt time.Time          `bson:"last_seen_at" json:"last_seen_at"`
	ExpiresAt  time.Time          `bson:"expires_at" json:"expires_at"`
	CreatedAt  time.Time          `bson:"created_at" json:"created_at"`
}

// 用户偏好设置（云端同步：置顶会话、免打扰、隐藏会话、主题偏好）
type UserPreferences struct {
	ID          primitive.ObjectID     `bson:"_id,omitempty" json:"id"`
	UserID      primitive.ObjectID     `bson:"user_id" json:"user_id"`
	PinnedChats []string               `bson:"pinned_chats" json:"pinned_chats"`
	HiddenChats []string               `bson:"hidden_chats" json:"hidden_chats"`
	MutedChats  []string               `bson:"muted_chats" json:"muted_chats"`
	Theme       map[string]interface{} `bson:"theme,omitempty" json:"theme,omitempty"`
	UpdatedAt   time.Time              `bson:"updated_at" json:"updated_at"`
}

// 系统审计日志（管理后台安全监控与异常登录告警）
type SystemAuditLog struct {
	ID         primitive.ObjectID `bson:"_id,omitempty" json:"id"`
	ActorID    string             `bson:"actor_id,omitempty" json:"actor_id,omitempty"`
	ActorName  string             `bson:"actor_name,omitempty" json:"actor_name,omitempty"`
	Action     string             `bson:"action" json:"action"`
	TargetType string             `bson:"target_type,omitempty" json:"target_type,omitempty"`
	TargetID   string             `bson:"target_id,omitempty" json:"target_id,omitempty"`
	Details    string             `bson:"details" json:"details"`
	IP         string             `bson:"ip,omitempty" json:"ip,omitempty"`
	Severity   string             `bson:"severity" json:"severity"` // info | warning | critical
	CreatedAt  time.Time          `bson:"created_at" json:"created_at"`
}

// 系统设置(管理员可覆盖的额度配置)
type SystemSetting struct {
	ID                     primitive.ObjectID `bson:"_id,omitempty" json:"id"`
	// 字段为空时使用 utils 中的写死默认值
	FreeMainQuotaBytes     int64              `bson:"free_main_quota_bytes,omitempty" json:"free_main_quota_bytes,omitempty"`
	VIPMainQuotaBytes      int64              `bson:"vip_main_quota_bytes,omitempty" json:"vip_main_quota_bytes,omitempty"`
	FreeRecycleQuotaBytes  int64              `bson:"free_recycle_quota_bytes,omitempty" json:"free_recycle_quota_bytes,omitempty"`
	VIPRecycleQuotaBytes   int64              `bson:"vip_recycle_quota_bytes,omitempty" json:"vip_recycle_quota_bytes,omitempty"`
	FreeRecycleDays        int                `bson:"free_recycle_days,omitempty" json:"free_recycle_days,omitempty"`
	VIPRecycleDays         int                `bson:"vip_recycle_days,omitempty" json:"vip_recycle_days,omitempty"`
	UpdatedAt              time.Time          `bson:"updated_at" json:"updated_at"`
	UpdatedBy              string             `bson:"updated_by,omitempty" json:"updated_by,omitempty"`
}


