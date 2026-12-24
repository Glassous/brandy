package handlers

import (
	"context"
	"log"
	"sync/atomic"
	"time"

	"brandybackend/db"
	"brandybackend/models"
	"brandybackend/utils"

	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/bson/primitive"
)

// recycleStats 定时清理任务的状态统计
var (
	recycleStatsCleanedFiles   int64
	recycleStatsCleanedFolders int64
	recycleStatsLastRun        int64
	recycleStatsErrors         int64
)

// RecycleStats is a snapshot for debug / admin endpoints.
type RecycleStats struct {
	CleanedFiles   int64     `json:"cleaned_files"`
	CleanedFolders int64     `json:"cleaned_folders"`
	LastRunAt      time.Time `json:"last_run_at"`
	Errors         int64     `json:"errors"`
}

// GetRecycleStats returns snapshot (used by future admin/diag endpoint)
func GetRecycleStats() RecycleStats {
	return RecycleStats{
		CleanedFiles:   atomic.LoadInt64(&recycleStatsCleanedFiles),
		CleanedFolders: atomic.LoadInt64(&recycleStatsCleanedFolders),
		LastRunAt:      time.Unix(atomic.LoadInt64(&recycleStatsLastRun), 0),
		Errors:         atomic.LoadInt64(&recycleStatsErrors),
	}
}

// StartRecycleCleaner 启动定时清理 goroutine
// 每小时执行一次: 扫描所有 is_deleted=true && directly_deleted=true 且 deleted_at 已超过 retention_days 的文件
func StartRecycleCleaner(ctx context.Context) {
	go func() {
		// 启动后延迟 30 秒再开始第一次, 避免与系统启动竞争
		timer := time.NewTimer(30 * time.Second)
		defer timer.Stop()
		select {
		case <-ctx.Done():
			return
		case <-timer.C:
			runCleanupOnce(ctx)
		}
		ticker := time.NewTicker(1 * time.Hour)
		defer ticker.Stop()
		for {
			select {
			case <-ctx.Done():
				log.Println("[recycle] cleaner stopped")
				return
			case <-ticker.C:
				runCleanupOnce(ctx)
			}
		}
	}()
	log.Println("[recycle] cleaner scheduled (every 1 hour)")
}

// RunRecycleCleanerNow 立即执行一次清理 (供管理员手动触发)
func RunRecycleCleanerNow() {
	go runCleanupOnce(context.Background())
}

