import { Link } from 'react-router-dom';
import { Crown } from 'lucide-react';
import { useApp } from '../contexts/AppContext';
import { Avatar } from '../components/shared/Avatar';
import { ChevronRightIcon, UserIcon } from '../components/shared/Icons';
import { VipBadge } from '../components/shared/VipBadge';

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
    <div style={{ height: '100%', display: 'flex', flexDirection: 'column', background: 'var(--bg)', overflow: 'hidden' }}>
      <style>{`
        .pf-page-header {
          display: flex;
          align-items: center;
          height: 56px;
          padding: 0 20px;
          border-bottom: 1px solid var(--md-sys-color-outline-variant);
          flex-shrink: 0;
          background: var(--md-sys-color-surface);
        }
        .pf-page-title {
          font: var(--md-sys-typescale-title-large);
          color: var(--md-sys-color-on-surface);
        }
        .pf-scroll {
          flex: 1;
          overflow-y: auto;
          padding: 20px 16px 40px;
          display: flex;
          flex-direction: column;
          gap: 20px;
          max-width: 640px;
          width: 100%;
          margin: 0 auto;
        }

        /* Profile hero card — tonal container, extra-large shape */
        .pf-hero-card {
          position: relative;
          overflow: hidden;
          background: var(--md-sys-color-surface-container-low);
          border-radius: var(--md-sys-shape-corner-extra-large);
          padding: 24px 20px;
          display: flex;
          align-items: center;
          gap: 16px;
          border: 1px solid var(--md-sys-color-outline-variant);
        }
        .pf-hero-card::before {
          content: "";
          position: absolute;
          inset: -40% -10% auto auto;
          width: 220px;
          height: 220px;
          border-radius: var(--md-sys-shape-corner-full);
          background: radial-gradient(circle,
            color-mix(in srgb, var(--md-sys-color-primary-container) 90%, transparent) 0%,
            transparent 70%);
          pointer-events: none;
        }
        .pf-hero-info {
          flex: 1;
          min-width: 0;
          position: relative;
        }
        .pf-hero-name {
          font: var(--md-sys-typescale-title-large);
          color: var(--md-sys-color-on-surface);
          white-space: nowrap;
          overflow: hidden;
          text-overflow: ellipsis;
        }
        .pf-hero-username {
          font: var(--md-sys-typescale-body-medium);
          color: var(--md-sys-color-on-surface-variant);
          margin-top: 2px;
        }

        /* Settings section */
        .pf-section-label {
          font: var(--md-sys-typescale-label-large);
          color: var(--md-sys-color-on-surface-variant);
          letter-spacing: 0.5px;
          padding: 0 8px;
          margin-bottom: -8px;
        }
        .pf-settings-group {
          background: var(--md-sys-color-surface-container-low);
          border-radius: var(--md-sys-shape-corner-extra-large);
          border: 1px solid var(--md-sys-color-outline-variant);
          overflow: hidden;
        }
        .pf-setting-item {
          display: flex;
          align-items: center;
          min-height: 76px;
          padding: 12px 16px;
          gap: 16px;
          cursor: pointer;
          text-decoration: none;
          color: var(--md-sys-color-on-surface);
          transition: background-color var(--md-sys-motion-duration-short3)
            var(--md-sys-motion-easing-standard);
          border-bottom: 1px solid var(--md-sys-color-outline-variant);
          position: relative;
        }
        .pf-setting-item:last-child {
          border-bottom: none;
        }
        .pf-setting-item:hover {
          background: color-mix(in srgb, var(--md-sys-color-on-surface) 7%, transparent);
        }
        .pf-setting-item:active {
          background: color-mix(in srgb, var(--md-sys-color-on-surface) 12%, transparent);
        }
        .pf-setting-icon-wrap {
          width: 44px;
          height: 44px;
          border-radius: var(--md-sys-shape-corner-full);
          display: flex;
          align-items: center;
          justify-content: center;
          flex-shrink: 0;
        }
        .pf-setting-content {
          flex: 1;
          min-width: 0;
        }
        .pf-setting-title {
          font: var(--md-sys-typescale-title-medium);
          color: var(--md-sys-color-on-surface);
        }
        .pf-setting-desc {
          font: var(--md-sys-typescale-body-small);
          color: var(--md-sys-color-on-surface-variant);
          margin-top: 2px;
          white-space: nowrap;
          overflow: hidden;
          text-overflow: ellipsis;
        }
        .pf-setting-chevron {
          color: var(--md-sys-color-on-surface-variant);
          flex-shrink: 0;
        }

        /* VIP 徽章 + 升级入口 */
        .pf-hero-name-row {
          display: flex;
          align-items: center;
          gap: 8px;
          min-width: 0;
        }
        .pf-vip-cta {
          display: flex;
          align-items: center;
          gap: 16px;
          padding: 18px;
          border-radius: var(--md-sys-shape-corner-extra-large);
          background:
            linear-gradient(135deg,
              var(--md-sys-color-tertiary-container) 0%,
              color-mix(in srgb, var(--md-sys-color-tertiary-container) 55%,
                var(--md-sys-color-primary-container)) 100%);
          color: var(--md-sys-color-on-tertiary-container);
          text-decoration: none;
          border: none;
          box-shadow: var(--md-sys-elevation-1);
          transition: transform var(--md-sys-motion-duration-short4)
              var(--md-sys-motion-easing-expressive-spatial),
            box-shadow var(--md-sys-motion-effects);
        }
        .pf-vip-cta:hover {
          transform: translateY(-2px);
          box-shadow: var(--md-sys-elevation-3);
        }
        .pf-vip-cta:active { transform: translateY(0) scale(0.99); }
        .pf-vip-cta-icon {
          flex-shrink: 0;
          width: 44px;
          height: 44px;
          border-radius: var(--md-sys-shape-corner-full);
          background: color-mix(in srgb, var(--md-sys-color-on-tertiary-container) 12%, transparent);
          display: flex;
          align-items: center;
          justify-content: center;
        }
        .pf-vip-cta-content {
          flex: 1;
          min-width: 0;
        }
        .pf-vip-cta-title {
          font: var(--md-sys-typescale-title-medium);
        }
        .pf-vip-cta-desc {
          font: var(--md-sys-typescale-body-small);
          opacity: 0.8;
          margin-top: 2px;
        }

        /* VipBadge 通用样式 */
        .vip-badge {
          display: inline-flex;
          align-items: center;
          gap: 4px;
          border-radius: var(--md-sys-shape-corner-full);
          padding: 2px 10px;
          font: var(--md-sys-typescale-label-small);
          white-space: nowrap;
        }
        .vip-badge-sm {
          padding: 1px 8px;
          font-size: 10px;
        }
        .vip-badge-md {
          padding: 4px 12px;
          font: var(--md-sys-typescale-label-medium);
        }
        .vip-badge-active, .vip-badge-permanent {
          background: var(--md-sys-color-tertiary-container);
          color: var(--md-sys-color-on-tertiary-container);
          border: none;
        }
        .vip-badge-expired {
          background: var(--md-sys-color-surface-container-highest);
          color: var(--md-sys-color-on-surface-variant);
          border: none;
        }
      `}</style>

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
