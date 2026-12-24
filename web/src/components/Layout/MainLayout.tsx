import { useState, useEffect, useCallback, useRef, type ReactNode } from 'react';
import { Link, useLocation, Outlet } from 'react-router-dom';
import { useApp } from '../../contexts/AppContext';
import { Avatar } from '../shared/Avatar';
import { API_BASE } from '../../config';
import { QRCodeSVG } from 'qrcode.react';
import { ArrowRightLeft, Monitor } from 'lucide-react';
import { TransferHost } from '../TransferHost';
import { Portal } from '../shared/Portal';
import {
  ChatBubbleIcon,
  UserIcon,
  DiskIcon,
  SettingsIcon,
  SmartphoneIcon,
  AndroidIcon,
} from '../shared/Icons';

interface NavEntry {
  to: string;
  label: string;
  icon: ReactNode;
  match: (pathname: string) => boolean;
  badge?: number;
}

export function MainLayout() {
  const { pathname } = useLocation();
  const [invitations, setInvitations] = useState(0);
  const { chats, friendRequests, activeChatFriendId, user } = useApp();
  const [downloadUrl, setDownloadUrl] = useState<string>('');
  const [desktopDownloadUrl, setDesktopDownloadUrl] = useState<string>('');
  const [desktopVersionName, setDesktopVersionName] = useState<string>('');
  const [phoneOpen, setPhoneOpen] = useState(false);
  const [phoneAnchor, setPhoneAnchor] = useState<{ left: number; top: number } | null>(null);
  const phoneBtnRef = useRef<HTMLButtonElement>(null);
  const phonePopRef = useRef<HTMLDivElement>(null);
  const phoneTimer = useRef<number | null>(null);

  const clearPhoneTimer = useCallback(() => {
    if (phoneTimer.current !== null) {
      window.clearTimeout(phoneTimer.current);
      phoneTimer.current = null;
    }
  }, []);

  // 二维码浮层：始终向右展开，避免向左侧溢出屏幕
  const openPhone = useCallback(() => {
    clearPhoneTimer();
    const el = phoneBtnRef.current;
    if (!el) return;
    const r = el.getBoundingClientRect();
    const popoverWidth = Math.min(168, window.innerWidth - 16);
    const left = Math.max(8, Math.min(r.right + 10, window.innerWidth - popoverWidth - 8));
    const top = Math.max(8, Math.min(r.top - 48, window.innerHeight - 220));
    setPhoneAnchor({ left, top });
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
    fetch(`${API_BASE}/api/app/version?platform=android`)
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

    fetch(`${API_BASE}/api/app/version?platform=desktop`)
      .then(res => (res.ok ? res.json() : null))
      .then(data => {
        if (data && data.download_url) {
          setDesktopDownloadUrl(data.download_url);
          setDesktopVersionName(data.version_name || '');
        }
      })
      .catch(() => {
        setDesktopDownloadUrl('');
      });
  }, []);

  const unread = chats.reduce((s, c) => s + c.unread_count, 0);
  const requests = friendRequests.length;

  const isMainTab = ['/chat', '/contacts', '/disk', '/transfer', '/profile'].includes(pathname);
  const showDock = isMainTab && !(pathname === '/chat' && activeChatFriendId);

  const groups: { label: string; items: NavEntry[] }[] = [
    {
      label: '常用',
      items: [
        {
          to: '/chat',
          label: '聊天',
          icon: <ChatBubbleIcon size={24} />,
          match: p => p.startsWith('/chat'),
          badge: unread,
        },
        {
          to: '/contacts',
          label: '联系人',
          icon: <UserIcon size={24} />,
          match: p => p.startsWith('/contacts') || p.startsWith('/add-friend'),
          badge: requests,
        },
        {
          to: '/disk',
          label: '云盘',
          icon: <DiskIcon size={24} />,
          match: p => p.startsWith('/disk'),
        },
        {
          to: '/transfer', label: '文件传输', icon: <ArrowRightLeft size={24} />,
          match: p => p === '/transfer', badge: invitations,
        },
      ],
    },
    {
      label: '个人',
      items: [
        {
          to: '/profile',
          label: '设置',
          icon: <SettingsIcon size={24} />,
          match: p => p.startsWith('/profile'),
        },
      ],
    },
  ];

  return (
    <div className="app-shell">
      {/* ── 全高侧栏：M3E 窄导航轨，常驻折叠态 ── */}
      <nav className="app-sidebar m3e-nav-rail m3e-nav-rail--narrow" aria-label="主导航">
        <div className="app-sidebar__nav">
          {groups.map(group => (
            <div key={group.label} style={{ display: 'contents' }}>
              {group.items.map(item => {
                const active = item.match(pathname);
                return (
                  <Link
                    key={item.to}
                    to={item.to}
                    className="m3e-nav-rail__item"
                    aria-current={active ? 'page' : undefined}
                    aria-label={item.label}
                  >
                    <span className="m3e-nav-rail__indicator">
                      <span className="nav-rail__icon" aria-hidden="true">{item.icon}</span>
                      {item.badge && item.badge > 0 ? (
                        <span className="m3e-badge nav-rail__badge">
                          {item.badge > 99 ? '99+' : item.badge}
                        </span>
                      ) : null}
                    </span>
                    <span className="m3e-nav-rail__label">{item.label}</span>
                  </Link>
                );
              })}
            </div>
          ))}
        </div>

        <div className="app-sidebar__footer">
          {desktopDownloadUrl && (
            <a
              href={desktopDownloadUrl}
              download
              target="_blank"
              rel="noreferrer"
              className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm"
              aria-label={`下载 Windows 桌面端${desktopVersionName ? ` v${desktopVersionName}` : ''}`}
              data-tooltip={`下载桌面端${desktopVersionName ? ` v${desktopVersionName}` : ''}`}
            >
              <Monitor size={20} />
            </a>
          )}
          <button
            ref={phoneBtnRef}
            type="button"
            className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm"
            aria-label="下载 Android 客户端"
            aria-haspopup="dialog"
            aria-expanded={phoneOpen}
            onMouseEnter={openPhone}
            onMouseLeave={scheduleClosePhone}
            onClick={() => (phoneOpen ? closePhone() : openPhone())}
          >
            <SmartphoneIcon size={20} />
          </button>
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
            </span>
          </Link>
        </div>
      </nav>

      {/* 手机下载浮层：Portal 渲染到 body，向右展开 */}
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
              left: phoneAnchor.left,
              top: phoneAnchor.top,
              maxHeight: Math.max(0, window.innerHeight - phoneAnchor.top - 8),
            }}
          >
            <div className="row" style={{ width: '100%', gap: 6 }}>
              <AndroidIcon size={18} color="#3DDC84" />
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

      {/* ── 主区：移除全局顶栏，页面使用各自头部 ── */}
      <div className="app-main">
        <main className={`content ${showDock ? 'has-dock' : ''}`}>
          <TransferHost visible={pathname === '/transfer'} onPending={setInvitations} />
          <Outlet />
        </main>
      </div>

      {/* ── 移动端业务自定义悬浮导航坞（库外实现，非 M3E 标准组件） ── */}
      {showDock && (
        <nav className="app-nav-dock" aria-label="主导航">
          <Link to="/chat" className="app-nav-dock__item" aria-current={pathname.startsWith('/chat') ? 'page' : undefined}>
            {unread > 0 && <span className="app-nav-dock__badge">{unread > 99 ? '99+' : unread}</span>}
            <ChatBubbleIcon size={20} />
            <span className="app-nav-dock__label">聊天</span>
          </Link>
          <Link
            to="/contacts"
            className="app-nav-dock__item"
            aria-current={pathname.startsWith('/contacts') || pathname === '/add-friend' ? 'page' : undefined}
          >
            {requests > 0 && <span className="app-nav-dock__badge">{requests > 99 ? '99+' : requests}</span>}
            <UserIcon size={20} />
            <span className="app-nav-dock__label">联系人</span>
          </Link>
          <Link to="/disk" className="app-nav-dock__item" aria-current={pathname.startsWith('/disk') ? 'page' : undefined}>
            <DiskIcon size={20} />
            <span className="app-nav-dock__label">云盘</span>
          </Link>
          <Link to="/transfer" className="app-nav-dock__item" aria-current={pathname === '/transfer' ? 'page' : undefined}>
            {invitations > 0 && <span className="app-nav-dock__badge">{invitations}</span>}
            <ArrowRightLeft size={20} />
            <span className="app-nav-dock__label">文件传输</span>
          </Link>
          <Link to="/profile" className="app-nav-dock__item" aria-current={pathname.startsWith('/profile') ? 'page' : undefined}>
            <SettingsIcon size={20} />
            <span className="app-nav-dock__label">设置</span>
          </Link>
        </nav>
      )}
    </div>
  );
}