func runCleanupOnce(ctx context.Context) {
	defer func() {
		if r := recover(); r != nil {
			atomic.AddInt64(&recycleStatsErrors, 1)
			log.Printf("[recycle] panic: %v", r)
		}
	}()
	atomic.StoreInt64(&recycleStatsLastRun, time.Now().Unix())
	log.Printf("[recycle] cleanup started...")

	c, cancel := context.WithTimeout(ctx, 5*time.Minute)
	defer cancel()

	// Distributed lock via Redis so multi-instance deployments don't run cleanup concurrently
	if db.RedisClient != nil {
		ok, err := db.RedisClient.SetNX(c, "lock:recycle_cleaner", "1", 10*time.Minute).Result()
		if err == nil && !ok {
			log.Println("[recycle] skipped: another instance holds lock")
			return
		}
		defer db.RedisClient.Del(context.Background(), "lock:recycle_cleaner")
	}

	// 1. 找出所有在回收站的项目
	cur, err := db.MongoDB.Collection(db.CollDiskItems).Find(c, bson.M{
		"is_deleted":       true,
		"directly_deleted": true,
	})
	if err != nil {
		atomic.AddInt64(&recycleStatsErrors, 1)
		log.Printf("[recycle] failed query: %v", err)
		return
	}
	defer cur.Close(c)

	items := make([]models.DiskItem, 0, 100)
	if err := cur.All(c, &items); err != nil {
		atomic.AddInt64(&recycleStatsErrors, 1)
		log.Printf("[recycle] decode failed: %v", err)
		return
	}

	// 2. 按 user_id 分组(一次查一个 user 的 retention)
	byUser := map[string][]primitive.ObjectID{}
	for _, it := range items {
		byUser[it.UserID.Hex()] = append(byUser[it.UserID.Hex()], it.ID)
	}

	totalCleanedFile := int64(0)
	totalCleanedFolder := int64(0)
	now := time.Now()

	for userIDStr, ids := range byUser {
		userID, err := primitive.ObjectIDFromHex(userIDStr)
		if err != nil {
			continue
		}
		var u models.User
		if e := db.MongoDB.Collection(db.CollUsers).FindOne(c, bson.M{"_id": userID}).Decode(&u); e != nil {
			atomic.AddInt64(&recycleStatsErrors, 1)
			log.Printf("[recycle] failed to load user %s: %v", userIDStr, e)
			continue
		}
		recycleDays, err := utils.RecycleDaysForUser(c, &u, now)
		if err != nil || recycleDays <= 0 {
			continue
		}

		// 计算到期阈值
		threshold := now.AddDate(0, 0, -recycleDays)

		// 拆分 file 和 folder
		var expiredFileIDs []primitive.ObjectID
		var expiredFolderIDs []primitive.ObjectID
		for _, id := range ids {
			var it models.DiskItem
			if e := db.MongoDB.Collection(db.CollDiskItems).FindOne(c, bson.M{"_id": id}).Decode(&it); e != nil {
				continue
			}
			if it.DeletedAt == nil {
				continue
			}
			if it.DeletedAt.After(threshold) {
				continue
			}
			if it.Type == "file" {
				expiredFileIDs = append(expiredFileIDs, id)
			} else {
				expiredFolderIDs = append(expiredFolderIDs, id)
			}
		}

		// 3. 删除文件: 物理删 COS + 物理删 db
		client, _, _, _, err := getCOSClient()
		if err != nil {
			atomic.AddInt64(&recycleStatsErrors, 1)
			log.Printf("[recycle] COS not configured: %v", err)
			// COS 不可用也要清理 db 记录(避免永久占用 db)
		}
		for _, id := range expiredFileIDs {
			var it models.DiskItem
			if e := db.MongoDB.Collection(db.CollDiskItems).FindOne(c, bson.M{"_id": id}).Decode(&it); e != nil {
				continue
			}
			if it.CosKey != "" {
				if client == nil {
					log.Printf("[recycle] skip db delete for %s: COS client unavailable", id.Hex())
					continue
				}
				if _, derr := client.Object.Delete(c, it.CosKey); derr != nil {
					log.Printf("[recycle] delete COS %s failed (keeping DB record for retry): %v", it.CosKey, derr)
					atomic.AddInt64(&recycleStatsErrors, 1)
					continue
				}
			}
			_, _ = db.MongoDB.Collection(db.CollDiskItems).DeleteOne(c, bson.M{"_id": id})
			atomic.AddInt64(&recycleStatsCleanedFiles, 1)
			totalCleanedFile++
		}

		// 4. 删除文件夹: 递归删文件 + 删 db
		for _, id := range expiredFolderIDs {
			if client != nil {
				if e := deleteFolderRecursively(c, client, userID, id); e != nil {
					log.Printf("[recycle] recursively delete folder %s: %v", id.Hex(), e)
					atomic.AddInt64(&recycleStatsErrors, 1)
				}
			} else {
				// 没有 COS client 至少删 db
				_, _ = db.MongoDB.Collection(db.CollDiskItems).DeleteMany(c, bson.M{"user_id": userID, "parent_id": id})
			}
			_, _ = db.MongoDB.Collection(db.CollDiskItems).DeleteOne(c, bson.M{"_id": id})
			atomic.AddInt64(&recycleStatsCleanedFolders, 1)
			totalCleanedFolder++
		}
	}

	log.Printf("[recycle] cleanup done: files=%d folders=%d", totalCleanedFile, totalCleanedFolder)
}
