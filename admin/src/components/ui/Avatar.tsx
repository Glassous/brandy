import { useState } from 'react';
import { nameInitial } from '../../utils/format';

interface AvatarProps {
  src?: string;
  name?: string;
  size?: number;
}

export function Avatar({ src, name, size = 36 }: AvatarProps) {
  const [failed, setFailed] = useState(false);
  const showImg = !!src && !failed;

  return (
    <span
      className="avatar"
      style={{ width: size, height: size, fontSize: Math.round(size * 0.42) }}
    >
      {showImg ? (
        <img src={src} alt={name ?? ''} onError={() => setFailed(true)} referrerPolicy="no-referrer" />
      ) : (
        <span>{nameInitial(name)}</span>
      )}
    </span>
  );
}
