import { useState, useEffect, useMemo, useRef, useCallback } from 'react';
import { Link, useLocation } from 'react-router-dom';
import {
  MessageSquare,
  Users,
  Cloud,
  Settings,
  Smartphone,
  PanelLeftClose,
  PanelLeftOpen,
  Sun,
  Moon,
} from 'lucide-react';
import { useApp } from '../../contexts/AppContext';
import { useTheme } from '../../contexts/ThemeContext';
import { Avatar } from '../shared/Avatar';
import { API_BASE } from '../../config';
import { QRCodeSVG } from 'qrcode.react';
import { SwipeNavigator } from './SwipeNavigator';
import { Portal } from '../shared/Portal';

const SIDEBAR_KEY = 'brandy.sidebar.collapsed';

interface NavEntry {
  to: string;
  label: string;
  icon: typeof MessageSquare;
  match: (pathname: string) => boolean;
  badge?: number;
}

function pageTitle(pathname: string): string {
  if (pathname.startsWith('/chat')) return '聊天';
  if (pathname.startsWith('/add-friend')) return '添加好友';
  if (pathname.startsWith('/contacts')) return '联系人';
  if (pathname.startsWith('/disk')) return '云盘';
  if (pathname.startsWith('/profile/theme')) return '外观';
  if (pathname.startsWith('/profile/account')) return '账号设置';
  if (pathname.startsWith('/profile')) return '设置';
  return 'Brandy';
}

