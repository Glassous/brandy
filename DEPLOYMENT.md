# 部署说明

仓库分为 `web`、`admin`、`backend` 和 `android`，独立目录已整合，尚未通过上线验收。Web 从 COS SDK 源码构建并覆盖其 XML 解析器依赖，通过了代表性 XML 测试；更换 SDK 打包入口和跨主版本覆盖仍需真实 COS 上传与分片上传联调。部署前请确认目标机器架构、站点路径、反向代理、数据库备份、环境变量和回滚方案与实际生产环境一致。

## 后端

GitHub Actions 在运行器上构建 `linux/amd64` 镜像，并将镜像归档和 Compose 文件发送到现有 `BACKEND_DEPLOY_PATH`；服务器只加载镜像并执行 `docker compose up -d --no-build --no-deps backend`。非 amd64 机器会拒绝部署，需在确认架构后修改构建平台。

生产环境的 `brandybackend/.env` 保持在原部署目录中，Compose 的 `env_file`、`environment`、端口和数据卷均保留现有设置。注意 Compose 的 `environment` 值优先于 `env_file`；部署前应在不泄露密钥的前提下核对当前运行配置。不要上传或覆盖服务器的 `.env`。

部署时会把当前容器镜像保留为 `brandy-backend:previous`，并在启动或 `/healthz` 就绪检查失败时尝试恢复该镜像。首次部署没有旧镜像时无法自动回滚。如需手动回滚，在后端部署目录运行：

```sh
docker tag brandy-backend:previous brandy-backend:deploy
docker compose up -d --no-build --no-deps backend
```

回滚镜像不自动回滚数据库。涉及数据库变更时，先验证备份与恢复流程。检查容器状态、后端日志、登录、云盘和 WebSocket 后再宣布上线。

`backend/db/indexes.mongosh.js` 提供候选非唯一索引，需先对照现有索引、代表性数据和查询计划，再选择维护窗口手动执行。该脚本未在生产数据库上运行；对现有重复数据不施加新的唯一约束。

## 设备间文件传输

先更新后端和反向代理，再发布 Web 和两个客户端。桌面端在线时加载 Web 站点，单独替换 Windows 程序无法更新在线页面。桌面端和网页版使用 `desktop/transfer`，需启用 HTTPS、WebCrypto、IndexedDB 和 WebRTC。网页版还需要 OPFS 的同步访问句柄。

Android 使用 Jetpack Compose 原生页面、OkHttp 信令和原生 WebRTC 数据通道，独立于网页资源和 WebView。设备密钥由 Android Keystore 管理。升级原网页实现后请先联网一次以登记新密钥，旧网页任务的断点和历史不会迁移。已收完的文件仍保留在下载目录。

### 信令与中转

1. 将 `POST /api/transfer/ticket` 和 `GET /api/ws?channel=transfer` 转给同一组后端。文件传输与聊天共用代理入口，分别建立独立连接。代理需转发查询参数并支持 WebSocket 升级，空闲超时建议设为 90 秒以上。票据由登录态申请，30 秒内只能用一次，通过 WebSocket 首帧提交。旧地址 `/api/transfer/ws` 仅供已为其配置升级支持的部署使用。
2. MongoDB 用于查验双向好友关系，Redis 保存设备在线状态、一次性票据、会话和离线发现凭据。生产部署前应确认 Redis 仅对可信服务开放，使用独立的强随机 JWT 密钥。仓库示例 Compose 中写死了 JWT_SECRET，会覆盖 env_file 中的值，请勿以示例密钥上线。更换签名密钥会使现有登录凭据失效。
3. 在后端环境中配置下列变量。地址仅作示例，替换为自己的服务。不要把中转密钥放入 Web 构建变量、APK 或桌面安装包。

```dotenv
TRANSFER_ENABLED=true
TRANSFER_WS_RELAY=true
TRANSFER_STUN_URL=stun:turn.example.com:3478
TRANSFER_TURN_URLS=turn:turn.example.com:3478?transport=udp,turn:turn.example.com:3478?transport=tcp,turns:turn.example.com:5349?transport=tcp
TRANSFER_TURN_SECRET=
```

