/** 与 brandybackend 接口数据结构一一对应（仅使用现有接口返回的字段） */

export interface AdminUser {
  id: string;
  username: string;
  nickname: string;
  avatar: string;
  email?: string | null;
  custom_transfer_path: string;
  is_ai?: boolean;
  role?: string;
  is_vip?: boolean;
  vip_expires_at?: string | null;
  disk_used?: number | null;
  disk_limit?: number | null;
  recycle_used?: number | null;
  recycle_limit?: number | null;
  created_at: string;
  bio?: string;
  gender?: string;
  birthday?: string;
  country?: string;
  city?: string;
  website?: string;
  job?: string;
}

export interface UpdateAdminUserPayload {
  nickname: string;
  role: string;
  vip_action?: 'none' | 'permanent' | 'cancel' | 'extend';
  vip_months?: number;
}

export interface AdminGroupMember {
  id: string;
  username: string;
  nickname: string;
  avatar: string;
}

export interface AdminGroup {
  id: string;
  name: string;
  owner_id: string;
  admins: string[];
  members: AdminGroupMember[];
  announcement: string;
  mute_all: boolean;
  created_at: string;
  avatar: string;
}

export interface SystemStats {
  total_users: number;
  total_groups: number;
  total_messages: number;
  total_disk_size: number;
  total_disk_files: number;
  online_users: number;
}

export type AppPlatform = 'android' | 'desktop';

export interface AppVersion {
  id: string;
  platform?: AppPlatform;
  version_code: number;
  version_name: string;
  download_url: string;
  description: string;
  force_update: boolean;
  min_supported_version_code: number;
  created_at: string;
}

export interface LoginResult {
  token: string;
  user: AdminUser;
}

export interface Paged {
  total: number;
  page: number;
  limit: number;
}

export interface PagedUsers extends Paged {
  users: AdminUser[];
}

export interface PagedGroups extends Paged {
  groups: AdminGroup[];
}

// ============ System Settings ============
export interface SystemSettingsDefaults {
  free_main_quota_bytes: number;
  vip_main_quota_bytes: number;
  free_recycle_quota_bytes: number;
  vip_recycle_quota_bytes: number;
  free_recycle_days: number;
  vip_recycle_days: number;
}

export interface SystemSettingsEffective {
  free_main_quota_bytes: number;
  vip_main_quota_bytes: number;
  free_recycle_quota_bytes: number;
  vip_recycle_quota_bytes: number;
  free_recycle_days: number;
  vip_recycle_days: number;
}

export interface SystemSettingsResp {
  raw?: Record<string, unknown>;
  effective?: SystemSettingsEffective;
  defaults: SystemSettingsDefaults;
  customized?: {
    free_main?: boolean;
    vip_main?: boolean;
    free_recycle?: boolean;
    vip_recycle?: boolean;
    free_days?: boolean;
    vip_days?: boolean;
  };
}

export interface UpdateSystemSettingsPayload {
  free_main_quota_mb?: number;
  vip_main_quota_mb?: number;
  free_recycle_quota_mb?: number;
  vip_recycle_quota_mb?: number;
  free_recycle_days?: number;
  vip_recycle_days?: number;
}

// ============ Invite Codes ============
export interface InviteCode {
  id: string;
  code: string;
  code_masked?: string;
  duration_months: number;
  created_at: string;
  used_by?: string | null;
  used_at?: string | null;
  revoked: boolean;
}

export interface ListInviteCodesResp {
  codes: InviteCode[];
  total: number;
  page: number;
  limit: number;
}

export interface CreateInviteCodesPayload {
  count: number;
  duration_months: number;
  prefix?: string;
}

export interface CreateInviteCodesResp {
  created: number;
  codes: { code: string; duration_months: number; created_at: string }[];
}
