import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { initM3E } from '@gles/m3e';
import './styles/layers.css';
import '@gles/m3e/style.css';
import './index.css';
import './styles/m3e-bridge.css';
import './styles/app-shell.css';
import App from './App';
import { initFlagEmoji } from './utils/flagEmoji';

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);

// 初始化 M3E 行为（幂等），并在 React 动态渲染后自动补挂
let scheduled = false;
const scheduleInit = () => {
  if (scheduled) return;
  scheduled = true;
  requestAnimationFrame(() => {
    scheduled = false;
    initM3E();
  });
};
scheduleInit();
new MutationObserver(scheduleInit).observe(document.body, {
  childList: true,
  subtree: true,
});

// Render flag emoji as SVG images on systems without flag emoji fonts
initFlagEmoji();
