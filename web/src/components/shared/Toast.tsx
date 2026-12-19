import { createContext, useContext, useState, useCallback, type ReactNode } from 'react';
import { CheckCircleIcon, ErrorCircleIcon, InfoIcon } from './Icons';

type ToastType = 'info' | 'success' | 'error';

interface ToastItem {
  id: number;
  text: string;
  type: ToastType;
}

interface ToastCtx {
  showToast: (text: string, type?: ToastType) => void;
}

const ToastContext = createContext<ToastCtx>({ showToast: () => {} });

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<ToastItem[]>([]);

  const showToast = useCallback((text: string, type: ToastType = 'info') => {
    const id = Date.now();
    setToasts(prev => [...prev, { id, text, type }]);
    setTimeout(() => setToasts(prev => prev.filter(t => t.id !== id)), 3000);
  }, []);

  return (
    <ToastContext.Provider value={{ showToast }}>
      {children}
      {toasts.length > 0 && (
        <div className="toast-stack" role="status" aria-live="polite">
          {toasts.map(t => (
            <div key={t.id} className="m3e-snackbar" role="alert" data-m3e-visible="true">
              <span className="m3e-snackbar__icon" aria-hidden="true">
                {t.type === 'success' ? (
                  <CheckCircleIcon size={20} />
                ) : t.type === 'error' ? (
                  <ErrorCircleIcon size={20} />
                ) : (
                  <InfoIcon size={20} />
                )}
              </span>
              <span className="m3e-snackbar__message">{t.text}</span>
            </div>
          ))}
        </div>
      )}
    </ToastContext.Provider>
  );
}

export function useToast() {
  return useContext(ToastContext);
}
