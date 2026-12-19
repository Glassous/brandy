import { useEffect, useRef } from 'react';
import { useApp } from '../contexts/AppContext';
import { API_BASE } from '../config';
import html from '../../../desktop/transfer/index.html?raw';
import hash from '../../../desktop/transfer/sha256.js?raw';
import store from '../../../desktop/transfer/store.js?raw';
import engine from '../../../desktop/transfer/app.js?raw';
import channel from '../../../desktop/transfer/channel.js?raw';
import views from '../../../desktop/transfer/views.js?raw';

const page = [hash, store, channel, views, engine].reduce(
  (doc, src) => doc.replace(/<script src="[^"]+"><\/script>/, () => '<script>' + src + '</script>'),
  html,
);

interface TransferWindow extends Window {
  launchTransfer?: (options: object) => void;
}

export function TransferHost({
  visible,
  onPending,
}: {
  visible: boolean;
  onPending: (count: number) => void;
}) {
  const { user, token } = useApp();
  const frame = useRef<HTMLIFrameElement>(null);
  useEffect(() => {
    const message = (event: MessageEvent) => {
      if (event.source === frame.current?.contentWindow && Number.isInteger(event.data?.brandyTransfer))
        onPending(event.data.brandyTransfer);
    };
    const sync = () =>
      frame.current?.contentDocument?.documentElement.classList.toggle(
        'dark',
        document.documentElement.dataset.theme === 'dark',
      );
    const observer = new MutationObserver(sync);
    observer.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme'] });
    window.addEventListener('message', message);
    return () => {
      observer.disconnect();
      window.removeEventListener('message', message);
    };
  }, [onPending]);

  if (!user || !token) return null;
  return (
    <iframe
      ref={frame}
      key={user.id}
      title="文件传输"
      srcDoc={page}
      style={{ width: '100%', height: '100%', display: visible ? 'block' : 'none', border: 0 }}
      onLoad={() => {
        const win = frame.current?.contentWindow as TransferWindow | null;
        win?.launchTransfer?.({
          account: user.id,
          token,
          base: API_BASE || location.origin,
          dark: document.documentElement.dataset.theme === 'dark',
        });
      }}
    />
  );
}