4. 可选的 [coturn](https://github.com/coturn/coturn) 使用基于共享密钥的限时凭据。后端的 TRANSFER_TURN_SECRET 与 coturn 的 static-auth-secret 必须一致。配置可达的公网地址、中继端口范围、防火墙、用户配额和带宽上限。仅在配置了有效 TLS 证书及对应监听端口时填写 turns 地址。
   两端都支持中转时，先尝试直连，再尝试已配置的 TURN。仍未连通或未配置 TURN 时，通过现有 WebSocket 转发端侧加密的二进制帧。每个账号每秒最多中转 8 MiB，限速时每帧至少按 4 KiB 计算。该路径消耗服务器网络和 Redis Pub/Sub 流量，文件不写入云盘、数据库或离线队列。设置 TRANSFER_WS_RELAY=false 并重启后端可关闭此兜底。完全离线的局域网传输不走中转。
5. 需暂停新接入时将 TRANSFER_ENABLED 设为 false 并更新后端。该开关停止发放新票据，不会切断已建立的点对点数据通道，也不会关闭独立的离线模式。排查中转成本时关注 coturn 的分配数和出站流量，避免记录文件名、密钥及原始信令。

### 局域网和接收位置

- 原生客户端先联网登录，保存同账号的限时发现凭据。离线模式使用加密 IPv4 组播 `239.255.68.79:41679/UDP` 交换发现与连接消息，文件通过 WebRTC 传输。路由器需允许组播及设备互访。当前凭据按账号共用，最长有效 7 天，设备无法离线获知服务端撤销。Windows 使用系统凭据库，Android 使用 Keystore 保护缓存。
- 邀请和连接描述用设备密钥加密。在线身份关联依赖 Brandy 鉴权与公钥分发，离线身份依赖账号发现凭据。服务端能看到参与账号、设备标识、时间和会话状态。文件不写入云盘。
- 原生端接收至下载目录的 Brandy 子目录。网页版接收至站点私有存储，另存后再清除站点数据。临时断网在原页面内自动恢复，两分钟后转为暂停。进程退出后需保留原站点数据并重选原文件，来源、进度或授权无法核对时需重新发送。桌面完全离线启动页使用临时回环地址，不保证跨进程找回离线页面的任务。
- 每批最多 64 个文件。按文件顺序传输，分块上限 256 KiB，消息上限 16 KiB，收到落盘确认后继续下一块。暂停保留未完成数据，取消只清理对应临时文件。超过 7 天的旧断点在下次加载对应账号时清理。Android 常驻接收默认关闭，系统限制、权限或休眠可能使后台接收暂时不可用。

### 构建与接口检查

- 跨网复测需更新收发两端，网页刷新后发起新任务。任务卡会显示局域网直连、P2P 直连、TURN 或 WebSocket 中转。旧客户端与旧任务可能没有协商 WebSocket 中转能力。
- 设备昵称按本机账号保存，其他同账号设备通过在线列表或局域网广播更新。好友只能看到账号身份。预览在本地进行，文本最多读取前 256 KiB。Windows 自动预览已接收的非文本文件时最多读取 64 MiB，仅限本次进程已完成且未变更的文件，其他情况可手动选择本地文件。

从相应子目录运行以下命令。它们不会安装应用或连接设备。

- backend 运行 `go test ./...` 和 `go build ./...`。传输接口测试使用隔离的 Redis 测试实例和回环 WebSocket。
- web 运行 `node --test tests/transfer-protocol.test.cjs` 和 `npm run build`。
- desktop 运行 `go build ./...`。Windows 可用 `go build -ldflags="-H windowsgui" -o dist/Brandy-transfer.exe .`。
- android 使用 JDK 21 运行 `gradlew.bat :app:assembleDebug`。

## Web

工作流在 GitHub Actions 运行 `npm ci` 和 `npm run build`，仅将 `web/dist` 上传至既有 `FRONTEND_DEPLOY_PATH`。确保该目录对应原静态站点，反向代理继续转发 API 和 WebSocket。上传是覆盖式操作，部署前需备份现有站点文件以便回滚。

## 管理端与 Android

管理端工作流由手动触发，必须提供已核实的静态站点路径；它在运行器上构建后上传 `admin/dist`。Android 的发布签名、版本号和分发目标必须在发布前核实。当前 Android 已完成界面骨架重写和主要用户端流程，但仍有未完成及未验证项，不应作为正式版发布，详见 `android/FEATURES.md`。

仓库中的工作流使用现有 SSH 和部署路径 Secrets；没有要求修改已有环境变量。
