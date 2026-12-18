import { Moon, Sun } from 'lucide-react';
import { useLocation } from 'react-router-dom';
import { useTheme } from '../../context/ThemeContext';

const TITLES: Record<string, string> = {
  '/dashboard': '仪表盘',
  '/users': '用户管理',
  '/groups': '群组管理',
  '/versions': '版本发布',
};

export function Topbar() {
  const { pathname } = useLocation();
  const { theme, toggleTheme } = useTheme();
  const title = TITLES[pathname] ?? 'Brandy Admin';

  const today = new Date().toLocaleDateString('zh-CN', {
    year: 'numeric',
    month: 'long',
    day: 'numeric',
    weekday: 'long',
  });

  return (
    <header className="topbar">
      <div className="topbar-text">
        <h1 className="topbar-title">{title}</h1>
        <p className="topbar-date">{today}</p>
      </div>
      <div className="topbar-actions">
        <button
          type="button"
          className="icon-btn"
          onClick={toggleTheme}
          title={theme === 'dark' ? '切换到亮色模式' : '切换到暗色模式'}
        >
          {theme === 'dark' ? <Sun size={18} /> : <Moon size={18} />}
        </button>
      </div>
    </header>
  );
}
