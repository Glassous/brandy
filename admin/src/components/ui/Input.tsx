import type { InputHTMLAttributes, ReactNode } from 'react';

interface InputProps extends InputHTMLAttributes<HTMLInputElement> {
  label?: string;
  error?: string;
  hint?: string;
  /** 显示在输入框左侧的图标 */
  icon?: ReactNode;
}

export function Input({ label, error, hint, icon, id, className = '', ...rest }: InputProps) {
  const inputId = id;
  return (
    <div className={`field${error ? ' field-error' : ''}${className ? ` ${className}` : ''}`}>
      {label && <label className="field-label" htmlFor={inputId}>{label}</label>}
      <div className="field-control">
        {icon != null && <span className="field-icon">{icon}</span>}
        <input id={inputId} className="input" {...rest} />
      </div>
      {hint && !error && <p className="field-hint">{hint}</p>}
      {error && <p className="field-error-text">{error}</p>}
    </div>
  );
}
