# Brandy Admin

Brandy 即时通讯应用的管理员后台。它位于单仓库的 `admin/`，与 `web/` 一样使用 Vite、React 和 TypeScript。

管理功能基于后端现有 `/api/admin/*` 接口。部署说明见仓库根目录的 `DEPLOYMENT.md`。

## 快速开始

```bash
npm install
npm run dev        # 默认 http://127.0.0.1:3001
```

## 环境变量

| 变量 | 说明 | 默认值 |
| --- | --- | --- |
| `VITE_API_BASE_URL` | 后端 API 地址（无结尾斜杠） | `https://brandy.glassous.top` |

本机私有覆盖请复制 `.env.development` 为 `.env.development.local` 后修改（已被 gitignore）。

## 页面

- `/login` 管理员登录（密码 / 邮箱验证码）
- `/register` 管理员注册（邀请码 + 邮箱验证码）
- `/dashboard` 数据总览
- `/users` 用户管理（搜索 / 编辑昵称与角色 / 删除）
- `/groups` 群组管理（查看成员 / 解散群组）
- `/versions` Android 版本发布（上传 APK、发布版本、查看历史）

## 构建

```bash
npm run build      # tsc -b && vite build，产物在 dist/
```

## 说明

- 登录态保存在 `localStorage`（`brandy_admin_token`），与主前端 `token` 隔离互不影响。
- 注册需要真实邮箱收取验证码（后端需已配置 SMTP），且需填写与后端 `ADMIN_INVITATION_CODE` 一致的管理员注册邀请码。
- 用户/群组删除为危险操作，后端会级联清理数据，界面上均需二次确认。
