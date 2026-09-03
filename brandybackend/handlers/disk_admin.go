package handlers

import (
	"context"
	"log"
	"net/http"
	"sync"
	"time"

	"brandybackend/db"
	"brandybackend/models"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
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
