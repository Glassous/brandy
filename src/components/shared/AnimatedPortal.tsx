import React, { useEffect, useState } from 'react';
import { createPortal } from 'react-dom';

interface AnimatedPortalProps {
  isOpen: boolean;
  children: React.ReactNode;
}

export function AnimatedPortal({ isOpen, children }: AnimatedPortalProps) {
  const [mounted, setMounted] = useState(false);
  const [shouldRender, setShouldRender] = useState(isOpen);
  const [isClosing, setIsClosing] = useState(false);

  useEffect(() => {
    setMounted(true);
    return () => setMounted(false);
  }, []);

  useEffect(() => {
    if (isOpen) {
      setShouldRender(true);
      setIsClosing(false);
    } else if (shouldRender) {
      setIsClosing(true);
      const timer = setTimeout(() => {
        setShouldRender(false);
        setIsClosing(false);
      }, 250); // Matches CSS transition duration
      return () => clearTimeout(timer);
    }
  }, [isOpen, shouldRender]);

  if (!mounted || !shouldRender) return null;

  // We clone the first child to add the "is-closing" class
  const childrenWithClosingClass = React.Children.map(children, child => {
    if (React.isValidElement(child)) {
      return React.cloneElement(child, {
        // @ts-ignore
        className: `${child.props.className || ''} ${isClosing ? 'is-closing' : ''}`
      });
    }
    return child;
  });

  return createPortal(childrenWithClosingClass, document.body);
}
