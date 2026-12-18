import { AlertTriangle } from 'lucide-react';
import { Modal } from './Modal';
import { Button } from './Button';

interface ConfirmDialogProps {
  open: boolean;
  title: string;
  message: string;
  confirmText?: string;
  danger?: boolean;
  loading?: boolean;
  onConfirm: () => void;
  onCancel: () => void;
}

export function ConfirmDialog({
  open,
  title,
  message,
  confirmText = '确认',
  danger = false,
  loading = false,
  onConfirm,
  onCancel,
}: ConfirmDialogProps) {
  return (
    <Modal open={open} title={title} onClose={loading ? () => undefined : onCancel} width={420}>
      <div className="confirm-body">
        <span className={`confirm-icon${danger ? ' danger' : ''}`}>
          <AlertTriangle size={22} />
        </span>
        <p className="confirm-message">{message}</p>
      </div>
      <div className="confirm-actions">
        <Button variant="secondary" onClick={onCancel} disabled={loading}>
          取消
        </Button>
        <Button variant={danger ? 'danger' : 'primary'} onClick={onConfirm} loading={loading}>
          {confirmText}
        </Button>
      </div>
    </Modal>
  );
}
