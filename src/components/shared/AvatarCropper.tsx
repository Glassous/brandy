import { useState, useRef, useEffect } from 'react';
import { AnimatedPortal } from './AnimatedPortal';

interface AvatarCropperProps {
  isOpen: boolean;
  imageSrc: string;
  onCrop: (blob: Blob) => void;
  onClose: () => void;
}

export function AvatarCropper({ isOpen, imageSrc, onCrop, onClose }: AvatarCropperProps) {
  const [zoom, setZoom] = useState(1);
  const [offset, setOffset] = useState({ x: 0, y: 0 });
  const [isDragging, setIsDragging] = useState(false);
  const [imageStyle, setImageStyle] = useState<React.CSSProperties>({});
  
  const dragStart = useRef({ x: 0, y: 0 });
  const imgRef = useRef<HTMLImageElement>(null);
  const cropBoxRef = useRef<HTMLDivElement>(null);

  // Reset states when image changes
  useEffect(() => {
    setZoom(1);
    setOffset({ x: 0, y: 0 });
  }, [imageSrc]);

  // Handle image load to determine size orientation
  const handleImageLoad = () => {
    const img = imgRef.current;
    if (!img) return;
    const ar = img.naturalWidth / img.naturalHeight;
    if (ar > 1) {
      // Wide image -> fit height, let width overflow
      setImageStyle({
        height: '100%',
        width: 'auto',
        maxHeight: 'none',
        maxWidth: 'none',
      });
    } else {
      // Tall or square image -> fit width, let height overflow
      setImageStyle({
        width: '100%',
        height: 'auto',
        maxHeight: 'none',
        maxWidth: 'none',
      });
    }
  };

  // Mouse drag handlers
  const handleMouseDown = (e: React.MouseEvent) => {
    e.preventDefault();
    setIsDragging(true);
    dragStart.current = { x: e.clientX - offset.x, y: e.clientY - offset.y };
  };

  const handleMouseMove = (e: React.MouseEvent) => {
    if (!isDragging) return;
    setOffset({
      x: e.clientX - dragStart.current.x,
      y: e.clientY - dragStart.current.y,
    });
  };

  const handleMouseUp = () => {
    setIsDragging(false);
  };

  // Touch drag handlers
  const handleTouchStart = (e: React.TouchEvent) => {
    if (e.touches.length === 1) {
      setIsDragging(true);
      const touch = e.touches[0];
      dragStart.current = { x: touch.clientX - offset.x, y: touch.clientY - offset.y };
    }
  };

  const handleTouchMove = (e: React.TouchEvent) => {
    if (!isDragging || e.touches.length !== 1) return;
    const touch = e.touches[0];
    setOffset({
      x: touch.clientX - dragStart.current.x,
      y: touch.clientY - dragStart.current.y,
    });
  };

  // Wheel zoom handler
  const handleWheel = (e: React.WheelEvent) => {
    const zoomStep = 0.1;
    const nextZoom = Math.min(Math.max(zoom - e.deltaY * zoomStep * 0.002, 1), 4);
    setZoom(nextZoom);
  };

  // Canvas drawing and cropping
  const handleSave = () => {
    const img = imgRef.current;
    const box = cropBoxRef.current;
    if (!img || !box) return;

    const canvas = document.createElement('canvas');
    // Save at 256x256 for a perfect square high-res avatar
    canvas.width = 256;
    canvas.height = 256;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const boxRect = box.getBoundingClientRect();
    const imgRect = img.getBoundingClientRect();

    // Math to get source rectangle from original image
    const scaleX = img.naturalWidth / imgRect.width;
    const scaleY = img.naturalHeight / imgRect.height;

    const sx = (boxRect.left - imgRect.left) * scaleX;
    const sy = (boxRect.top - imgRect.top) * scaleY;
    const sWidth = boxRect.width * scaleX;
    const sHeight = boxRect.height * scaleY;

    // Draw to canvas and output blob
    ctx.drawImage(img, sx, sy, sWidth, sHeight, 0, 0, 256, 256);

    canvas.toBlob((blob) => {
      if (blob) {
        onCrop(blob);
      }
    }, 'image/jpeg', 0.9);
  };

  return (
    <AnimatedPortal isOpen={isOpen}>
    <div className="crop-modal-overlay">
      <style>{`
        .crop-modal-overlay {
          position: fixed;
          top: 0;
          left: 0;
          right: 0;
          bottom: 0;
          background: color-mix(in srgb, var(--md-sys-color-scrim) 62%, transparent);
          z-index: 1000;
          display: flex;
          align-items: center;
          justify-content: center;
          backdrop-filter: blur(6px);
        }
        .crop-modal-card {
          background: var(--md-sys-color-surface-container-high);
          border: none;
          border-radius: var(--md-sys-shape-corner-extra-large);
          width: 340px;
          max-width: calc(100vw - 40px);
          padding: 24px;
          display: flex;
          flex-direction: column;
          gap: 20px;
          align-items: center;
          box-shadow: var(--md-sys-elevation-3);
          animation: cropScaleUp var(--md-sys-motion-duration-medium2)
            var(--md-sys-motion-easing-expressive-spatial);
        }
        @keyframes cropScaleUp {
          from { transform: scale(0.94); opacity: 0; }
          to { transform: scale(1); opacity: 1; }
        }
        .crop-title {
          font: var(--md-sys-typescale-title-large);
          color: var(--md-sys-color-on-surface);
          margin: 0;
        }
        .crop-box-container {
          width: 260px;
          height: 260px;
          position: relative;
          overflow: hidden;
          background: #0a0e13;
          border-radius: var(--md-sys-shape-corner-medium);
          border: 1px solid var(--md-sys-color-outline-variant);
          cursor: move;
        }
        .crop-image {
          position: absolute;
          top: 0;
          left: 0;
          pointer-events: none;
          transform-origin: center center;
        }
        .crop-mask-circle {
          position: absolute;
          top: 0;
          left: 0;
          width: 100%;
          height: 100%;
          border-radius: 50%;
          box-shadow: 0 0 0 9999px rgba(0, 0, 0, 0.55);
          border: 2px solid var(--md-sys-color-primary);
          pointer-events: none;
          box-sizing: border-box;
        }
        .crop-slider-container {
          width: 100%;
          display: flex;
          align-items: center;
          gap: 12px;
          color: var(--md-sys-color-on-surface-variant);
          font: var(--md-sys-typescale-label-large);
        }
        .crop-slider {
          flex: 1;
          accent-color: var(--md-sys-color-primary);
          height: 4px;
          border-radius: var(--md-sys-shape-corner-full);
          background: var(--md-sys-color-surface-container-highest);
          outline: none;
        }
        .crop-actions {
          display: flex;
          width: 100%;
          gap: 8px;
        }
        .crop-btn {
          flex: 1;
          min-height: 44px;
          padding: 10px;
          font: var(--md-sys-typescale-label-large);
          border-radius: var(--md-sys-shape-corner-full);
          cursor: pointer;
          transition: background-color var(--md-sys-motion-effects),
            transform var(--md-sys-motion-duration-short3)
              var(--md-sys-motion-easing-expressive-spatial-fast);
        }
        .crop-btn:active {
          transform: scale(0.97);
        }
        .crop-btn-cancel {
          background: transparent;
          color: var(--md-sys-color-primary);
          border: 1px solid var(--md-sys-color-outline);
        }
        .crop-btn-cancel:hover {
          background: color-mix(in srgb, var(--md-sys-color-primary) 8%, transparent);
        }
        .crop-btn-save {
          background: var(--md-sys-color-primary);
          color: var(--md-sys-color-on-primary);
          border: none;
        }
        .crop-btn-save:hover {
          background: color-mix(in srgb, var(--md-sys-color-primary) 90%,
            var(--md-sys-color-on-primary));
        }
      `}</style>
      
      <div className="crop-modal-card">
        <h3 className="crop-title">编辑头像</h3>
        
        <div 
          ref={cropBoxRef}
          className="crop-box-container"
          onMouseDown={handleMouseDown}
          onMouseMove={handleMouseMove}
          onMouseUp={handleMouseUp}
          onMouseLeave={handleMouseUp}
          onTouchStart={handleTouchStart}
          onTouchMove={handleTouchMove}
          onTouchEnd={handleMouseUp}
          onWheel={handleWheel}
        >
          <img
            ref={imgRef}
            src={imageSrc}
            alt="To crop"
            onLoad={handleImageLoad}
            className="crop-image"
            style={{
              ...imageStyle,
              transform: `translate(${offset.x}px, ${offset.y}px) scale(${zoom})`,
            }}
          />
          <div className="crop-mask-circle" />
        </div>

        <div className="crop-slider-container">
          <span>A-</span>
          <input
            type="range"
            min="1"
            max="4"
            step="0.01"
            value={zoom}
            onChange={(e) => setZoom(parseFloat(e.target.value))}
            className="crop-slider"
          />
          <span>A+</span>
        </div>

        <div className="crop-actions">
          <button onClick={onClose} className="crop-btn crop-btn-cancel">
            取消
          </button>
          <button onClick={handleSave} className="crop-btn crop-btn-save">
            保存头像
          </button>
        </div>
      </div>
    </div>
    </AnimatedPortal>
  );
}
