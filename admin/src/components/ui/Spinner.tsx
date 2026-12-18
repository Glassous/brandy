interface SpinnerProps {
  size?: number;
  className?: string;
}

export function Spinner({ size = 32, className = '' }: SpinnerProps) {
  return (
    <span
      className={`spinner${className ? ` ${className}` : ''}`}
      style={{ width: size, height: size }}
      aria-label="加载中"
    />
  );
}
