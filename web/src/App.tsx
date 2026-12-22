import { useEffect } from 'react';
import { HashRouter, Routes, Route, Navigate, Outlet } from 'react-router-dom';
import { ThemeProvider } from './contexts/ThemeContext';
import { ToastProvider } from './components/shared/Toast';
import { DialogHost } from './components/shared/GlobalDialogs';
import { AppProvider, useApp } from './contexts/AppContext';
import { PreviewProvider } from './components/preview/PreviewContext';
import { MainLayout } from './components/Layout/MainLayout';
import { AuthShell } from './components/Auth/AuthShell';
import { ChatPage } from './pages/ChatPage';
import { ContactsPage } from './pages/ContactsPage';
import { AddFriendPage } from './pages/AddFriendPage';
import { ProfilePage } from './pages/ProfilePage';
import { DiskPage } from './pages/DiskPage';
import { SharePage } from './pages/SharePage';


function ProtectedRoute() {
  const { token } = useApp();
  return token ? <Outlet /> : <Navigate to="/login" replace />;
}

function PublicRoute() {
  const { token } = useApp();
  return token ? <Navigate to="/chat" replace /> : <Outlet />;
}

function LoginPage() {
  const { login } = useApp();
  return <AuthShell onLoginSuccess={login} />;
}


export default function App() {
  useEffect(() => {
    // 全局固定定位 Tooltip：脱离 overflow 容器，自动翻转/夹取方向，避免被裁切
    const tip = document.createElement('div');
    tip.className = 'global-tooltip';
    tip.setAttribute('role', 'tooltip');
    document.body.appendChild(tip);
    let active: HTMLElement | null = null;

    const hide = () => {
      active = null;
      tip.classList.remove('visible');
    };

    const position = (el: HTMLElement) => {
      const text = el.getAttribute('data-tooltip') || '';
      if (!text) {
        hide();
        return;
      }
      if (tip.textContent !== text) tip.textContent = text;
      tip.classList.add('visible');
      tip.style.left = '-9999px';
      tip.style.top = '-9999px';
      const r = el.getBoundingClientRect();
      const tw = tip.offsetWidth;
      const th = tip.offsetHeight;
      const gap = 8;
      const vw = window.innerWidth;
      const vh = window.innerHeight;
      let left: number;
      let top: number;

      if (r.left < tw + gap * 2) {
        // 靠左边缘（如侧栏导航）：向右展开
        left = r.right + gap;
        top = r.top + r.height / 2 - th / 2;
      } else if (vw - r.right < tw + gap * 2) {
        // 靠右边缘：向左展开
        left = r.left - tw - gap;
        top = r.top + r.height / 2 - th / 2;
      } else {
        left = r.left + r.width / 2 - tw / 2;
        top = r.top - th - gap;
        if (top < gap) top = r.bottom + gap;
      }

      left = Math.max(gap, Math.min(left, vw - tw - gap));
      top = Math.max(gap, Math.min(top, vh - th - gap));
      tip.style.left = `${Math.round(left)}px`;
      tip.style.top = `${Math.round(top)}px`;
    };

    const findTarget = (target: EventTarget | null): HTMLElement | null => {
      let el = target instanceof Element ? (target as HTMLElement) : null;
      let depth = 0;
      while (el && depth < 5) {
        if (el.tagName === 'IFRAME') return null;
        if (el.hasAttribute('data-tooltip')) return el;
        const titleText = el.getAttribute('title');
        if (titleText) {
          el.setAttribute('data-tooltip', titleText);
          el.setAttribute('data-title', titleText);
          el.removeAttribute('title');
          return el;
        }
        el = el.parentElement;
        depth++;
      }
      return null;
    };

    const onOver = (e: Event) => {
      const el = findTarget(e.target);
      if (!el) return;
      active = el;
      position(el);
    };
    const onOut = (e: Event) => {
      if (!active) return;
      const rel = (e as PointerEvent).relatedTarget as Node | null;
      if (rel && active.contains(rel)) return;
      hide();
    };
    const onFocusIn = (e: Event) => {
      const el = findTarget(e.target);
      if (el) {
        active = el;
        position(el);
      }
    };
    const onScrollOrResize = () => {
      if (active) position(active);
    };

    window.addEventListener('pointerover', onOver, true);
    window.addEventListener('pointerout', onOut, true);
    window.addEventListener('focusin', onFocusIn, true);
    window.addEventListener('focusout', hide, true);
    window.addEventListener('scroll', onScrollOrResize, true);
    window.addEventListener('resize', onScrollOrResize);
    window.addEventListener('mousedown', hide, true);

    return () => {
      window.removeEventListener('pointerover', onOver, true);
      window.removeEventListener('pointerout', onOut, true);
      window.removeEventListener('focusin', onFocusIn, true);
      window.removeEventListener('focusout', hide, true);
      window.removeEventListener('scroll', onScrollOrResize, true);
      window.removeEventListener('resize', onScrollOrResize);
      window.removeEventListener('mousedown', hide, true);
      tip.remove();
    };
  }, []);

  return (
    <HashRouter>
      <ThemeProvider>
        <ToastProvider>
          <AppProvider><PreviewProvider>
            <Routes>
              {/* 对外公开分享页: 免登录 */}
              <Route path="/s/:code" element={<SharePage />} />
              <Route element={<PublicRoute />}>
                <Route path="/login" element={<LoginPage />} />
              </Route>
              <Route element={<ProtectedRoute />}>
                <Route element={<MainLayout />}>
                  <Route index element={<Navigate to="/chat" replace />} />
                  <Route path="/chat" element={<ChatPage />} />
                  <Route path="/contacts" element={<ContactsPage />} />
                  <Route path="/add-friend" element={<AddFriendPage />} />
                  <Route path="/profile" element={<ProfilePage />} />
                  <Route path="/profile/account" element={<Navigate to="/profile" replace />} />
                  <Route path="/profile/theme" element={<Navigate to="/profile?section=theme" replace />} />
                  <Route path="/disk" element={<DiskPage />} />
                  <Route path="/transfer" element={null} />
                </Route>
              </Route>
              <Route path="*" element={<Navigate to="/chat" replace />} />
            </Routes>
            <DialogHost />
          </PreviewProvider></AppProvider>
        </ToastProvider>
      </ThemeProvider>
    </HashRouter>
  );
}
