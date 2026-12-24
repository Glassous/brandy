import { api } from './client';
import type {
  AppVersion,
  CreateInviteCodesPayload,
  CreateInviteCodesResp,
  ListInviteCodesResp,
  PagedGroups,
  PagedUsers,
  SystemSettingsResp,
  SystemStats,
  UpdateSystemSettingsPayload,
} from './types';

export interface ListParams {
  page: number;
  limit: number;
  search?: string;
}

export interface UpdateUserPayload {
  nickname: string;
  role: 'admin' | 'user';
  vip_action?: 'none' | 'permanent' | 'cancel' | 'extend';
  vip_months?: number;
}

export type AppPlatform = 'android' | 'desktop';

export interface PublishVersionPayload {
  platform?: AppPlatform;
  version_code: number;
  version_name: string;
  download_url: string;
  description?: string;
  force_update: boolean;
  min_supported_version_code?: number;
}

/** 系统统计 */
export function getSystemStats(): Promise<SystemStats> {
  return api('/api/admin/stats');
}

/** 用户列表（分页 + 关键字搜索） */
export function getAdminUsers(params: ListParams): Promise<PagedUsers> {
  return api('/api/admin/users', { query: { ...params } });
}

/** 更新用户昵称 / 角色 / VIP */
export function updateAdminUser(id: string, payload: UpdateUserPayload): Promise<{ message: string; is_vip?: boolean; vip_expires_at?: string | null }> {
  return api(`/api/admin/users/${id}`, { method: 'PUT', body: payload });
}

/** 删除用户（后端级联清理相关数据） */
export function deleteAdminUser(id: string): Promise<{ message: string }> {
  return api(`/api/admin/users/${id}`, { method: 'DELETE' });
}

/** 群组列表（分页 + 关键字搜索） */
export function getAdminGroups(params: ListParams): Promise<PagedGroups> {
  return api('/api/admin/groups', { query: { ...params } });
}

/** 解散群组 */
export function deleteAdminGroup(id: string): Promise<{ message: string }> {
  return api(`/api/admin/groups/${id}`, { method: 'DELETE' });
}

/** 上传安装包（Android .apk 或桌面端 .exe/.zip）至对象存储，返回可下载 URL */
export function uploadApk(file: File, platform: AppPlatform = 'android'): Promise<{ url: string; filename: string; platform?: AppPlatform }> {
  const formData = new FormData();
  formData.append('file', file);
  formData.append('platform', platform);
  return api('/api/admin/app/upload', { method: 'POST', query: { platform }, formData });
}

/** 发布新版本 */
export function publishAppVersion(payload: PublishVersionPayload): Promise<{ message: string }> {
  return api('/api/admin/app/version', { method: 'POST', body: payload });
}

/** 版本发布历史（按时间倒序） */
export function getVersionHistory(platform: AppPlatform = 'android'): Promise<AppVersion[]> {
  return api('/api/admin/app/versions', { query: { platform } });
}

/** 当前线上最新版本（公开接口） */
export function getCurrentAppVersion(platform: AppPlatform = 'android'): Promise<AppVersion> {
  return api('/api/app/version', { query: { platform } });
}

// ============ System Settings ============
export function getAdminSystemSettings(): Promise<SystemSettingsResp> {
  return api('/api/admin/system/settings');
}

export function updateAdminSystemSettings(payload: UpdateSystemSettingsPayload): Promise<{ message: string; effective: SystemSettingsResp['effective'] }> {
  return api('/api/admin/system/settings', { method: 'PUT', body: payload });
}

// ============ Invite Codes ============
export function listInviteCodes(params: { page: number; limit: number; search?: string; status?: string }): Promise<ListInviteCodesResp> {
  return api('/api/admin/invite-codes', { query: { ...params } });
}

export function createInviteCodes(payload: CreateInviteCodesPayload): Promise<CreateInviteCodesResp> {
  return api('/api/admin/invite-codes', { method: 'POST', body: payload });
}

export function revokeInviteCode(id: string): Promise<{ message: string }> {
  return api(`/api/admin/invite-codes/${id}/revoke`, { method: 'POST' });
}

// ============ Cloud Disk Maintenance ============
export interface DiskNameRefreshFailedItem {
  key: string;
  error: string;
}

export interface DiskNameRefreshTask {
  id: string;
  status: 'running' | 'completed' | 'error';
  total: number;
  processed: number;
  succeeded: number;
  failed: number;
  failed_items?: DiskNameRefreshFailedItem[];
  message: string;
  updated_at: string;
}

/** 一键批量修复历史云盘文件的下载文件名(写 COS Content-Disposition 元数据) */
export function startDiskNameRefresh(): Promise<{ task_id: string; status: string }> {
  return api('/api/admin/disk/refresh-names', { method: 'POST' });
}

/** 查询修复任务进度 */
export function getDiskNameRefreshStatus(taskId: string): Promise<DiskNameRefreshTask> {
  return api(`/api/admin/disk/refresh-names/status/${taskId}`);
}

export interface COSOrphanCleanupFailedItem {
  key: string;
  error: string;
}

export interface COSOrphanCleanupTask {
  id: string;
  status: 'running' | 'completed' | 'error';
  scanned: number;
  total: number;
  processed: number;
  deleted: number;
  failed: number;
  skipped_recent: number;
  freed_bytes: number;
  failed_items?: COSOrphanCleanupFailedItem[];
  message: string;
  updated_at: string;
}

/** 扫描并删除 COS 中已不被云盘数据库记录引用的 disk/ 对象 */
export function startCOSOrphanCleanup(): Promise<{ task_id: string; status: string }> {
  return api('/api/admin/disk/cleanup-orphans', { method: 'POST' });
}

/** 查询 COS 冗余文件清理任务进度 */
export function getCOSOrphanCleanupStatus(taskId: string): Promise<COSOrphanCleanupTask> {
  return api(`/api/admin/disk/cleanup-orphans/status/${taskId}`);
}

export interface SystemAuditLogItem {
  id: string;
  actor_id?: string;
  actor_name?: string;
  action: string;
  target_type?: string;
  target_id?: string;
  details: string;
  ip?: string;
  severity: 'info' | 'warning' | 'critical';
  created_at: string;
}

export interface RecycleStats {
  cleaned_files: number;
  cleaned_folders: number;
  last_run_at: string;
  errors: number;
}

/** 系统审计日志与异常登录告警 */
export function getAdminAuditLogs(params: { page?: number; limit?: number; severity?: string; action?: string } = {}): Promise<{ logs: SystemAuditLogItem[]; total: number; page: number; limit: number }> {
  return api('/api/admin/audit-logs', { query: { ...params } });
}

/** 回收站清理统计 */
export function getAdminRecycleStats(): Promise<RecycleStats> {
  return api('/api/admin/recycle/stats');
}

/** 手动触发一次回收站清理 */
export function triggerAdminRecycleRun(): Promise<{ message: string }> {
  return api('/api/admin/recycle/run', { method: 'POST' });
}
