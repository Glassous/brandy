package db

import (
	"context"
	"log"
	"os"
	"time"

	"github.com/go-redis/redis/v8"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/mongo"
	"go.mongodb.org/mongo-driver/mongo/options"
)

var (
	MongoClient *mongo.Client
	MongoDB     *mongo.Database
	RedisClient *redis.Client
)

// 集合名常量(集中管理避免拼写错误)
const (
	CollUsers          = "users"
	CollGroups         = "groups"
	CollMessages       = "messages"
	CollDiskItems      = "disk_items"
	CollFriends        = "friends"
	CollFriendRequests = "friend_requests"
	CollStickers       = "stickers"
	CollSystemSettings = "system_settings"
	CollInviteCodes    = "invite_codes"
	CollAppVersions    = "app_versions"
	CollShares         = "shares"
	CollUserSessions   = "user_sessions"
	CollUserPrefs      = "user_preferences"
	CollSystemAuditLog = "system_audit_logs"
	CollAIMembers      = "ai_members"
)

func InitDB() {
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()

	// 1. Get MongoDB Configuration
	mongoURI := os.Getenv("MONGO_URI")
	if mongoURI == "" {
		mongoURI = "mongodb://localhost:27017"
	}
	dbName := os.Getenv("MONGO_DB")
	if dbName == "" {
		dbName = "brandy"
	}

	// Connect to MongoDB
	var err error
	MongoClient, err = mongo.Connect(ctx, options.Client().ApplyURI(mongoURI))
	if err != nil {
		log.Fatalf("Failed to connect to MongoDB: %v", err)
	}

	// Ping MongoDB
	err = MongoClient.Ping(ctx, nil)
	if err != nil {
		log.Fatalf("Failed to ping MongoDB: %v", err)
	}

	MongoDB = MongoClient.Database(dbName)
	log.Printf("Successfully connected to MongoDB: %s", dbName)

	// 2. Get Redis Configuration
	redisAddr := os.Getenv("REDIS_ADDR")
	if redisAddr == "" {
		redisAddr = "localhost:6379"
	}
	redisPassword := os.Getenv("REDIS_PASSWORD")

	RedisClient = redis.NewClient(&redis.Options{
		Addr:     redisAddr,
		Password: redisPassword,
		DB:       0,
	})

	// Ping Redis
	_, err = RedisClient.Ping(ctx).Result()
	if err != nil {
		log.Fatalf("Failed to connect to Redis at %s: %v", redisAddr, err)
	}

	log.Printf("Successfully connected to Redis: %s", redisAddr)

	// 3. Create collections and indices for new features
	ensureCollections(ctx)
}

