package handlers

import (
	"context"
	"log"
	"net/http"
	"strings"
	"sync"
	"time"

	"brandybackend/db"
	"brandybackend/models"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/tencentyun/cos-go-sdk-v5"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/mongo/options"
)

// DiskNameRefreshFailedItem 单个失败对象及其原因
type DiskNameRefreshFailedItem struct {
	Key string `json:"key"`
	Err string `json:"error"`
}

// DiskNameRefreshTask 管理端一键修复云盘文件下载名的后台任务
type DiskNameRefreshTask struct {
	ID          string                      `json:"id"`
	Status      string                      `json:"status"` // running / completed / error
	Total       int64                       `json:"total"`
	Processed   int64                       `json:"processed"`
	Succeeded   int64                       `json:"succeeded"`
	Failed      int64                       `json:"failed"`
	FailedItems []DiskNameRefreshFailedItem `json:"failed_items,omitempty"`
	Message     string                      `json:"message"`
	UpdatedAt   time.Time                   `json:"updated_at"`
}

var (
	diskNameRefreshMu      sync.RWMutex
	diskNameRefreshTasks   = make(map[string]*DiskNameRefreshTask)
	diskNameRefreshRunning bool // 同一时间只允许一个修复任务
)

func snapshotDiskNameRefreshTask(t *DiskNameRefreshTask) DiskNameRefreshTask {
	return DiskNameRefreshTask{
		ID:          t.ID,
		Status:      t.Status,
		Total:       t.Total,
		Processed:   t.Processed,
		Succeeded:   t.Succeeded,
		Failed:      t.Failed,
		FailedItems: append([]DiskNameRefreshFailedItem{}, t.FailedItems...),
		Message:     t.Message,
		UpdatedAt:   t.UpdatedAt,
	}
}

// AdminRefreshDiskFileNames 一键批量修复历史云盘文件的 COS Content-Disposition 下载名(异步任务)
// POST /api/admin/disk/refresh-names
func AdminRefreshDiskFileNames(c *gin.Context) {
	client, bucket, region, _, err := getCOSClient()
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "COS 配置错误: " + err.Error()})
		return
	}

	diskNameRefreshMu.Lock()
	if diskNameRefreshRunning {
		diskNameRefreshMu.Unlock()
		c.JSON(http.StatusConflict, gin.H{"error": "已有修复任务正在运行, 请稍后再试"})
		return
	}
	diskNameRefreshRunning = true
	diskNameRefreshMu.Unlock()

	task := &DiskNameRefreshTask{
		ID:        uuid.New().String(),
		Status:    "running",
		UpdatedAt: time.Now(),
	}
	diskNameRefreshMu.Lock()
	diskNameRefreshTasks[task.ID] = task
	diskNameRefreshMu.Unlock()

	go func() {
		defer func() {
			diskNameRefreshMu.Lock()
			diskNameRefreshRunning = false
			diskNameRefreshMu.Unlock()
		}()

		finish := func(status, msg string) {
			diskNameRefreshMu.Lock()
			task.Status = status
			task.Message = msg
			task.UpdatedAt = time.Now()
			diskNameRefreshMu.Unlock()
		}

		bgCtx, cancel := context.WithTimeout(context.Background(), 90*time.Minute)
		defer cancel()

		collection := db.MongoDB.Collection(db.CollDiskItems)
		filter := bson.M{"type": "file", "cos_key": bson.M{"$type": "string", "$ne": ""}}

		total, err := collection.CountDocuments(bgCtx, filter)
		if err != nil {
			log.Printf("[disk-admin] 统计待修复文件失败: %v", err)
			finish("error", "统计待修复文件失败: "+err.Error())
			return
		}
		diskNameRefreshMu.Lock()
		task.Total = total
		diskNameRefreshMu.Unlock()
		if total == 0 {
			finish("completed", "没有需要修复的云盘文件")
			return
		}

		cursor, err := collection.Find(bgCtx, filter,
			options.Find().SetProjection(bson.M{"name": 1, "cos_key": 1}))
		if err != nil {
			log.Printf("[disk-admin] 查询云盘文件失败: %v", err)
			finish("error", "查询云盘文件失败: "+err.Error())
			return
		}
		defer cursor.Close(bgCtx)

		for cursor.Next(bgCtx) {
			var item models.DiskItem
			if err := cursor.Decode(&item); err != nil {
				continue
			}
			if item.CosKey == "" || item.Name == "" {
				continue
			}

			opCtx, opCancel := context.WithTimeout(context.Background(), 30*time.Second)
			rerr := refreshObjectDownloadName(opCtx, client, bucket, region, item.CosKey, item.Name)
			opCancel()

			diskNameRefreshMu.Lock()
			task.Processed++
			if rerr != nil {
				task.Failed++
				log.Printf("[disk-admin] 刷新失败 key=%s name=%q err=%v", item.CosKey, item.Name, rerr)
				if len(task.FailedItems) < 50 {
					task.FailedItems = append(task.FailedItems, DiskNameRefreshFailedItem{
						Key: item.CosKey,
						Err: rerr.Error(),
					})
				}
			} else {
				task.Succeeded++
			}
			task.UpdatedAt = time.Now()
			diskNameRefreshMu.Unlock()
		}

		if err := cursor.Err(); err != nil {
			log.Printf("[disk-admin] 遍历云盘文件失败: %v", err)
			finish("error", "遍历云盘文件失败: "+err.Error())
			return
		}

		finish("completed", "批量修复完成")
	}()

	c.JSON(http.StatusOK, gin.H{"task_id": task.ID, "status": "running"})
}

