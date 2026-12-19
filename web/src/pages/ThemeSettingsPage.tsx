import { useTheme } from '../contexts/ThemeContext';
import { Link } from 'react-router-dom';
import { SunIcon, MoonIcon, MonitorIcon, CheckIcon } from '../components/shared/Icons';
import '../styles/settings.css';

export function ThemeSettingsPage({ embedded = false }: { embedded?: boolean } = {}) {
  const { theme, setTheme } = useTheme();

  const handleSelectTheme = (selected: 'light' | 'dark' | 'system') => {
    setTheme(selected);
  };

  return (
    <div style={embedded ? { width: '100%' } : { height: '100%', display: 'flex', flexDirection: 'column', background: 'var(--md-sys-color-surface)' }}>

      {/* Header */}
      {!embedded && (
        <div className="tm-header">
          <Link to="/profile" className="tm-back-btn" title="返回设置">
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
              <line x1="19" y1="12" x2="5" y2="12" />
              <polyline points="12 19 5 12 12 5" />
            </svg>
          </Link>
          <span className="tm-header-title">主题设置</span>
        </div>
      )}

      {/* Content */}
      <div className={embedded ? 'tm-content tm-content--embedded' : 'tm-content'}>
        <h2 className="tm-title">选择外观</h2>
        <div className="tm-cards-container">
          {/* System Theme Card */}
          <div 
            className={`tm-card ${theme === 'system' ? 'active' : ''}`}
            onClick={() => handleSelectTheme('system')}
          >
            <div className="tm-preview-box tm-preview-system">
              <div className="tm-preview-inner" style={{ left: 12, right: 'auto', width: '35%' }}>
                <div className="tm-preview-line short" style={{ background: '#0061a4' }} />
                <div className="tm-preview-line" style={{ background: '#d8dae0' }} />
              </div>
              <div className="tm-preview-inner" style={{ left: 'auto', right: 12, width: '35%' }}>
                <div className="tm-preview-line short" style={{ background: '#9fcaff' }} />
                <div className="tm-preview-line" style={{ background: '#262b32' }} />
              </div>
            </div>
            <span className="tm-card-label">
              <MonitorIcon size={16} />
              跟随系统
              {theme === 'system' && (
                <span className="tm-check-icon">
                  <CheckIcon size={15} />
                </span>
              )}
            </span>
          </div>

          {/* Light Theme Card */}
          <div 
            className={`tm-card ${theme === 'light' ? 'active' : ''}`}
            onClick={() => handleSelectTheme('light')}
          >
            <div className="tm-preview-box tm-preview-light">
              <div className="tm-preview-inner">
                <div className="tm-preview-line short" />
                <div className="tm-preview-line" />
                <div className="tm-preview-line" style={{ width: '60%' }} />
              </div>
            </div>
            <span className="tm-card-label">
              <SunIcon size={16} />
              浅色模式
              {theme === 'light' && (
                <span className="tm-check-icon">
                  <CheckIcon size={15} />
                </span>
              )}
            </span>
          </div>

          {/* Dark Theme Card */}
          <div 
            className={`tm-card ${theme === 'dark' ? 'active' : ''}`}
            onClick={() => handleSelectTheme('dark')}
          >
            <div className="tm-preview-box tm-preview-dark">
              <div className="tm-preview-inner">
                <div className="tm-preview-line short" />
                <div className="tm-preview-line" />
                <div className="tm-preview-line" style={{ width: '60%' }} />
              </div>
            </div>
            <span className="tm-card-label">
              <MoonIcon size={16} />
              深色模式
              {theme === 'dark' && (
                <span className="tm-check-icon">
                  <CheckIcon size={15} />
                </span>
              )}
            </span>
          </div>

        </div>
      </div>
    </div>
  );
}
