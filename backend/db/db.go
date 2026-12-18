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

	// invite_codes.code unique index
	createIndex(ctx, CollInviteCodes, mongo.IndexModel{
		Keys:    bson.D{{Key: "code", Value: 1}},
		Options: options.Index().SetUnique(true).SetName("idx_code_unique"),
	})

	// disk_items is_deleted (used by recycle cleaner)
	createIndex(ctx, CollDiskItems, mongo.IndexModel{
		Keys:    bson.D{{Key: "deleted_at", Value: 1}},
		Options: options.Index().SetName("idx_deleted_at").SetSparse(true),
	})

	// shares.code unique index
	createIndex(ctx, CollShares, mongo.IndexModel{
		Keys:    bson.D{{Key: "code", Value: 1}},
		Options: options.Index().SetUnique(true).SetName("idx_share_code_unique"),
	})
	// shares.owner_id (list my shares)
	createIndex(ctx, CollShares, mongo.IndexModel{
		Keys:    bson.D{{Key: "owner_id", Value: 1}},
		Options: options.Index().SetName("idx_share_owner"),
	})
}

func createIndex(ctx context.Context, collection string, model mongo.IndexModel) {
	if _, err := MongoDB.Collection(collection).Indexes().CreateOne(ctx, model); err != nil {
		log.Printf("[WARN] failed to create index on %s: %v", collection, err)
	}
}