// AdminGetDiskNameRefreshStatus 查询修复任务进度
// GET /api/admin/disk/refresh-names/status/:id
func AdminGetDiskNameRefreshStatus(c *gin.Context) {
	id := c.Param("id")

	diskNameRefreshMu.RLock()
	t, ok := diskNameRefreshTasks[id]
	var snap DiskNameRefreshTask
	if ok {
		snap = snapshotDiskNameRefreshTask(t)
	}
	diskNameRefreshMu.RUnlock()

	if !ok {
		c.JSON(http.StatusNotFound, gin.H{"error": "任务不存在"})
		return
	}
	c.JSON(http.StatusOK, snap)
}

const cosOrphanGracePeriod = time.Hour

// COSOrphanCleanupFailedItem 单个删除失败的冗余对象及其原因
type COSOrphanCleanupFailedItem struct {
	Key string `json:"key"`
	Err string `json:"error"`
}

// COSOrphanCleanupTask 管理端清理 COS 冗余云盘对象的后台任务
type COSOrphanCleanupTask struct {
	ID            string                       `json:"id"`
	Status        string                       `json:"status"` // running / completed / error
	Scanned       int64                        `json:"scanned"`
	Total         int64                        `json:"total"` // 确认无数据库引用、准备删除的对象数
	Processed     int64                        `json:"processed"`
	Deleted       int64                        `json:"deleted"`
	Failed        int64                        `json:"failed"`
	SkippedRecent int64                        `json:"skipped_recent"`
	FreedBytes    int64                        `json:"freed_bytes"`
	FailedItems   []COSOrphanCleanupFailedItem `json:"failed_items,omitempty"`
	Message       string                       `json:"message"`
	UpdatedAt     time.Time                    `json:"updated_at"`
}

var (
	cosOrphanCleanupMu      sync.RWMutex
	cosOrphanCleanupTasks   = make(map[string]*COSOrphanCleanupTask)
	cosOrphanCleanupRunning bool
)

func snapshotCOSOrphanCleanupTask(t *COSOrphanCleanupTask) COSOrphanCleanupTask {
	return COSOrphanCleanupTask{
		ID:            t.ID,
		Status:        t.Status,
		Scanned:       t.Scanned,
		Total:         t.Total,
		Processed:     t.Processed,
		Deleted:       t.Deleted,
		Failed:        t.Failed,
		SkippedRecent: t.SkippedRecent,
		FreedBytes:    t.FreedBytes,
		FailedItems:   append([]COSOrphanCleanupFailedItem{}, t.FailedItems...),
		Message:       t.Message,
		UpdatedAt:     t.UpdatedAt,
	}
}

