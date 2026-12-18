import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { KeyRound, Lock, Mail, User } from 'lucide-react';
import { adminLogin, adminLoginWithCode, sendVerificationCode } from '../api/auth';
import { ApiError } from '../api/client';
import { Button } from '../components/ui/Button';
import { Input } from '../components/ui/Input';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { isValidEmail } from '../utils/validators';

type LoginMode = 'password' | 'code';

export function LoginPage() {
  const { signIn } = useAuth();
  const toast = useToast();
  const navigate = useNavigate();

  const [mode, setMode] = useState<LoginMode>('password');

  // 密码登录
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);

  // 验证码登录
  const [email, setEmail] = useState('');
  const [code, setCode] = useState('');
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
      await sendVerificationCode({ email: email.trim(), purpose: 'login' });
      toast.success('验证码已发送至邮箱，请查收');
      startCountdown();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '验证码发送失败');
    } finally {
      setSending(false);
    }
  };

  const handleSubmitPassword = async (e: FormEvent) => {
    e.preventDefault();
    if (!username.trim() || !password) {
      toast.error('请输入账号和密码');
      return;
    }
    setSubmitting(true);
    try {
      const res = await adminLogin(username.trim(), password);
      signIn(res.token, res.user);
      toast.success('登录成功');
      navigate('/dashboard', { replace: true });
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '登录失败，请稍后重试');
    } finally {
      setSubmitting(false);
    }
  };

  const handleSubmitCode = async (e: FormEvent) => {
    e.preventDefault();
    if (!isValidEmail(email)) {
      toast.error('请输入有效的邮箱地址');
      return;
    }
    if (!/^\d{6}$/.test(code.trim())) {
      toast.error('请输入 6 位邮箱验证码');
      return;
    }
    setSubmitting(true);
    try {
      const res = await adminLoginWithCode(email.trim(), code.trim());
      signIn(res.token, res.user);
      toast.success('登录成功');
      navigate('/dashboard', { replace: true });
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '登录失败，请稍后重试');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="auth-page">
      <div className="auth-card">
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
          <h1>Brandy 管理控制台</h1>
        </div>
        <p className="auth-sub">登录以管理用户、群组与版本发布</p>

        <div className="auth-tabs">
          <button
            type="button"
            className={`auth-tab${mode === 'password' ? ' active' : ''}`}
            onClick={() => setMode('password')}
          >
            密码登录
          </button>
          <button
            type="button"
            className={`auth-tab${mode === 'code' ? ' active' : ''}`}
            onClick={() => setMode('code')}
          >
            验证码登录
          </button>
        </div>

        {mode === 'password' ? (
          <form className="auth-form" onSubmit={handleSubmitPassword}>
            <Input
              label="账号 / 邮箱"
              icon={<User size={16} />}
              placeholder="用户名或注册邮箱"
              value={username}
              autoComplete="username"
              onChange={(e) => setUsername(e.target.value)}
            />
            <Input
              label="密码"
              type="password"
              icon={<Lock size={16} />}
              placeholder="请输入密码"
              value={password}
              autoComplete="current-password"
              onChange={(e) => setPassword(e.target.value)}
            />
            <Button block loading={submitting} type="submit">
              登 录
            </Button>
          </form>
        ) : (
          <form className="auth-form" onSubmit={handleSubmitCode}>
            <Input
              label="邮箱"
              type="email"
              icon={<Mail size={16} />}
              placeholder="管理员注册邮箱"
              value={email}
              autoComplete="email"
              onChange={(e) => setEmail(e.target.value)}
            />
            <div className="field">
              <label className="field-label" htmlFor="login-code">邮箱验证码</label>
              <div className="field-control code-row">
                <span className="field-icon">
                  <KeyRound size={16} />
                </span>
                <input
                  id="login-code"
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
            <Button block loading={submitting} type="submit">
              验证码登录
            </Button>
          </form>
        )}

        <p className="auth-footer">
          还没有管理员账号？
          <Link to="/register">使用邀请码注册</Link>
        </p>
      </div>
    </div>
  );
}
