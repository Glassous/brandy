# Brandy - 现代化即时通讯与云盘应用

## 仓库结构

- `web`：用户 Web 端（React / Vite）
- `admin`：管理后台（React / Vite）
- `backend`：Go API 与实时消息服务
- `android`：原生 Android 客户端（Material 3 Expressive，包名 `com.glassous.brandy`）

部署与回滚说明见 [DEPLOYMENT.md](DEPLOYMENT.md)。Android 功能核对与未完成项见 [android/FEATURES.md](android/FEATURES.md)，在完成真机回归和发布签名前请勿作为正式版本发布。原独立目录 `brandyadmin` 与 `BrandyCloud` 的资源已分别并入 `admin` 和 `android`，可在确认保留独立 Git 历史后删除。

Brandy 是一个全栈即时通讯应用，集成了实时聊天、文件云盘、好友管理等功能。采用 React + Go 技术栈，支持单聊、群聊、文件分享、表情包管理等特性。

## 功能特性

### 即时通讯
- **单聊与群聊**：支持一对一私聊和多人群组聊天
- **实时消息**：基于 WebSocket 的实时消息推送
- **消息管理**：消息撤回、编辑、搜索功能
- **消息类型**：文本、图片、文件、表情包等多种消息类型
- **聊天置顶与隐藏**：灵活的会话管理

### 好友系统
- **好友请求**：发送、接受、拒绝好友请求
- **好友备注**：自定义好友备注名
- **用户搜索**：通过用户名搜索添加好友
- **好友管理**：删除好友、查看好友列表

### 云盘功能
- **文件管理**：创建文件夹、上传、下载、删除文件
- **文件操作**：移动、复制、重命名文件和文件夹
- **文件分享**：好友间文件分享、链接分享
- **离线下载**：支持 URL 离线下载到云盘
- **回收站**：文件删除后可恢复，支持清空回收站
- **存储统计**：查看个人存储使用情况

### 群组管理
- **群组创建**：创建群聊并邀请好友
- **群组设置**：修改群名、群公告
- **成员管理**：添加/移除成员、设置管理员
- **群组权限**：全员禁言、单个成员禁言
- **AI 成员**：支持添加 AI 机器人到群组
- **操作日志**：群组操作审计日志

### 用户系统
- **多种登录方式**：密码登录、验证码登录、二维码登录
- **个人资料**：修改昵称、头像、个性签名
- **账号安全**：修改密码、密码重置
- **主题设置**：深色/浅色模式切换、自定义主题色

### 其他功能
- **表情包管理**：收藏、管理自定义表情包
- **小游戏**：内置小游戏功能（如五子棋）
- **管理后台**：用户管理、群组管理、系统统计、版本管理
- **Android 版本管理**：应用版本发布与更新

## 技术栈

### 前端
- **框架**：React 19 + TypeScript
- **构建工具**：Vite 8
- **路由**：React Router v7
- **UI 组件**：Lucide React 图标库
- **Markdown**：Marked + Prism.js 代码高亮
- **文件上传**：腾讯云 COS JS SDK
- **二维码**：qrcode.react
- **表情选择**：emoji-picker-react

### 后端
- **语言**：Go 1.22
- **Web 框架**：Gin
- **数据库**：MongoDB
- **缓存**：Redis
- **实时通信**：gorilla/websocket
- **认证**：JWT (golang-jwt)
- **对象存储**：腾讯云 COS SDK
- **密码加密**：bcrypt

### 部署与运维
- **容器化**：Docker + Docker Compose
- **反向代理**：OpenResty (Nginx)
- **CI/CD**：GitHub Actions
- **面板管理**：1Panel

## 本地开发

- Web：进入 `web`，运行 `npm ci` 和 `npm run dev`。
- 管理端：进入 `admin`，运行 `npm ci` 和 `npm run dev`。
- 后端：进入 `backend`，参考 `.env.example` 配置本地环境并运行 `go run .`。
- Android：进入 `android`，配置 Android SDK 后运行 `gradlew :app:assembleDebug`，功能核对清单见 `android/FEATURES.md`。

运行生产构建分别使用 `npm run build`（Web 和管理端）与 `go test ./...`（后端）。服务器部署、环境变量和回滚说明见 [DEPLOYMENT.md](DEPLOYMENT.md)。