// AdminCleanupCOSOrphans 扫描并删除 COS 中已不被 disk_items 引用的云盘对象。
// 仅处理 disk/ 前缀，且跳过最近一小时创建的对象，避免误删尚未完成入库的上传。
// POST /api/admin/disk/cleanup-orphans
func AdminCleanupCOSOrphans(c *gin.Context) {
	client, _, _, _, err := getCOSClient()
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "COS 配置错误: " + err.Error()})
		return
	}

	cosOrphanCleanupMu.Lock()
	if cosOrphanCleanupRunning {
		cosOrphanCleanupMu.Unlock()
		c.JSON(http.StatusConflict, gin.H{"error": "已有冗余文件清理任务正在运行, 请稍后再试"})
		return
	}
	cosOrphanCleanupRunning = true
	task := &COSOrphanCleanupTask{
		ID:        uuid.New().String(),
		Status:    "running",
		Message:   "正在扫描 COS 云盘对象",
		UpdatedAt: time.Now(),
	}
	cosOrphanCleanupTasks[task.ID] = task
	cosOrphanCleanupMu.Unlock()

	go runCOSOrphanCleanupTask(client, task)
	c.JSON(http.StatusOK, gin.H{"task_id": task.ID, "status": "running"})
}

func runCOSOrphanCleanupTask(client *cos.Client, task *COSOrphanCleanupTask) {
	defer func() {
		cosOrphanCleanupMu.Lock()
		cosOrphanCleanupRunning = false
		if r := recover(); r != nil {
			task.Status = "error"
			task.Message = "清理任务异常终止"
			task.UpdatedAt = time.Now()
			log.Printf("[disk-admin] COS 冗余文件清理 panic: %v", r)
		}
		cosOrphanCleanupMu.Unlock()
	}()

	finish := func(status, message string) {
		cosOrphanCleanupMu.Lock()
		task.Status = status
		task.Message = message
		task.UpdatedAt = time.Now()
		cosOrphanCleanupMu.Unlock()
	}

	ctx, cancel := context.WithTimeout(context.Background(), 90*time.Minute)
	defer cancel()

	// 先载入全部现存云盘引用。回收站中的记录也算有效引用，不能提前删除。
	referenced := make(map[string]struct{})
	cursor, err := db.MongoDB.Collection(db.CollDiskItems).Find(ctx,
		bson.M{"type": "file", "cos_key": bson.M{"$type": "string", "$ne": ""}},
		options.Find().SetProjection(bson.M{"cos_key": 1}),
	)
	if err != nil {
		finish("error", "读取云盘文件引用失败: "+err.Error())
		return
	}
	for cursor.Next(ctx) {
		var row struct {
			CosKey string `bson:"cos_key"`
		}
		if err := cursor.Decode(&row); err != nil {
			cursor.Close(ctx)
			finish("error", "解析云盘文件引用失败: "+err.Error())
			return
		}
		if row.CosKey != "" {
			referenced[row.CosKey] = struct{}{}
		}
	}
	if err := cursor.Err(); err != nil {
		cursor.Close(ctx)
		finish("error", "遍历云盘文件引用失败: "+err.Error())
		return
	}
	cursor.Close(ctx)

	type orphanObject struct {
		Key  string
		Size int64
	}
	orphans := make([]orphanObject, 0)
	marker := ""
	cutoff := time.Now().Add(-cosOrphanGracePeriod)
	for {
		result, _, err := client.Bucket.Get(ctx, &cos.BucketGetOptions{
			Prefix:  "disk/",
			Marker:  marker,
			MaxKeys: 1000,
		})
		if err != nil {
			finish("error", "扫描 COS 云盘对象失败: "+err.Error())
			return
		}

		cosOrphanCleanupMu.Lock()
		for _, object := range result.Contents {
			task.Scanned++
			if _, ok := referenced[object.Key]; ok {
				continue
			}
			modifiedAt, parseErr := time.Parse(time.RFC3339, object.LastModified)
			if parseErr != nil || modifiedAt.After(cutoff) {
				task.SkippedRecent++
				continue
			}
			orphans = append(orphans, orphanObject{Key: object.Key, Size: object.Size})
		}
		task.Total = int64(len(orphans))
		task.Message = "正在扫描 COS 云盘对象"
		task.UpdatedAt = time.Now()
		cosOrphanCleanupMu.Unlock()

		if !result.IsTruncated {
			break
		}
		marker = result.NextMarker
		if marker == "" && len(result.Contents) > 0 {
			marker = result.Contents[len(result.Contents)-1].Key
		}
		if marker == "" {
			finish("error", "COS 分页扫描未返回下一页标记")
			return
		}
	}

	cosOrphanCleanupMu.Lock()
	task.Message = "正在删除确认无引用的冗余文件"
	task.UpdatedAt = time.Now()
	cosOrphanCleanupMu.Unlock()

	collection := db.MongoDB.Collection(db.CollDiskItems)
	for _, object := range orphans {
		if err := ctx.Err(); err != nil {
			finish("error", "清理任务超时: "+err.Error())
			return
		}

		// 删除前再次核对，防止扫描期间对象被业务重新登记。
		count, err := collection.CountDocuments(ctx, bson.M{"cos_key": object.Key}, options.Count().SetLimit(1))
		if err != nil {
			recordCOSOrphanCleanupFailure(task, object.Key, "再次检查数据库引用失败: "+err.Error())
			continue
		}
		if count > 0 {
			cosOrphanCleanupMu.Lock()
			task.Processed++
			task.UpdatedAt = time.Now()
			cosOrphanCleanupMu.Unlock()
			continue
		}

		_, err = client.Object.Delete(ctx, object.Key)
		cosOrphanCleanupMu.Lock()
		task.Processed++
		if err != nil {
			task.Failed++
			if len(task.FailedItems) < 50 {
				task.FailedItems = append(task.FailedItems, COSOrphanCleanupFailedItem{Key: object.Key, Err: err.Error()})
			}
			log.Printf("[disk-admin] 删除 COS 冗余文件失败 key=%s err=%v", object.Key, err)
		} else {
			task.Deleted++
			task.FreedBytes += object.Size
		}
		task.UpdatedAt = time.Now()
		cosOrphanCleanupMu.Unlock()
	}

	finish("completed", "COS 冗余文件清理完成")
}

func recordCOSOrphanCleanupFailure(task *COSOrphanCleanupTask, key, message string) {
	cosOrphanCleanupMu.Lock()
	defer cosOrphanCleanupMu.Unlock()
	task.Processed++
	task.Failed++
	if len(task.FailedItems) < 50 {
		task.FailedItems = append(task.FailedItems, COSOrphanCleanupFailedItem{Key: key, Err: message})
	}
	task.UpdatedAt = time.Now()
}

// AdminGetCOSOrphanCleanupStatus 查询 COS 冗余文件清理任务进度。
// GET /api/admin/disk/cleanup-orphans/status/:id
func AdminGetCOSOrphanCleanupStatus(c *gin.Context) {
	id := strings.TrimSpace(c.Param("id"))
	cosOrphanCleanupMu.RLock()
	task, ok := cosOrphanCleanupTasks[id]
	var snapshot COSOrphanCleanupTask
	if ok {
		snapshot = snapshotCOSOrphanCleanupTask(task)
	}
	cosOrphanCleanupMu.RUnlock()
	if !ok {
		c.JSON(http.StatusNotFound, gin.H{"error": "任务不存在"})
		return
	}
	c.JSON(http.StatusOK, snapshot)
}