export function MainLayout() {
  const { pathname } = useLocation();
  const { chats, friendRequests, activeChatFriendId, user } = useApp();
  const { theme, setTheme } = useTheme();
  const [downloadUrl, setDownloadUrl] = useState<string>('');
  const [collapsed, setCollapsed] = useState<boolean>(() => {
    const stored = localStorage.getItem(SIDEBAR_KEY);
    if (stored === '1' || stored === '0') return stored === '1';
    return window.innerWidth < 1100;
  });
  const [phoneOpen, setPhoneOpen] = useState(false);
  // 手机下载浮层：侧栏 overflow 裁切 + 折叠态宽度不足，改用 Portal + 固定定位
  const [phoneAnchor, setPhoneAnchor] = useState<{ right: number; bottom: number } | null>(
    null
  );
  const phoneBtnRef = useRef<HTMLButtonElement>(null);
  const phonePopRef = useRef<HTMLDivElement>(null);
  const phoneTimer = useRef<number | null>(null);
  // 折叠态导航项的名称提示：侧栏自身裁切内容，所以用固定定位浮层承载
  const [railTip, setRailTip] = useState<{ label: string; x: number; y: number } | null>(
    null
  );

  const clearPhoneTimer = useCallback(() => {
    if (phoneTimer.current !== null) {
      window.clearTimeout(phoneTimer.current);
      phoneTimer.current = null;
    }
  }, []);

  const openPhone = useCallback(() => {
    clearPhoneTimer();
    const el = phoneBtnRef.current;
    if (!el) return;
    const r = el.getBoundingClientRect();
    const popoverWidth = Math.min(168, window.innerWidth - 16);
    const right = Math.max(8, Math.min(window.innerWidth - r.right, window.innerWidth - popoverWidth - 8));
    setPhoneAnchor({ right, bottom: Math.min(window.innerHeight - r.top + 8, window.innerHeight - 8) });
    setPhoneOpen(true);
  }, [clearPhoneTimer]);

  const closePhone = useCallback(() => {
    clearPhoneTimer();
    setPhoneOpen(false);
    setPhoneAnchor(null);
  }, [clearPhoneTimer]);

  const scheduleClosePhone = useCallback(() => {
    clearPhoneTimer();
    phoneTimer.current = window.setTimeout(() => {
      setPhoneOpen(false);
      setPhoneAnchor(null);
    }, 160);
  }, [clearPhoneTimer]);

  useEffect(() => {
    if (!phoneOpen) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') closePhone();
    };
    const onDown = (e: MouseEvent) => {
      const target = e.target as Node;
      if (phoneBtnRef.current?.contains(target)) return;
      if (phonePopRef.current?.contains(target)) return;
      closePhone();
    };
    const onResize = () => closePhone();
    window.addEventListener('keydown', onKey);
    window.addEventListener('mousedown', onDown);
    window.addEventListener('resize', onResize);
    return () => {
      window.removeEventListener('keydown', onKey);
      window.removeEventListener('mousedown', onDown);
      window.removeEventListener('resize', onResize);
    };
  }, [phoneOpen, closePhone]);

  useEffect(() => () => clearPhoneTimer(), [clearPhoneTimer]);

  useEffect(() => {
    localStorage.setItem(SIDEBAR_KEY, collapsed ? '1' : '0');
  }, [collapsed]);

  useEffect(() => {
    fetch(`${API_BASE}/api/app/version`)
      .then(res => {
        if (res.ok) return res.json();
        throw new Error('Failed to fetch');
      })
      .then(data => {
        if (data && data.download_url) setDownloadUrl(data.download_url);
      })
      .catch(() => {
        setDownloadUrl(window.location.origin + '/apk/brandy.apk');
      });
  }, []);

  const unread = chats.reduce((s, c) => s + c.unread_count, 0);
  const requests = friendRequests.length;

  const isChatRoute = pathname.startsWith('/chat');
  const isMainTab = ['/chat', '/contacts', '/disk', '/profile'].includes(pathname);
  const showTabbar = isMainTab && !(pathname === '/chat' && activeChatFriendId);

  const groups = useMemo<{ label: string; items: NavEntry[] }[]>(
    () => [
      {
        label: '常用',
        items: [
          {
            to: '/chat',
            label: '聊天',
            icon: MessageSquare,
            match: p => p.startsWith('/chat'),
            badge: unread,
          },
          {
            to: '/contacts',
            label: '联系人',
            icon: Users,
            match: p => p.startsWith('/contacts') || p.startsWith('/add-friend'),
            badge: requests,
          },
          {
            to: '/disk',
            label: '云盘',
            icon: Cloud,
            match: p => p.startsWith('/disk'),
          },
        ],
      },
      {
        label: '个人',
        items: [
          {
            to: '/profile',
            label: '设置',
            icon: Settings,
            match: p => p.startsWith('/profile'),
          },
        ],
      },
    ],
    [unread, requests]
  );

  const isDark =
    theme === 'dark' ||
    (theme === 'system' &&
      window.matchMedia('(prefers-color-scheme: dark)').matches);

  const title = pageTitle(pathname);

  return (
    <div className="app-shell">
      {/* ── 全高侧栏：与主区靠色阶差 + 右侧大圆角分离，不画分割线 ── */}
      <nav
        className={`app-sidebar ${collapsed ? 'is-collapsed' : ''}`}
        aria-label="主导航"
      >
        <div className="app-sidebar__header">
          <div className="app-sidebar__logo" aria-hidden="true">
            B
          </div>
          <div className="app-sidebar__identity">
            <span className="app-sidebar__title">Brandy</span>
            <span className="app-sidebar__status tabular">
              {unread > 0 ? `${unread} 条未读消息` : '一切就绪'}
            </span>
          </div>
        </div>

        <div className="app-sidebar__nav">
          {groups.map(group => (
            <div className="nav-group" key={group.label}>
              <div className="nav-group__label">{group.label}</div>
              {group.items.map(item => {
                const Icon = item.icon;
                const active = item.match(pathname);
                return (
                  <Link
                    key={item.to}
                    to={item.to}
                    className={`nav-item ${active ? 'is-active' : ''}`}
                    aria-current={active ? 'page' : undefined}
                    aria-label={item.label}
                    onMouseEnter={e => {
                      if (!collapsed) return;
                      const r = e.currentTarget.getBoundingClientRect();
                      setRailTip({ label: item.label, x: r.right + 10, y: r.top + r.height / 2 });
                    }}
                    onMouseLeave={() => setRailTip(null)}
                  >
                    <span className="nav-item__icon">
                      <Icon strokeWidth={2} />
                    </span>
                    <span className="nav-item__label">{item.label}</span>
                    {item.badge && item.badge > 0 ? (
                      <span className="badge nav-item__badge tabular">
                        {item.badge > 99 ? '99+' : item.badge}
                      </span>
                    ) : null}
                  </Link>
                );
              })}
            </div>
          ))}
        </div>

        <div className="app-sidebar__footer">
          <Link to="/profile" className="user-pill" aria-label="账号与设置">
            <Avatar
              name={user?.nickname || user?.username || '?'}
              url={user?.avatar}
              size={40}
            />
            <span className="user-pill__text">
              <span className="user-pill__name truncate">
                {user?.nickname || '未登录'}
              </span>
              <span className="user-pill__sub truncate tabular">
                {user?.username ? `@${user.username}` : '点击登录'}
              </span>
            </span>
          </Link>

          <button
            ref={phoneBtnRef}
            type="button"
            className={`icon-btn icon-btn--md ${phoneOpen ? 'icon-btn--active' : ''}`}
            aria-label="下载 Android 客户端"
            aria-haspopup="dialog"
            aria-expanded={phoneOpen}
            style={{ flexShrink: 0 }}
            onMouseEnter={openPhone}
            onMouseLeave={scheduleClosePhone}
            onClick={() => (phoneOpen ? closePhone() : openPhone())}
          >
            <Smartphone strokeWidth={2} />
          </button>
        </div>
      </nav>

      {/* 手机下载浮层：Portal 渲染到 body，避免被侧栏 overflow 裁切 */}
      {phoneOpen && phoneAnchor && (
        <Portal>
          <div
            ref={phonePopRef}
            className="popover phone-popover"
            role="dialog"
            aria-label="下载 Android 客户端"
            onMouseEnter={clearPhoneTimer}
            onMouseLeave={scheduleClosePhone}
            style={{
              position: 'fixed',
              right: phoneAnchor.right,
              bottom: phoneAnchor.bottom,
              maxHeight: Math.max(0, window.innerHeight - phoneAnchor.bottom - 8),
            }}
          >
            <div className="row" style={{ width: '100%', gap: 6 }}>
              <svg
                xmlns="http://www.w3.org/2000/svg"
                height="18px"
                viewBox="0 -960 960 960"
                width="18px"
                fill="#3DDC84"
              >
                <path d="M40-240q9-107 65.5-197T256-580l-74-128q-6-9-3-19t13-15q8-5 18-2t16 12l74 128q86-36 180-36t180 36l74-128q6-9 16-12t18 2q10 5 13 15t-3 19l-74 128q94 53 150.5 143T920-240H40Zm275.5-124.5Q330-379 330-400t-14.5-35.5Q301-450 280-450t-35.5 14.5Q230-421 230-400t14.5 35.5Q259-350 280-350t35.5-14.5Zm400 0Q730-379 730-400t-14.5-35.5Q701-450 680-450t-35.5 14.5Q630-421 630-400t14.5 35.5Q659-350 680-350t35.5-14.5Z" />
              </svg>
              <span className="t-label-medium t-on-surface">Android</span>
            </div>
            <div className="phone-popover__qr">
              {downloadUrl ? (
                <QRCodeSVG value={downloadUrl} size={112} />
              ) : (
                <div className="t-label-small phone-popover__loading">加载中…</div>
              )}
            </div>
          </div>
        </Portal>
      )}

      {/* ── 主区：顶栏与画布同色、无底分割线，下沿用羽化渐变过渡 ── */}
      <div className="app-main">
        <header className="app-titlebar">
          <button
            type="button"
            className="icon-btn icon-btn--md"
            aria-label={collapsed ? '展开导航栏' : '折叠导航栏'}
            onClick={() => setCollapsed(v => !v)}
          >
            {collapsed ? (
              <PanelLeftOpen strokeWidth={2} />
            ) : (
              <PanelLeftClose strokeWidth={2} />
            )}
          </button>
          <span className="app-titlebar__title truncate">{title}</span>
          <div className="app-titlebar__actions">
            <button
              type="button"
              className="icon-btn icon-btn--md"
              aria-label={isDark ? '切换浅色模式' : '切换深色模式'}
              onClick={() => setTheme(isDark ? 'light' : 'dark')}
            >
              {isDark ? <Sun strokeWidth={2} /> : <Moon strokeWidth={2} />}
            </button>
          </div>
        </header>

        <main className="content">
          <SwipeNavigator />
        </main>
        <div className="top-feather" aria-hidden="true" />
      </div>

      {railTip && (
        <div
          className="tooltip-fixed"
          style={{ left: railTip.x, top: railTip.y }}
          role="tooltip"
        >
          {railTip.label}
        </div>
      )}

      {/* ── 移动端底部导航栏 ── */}
      <nav
        className={`bottom-navigation-bar ${!showTabbar ? 'hidden' : ''}`}
        aria-label="主导航"
      >
        <Link
          to="/chat"
          className={`bottom-nav-item ${isChatRoute ? 'is-active' : ''}`}
        >
          <div className="bottom-nav-pill">
            {unread > 0 && <span className="badge tabular">{unread > 99 ? '99+' : unread}</span>}
            <MessageSquare className="bottom-nav-icon" strokeWidth={2} />
          </div>
          <span className="bottom-nav-label">聊天</span>
        </Link>

        <Link
          to="/contacts"
          className={`bottom-nav-item ${
            pathname.startsWith('/contacts') || pathname === '/add-friend' ? 'is-active' : ''
          }`}
        >
          <div className="bottom-nav-pill">
            {requests > 0 && <span className="badge tabular">{requests > 99 ? '99+' : requests}</span>}
            <Users className="bottom-nav-icon" strokeWidth={2} />
          </div>
          <span className="bottom-nav-label">联系人</span>
        </Link>

        <Link
          to="/disk"
          className={`bottom-nav-item ${pathname.startsWith('/disk') ? 'is-active' : ''}`}
        >
          <div className="bottom-nav-pill">
            <Cloud className="bottom-nav-icon" strokeWidth={2} />
          </div>
          <span className="bottom-nav-label">云盘</span>
        </Link>

        <Link
          to="/profile"
          className={`bottom-nav-item ${pathname.startsWith('/profile') ? 'is-active' : ''}`}
        >
          <div className="bottom-nav-pill">
            <Settings className="bottom-nav-icon" strokeWidth={2} />
          </div>
          <span className="bottom-nav-label">设置</span>
        </Link>
      </nav>
    </div>
  );
}
