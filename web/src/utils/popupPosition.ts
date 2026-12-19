interface Position {
  top: number;
  left: number;
}

interface Size {
  width: number;
  height: number;
}

interface PopupPositionOptions {
  x: number;
  y: number;
  popupSize: Size;
  margin?: number;
}

interface PopoverPositionOptions {
  triggerRect: DOMRect;
  popupSize: Size;
  margin?: number;
  preferredDirection?: 'right' | 'left' | 'auto';
}

export function calculateContextMenuPosition({
  x,
  y,
  popupSize,
  margin = 8
}: PopupPositionOptions): Position {
  const { innerWidth, innerHeight } = window;
  let top = y;
  let left = x;

  if (x + popupSize.width + margin > innerWidth) {
    left = innerWidth - popupSize.width - margin;
  }

  if (y + popupSize.height + margin > innerHeight) {
    top = innerHeight - popupSize.height - margin;
  }

  if (left < margin) {
    left = margin;
  }

  if (top < margin) {
    top = margin;
  }

  return { top, left };
}

export function calculatePopoverPosition({
  triggerRect,
  popupSize,
  margin = 8,
  preferredDirection = 'auto'
}: PopoverPositionOptions): Position {
  const { innerWidth, innerHeight } = window;
  const spaceLeft = triggerRect.left - margin;
  const spaceRight = innerWidth - triggerRect.right - margin;
  const canFitLeft = spaceLeft >= popupSize.width;
  const canFitRight = spaceRight >= popupSize.width;

  let left = margin;
  let top = margin;

  const placeAside = (side: 'left' | 'right') => {
    left = side === 'left'
      ? triggerRect.left - popupSize.width - margin
      : triggerRect.right + margin;
    top = triggerRect.top - margin;
    if (top + popupSize.height + margin > innerHeight) {
      top = triggerRect.bottom - popupSize.height;
    }
    if (top < margin) {
      top = margin;
    }
    if (top + popupSize.height + margin > innerHeight) {
      top = Math.max(margin, innerHeight - popupSize.height - margin);
    }
  };

  if (preferredDirection === 'left' && canFitLeft) {
    placeAside('left');
  } else if (preferredDirection === 'right' && canFitRight) {
    placeAside('right');
  } else if (preferredDirection !== 'auto' && canFitLeft) {
    placeAside('left');
  } else if (preferredDirection !== 'auto' && canFitRight) {
    placeAside('right');
  } else if (canFitRight) {
    placeAside('right');
  } else if (canFitLeft) {
    placeAside('left');
  } else {
    // 两侧空间都不足：在触发器下方/上方展开，并与视口左右边缘夹取对齐
    left = triggerRect.left + triggerRect.width / 2 - popupSize.width / 2;
    if (triggerRect.bottom + popupSize.height + margin <= innerHeight) {
      top = triggerRect.bottom + margin;
    } else {
      top = Math.max(margin, triggerRect.top - popupSize.height - margin);
    }
  }

  left = Math.max(margin, Math.min(left, innerWidth - popupSize.width - margin));
  top = Math.max(margin, Math.min(top, innerHeight - popupSize.height - margin));

  return { top: Math.round(top), left: Math.round(left) };
}
