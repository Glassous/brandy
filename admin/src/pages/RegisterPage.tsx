import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { KeyRound, Lock, Mail, ShieldCheck, User, UserRound } from 'lucide-react';
import { adminRegister, sendVerificationCode } from '../api/auth';
import { ApiError } from '../api/client';
import { Button } from '../components/ui/Button';
import { Input } from '../components/ui/Input';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { isValidEmail } from '../utils/validators';

export function RegisterPage() {
  const { signIn } = useAuth();
  const toast = useToast();
  const navigate = useNavigate();

  const [invitationCode, setInvitationCode] = useState('');
  const [username, setUsername] = useState('');
  const [nickname, setNickname] = useState('');
  const [email, setEmail] = useState('');
  const [code, setCode] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');

  const [submitting, setSubmitting] = useState(false);
  const [sending, setSending] = useState(false);
  const [countdown, setCountdown] = useState(0);
  const timerRef = useRef<number | null>(null);

  useEffect(() => {
    return () => {
      if (timerRef.current) window.clearInterval(timerRef.current);
    };
  }, []);

  const startCountdown = () => {
    if (timerRef.current) window.clearInterval(timerRef.current);
    setCountdown(60);
    timerRef.current = window.setInterval(() => {
      setCountdown((prev) => {
        if (prev <= 1) {
          if (timerRef.current) window.clearInterval(timerRef.current);
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
  };

  const handleSendCode = async () => {
    if (!isValidEmail(email)) {
      toast.error('请输入有效的邮箱地址');
      return;
    }
    setSending(true);
    try {
      await sendVerificationCode({ email: email.trim(), purpose: 'register' });
      toast.success('验证码已发送至邮箱，请查收');
      startCountdown();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '验证码发送失败');
    } finally {
      setSending(false);
    }
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!invitationCode.trim()) {
      toast.error('请输入管理员注册邀请码');
      return;
    }
    const uname = username.trim();
    if (uname.length < 3 || uname.length > 30) {
      toast.error('用户名长度需为 3-30 个字符');
      return;
    }
    if (nickname.trim() && nickname.trim().length > 20) {
      toast.error('昵称长度不能超过 20 个字符');
      return;
    }
    if (!isValidEmail(email)) {
      toast.error('请输入有效的邮箱地址');
      return;
    }
    if (!/^\d{6}$/.test(code.trim())) {
      toast.error('请输入 6 位邮箱验证码');
      return;
    }
    if (password.length < 6) {
      toast.error('密码长度至少为 6 位');
      return;
    }
    if (password !== confirm) {
      toast.error('两次输入的密码不一致');
      return;
    }

    setSubmitting(true);
    try {
      const res = await adminRegister({
        username: uname,
        password,
        nickname: nickname.trim(),
        email: email.trim(),
        code: code.trim(),
        invitation_code: invitationCode.trim(),
      });
      signIn(res.token, res.user);
      toast.success('管理员注册成功，欢迎使用');
      navigate('/dashboard', { replace: true });
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '注册失败，请稍后重试');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="auth-page">
      <div className="auth-card auth-card-wide">
        <div className="auth-brand">
          <svg width="40" height="40" viewBox="0 0 32 32" aria-hidden="true">
            <rect width="32" height="32" rx="8" fill="#3390ec" />
            <path
              d="M10 22V10l6 6 6-6v12"
              stroke="#ffffff"
              strokeWidth="2.6"
              fill="none"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
          </svg>
          <h1>注册管理员账号</h1>
        </div>
        <p className="auth-sub">需要有效的注册邀请码，成功后将直接进入控制台</p>

        <form className="auth-form auth-form-two-col" onSubmit={handleSubmit}>
          <div className="auth-form-col">
            <Input
              label="注册邀请码"
              icon={<ShieldCheck size={16} />}
              placeholder="请输入邀请码"
              value={invitationCode}
              onChange={(e) => setInvitationCode(e.target.value)}
            />
            <Input
              label="用户名"
              icon={<User size={16} />}
              placeholder="3-30 个字符，用于登录"
              value={username}
              autoComplete="username"
              onChange={(e) => setUsername(e.target.value)}
            />
            <Input
              label="昵称（可选）"
              icon={<UserRound size={16} />}
              placeholder="管理后台显示名称"
              value={nickname}
              onChange={(e) => setNickname(e.target.value)}
            />
            <Input
              label="密码"
              type="password"
              icon={<Lock size={16} />}
              placeholder="至少 6 位"
              value={password}
              autoComplete="new-password"
              onChange={(e) => setPassword(e.target.value)}
            />
            <Input
              label="确认密码"
              type="password"
              icon={<Lock size={16} />}
              placeholder="再次输入密码"
              value={confirm}
              autoComplete="new-password"
              onChange={(e) => setConfirm(e.target.value)}
            />
          </div>
          <div className="auth-form-col">
            <Input
              label="邮箱"
              type="email"
              icon={<Mail size={16} />}
              placeholder="接收注册验证码"
              value={email}
              autoComplete="email"
              onChange={(e) => setEmail(e.target.value)}
            />
            <div className="field">
              <label className="field-label" htmlFor="reg-code">邮箱验证码</label>
              <div className="field-control code-row">
                <span className="field-icon">
                  <KeyRound size={16} />
                </span>
                <input
                  id="reg-code"
                  className="input"
                  placeholder="6 位验证码"
                  value={code}
                  inputMode="numeric"
                  maxLength={6}
                  autoComplete="one-time-code"
                  onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
                />
                <button
                  type="button"
                  className="code-send-btn"
                  disabled={sending || countdown > 0}
                  onClick={handleSendCode}
                >
                  {sending ? '发送中…' : countdown > 0 ? `${countdown}s 后重发` : '发送验证码'}
                </button>
              </div>
            </div>
            <div className="auth-note">
              提示：注册邀请码需与后端环境变量 <code>ADMIN_INVITATION_CODE</code> 一致，
              请向平台管理员获取后手动填写。
            </div>
            <Button block loading={submitting} type="submit">
              注 册
            </Button>
          </div>
        </form>

        <p className="auth-footer">
          已有管理员账号？
          <Link to="/login">返回登录</Link>
        </p>
      </div>
    </div>
  );
}
