import type { ReactNode } from 'react';

export type BadgeTone = 'blue' | 'green' | 'red' | 'orange' | 'gray' | 'purple' | 'gold';

interface BadgeProps {
  tone?: BadgeTone;
  children: ReactNode;
}

export function Badge({ tone = 'gray', children }: BadgeProps) {
  return <span className={`badge badge-${tone}`}>{children}</span>;
}