func ensureCollections(ctx context.Context) {
	names, err := MongoDB.ListCollectionNames(ctx, bson.M{})
	if err != nil {
		log.Printf("[WARN] failed to list collections: %v", err)
		return
	}
	have := make(map[string]bool, len(names))
	for _, n := range names {
		have[n] = true
	}
	createIfMissing := func(name string) {
		if !have[name] {
			// Create the collection explicitly so it appears in MongoDB
			if err := MongoDB.CreateCollection(ctx, name); err != nil {
				// race condition (someone else created it concurrently) is non-fatal
				cmdErr, ok := err.(mongo.CommandError)
				if ok && cmdErr.Code == 48 {
					return // already exists
				}
				log.Printf("[WARN] failed to create collection %s: %v", name, err)
				return
			}
			log.Printf("[INFO] created collection: %s", name)
		}
	}

	createIfMissing(CollSystemSettings)
	createIfMissing(CollInviteCodes)
	createIfMissing(CollShares)
	createIfMissing(CollUserSessions)
	createIfMissing(CollUserPrefs)
	createIfMissing(CollSystemAuditLog)

	// invite_codes.code unique index
	createIndex(ctx, CollInviteCodes, mongo.IndexModel{
		Keys:    bson.D{{Key: "code", Value: 1}},
		Options: options.Index().SetUnique(true).SetName("idx_code_unique"),
	})

	// disk_items indexes
	createIndex(ctx, CollDiskItems, mongo.IndexModel{
		Keys:    bson.D{{Key: "deleted_at", Value: 1}},
		Options: options.Index().SetName("idx_deleted_at").SetSparse(true),
	})
	createIndex(ctx, CollDiskItems, mongo.IndexModel{
		Keys:    bson.D{{Key: "user_id", Value: 1}, {Key: "parent_id", Value: 1}, {Key: "is_deleted", Value: 1}},
		Options: options.Index().SetName("idx_disk_user_parent_del"),
	})
	createIndex(ctx, CollDiskItems, mongo.IndexModel{
		Keys:    bson.D{{Key: "group_id", Value: 1}, {Key: "parent_id", Value: 1}, {Key: "is_deleted", Value: 1}},
		Options: options.Index().SetName("idx_disk_group_parent_del").SetSparse(true),
	})
	createIndex(ctx, CollDiskItems, mongo.IndexModel{
		Keys:    bson.D{{Key: "sha256", Value: 1}, {Key: "size", Value: 1}},
		Options: options.Index().SetName("idx_disk_sha256_size").SetSparse(true),
	})

	// shares indexes
	createIndex(ctx, CollShares, mongo.IndexModel{
		Keys:    bson.D{{Key: "code", Value: 1}},
		Options: options.Index().SetUnique(true).SetName("idx_share_code_unique"),
	})
	createIndex(ctx, CollShares, mongo.IndexModel{
		Keys:    bson.D{{Key: "owner_id", Value: 1}},
		Options: options.Index().SetName("idx_share_owner"),
	})

	// users, friends, friend_requests, messages core indexes
	createIndex(ctx, CollUsers, mongo.IndexModel{
		Keys:    bson.D{{Key: "username", Value: 1}},
		Options: options.Index().SetName("idx_users_username"),
	})
	createIndex(ctx, CollUsers, mongo.IndexModel{
		Keys:    bson.D{{Key: "email", Value: 1}},
		Options: options.Index().SetName("idx_users_email"),
	})
	createIndex(ctx, CollFriends, mongo.IndexModel{
		Keys:    bson.D{{Key: "user_id", Value: 1}, {Key: "friend_id", Value: 1}},
		Options: options.Index().SetName("idx_friends_pair"),
	})
	createIndex(ctx, CollFriendRequests, mongo.IndexModel{
		Keys:    bson.D{{Key: "receiver_id", Value: 1}, {Key: "status", Value: 1}},
		Options: options.Index().SetName("idx_friend_req_receiver_status"),
	})
	createIndex(ctx, CollMessages, mongo.IndexModel{
		Keys:    bson.D{{Key: "group_id", Value: 1}, {Key: "created_at", Value: 1}},
		Options: options.Index().SetName("idx_messages_group_time").SetSparse(true),
	})
	createIndex(ctx, CollMessages, mongo.IndexModel{
		Keys:    bson.D{{Key: "sender_id", Value: 1}, {Key: "receiver_id", Value: 1}, {Key: "created_at", Value: 1}},
		Options: options.Index().SetName("idx_messages_dm_time"),
	})

	// user_sessions indexes
	createIndex(ctx, CollUserSessions, mongo.IndexModel{
		Keys:    bson.D{{Key: "session_id", Value: 1}},
		Options: options.Index().SetUnique(true).SetName("idx_session_id_unique"),
	})
	createIndex(ctx, CollUserSessions, mongo.IndexModel{
		Keys:    bson.D{{Key: "user_id", Value: 1}, {Key: "is_revoked", Value: 1}},
		Options: options.Index().SetName("idx_session_user_revoked"),
	})
	createIndex(ctx, CollUserPrefs, mongo.IndexModel{
		Keys:    bson.D{{Key: "user_id", Value: 1}},
		Options: options.Index().SetUnique(true).SetName("idx_user_prefs_user_unique"),
	})
	createIndex(ctx, CollSystemAuditLog, mongo.IndexModel{
		Keys:    bson.D{{Key: "created_at", Value: -1}},
		Options: options.Index().SetName("idx_audit_created_desc"),
	})
	createIndex(ctx, CollSystemAuditLog, mongo.IndexModel{
		Keys:    bson.D{{Key: "severity", Value: 1}, {Key: "created_at", Value: -1}},
		Options: options.Index().SetName("idx_audit_severity_time"),
	})
}

func createIndex(ctx context.Context, collection string, model mongo.IndexModel) {
	if _, err := MongoDB.Collection(collection).Indexes().CreateOne(ctx, model); err != nil {
		log.Printf("[WARN] failed to create index on %s: %v", collection, err)
	}
}
