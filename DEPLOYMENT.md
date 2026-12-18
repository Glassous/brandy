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

## Web

工作流在 GitHub Actions 运行 `npm ci` 和 `npm run build`，仅将 `web/dist` 上传至既有 `FRONTEND_DEPLOY_PATH`。确保该目录对应原静态站点，反向代理继续转发 API 和 WebSocket。上传是覆盖式操作，部署前需备份现有站点文件以便回滚。

## 管理端与 Android

管理端工作流由手动触发，必须提供已核实的静态站点路径；它在运行器上构建后上传 `admin/dist`。Android 的发布签名、版本号和分发目标必须在发布前核实。当前 Android 已完成界面骨架重写和主要用户端流程，但仍有未完成及未验证项，不应作为正式版发布，详见 `android/FEATURES.md`。

仓库中的工作流使用现有 SSH 和部署路径 Secrets；没有要求修改已有环境变量。
