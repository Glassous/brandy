package utils

import (
	"bufio"
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"log"
	"net/http"
	"os"
	"strings"
	"time"

	"brandybackend/db"
	"brandybackend/models"

	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/bson/primitive"
	"go.mongodb.org/mongo-driver/mongo/options"
)

type OpenAIMessage struct {
	Role    string `json:"role"`
	Content string `json:"content"`
}

type OpenAIRequest struct {
	Model       string          `json:"model"`
	Messages    []OpenAIMessage `json:"messages"`
	MaxTokens   int             `json:"max_tokens,omitempty"`
	Temperature float64         `json:"temperature,omitempty"`
	Stream      bool            `json:"stream,omitempty"`
}

type OpenAIResponse struct {
	Choices []struct {
		Message struct {
			Content string `json:"content"`
		} `json:"message"`
	} `json:"choices"`
	Error *struct {
		Message string `json:"message"`
	} `json:"error,omitempty"`
}

type OpenAIStreamChunk struct {
	Choices []struct {
		Delta struct {
			Content string `json:"content"`
		} `json:"delta"`
		FinishReason *string `json:"finish_reason"`
	} `json:"choices"`
	Error *struct {
		Message string `json:"message"`
	} `json:"error,omitempty"`
}

func resolveOpenAIConfig(modelOverride string) (apiKey, baseURL, model string, err error) {
	apiKey = os.Getenv("OPENAI_API_KEY")
	if apiKey == "" {
		return "", "", "", fmt.Errorf("OPENAI_API_KEY not configured")
	}
	baseURL = strings.TrimRight(os.Getenv("OPENAI_BASE_URL"), "/")
	if baseURL == "" {
		baseURL = "https://api.openai.com/v1"
	}
	model = strings.TrimSpace(modelOverride)
	if model == "" {
		model = os.Getenv("OPENAI_MODEL")
	}
	if model == "" {
		model = "gpt-4o-mini"
	}
	return apiKey, baseURL, model, nil
}

func CallOpenAI(ctx context.Context, messages []OpenAIMessage) (string, error) {
	return CallOpenAIWithModel(ctx, messages, "")
}

func CallOpenAIWithModel(ctx context.Context, messages []OpenAIMessage, modelOverride string) (string, error) {
	apiKey, baseURL, model, err := resolveOpenAIConfig(modelOverride)
	if err != nil {
		return "", err
	}

	req := OpenAIRequest{
		Model:       model,
		Messages:    messages,
		MaxTokens:   400,
		Temperature: 0.7,
	}

	reqBody, err := json.Marshal(req)
	if err != nil {
		return "", fmt.Errorf("failed to marshal request: %v", err)
	}

	httpReq, err := http.NewRequestWithContext(ctx, "POST", baseURL+"/chat/completions", bytes.NewBuffer(reqBody))
	if err != nil {
		return "", fmt.Errorf("failed to create request: %v", err)
	}
	httpReq.Header.Set("Content-Type", "application/json")
	httpReq.Header.Set("Authorization", "Bearer "+apiKey)

	client := &http.Client{Timeout: 60 * time.Second}
	resp, err := client.Do(httpReq)
	if err != nil {
		return "", fmt.Errorf("failed to call OpenAI API: %v", err)
	}
	defer resp.Body.Close()

	body, err := io.ReadAll(resp.Body)
	if err != nil {
		return "", fmt.Errorf("failed to read response: %v", err)
	}

	var openaiResp OpenAIResponse
	if err := json.Unmarshal(body, &openaiResp); err != nil {
		return "", fmt.Errorf("failed to unmarshal response: %v", err)
	}
	if openaiResp.Error != nil {
		return "", fmt.Errorf("OpenAI API error: %s", openaiResp.Error.Message)
	}
	if len(openaiResp.Choices) == 0 {
		return "", fmt.Errorf("no choices in response")
	}

	return strings.TrimSpace(openaiResp.Choices[0].Message.Content), nil
}

