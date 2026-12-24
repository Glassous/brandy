package main

import (
	"context"
	"errors"
	"log"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"

	"brandybackend/db"
	"brandybackend/handlers"
	"brandybackend/middleware"

	"github.com/gin-gonic/gin"
	"github.com/joho/godotenv"
)

func CORSMiddleware() gin.HandlerFunc {
	raw := strings.TrimSpace(os.Getenv("CORS_ALLOWED_ORIGINS"))
	allowAll := raw == "" || raw == "*"
	allowed := make(map[string]bool)
	if !allowAll {
		for _, item := range strings.Split(raw, ",") {
			origin := strings.TrimSpace(item)
			if origin != "" {
				allowed[origin] = true
			}
		}
	}

	return func(c *gin.Context) {
		origin := strings.TrimSpace(c.GetHeader("Origin"))
		if allowAll {
			if origin != "" {
				c.Writer.Header().Set("Access-Control-Allow-Origin", origin)
				c.Writer.Header().Set("Vary", "Origin")
				c.Writer.Header().Set("Access-Control-Allow-Credentials", "true")
			} else {
				c.Writer.Header().Set("Access-Control-Allow-Origin", "*")
			}
		} else if origin != "" && allowed[origin] {
			c.Writer.Header().Set("Access-Control-Allow-Origin", origin)
			c.Writer.Header().Set("Vary", "Origin")
			c.Writer.Header().Set("Access-Control-Allow-Credentials", "true")
		}

		c.Writer.Header().Set("Access-Control-Allow-Headers", "Content-Type, Content-Length, Accept-Encoding, X-CSRF-Token, Authorization, X-Share-Password, accept, origin, Cache-Control, X-Requested-With")
		c.Writer.Header().Set("Access-Control-Allow-Methods", "POST, OPTIONS, GET, PUT, DELETE")

		if c.Request.Method == "OPTIONS" {
			c.AbortWithStatus(204)
			return
		}
		c.Next()
	}
}

