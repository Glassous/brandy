import { useState, useEffect } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { useToast } from '../shared/Toast';
import type { User } from '../../contexts/AppContext';
import { API_BASE } from '../../config';
import '../../styles/auth.css';

interface AuthShellProps {
  onLoginSuccess: (token: string, user: User) => void;
}

type Mode = 'login' | 'register' | 'forgot_code';
type LoginMethod = 'password' | 'code';

// Eye icon SVGs
const EyeIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" />
    <circle cx="12" cy="12" r="3" />
  </svg>
);
const EyeOffIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <path d="M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19m-6.72-1.07a3 3 0 1 1-4.24-4.24" />
    <line x1="1" y1="1" x2="23" y2="23" />
  </svg>
);

export function AuthShell({ onLoginSuccess }: AuthShellProps) {
  const { showToast } = useToast();
  const [mode, setMode] = useState<Mode>('login');
  const [loginMethod, setLoginMethod] = useState<LoginMethod>('password');

  // Input states
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [nickname, setNickname] = useState('');
  const [email, setEmail] = useState('');
  const [code, setCode] = useState('');

  // Password retrieval & reset
  const [forgotNewPwd, setForgotNewPwd] = useState('');

  // Per-field password visibility
  const [showLoginPwd, setShowLoginPwd] = useState(false);
  const [showRegPwd, setShowRegPwd] = useState(false);
  const [showRegConfirm, setShowRegConfirm] = useState(false);
  const [showForgotPwd, setShowForgotPwd] = useState(false);

  // Status states
  const [loading, setLoading] = useState(false);
  const [sending, setSending] = useState(false);
  const [countdown, setCountdown] = useState(0);
  const [error, setError] = useState('');

  // QR Login states
  const [qrState, setQrState] = useState<'loading' | 'active' | 'scanned' | 'confirmed' | 'expired'>('loading');
  const [qrUuid, setQrUuid] = useState('');
  const [qrUrl, setQrUrl] = useState('');

  const clearError = () => setError('');

  const fetchQRCode = async () => {
    if (mode !== 'login') return;
    setQrState('loading');
    try {
      const res = await fetch(`${API_BASE}/api/auth/qr/uuid`, { method: 'POST' });
      const body = await res.json();
      if (res.ok && body.data) {
        setQrUuid(body.data.uuid);
        setQrUrl(body.data.qr_url);
        setQrState('active');
      } else {
        setQrState('expired');
      }
    } catch {
      setQrState('expired');
    }
  };

  useEffect(() => {
    if (mode === 'login') {
      fetchQRCode();
    }
  }, [mode]);

  useEffect(() => {
    if (mode !== 'login' || !qrUuid || qrState === 'confirmed' || qrState === 'expired') return;

    const interval = setInterval(async () => {
      try {
        const res = await fetch(`${API_BASE}/api/auth/qr/status?uuid=${qrUuid}`);
        if (!res.ok) {
          setQrState('expired');
          clearInterval(interval);
          return;
        }
        const body = await res.json();
        if (body.data) {
          const status = body.data.status;
          if (status === 'scanned') {
            setQrState('scanned');
          } else if (status === 'confirmed' && body.data.token && body.data.user) {
            setQrState('confirmed');
            clearInterval(interval);
            onLoginSuccess(body.data.token, body.data.user);
          } else if (status === 'expired') {
            setQrState('expired');
            clearInterval(interval);
          }
        }
      } catch {
        // ignore errors during polling
      }
    }, 2000);

    return () => clearInterval(interval);
  }, [qrUuid, qrState, mode]);


  // Countdown timer effect
  useEffect(() => {
    if (countdown <= 0) return;
    const timer = setInterval(() => {
      setCountdown(prev => prev - 1);
    }, 1000);
    return () => clearInterval(timer);
  }, [countdown]);

  const handleSendCode = async (purpose: 'register' | 'login' | 'reset', targetEmail: string) => {
    if (!targetEmail.trim()) {
      setError('请输入电子邮箱');
      return;
    }
    if (!/\S+@\S+\.\S+/.test(targetEmail)) {
      setError('请输入合法的电子邮箱地址');
      return;
    }

    setSending(true);
    setError('');
    try {
      const res = await fetch(`${API_BASE}/api/auth/send-code`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email: targetEmail.trim(), purpose }),
      });
      const data = await res.json();
      if (!res.ok) {
        setError(data.error || '发送验证码失败');
        return;
      }
      setCountdown(60);
    } catch {
      setError('网络异常，发送验证码失败');
    } finally {
      setSending(false);
    }
  };

  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');

    if (loginMethod === 'password') {
      if (!username.trim() || !password.trim()) {
        setError('请填写用户名或邮箱以及密码');
        return;
      }
      setLoading(true);
      try {
        const res = await fetch(`${API_BASE}/api/auth/login`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ username: username.trim(), password }),
        });
        const data = await res.json();
        if (!res.ok) {
          setError(data.error || '登录失败');
          return;
        }
        onLoginSuccess(data.token, data.user);
      } catch {
        setError('网络错误，请稍后重试');
      } finally {
        setLoading(false);
      }
    } else {
      if (!email.trim() || !code.trim()) {
        setError('请填写邮箱和验证码');
        return;
      }
      setLoading(true);
      try {
        const res = await fetch(`${API_BASE}/api/auth/login-code`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ email: email.trim(), code: code.trim() }),
        });
        const data = await res.json();
        if (!res.ok) {
          setError(data.error || '登录失败');
          return;
        }
        onLoginSuccess(data.token, data.user);
      } catch {
        setError('网络错误，请稍后重试');
      } finally {
        setLoading(false);
      }
    }
  };

  const handleRegister = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!username.trim() || !password.trim() || !email.trim() || !code.trim()) {
      setError('请填写所有必要注册字段');
      return;
    }
    if (password.length < 6) {
      setError('密码长度不能少于6位');
      return;
    }
    if (password !== confirmPassword) {
      setError('两次输入的密码不一致');
      return;
    }
    setLoading(true);
    setError('');
    try {
      const res = await fetch(`${API_BASE}/api/auth/register`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          username: username.trim(),
          password,
          nickname: nickname.trim(),
          email: email.trim(),
          code: code.trim(),
        }),
      });
      const data = await res.json();
      if (!res.ok) {
        setError(data.error || '注册失败');
        return;
      }
      onLoginSuccess(data.token, data.user);
    } catch {
      setError('网络错误，请稍后重试');
    } finally {
      setLoading(false);
    }
  };

  const handleForgot = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    if (!email.trim() || !code.trim() || !forgotNewPwd.trim()) {
      setError('请填写所有必填字段');
      return;
    }
    if (forgotNewPwd.length < 6) {
      setError('新密码不能少于6位');
      return;
    }
    setLoading(true);
    try {
      const res = await fetch(`${API_BASE}/api/auth/reset-password`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          email: email.trim(),
          code: code.trim(),
          new_password: forgotNewPwd,
        }),
      });
      const data = await res.json();
      if (!res.ok) {
        setError(data.error || '重置密码失败');
        return;
      }
      showToast('密码重置成功，请重新登录！', 'success');
      switchMode('login');
    } catch {
      setError('网络错误，请稍后重试');
    } finally {
      setLoading(false);
    }
  };

  const switchMode = (newMode: Mode) => {
    setMode(newMode);
    clearError();
    setCode('');
    setConfirmPassword('');
    setCountdown(0);
    setShowLoginPwd(false);
    setShowRegPwd(false);
    setShowRegConfirm(false);
    setShowForgotPwd(false);
  };

  return (
    <div className="auth-container">

      <div className={`auth-card ${mode === 'login' ? 'login-mode' : ''}`}>
        {/* Brandy Logo */}
        <div className="auth-logo-area">
          <img src="/cloud-brandy.svg" alt="Brandy" className="auth-logo-icon" />
        </div>

        {/* Header */}
        <div className="auth-header">
          <div className="auth-title">
            {mode === 'login' && '登录 Brandy'}
            {mode === 'register' && '创建新账号'}
            {mode === 'forgot_code' && '重置账户密码'}
          </div>
          <div className="auth-subtitle">
            {mode === 'register' && '通过电子邮箱保障您的账户安全'}
            {mode === 'forgot_code' && '使用邮箱验证码重置您的密码'}
          </div>
        </div>

        {/* Error Notification */}
        {error && <div className="auth-error">{error}</div>}

        {/* LOGIN MODE */}
        {mode === 'login' && (
          <div className="auth-login-split">
            <form onSubmit={handleLogin} className="auth-form auth-form-side">
              <div className="auth-tab-group">
                <button
                  type="button"
                  className={`auth-tab-btn ${loginMethod === 'password' ? 'active' : ''}`}
                  onClick={() => { setLoginMethod('password'); clearError(); }}
                >
                  密码登录
                </button>
                <button
                  type="button"
                  className={`auth-tab-btn ${loginMethod === 'code' ? 'active' : ''}`}
                  onClick={() => { setLoginMethod('code'); clearError(); }}
                >
                  验证码登录
                </button>
              </div>

              {loginMethod === 'password' ? (
                <>
                  <div className="auth-input-wrapper">
                    <input
                      type="text"
                      placeholder="用户名 或 电子邮箱"
                      value={username}
                      onChange={e => { setUsername(e.target.value); clearError(); }}
                      autoFocus
                      disabled={loading}
                    />
                  </div>
                  <div className="auth-input-wrapper">
                    <input
                      type={showLoginPwd ? 'text' : 'password'}
                      placeholder="密码"
                      value={password}
                      onChange={e => { setPassword(e.target.value); clearError(); }}
                      disabled={loading}
                    />
                    <button type="button" className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--xs auth-eye-btn" tabIndex={-1} onClick={() => setShowLoginPwd(v => !v)}>
                      {showLoginPwd ? <EyeOffIcon /> : <EyeIcon />}
                    </button>
                  </div>
                </>
              ) : (
                <>
                  <div className="auth-input-wrapper">
                    <input
                      type="text"
                      placeholder="电子邮箱"
                      value={email}
                      onChange={e => { setEmail(e.target.value); clearError(); }}
                      autoFocus
                      disabled={loading}
                    />
                  </div>
                  <div className="auth-code-wrapper">
                    <div className="auth-input-wrapper" style={{ flex: 1 }}>
                      <input
                        type="text"
                        placeholder="6位验证码"
                        value={code}
                        onChange={e => { setCode(e.target.value); clearError(); }}
                        maxLength={6}
                        disabled={loading}
                      />
                    </div>
                    <button
                      type="button"
                      className="m3e-btn m3e-btn--tonal m3e-btn--xs auth-getcode-btn"
                      disabled={loading || sending || countdown > 0}
                      onClick={() => handleSendCode('login', email)}
                    >
                      {countdown > 0 ? `${countdown}s` : sending ? '发送中...' : '获取验证码'}
                    </button>
                  </div>
                </>
              )}

              <button type="submit" className="m3e-btn m3e-btn--filled m3e-btn--md auth-btn" disabled={loading}>
                {loading ? '正在登录...' : '登录'}
              </button>
              <div className="auth-footer">
                <button type="button" className="m3e-btn m3e-btn--text m3e-btn--xs auth-link-btn" onClick={() => switchMode('register')}>注册账号</button>
                <button type="button" className="m3e-btn m3e-btn--text m3e-btn--xs auth-link-btn" onClick={() => switchMode('forgot_code')}>忘记密码</button>
              </div>
            </form>

            <div className="auth-qr-side">
              <div className="qr-container-box">
                {qrState === 'loading' && <div style={{ fontSize: '13px', color: 'var(--md-sys-color-on-surface-variant)' }}>加载中...</div>}
                
                {qrState === 'active' && qrUrl && (
                  <QRCodeSVG value={qrUrl} size={144} />
                )}

                {qrState === 'scanned' && (
                  <>
                    <QRCodeSVG value={qrUrl} size={144} style={{ opacity: 0.15 }} />
                    <div className="qr-overlay qr-overlay-scanned">
                      <span className="qr-success-tick">✓</span>
                      <span>已扫描</span>
                      <span style={{ fontSize: '10px', color: '#666666', marginTop: '2px' }}>请在手机端确认</span>
                    </div>
                  </>
                )}

                {qrState === 'confirmed' && (
                  <div className="qr-overlay qr-overlay-success">
                    <span className="qr-success-tick">✓</span>
                    <span>登录成功</span>
                  </div>
                )}

                {qrState === 'expired' && (
                  <div className="qr-overlay" onClick={fetchQRCode}>
                    <span className="qr-expired-icon">↻</span>
                    <span>二维码已失效</span>
                    <span style={{ fontSize: '10px', color: '#888888', marginTop: '2px' }}>点击刷新</span>
                  </div>
                )}
              </div>
              <div className="qr-hint-text">
                使用 Brandy 手机端<strong>扫一扫</strong>登录
              </div>
            </div>
          </div>
        )}

        {/* REGISTER MODE */}
        {mode === 'register' && (
          <form onSubmit={handleRegister} className="auth-form">
            <div className="auth-input-wrapper">
              <input
                type="text"
                placeholder="用户名 (用于登录/唯一标识)"
                value={username}
                onChange={e => { setUsername(e.target.value); clearError(); }}
                autoFocus
                disabled={loading}
              />
            </div>
            <div className="auth-input-wrapper">
              <input
                type="text"
                placeholder="个性昵称"
                value={nickname}
                onChange={e => { setNickname(e.target.value); clearError(); }}
                disabled={loading}
              />
            </div>
            <div className="auth-input-wrapper">
              <input
                type="text"
                placeholder="电子邮箱"
                value={email}
                onChange={e => { setEmail(e.target.value); clearError(); }}
                disabled={loading}
              />
            </div>
            <div className="auth-code-wrapper">
              <div className="auth-input-wrapper" style={{ flex: 1 }}>
                <input
                  type="text"
                  placeholder="6位验证码"
                  value={code}
                  onChange={e => { setCode(e.target.value); clearError(); }}
                  maxLength={6}
                  disabled={loading}
                />
              </div>
              <button
                type="button"
                className="m3e-btn m3e-btn--tonal m3e-btn--xs auth-getcode-btn"
                disabled={loading || sending || countdown > 0}
                onClick={() => handleSendCode('register', email)}
              >
                {countdown > 0 ? `${countdown}s` : sending ? '发送中...' : '获取验证码'}
              </button>
            </div>
            <div className="auth-input-wrapper">
              <input
                type={showRegPwd ? 'text' : 'password'}
                placeholder="设置密码 (至少 6 位)"
                value={password}
                onChange={e => { setPassword(e.target.value); clearError(); }}
                disabled={loading}
              />
              <button type="button" className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--xs auth-eye-btn" tabIndex={-1} onClick={() => setShowRegPwd(v => !v)}>
                {showRegPwd ? <EyeOffIcon /> : <EyeIcon />}
              </button>
            </div>
            <div className="auth-input-wrapper">
              <input
                type={showRegConfirm ? 'text' : 'password'}
                placeholder="确认密码"
                value={confirmPassword}
                onChange={e => { setConfirmPassword(e.target.value); clearError(); }}
                disabled={loading}
              />
              <button type="button" className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--xs auth-eye-btn" tabIndex={-1} onClick={() => setShowRegConfirm(v => !v)}>
                {showRegConfirm ? <EyeOffIcon /> : <EyeIcon />}
              </button>
            </div>
            <button type="submit" className="m3e-btn m3e-btn--filled m3e-btn--md auth-btn" disabled={loading}>
              {loading ? '正在注册...' : '立即注册'}
            </button>
            <div className="auth-footer">
              <button type="button" className="m3e-btn m3e-btn--text m3e-btn--xs auth-link-btn" onClick={() => switchMode('login')}>已有账号？返回登录</button>
            </div>
          </form>
        )}

        {/* FORGOT PASSWORD MODE */}
        {mode === 'forgot_code' && (
          <form onSubmit={handleForgot} className="auth-form">
            <div className="auth-input-wrapper">
              <input
                type="text"
                placeholder="绑定电子邮箱"
                value={email}
                onChange={e => { setEmail(e.target.value); clearError(); }}
                autoFocus
                disabled={loading}
              />
            </div>
            <div className="auth-code-wrapper">
              <div className="auth-input-wrapper" style={{ flex: 1 }}>
                <input
                  type="text"
                  placeholder="6位验证码"
                  value={code}
                  onChange={e => { setCode(e.target.value); clearError(); }}
                  maxLength={6}
                  disabled={loading}
                />
              </div>
              <button
                type="button"
                className="m3e-btn m3e-btn--tonal m3e-btn--xs auth-getcode-btn"
                disabled={loading || sending || countdown > 0}
                onClick={() => handleSendCode('reset', email)}
              >
                {countdown > 0 ? `${countdown}s` : sending ? '发送中...' : '获取验证码'}
              </button>
            </div>
            <div className="auth-input-wrapper">
              <input
                type={showForgotPwd ? 'text' : 'password'}
                placeholder="输入新密码 (至少 6 位)"
                value={forgotNewPwd}
                onChange={e => { setForgotNewPwd(e.target.value); clearError(); }}
                disabled={loading}
              />
              <button type="button" className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--xs auth-eye-btn" tabIndex={-1} onClick={() => setShowForgotPwd(v => !v)}>
                {showForgotPwd ? <EyeOffIcon /> : <EyeIcon />}
              </button>
            </div>
            <button type="submit" className="m3e-btn m3e-btn--filled m3e-btn--md auth-btn" disabled={loading}>
              {loading ? '正在重置...' : '重置并应用新密码'}
            </button>
            <div className="auth-footer">
              <button type="button" className="m3e-btn m3e-btn--text m3e-btn--xs auth-link-btn" onClick={() => switchMode('login')}>返回登录</button>
              <button type="button" className="m3e-btn m3e-btn--text m3e-btn--xs auth-link-btn" onClick={() => switchMode('register')}>注册账号</button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
}
