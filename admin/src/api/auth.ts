import { api } from './client';
import type { LoginResult } from './types';

export interface SendCodePayload {
  email: string;
  purpose: 'register' | 'login' | 'reset';
}

export interface RegisterPayload {
  username: string;
  password: string;
  nickname: string;
  email: string;
  code: string;
  invitation_code: string;
}

/** 发送邮箱验证码（公开接口，无需登录） */
export function sendVerificationCode(payload: SendCodePayload): Promise<{ message: string }> {
  return api('/api/auth/send-code', { method: 'POST', body: payload });
}

/** 管理员密码登录（username 支持用户名或邮箱） */
export function adminLogin(username: string, password: string): Promise<LoginResult> {
  return api('/api/admin/auth/login', { method: 'POST', body: { username, password } });
}

/** 管理员邮箱验证码登录 */
export function adminLoginWithCode(email: string, code: string): Promise<LoginResult> {
  return api('/api/admin/auth/login-code', { method: 'POST', body: { email, code } });
}

/** 管理员注册（注册成功后直接返回 token） */
export function adminRegister(payload: RegisterPayload): Promise<LoginResult> {
  return api('/api/admin/auth/register', { method: 'POST', body: payload });
}
