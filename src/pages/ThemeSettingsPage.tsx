import { useTheme } from '../contexts/ThemeContext';
import { Link } from 'react-router-dom';
import { SunIcon, MoonIcon, MonitorIcon, CheckIcon } from '../components/shared/Icons';

export function ThemeSettingsPage() {
  const { theme, setTheme } = useTheme();

  const handleSelectTheme = (selected: 'light' | 'dark' | 'system') => {
    setTheme(selected);
  };

  return (
    <div style={{ height: '100%', display: 'flex', flexDirection: 'column', background: 'var(--bg)' }}>
      <style>{`
        .tm-header {
          display: flex;
          align-items: center;
          height: 56px;
          padding: 0 12px;
          border-bottom: 1px solid var(--md-sys-color-outline-variant);
          gap: 8px;
          flex-shrink: 0;
          background: var(--md-sys-color-surface);
        }
        .tm-back-btn {
          background: none;
          color: var(--md-sys-color-on-surface);
          padding: 8px;
          display: flex;
          align-items: center;
          border-radius: var(--md-sys-shape-corner-full);
          transition: background-color var(--md-sys-motion-effects);
        }
        .tm-back-btn:hover {
          background: color-mix(in srgb, var(--md-sys-color-on-surface) 8%, transparent);
        }
        .tm-header-title {
          font: var(--md-sys-typescale-title-medium);
        }
        .tm-content {
          flex: 1;
          padding: 24px 16px;
          display: flex;
          flex-direction: column;
          gap: 20px;
          max-width: 640px;
          width: 100%;
          margin: 0 auto;
          overflow-y: auto;
        }
        .tm-title {
          font: var(--md-sys-typescale-label-large);
          color: var(--md-sys-color-on-surface-variant);
          letter-spacing: 0.5px;
          padding: 0 4px;
        }
        .tm-cards-container {
          display: flex;
          gap: 16px;
          width: 100%;
        }
        @media (max-width: 480px) {
          .tm-cards-container {
            flex-direction: column;
            gap: 12px;
          }
        }
        /* M3E selectable card */
        .tm-card {
          flex: 1;
          border: 1px solid var(--md-sys-color-outline-variant);
          border-radius: var(--md-sys-shape-corner-extra-large);
          padding: 16px;
          display: flex;
          flex-direction: column;
          align-items: center;
          gap: 16px;
          cursor: pointer;
          background: var(--md-sys-color-surface-container-low);
          transition: border-color var(--md-sys-motion-effects),
            background-color var(--md-sys-motion-effects),
            box-shadow var(--md-sys-motion-effects),
            transform var(--md-sys-motion-duration-short3)
              var(--md-sys-motion-easing-expressive-spatial-fast);
          user-select: none;
        }
        .tm-card:hover {
          box-shadow: var(--md-sys-elevation-1);
          border-color: var(--md-sys-color-outline);
        }
        .tm-card:active {
          transform: scale(0.97);
        }
        .tm-card.active {
          border-color: var(--md-sys-color-primary);
          box-shadow: inset 0 0 0 1px var(--md-sys-color-primary);
          background: color-mix(in srgb, var(--md-sys-color-primary-container) 40%,
            var(--md-sys-color-surface-container-low));
        }
        .tm-preview-box {
          width: 100%;
          height: 96px;
          border-radius: var(--md-sys-shape-corner-medium);
          border: 1px solid var(--md-sys-color-outline-variant);
          position: relative;
          overflow: hidden;
        }
        .tm-preview-light {
          background: #f8f9ff;
        }
        .tm-preview-dark {
          background: #0f141a;
        }
        .tm-preview-system {
          background: linear-gradient(120deg, #f8f9ff 50%, #0f141a 50%);
        }
        .tm-preview-inner {
          position: absolute;
          top: 12px;
          left: 12px;
          right: 12px;
          bottom: 12px;
          display: flex;
          flex-direction: column;
          gap: 8px;
        }
        .tm-preview-line {
          height: 8px;
          border-radius: var(--md-sys-shape-corner-full);
          width: 80%;
        }
        .tm-preview-light .tm-preview-line {
          background: #d8dae0;
        }
        .tm-preview-dark .tm-preview-line {
          background: #262b32;
        }
        .tm-preview-light .tm-preview-line.short {
          background: #0061a4;
          width: 40%;
        }
        .tm-preview-dark .tm-preview-line.short {
          background: #9fcaff;
          width: 40%;
        }
        .tm-card-label {
          font: var(--md-sys-typescale-title-small);
          color: var(--md-sys-color-on-surface);
          display: flex;
          align-items: center;
          gap: 8px;
        }
        .tm-check-icon {
          color: var(--md-sys-color-primary);
          display: flex;
          animation: md-scale-in var(--md-sys-motion-duration-medium2)
            var(--md-sys-motion-easing-expressive-spatial);
        }
      `}</style>

      {/* Header */}
      <div className="tm-header">
        <Link to="/profile" className="tm-back-btn" title="返回设置">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
            <line x1="19" y1="12" x2="5" y2="12" />
            <polyline points="12 19 5 12 12 5" />
          </svg>
        </Link>
        <span className="tm-header-title">主题设置</span>
      </div>

      {/* Content */}
      <div className="tm-content">
        <h2 className="tm-title">选择外观</h2>
        <div className="tm-cards-container">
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
        </div>
      </div>
    </div>
  );
}