func main() {
	if err := godotenv.Load(); err != nil {
		log.Println("Note: No .env file found, using system environment variables")
	}

	db.InitDB()
	middleware.InitJWT()

	go handlers.GlobalHub.Start()

	rootCtx, rootCancel := context.WithCancel(context.Background())
	defer rootCancel()
	handlers.StartRecycleCleaner(rootCtx)

	r := gin.Default()
	r.Use(CORSMiddleware())
	r.GET("/healthz", func(c *gin.Context) {
		ctx, cancel := context.WithTimeout(c.Request.Context(), 2*time.Second)
		defer cancel()
		if db.MongoClient == nil || db.RedisClient == nil || db.MongoClient.Ping(ctx, nil) != nil || db.RedisClient.Ping(ctx).Err() != nil {
			c.JSON(http.StatusServiceUnavailable, gin.H{"status": "unavailable"})
			return
		}
		onlineUsers, onlineConns := handlers.GlobalHub.Stats()
		c.JSON(http.StatusOK, gin.H{
			"status":             "ok",
			"online_users":       onlineUsers,
			"online_connections": onlineConns,
		})
	})

	// Public Routes with stricter rate limiting for auth endpoints
	auth := r.Group("/api/auth")
	auth.Use(middleware.RateLimitMiddleware(middleware.AuthRateLimit))
	{
		auth.POST("/register", handlers.Register)
		auth.POST("/login", handlers.Login)
		auth.POST("/send-code", handlers.SendVerificationCode)
		auth.POST("/login-code", handlers.LoginWithCode)
		auth.POST("/reset-password", handlers.ResetPassword)
	}

	qrAuth := r.Group("/api/auth/qr")
	qrAuth.Use(middleware.RateLimitMiddleware(middleware.DefaultRateLimit))
	{
		qrAuth.POST("/uuid", handlers.GetQRUUID)
		qrAuth.GET("/status", handlers.GetQRStatus)
	}

	// Public Share Routes
	publicShare := r.Group("/api/share")
	publicShare.Use(middleware.RateLimitMiddleware(middleware.DefaultRateLimit))
	{
		publicShare.GET("/:code", handlers.GetShareInfo)
		publicShare.GET("/:code/items", handlers.GetShareItems)
	}

	// Admin Public Routes
	adminAuth := r.Group("/api/admin/auth")
	adminAuth.Use(middleware.RateLimitMiddleware(middleware.AuthRateLimit))
	{
		adminAuth.POST("/register", handlers.AdminRegister)
		adminAuth.POST("/login", handlers.AdminLogin)
		adminAuth.POST("/login-code", handlers.AdminLoginCode)
	}

	// Admin Protected Routes
	adminAPI := r.Group("/api/admin")
	adminAPI.Use(middleware.AuthMiddleware())
	adminAPI.Use(middleware.AdminMiddleware())
	adminAPI.Use(middleware.RateLimitMiddleware(middleware.DefaultRateLimit))
	{
		adminAPI.GET("/stats", handlers.GetSystemStats)
		adminAPI.GET("/users", handlers.GetAdminUsers)
		adminAPI.PUT("/users/:id", handlers.UpdateAdminUser)
		adminAPI.DELETE("/users/:id", handlers.DeleteAdminUser)
		adminAPI.GET("/groups", handlers.GetAdminGroups)
		adminAPI.DELETE("/groups/:id", handlers.DeleteAdminGroup)
		adminAPI.GET("/audit-logs", handlers.GetAdminAuditLogs)
		adminAPI.GET("/recycle/stats", handlers.GetAdminRecycleStats)
		adminAPI.POST("/recycle/run", handlers.TriggerAdminRecycleRun)

		adminAPI.POST("/app/version", handlers.PublishAppVersion)
		adminAPI.GET("/app/versions", handlers.GetVersionHistory)
		adminAPI.POST("/app/upload", handlers.UploadApk)

		adminAPI.GET("/system/settings", handlers.GetAdminSystemSettings)
		adminAPI.PUT("/system/settings", handlers.UpdateAdminSystemSettings)

		adminAPI.GET("/invite-codes", handlers.ListInviteCodes)
		adminAPI.POST("/invite-codes", handlers.CreateInviteCodes)
		adminAPI.POST("/invite-codes/:id/revoke", handlers.RevokeInviteCode)

		adminAPI.POST("/disk/refresh-names", handlers.AdminRefreshDiskFileNames)
		adminAPI.GET("/disk/refresh-names/status/:id", handlers.AdminGetDiskNameRefreshStatus)
		adminAPI.POST("/disk/cleanup-orphans", handlers.AdminCleanupCOSOrphans)
		adminAPI.GET("/disk/cleanup-orphans/status/:id", handlers.AdminGetCOSOrphanCleanupStatus)
	}

	r.GET("/api/app/version", handlers.GetAppVersion)

	// Protected Routes
	api := r.Group("/api")
	api.Use(middleware.AuthMiddleware())
	api.Use(middleware.RateLimitMiddleware(middleware.DefaultRateLimit))
	api.POST("/transfer/ticket", handlers.TransferTicket)
	api.POST("/ws/ticket", handlers.CreateWSTicket)
	r.GET("/api/transfer/ws", handlers.TransferSocket)
	{
		api.GET("/system/settings", handlers.GetSystemSettingsPublic)

		api.GET("/vip/status", handlers.GetVipStatus)
		api.POST("/vip/redeem", handlers.RedeemInviteCode)

		// User profile, security sessions & cloud-synced preferences
		api.GET("/user/profile", handlers.GetProfile)
		api.PUT("/user/profile", handlers.UpdateProfile)
		api.POST("/user/change-password", handlers.ChangePassword)
		api.POST("/user/avatar", handlers.UploadAvatar)
		api.GET("/user/sessions", handlers.GetUserSessions)
		api.DELETE("/user/sessions/:sid", handlers.RevokeUserSession)
		api.POST("/user/sessions/revoke-others", handlers.RevokeOtherSessions)
		api.GET("/user/preferences", handlers.GetUserPreferences)
		api.PUT("/user/preferences", handlers.UpdateUserPreferences)
		api.GET("/users/search", handlers.SearchUser)

		// Friend relationship
		api.GET("/friends", handlers.GetFriends)
		api.DELETE("/friends/:id", handlers.DeleteFriend)
		api.POST("/friends/request", handlers.SendFriendRequest)
		api.GET("/friends/requests", handlers.GetFriendRequests)
		api.PUT("/friends/requests/:id", handlers.HandleFriendRequest)
		api.PUT("/friends/:id/remark", handlers.UpdateFriendRemark)

		// Chat routes
		api.GET("/chats", handlers.GetChats)
		api.GET("/chats/:friend_id/messages", handlers.GetChatMessages)
		api.POST("/chats/messages/:id/recall", handlers.RecallMessage)
		api.PUT("/chats/messages/:id/edit", handlers.EditMessage)
		api.POST("/chats/messages/:id/reaction", handlers.ToggleMessageReaction)
		api.GET("/chats/search", handlers.SearchMessages)

		// Group chat routes
		api.POST("/groups", handlers.CreateGroup)
		api.GET("/groups", handlers.GetGroups)
		api.GET("/groups/:group_id", handlers.GetGroupDetail)
		api.PUT("/groups/:group_id", handlers.UpdateGroup)
		api.POST("/groups/:group_id/members", handlers.AddGroupMembers)
		api.DELETE("/groups/:group_id/members/:user_id", handlers.RemoveGroupMember)
		api.POST("/groups/:group_id/admins", handlers.AddGroupAdmin)
		api.DELETE("/groups/:group_id/admins/:user_id", handlers.RemoveGroupAdmin)
		api.GET("/groups/:group_id/messages", handlers.GetGroupMessages)
		api.GET("/groups/:group_id/pins", handlers.GetPinnedMessages)
		api.POST("/groups/:group_id/pins", handlers.PinGroupMessage)
		api.DELETE("/groups/:group_id/pins/:msg_id", handlers.UnpinGroupMessage)
		api.GET("/groups/:group_id/ai-config", handlers.GetGroupAIConfig)
		api.PUT("/groups/:group_id/ai-config", handlers.UpdateGroupAIConfig)
		api.POST("/groups/:group_id/ai-members", handlers.AddAIMember)
		api.GET("/groups/:group_id/ai-members", handlers.GetAIMembers)
		api.PUT("/groups/:group_id/ai-members/:ai_id", handlers.UpdateAIMember)
		api.DELETE("/groups/:group_id/ai-members/:ai_id", handlers.RemoveAIMember)
		api.PUT("/groups/:group_id/announcement", handlers.UpdateGroupAnnouncement)
		api.DELETE("/groups/:group_id/dissolve", handlers.DissolveGroup)
		api.POST("/groups/:group_id/mute-all", handlers.MuteAllGroup)
		api.POST("/groups/:group_id/mute-member", handlers.MuteGroupMember)
		api.GET("/groups/:group_id/logs", handlers.GetGroupAuditLogs)

		// Group shared space (files)
		api.GET("/groups/:group_id/files", handlers.GetGroupSpaceFiles)
		api.POST("/groups/:group_id/files/folders", handlers.CreateGroupSpaceFolder)
		api.POST("/groups/:group_id/files", handlers.AddGroupSpaceFile)
		api.DELETE("/groups/:group_id/files/:item_id", handlers.DeleteGroupSpaceItem)

		// Cloud Disk Routes
		api.GET("/disk/items", handlers.GetDiskItems)
		api.GET("/disk/search", handlers.SearchDiskItems)
		api.GET("/disk/usage", handlers.GetDiskUsage)
		api.GET("/disk/tasks", handlers.GetDiskTransferTasks)
		api.POST("/disk/folders", handlers.CreateFolder)
		api.POST("/disk/instant-upload", handlers.InstantUploadDiskFile)
		api.POST("/disk/upload-credential", middleware.RateLimitMiddleware(middleware.UploadRateLimit), handlers.GetUploadCredential)
		api.POST("/disk/upload-complete", handlers.CompleteUploadDiskFile)
		api.PUT("/disk/items/:id", handlers.RenameDiskItem)
		api.DELETE("/disk/items/:id", handlers.DeleteDiskItem)
		api.GET("/disk/folders/:id/path", handlers.GetFolderPath)
		api.POST("/disk/share/friend", handlers.ShareToFriend)
		api.POST("/disk/share/create", handlers.CreateDiskShare)
		api.GET("/disk/share/mine", handlers.GetMyShares)
		api.DELETE("/disk/share/:id", handlers.DeleteDiskShare)
		api.POST("/disk/share/:code/transfer", handlers.TransferShareItems)
		api.GET("/disk/check-transfer/:origin_id", handlers.CheckTransferStatus)
		api.POST("/disk/transfer", handlers.TransferDiskFile)
		api.POST("/disk/url-transfer", handlers.URLTransferDiskFile)
		api.GET("/disk/url-transfer/status/:id", handlers.GetURLTransferStatus)
		api.POST("/disk/save-chat-file", handlers.SaveChatFileToDisk)
		api.GET("/disk/check-chat-transfer", handlers.CheckChatTransferStatus)
		api.GET("/disk/trash", handlers.GetTrashItems)
		api.POST("/disk/trash/:id/restore", handlers.RestoreTrashItem)
		api.DELETE("/disk/trash/:id", handlers.DeleteTrashItem)
		api.POST("/disk/trash/clear", handlers.ClearTrash)
		api.POST("/disk/items/batch-delete", handlers.BatchDeleteDiskItems)
		api.POST("/disk/items/move", handlers.MoveDiskItems)
		api.POST("/disk/items/copy", handlers.CopyDiskItems)

		api.POST("/chat/upload-credential", middleware.RateLimitMiddleware(middleware.UploadRateLimit), handlers.GetChatUploadCredential)

		api.GET("/stickers", handlers.GetStickers)
		api.POST("/stickers", handlers.AddSticker)
		api.DELETE("/stickers/:id", handlers.DeleteSticker)

		api.POST("/games", handlers.CreateGame)
		api.GET("/games/:id", handlers.GetGame)
		api.POST("/games/:id/join", handlers.JoinGame)
		api.POST("/games/:id/move", handlers.MakeMove)

		api.POST("/auth/qr/scan", handlers.ScanQR)
		api.POST("/auth/qr/confirm", handlers.ConfirmQR)
	}

	r.GET("/api/ws", handlers.HandleWS)

	port := os.Getenv("PORT")
	if port == "" {
		port = "8081"
	}

	srv := &http.Server{
		Addr:              ":" + port,
		Handler:           r,
		ReadHeaderTimeout: 10 * time.Second,
	}

	// Graceful shutdown on SIGINT / SIGTERM
	stopCtx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	go func() {
		log.Printf("Server starting on port %s...", port)
		if err := srv.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			log.Fatalf("Failed to run server: %v", err)
		}
	}()

	<-stopCtx.Done()
	log.Println("Shutting down server gracefully...")
	rootCancel()

	shutdownCtx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancel()
	if err := srv.Shutdown(shutdownCtx); err != nil {
		log.Printf("Server forced to shutdown: %v", err)
	}
	if db.MongoClient != nil {
		_ = db.MongoClient.Disconnect(shutdownCtx)
	}
	if db.RedisClient != nil {
		_ = db.RedisClient.Close()
	}
	log.Println("Server exited cleanly")
}
