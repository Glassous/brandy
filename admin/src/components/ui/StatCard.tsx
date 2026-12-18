import type { ReactNode } from 'react';

export type StatTone = 'blue' | 'green' | 'purple' | 'orange' | 'red' | 'cyan';

interface StatCardProps {
  label: string;
  value: string;
  sub?: string;
  icon: ReactNode;
  tone?: StatTone;
}

export function StatCard({ label, value, sub, icon, tone = 'blue' }: StatCardProps) {
  return (
    <div className="stat-card">
      <span className={`stat-icon stat-${tone}`}>{icon}</span>
      <div className="stat-info">
        <p className="stat-label">{label}</p>
        <p className="stat-value">{value}</p>
        {sub && <p className="stat-sub">{sub}</p>}
      </div>
    </div>
  );
}