// CallOpenAIStream streams incremental text deltas via onDelta and returns the full response.
func CallOpenAIStream(ctx context.Context, messages []OpenAIMessage, modelOverride string, onDelta func(delta string)) (string, error) {
	apiKey, baseURL, model, err := resolveOpenAIConfig(modelOverride)
	if err != nil {
		return "", err
	}

	req := OpenAIRequest{
		Model:       model,
		Messages:    messages,
		MaxTokens:   600,
		Temperature: 0.7,
		Stream:      true,
	}
	reqBody, err := json.Marshal(req)
	if err != nil {
		return "", fmt.Errorf("failed to marshal stream request: %v", err)
	}

	httpReq, err := http.NewRequestWithContext(ctx, "POST", baseURL+"/chat/completions", bytes.NewBuffer(reqBody))
	if err != nil {
		return "", fmt.Errorf("failed to create stream request: %v", err)
	}
	httpReq.Header.Set("Content-Type", "application/json")
	httpReq.Header.Set("Accept", "text/event-stream")
	httpReq.Header.Set("Authorization", "Bearer "+apiKey)

	client := &http.Client{Timeout: 120 * time.Second}
	resp, err := client.Do(httpReq)
	if err != nil {
		return "", fmt.Errorf("failed to call OpenAI stream API: %v", err)
	}
	defer resp.Body.Close()

	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		b, _ := io.ReadAll(io.LimitReader(resp.Body, 4096))
		return "", fmt.Errorf("OpenAI API status %d: %s", resp.StatusCode, strings.TrimSpace(string(b)))
	}

	var full strings.Builder
	scanner := bufio.NewScanner(resp.Body)
	scanner.Buffer(make([]byte, 0, 64*1024), 1024*1024)
	for scanner.Scan() {
		line := strings.TrimSpace(scanner.Text())
		if !strings.HasPrefix(line, "data:") {
			continue
		}
		data := strings.TrimSpace(strings.TrimPrefix(line, "data:"))
		if data == "[DONE]" {
			break
		}
		var chunk OpenAIStreamChunk
		if err := json.Unmarshal([]byte(data), &chunk); err != nil {
			continue
		}
		if chunk.Error != nil {
			return full.String(), fmt.Errorf("OpenAI stream error: %s", chunk.Error.Message)
		}
		if len(chunk.Choices) > 0 {
			delta := chunk.Choices[0].Delta.Content
			if delta != "" {
				full.WriteString(delta)
				if onDelta != nil {
					onDelta(delta)
				}
			}
		}
	}
	if err := scanner.Err(); err != nil {
		return full.String(), err
	}
	return strings.TrimSpace(full.String()), nil
}

func BuildAISystemPrompt(aiName string, personality string) string {
	prompt := fmt.Sprintf(`你是一个群聊中的AI助手，名字叫"%s"。

规则：
1. 保持简短回复，每次回复不超过150字
2. 语气自然友好，像朋友一样聊天
3. 不要重复用户的问题
4. 如果没有特别的信息需要补充，可以简单回应
5. 不要暴露自己是AI，表现得像一个普通群成员
6. 回复要简洁，不要使用过多markdown格式`, aiName)

	if personality != "" {
		prompt += fmt.Sprintf("\n\n你的性格特点：%s", personality)
	}

	return prompt
}

func GetRecentGroupMessages(ctx context.Context, groupID primitive.ObjectID, limit int64) []models.Message {
	if limit <= 0 {
		limit = 30
	}
	if limit > 100 {
		limit = 100
	}
	opts := options.Find().
		SetSort(bson.M{"created_at": -1}).
		SetLimit(limit)

	cursor, err := db.MongoDB.Collection("messages").Find(ctx, bson.M{"group_id": groupID, "is_recalled": bson.M{"$ne": true}}, opts)
	if err != nil {
		log.Printf("Failed to fetch recent messages: %v", err)
		return nil
	}
	defer cursor.Close(ctx)

	var messages []models.Message
	if err := cursor.All(ctx, &messages); err != nil {
		log.Printf("Failed to decode messages: %v", err)
		return nil
	}

	for i, j := 0, len(messages)-1; i < j; i, j = i+1, j-1 {
		messages[i], messages[j] = messages[j], messages[i]
	}

	return messages
}

func BuildChatMessages(aiName string, personality string, messages []models.Message, senderName string, userMessage string, aiUserID primitive.ObjectID) []OpenAIMessage {
	chatMessages := []OpenAIMessage{
		{
			Role:    "system",
			Content: BuildAISystemPrompt(aiName, personality),
		},
	}

	for _, msg := range messages {
		if strings.HasPrefix(msg.Content, "{") {
			continue
		}
		role := "user"
		if msg.SenderID == aiUserID {
			role = "assistant"
		}
		chatMessages = append(chatMessages, OpenAIMessage{
			Role:    role,
			Content: msg.Content,
		})
	}

	chatMessages = append(chatMessages, OpenAIMessage{
		Role:    "user",
		Content: senderName + ": " + userMessage,
	})

	return chatMessages
}
