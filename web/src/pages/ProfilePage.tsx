import { useEffect, useState, type ReactNode } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { useApp } from '../contexts/AppContext';
import { Avatar } from '../components/shared/Avatar';
import { VipBadge } from '../components/shared/VipBadge';
import {
  UserIcon,
  LockIcon,
  TuneIcon,
  CrownIcon,
  PaletteIcon,
  LogoutIcon,
} from '../components/shared/Icons';
import { AccountSettingsPage } from './AccountSettingsPage';
import { ThemeSettingsPage } from './ThemeSettingsPage';
import '../styles/settings.css';

type SettingsSection = 'profile' | 'security' | 'app' | 'vip' | 'theme';

const NAV_ITEMS: { key: SettingsSection; label: string; icon: ReactNode }[] = [
  { key: 'theme', label: '主题设置', icon: <PaletteIcon size={20} /> },
  { key: 'profile', label: '个人资料', icon: <UserIcon size={20} /> },
  { key: 'security', label: '账号安全', icon: <LockIcon size={20} /> },
  { key: 'app', label: '应用设置', icon: <TuneIcon size={20} /> },
  { key: 'vip', label: 'VIP 升级', icon: <CrownIcon size={20} /> },
];

export function ProfilePage() {
  const { user, vipStatus, logout } = useApp();
  const location = useLocation();
  const navigate = useNavigate();

  const [section, setSection] = useState<SettingsSection>(() => {
    const params = new URLSearchParams(location.search);
    const tab = params.get('tab');
    if (tab && ['profile', 'security', 'app', 'vip'].includes(tab)) return tab as SettingsSection;
    if (params.get('section') === 'theme') return 'theme';
    return 'theme';
  });

  useEffect(() => {
    const params = new URLSearchParams(location.search);
    const tab = params.get('tab');
    if (tab && ['profile', 'security', 'app', 'vip'].includes(tab)) {
      setSection(tab as SettingsSection);
    } else if (params.get('section') === 'theme') {
      setSection('theme');
    }
  }, [location.search]);

  const handleSelect = (next: SettingsSection) => {
    setSection(next);
    const search = next === 'theme' ? '?section=theme' : next === 'profile' ? '' : `?tab=${next}`;
    navigate({ pathname: '/profile', search }, { replace: true });
  };

  // VIP 状态(实时)
  const effectiveVip = vipStatus?.effective || false;
  const permanentVip = effectiveVip && (vipStatus?.permanent ?? vipStatus?.vip_expires_at == null);
  const expiredVip = (vipStatus?.is_vip ?? false) && !effectiveVip;
  const showVip = effectiveVip || (vipStatus == null && !!user?.is_vip);
  const accountTab: 'profile' | 'security' | 'app' | 'vip' = section === 'theme' ? 'profile' : section;

  return (
    <div className="settings-page">
      {/* Header */}
      <div className="pf-page-header">
        <span className="pf-page-title">设置</span>
      </div>

      {/* 两栏布局：左侧选项切换，右侧具体设置 */}
      <div className="settings-layout">
        <aside className="settings-nav" aria-label="设置分类">
          <div className="settings-nav__user">
            <Avatar name={user?.nickname || '?'} url={user?.avatar} size={40} fontSize={16} />
            <div className="settings-nav__user-info">
              <div className="settings-nav__name-row">
                <span className="settings-nav__name">{user?.nickname || '用户'}</span>
                {showVip && (
                  <VipBadge
                    state={permanentVip ? 'permanent' : expiredVip ? 'expired' : 'active'}
                    size="sm"
                    expiresAt={vipStatus?.vip_expires_at ?? user?.vip_expires_at ?? null}
                  />
                )}
              </div>
              <div className="settings-nav__username">@{user?.username}</div>
            </div>
          </div>

          <nav className="settings-nav__list">
            {NAV_ITEMS.map(item => (
              <button
                key={item.key}
                type="button"
                className={`settings-nav__item ${section === item.key ? 'is-active' : ''}`}
                aria-current={section === item.key ? 'page' : undefined}
                onClick={() => handleSelect(item.key)}
              >
                <span className="settings-nav__icon" aria-hidden="true">{item.icon}</span>
                <span>{item.label}</span>
              </button>
            ))}
          </nav>

          <div className="settings-nav__footer">
            <button
              type="button"
              className="m3e-btn m3e-btn--sm m3e-btn--tonal m3e-btn--error-tonal settings-nav__logout"
              onClick={logout}
            >
              <LogoutIcon size={18} />
              退出登录
            </button>
          </div>
        </aside>

        <section className="settings-content" aria-label="具体设置">
          {section === 'theme' ? (
            <ThemeSettingsPage embedded />
          ) : (
            <AccountSettingsPage
              embedded
              hideTabs
              activeTab={accountTab}
              onTabChange={tab => setSection(tab)}
            />
          )}
        </section>
      </div>
    </div>
  );
}
