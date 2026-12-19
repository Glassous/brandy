import React from 'react';
import { Crown } from 'lucide-react';

interface VipBadgeProps {
  /** 永久 VIP / 限时 VIP / 已过期 */
  state?: 'permanent' | 'active' | 'expired';
  size?: 'sm' | 'md';
  /** 显示到期日 */
  expiresAt?: string | null;
  className?: string;
}

/**
 * VIP 徽章，支持永久、活跃、已过期三种状态
 */
export const VipBadge: React.FC<VipBadgeProps> = ({
  state = 'active',
  size = 'sm',
  expiresAt,
  className,
}) => {
  const label = state === 'permanent' ? '永久VIP' : state === 'expired' ? 'VIP已过期' : 'VIP';
  return (
    <span
      className={`vip-badge vip-badge-${state} vip-badge-${size} ${className ? ' ' + className : ''}`}
      title={
        state === 'active' && expiresAt
          ? `VIP 至 ${new Date(expiresAt).toLocaleDateString()}`
          : state === 'permanent'
          ? '永久VIP'
          : 'VIP已过期'
      }
    >
      <Crown size={size === 'sm' ? 12 : 14} />
      <span>{label}</span>
    </span>
  );
};

export default VipBadge;
