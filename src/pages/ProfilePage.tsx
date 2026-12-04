import { Link } from 'react-router-dom';
import { Crown } from 'lucide-react';
import { useApp } from '../contexts/AppContext';
import { Avatar } from '../components/shared/Avatar';
import { ChevronRightIcon, UserIcon } from '../components/shared/Icons';
import { VipBadge } from '../components/shared/VipBadge';
import '../styles/settings.css';

// Sun icon inline for theme settings
const SunMoonIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <circle cx="12" cy="12" r="5" />
    <path d="M12 1v2M12 21v2M4.22 4.22l1.42 1.42M18.36 18.36l1.42 1.42M1 12h2M21 12h2M4.22 19.78l1.42-1.42M18.36 5.64l1.42-1.42" />
  </svg>
);

export function ProfilePage() {
  const { user, vipStatus } = useApp();

  const settingsItems = [
    {
      to: '/profile/account',
      icon: <UserIcon size={20} color="var(--md-sys-color-on-primary-container)" />,
      iconBg: 'var(--md-sys-color-primary-container)',
      iconColor: 'var(--md-sys-color-on-primary-container)',
      title: '账户设置',
      desc: '昵称、密码、头像、转存路径',
    },
    {
      to: '/profile/theme',
      icon: <SunMoonIcon />,
      iconBg: 'var(--md-sys-color-tertiary-container)',
      iconColor: 'var(--md-sys-color-on-tertiary-container)',
      title: '主题设置',
      desc: '浅色 / 深色 / 跟随系统',
    },
  ];

  // VIP 状态(实时)
  const effectiveVip = vipStatus?.effective || false;
  const permanentVip = effectiveVip && (vipStatus?.permanent ?? vipStatus?.vip_expires_at == null);
  const expiredVip = (vipStatus?.is_vip ?? false) && !effectiveVip;
  // 草稿 VIP badge(尚未加载完整 status 时, 也根据 user.is_vip fallback)
  const showVip = effectiveVip || (vipStatus == null && !!user?.is_vip);

  return (
    <div style={{ height: '100%', display: 'flex', flexDirection: 'column', background: 'var(--md-sys-color-surface)', overflow: 'hidden' }}>

      {/* Header */}
      <div className="pf-page-header">
        <span className="pf-page-title">设置</span>
      </div>

      {/* Scrollable content */}
      <div className="pf-scroll">

        {/* Hero Profile Card */}
        <div className="pf-hero-card">
          <Avatar name={user?.nickname || '?'} url={user?.avatar} size={56} fontSize={22} />
          <div className="pf-hero-info">
            <div className="pf-hero-name-row">
              <span className="pf-hero-name">{user?.nickname || '用户'}</span>
              {showVip && (
                <VipBadge
                  state={permanentVip ? 'permanent' : expiredVip ? 'expired' : 'active'}
                  size="sm"
                  expiresAt={vipStatus?.vip_expires_at ?? user?.vip_expires_at ?? null}
                />
              )}
            </div>
            <div className="pf-hero-username">@{user?.username}</div>
          </div>
        </div>

        {/* VIP 升级入口（普通用户 / 已过期 显示） */}
        {!showVip && (
          <Link
            to="/profile/account?tab=vip"
            className="pf-vip-cta"
          >
            <div className="pf-vip-cta-icon">
              <Crown size={22} />
            </div>
            <div className="pf-vip-cta-content">
              <div className="pf-vip-cta-title">升级 VIP · 享受更大云盘</div>
              <div className="pf-vip-cta-desc">使用邀请码激活 VIP, 解锁更大云盘容量</div>
            </div>
            <ChevronRightIcon size={16} />
          </Link>
        )}

        {/* Settings Group */}
        <div className="pf-section-label">账户与外观</div>
        <div className="pf-settings-group">
          {settingsItems.map((item) => (
            <Link key={item.to} to={item.to} className="pf-setting-item">
              <div className="pf-setting-icon-wrap" style={{ background: item.iconBg, color: item.iconColor }}>
                {item.icon}
              </div>
              <div className="pf-setting-content">
                <div className="pf-setting-title">{item.title}</div>
                <div className="pf-setting-desc">{item.desc}</div>
              </div>
              <div className="pf-setting-chevron">
                <ChevronRightIcon size={16} />
              </div>
            </Link>
          ))}
        </div>
      </div>
    </div>
  );
}
