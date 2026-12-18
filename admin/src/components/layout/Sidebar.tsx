import { NavLink } from 'react-router-dom';
import { FolderCog, LayoutDashboard, LogOut, MessagesSquare, Rocket, Settings, Ticket, Users } from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import { Avatar } from '../ui/Avatar';

const NAV_ITEMS = [
  { to: '/dashboard', label: '仪表盘', icon: LayoutDashboard },
  { to: '/users', label: '用户管理', icon: Users },
  { to: '/groups', label: '群组管理', icon: MessagesSquare },
  { to: '/versions', label: '版本发布', icon: Rocket },
  { to: '/invite-codes', label: '邀请码管理', icon: Ticket },
  { to: '/disk', label: '云盘维护', icon: FolderCog },
  { to: '/settings', label: '系统设置', icon: Settings },
];

export function Sidebar() {
  const { user, signOut } = useAuth();
  const toast = useToast();

  const handleLogout = () => {
    signOut();
    toast.info('已退出登录');
  };

  return (
    <aside className="sidebar">
      <div className="sidebar-brand">
        <span className="sidebar-logo">
          <svg width="22" height="22" viewBox="0 0 32 32" aria-hidden="true">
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
        </span>
        <div className="sidebar-brand-text">
          <strong>Brandy</strong>
          <span>管理控制台</span>
        </div>
      </div>

      <nav className="sidebar-nav">
        {NAV_ITEMS.map((item) => {
          const Icon = item.icon;
          return (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.to === '/dashboard'}
              className={({ isActive }) => `sidebar-link${isActive ? ' active' : ''}`}
            >
              <Icon size={18} />
              <span>{item.label}</span>
            </NavLink>
          );
        })}
      </nav>

      <div className="sidebar-foot">
        <div className="sidebar-user">
          <Avatar name={user?.nickname || user?.username} src={user?.avatar} size={36} />
          <div className="sidebar-user-info">
            <span className="sidebar-user-name">{user?.nickname || user?.username || '管理员'}</span>
            <span className="sidebar-user-role">
              {user?.role === 'admin' ? '管理员' : user?.username || ''}
            </span>
          </div>
          <button type="button" className="icon-btn" onClick={handleLogout} title="退出登录">
            <LogOut size={17} />
          </button>
        </div>
      </div>
    </aside>
  );
}
