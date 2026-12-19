import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Portal } from './Portal';

export interface ConfirmDialogOptions {
  title?: string;
  message: ReactNode;
  confirmText?: string;
  cancelText?: string;
  danger?: boolean;
}

export interface PromptDialogOptions {
  title?: string;
  message?: ReactNode;
  defaultValue?: string;
  placeholder?: string;
  confirmText?: string;
  cancelText?: string;
  maxLength?: number;
}

type DialogRequest =
  | { kind: 'confirm'; options: ConfirmDialogOptions; resolve: (value: boolean) => void }
  | { kind: 'prompt'; options: PromptDialogOptions; resolve: (value: string | null) => void };

const queue: DialogRequest[] = [];
const listeners = new Set<() => void>();

function emit() {
  listeners.forEach(fn => fn());
}

export function confirmDialog(options: ConfirmDialogOptions | string): Promise<boolean> {
  const opts: ConfirmDialogOptions = typeof options === 'string' ? { message: options } : options;
  return new Promise(resolve => {
    queue.push({ kind: 'confirm', options: opts, resolve });
    emit();
  });
}

export function promptDialog(options: PromptDialogOptions | string): Promise<string | null> {
  const opts: PromptDialogOptions = typeof options === 'string' ? { title: options } : options;
  return new Promise(resolve => {
    queue.push({ kind: 'prompt', options: opts, resolve });
    emit();
  });
}

export function DialogHost() {
  const [request, setRequest] = useState<DialogRequest | null>(() => queue[0] ?? null);
  const [value, setValue] = useState('');
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const sync = () => {
      const top = queue[0] ?? null;
      setRequest(top);
      if (top?.kind === 'prompt') setValue(top.options.defaultValue ?? '');
    };
    listeners.add(sync);
    return () => {
      listeners.delete(sync);
    };
  }, []);

  useEffect(() => {
    if (request?.kind === 'prompt') {
      const top = request;
      setValue(top.options.defaultValue ?? '');
      requestAnimationFrame(() => inputRef.current?.focus());
    }
  }, [request]);

  const finish = (result: boolean | string | null) => {
    const current = queue.shift();
    if (!current) return;
    if (current.kind === 'confirm') {
      current.resolve(Boolean(result));
    } else {
      current.resolve(typeof result === 'string' ? result : null);
    }
    const next = queue[0] ?? null;
    setRequest(next);
    if (next?.kind === 'prompt') setValue(next.options.defaultValue ?? '');
  };

  useEffect(() => {
    if (!request) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        finish(request.kind === 'confirm' ? false : null);
      } else if (e.key === 'Enter' && request.kind === 'confirm') {
        e.preventDefault();
        finish(true);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [request]);

  if (!request) return null;

  const isConfirm = request.kind === 'confirm';
  const title = request.options.title || (isConfirm ? '请确认' : '请输入');
  const isDanger = request.kind === 'confirm' && !!request.options.danger;

  return (
    <Portal>
      <div
        className="confirm-dialog-overlay"
        onMouseDown={e => {
          if (e.target === e.currentTarget) finish(isConfirm ? false : null);
        }}
      >
        <form
          className="confirm-dialog"
          role="dialog"
          aria-modal="true"
          aria-label={title}
          onSubmit={e => {
            e.preventDefault();
            finish(isConfirm ? true : value);
          }}
        >
          <div className="confirm-dialog__title">{title}</div>
          <div className="confirm-dialog__body">
            {request.options.message != null && (
              <div className="confirm-dialog__message">{request.options.message}</div>
            )}
            {request.kind === 'prompt' && (
              <input
                ref={inputRef}
                className="confirm-dialog__input"
                value={value}
                onChange={e => setValue(e.target.value)}
                placeholder={request.options.placeholder}
                maxLength={request.options.maxLength}
              />
            )}
          </div>
          <div className="confirm-dialog__actions">
            <button
              type="button"
              className="m3e-btn m3e-btn--text m3e-btn--sm"
              onClick={() => finish(isConfirm ? false : null)}
            >
              {request.options.cancelText || '取消'}
            </button>
            <button
              type="submit"
              className={`m3e-btn m3e-btn--filled m3e-btn--sm ${isDanger ? 'm3e-btn--error' : ''}`}
            >
              {request.options.confirmText || '确定'}
            </button>
          </div>
        </form>
      </div>
    </Portal>
  );
}
