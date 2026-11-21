import { useEffect, useRef, useState } from 'react';
import { useNavigate, useLocation, Outlet } from 'react-router-dom';
import gsap from 'gsap';
import { useApp } from '../../contexts/AppContext';

// Import all main tab pages
import { ChatPage } from '../../pages/ChatPage';
import { ContactsPage } from '../../pages/ContactsPage';
import { DiskPage } from '../../pages/DiskPage';
import { ProfilePage } from '../../pages/ProfilePage';

const TABS = ['/chat', '/contacts', '/disk', '/profile'];

export function SwipeNavigator() {
  const navigate = useNavigate();
  const location = useLocation();
  const { activeChatFriendId } = useApp();
  
  const trackRef = useRef<HTMLDivElement>(null);
  const viewportRef = useRef<HTMLDivElement>(null);
  
  // Touch tracking state (refs for performance, no re-renders during swipe)
  const touchState = useRef({
    startX: 0,
    startY: 0,
    currentX: 0,
    startTime: 0,
    isDragging: false,
    isHorizontal: false,
    startIndex: 0
  });

  // Calculate current main tab index
  let currentIndex = TABS.findIndex(path => location.pathname === path);
  // Contacts can have /contacts or /add-friend, but /add-friend is a sub-page?
  // Let's just strictly match the TABS prefix for the main tabs.
  if (currentIndex === -1) {
    currentIndex = TABS.findIndex(path => location.pathname.startsWith(path) && path !== '/profile' && path !== '/chat');
    // For profile and chat we need exact match or specific handle
    if (currentIndex === -1) {
       if (location.pathname === '/profile') currentIndex = 3;
       if (location.pathname === '/chat') currentIndex = 0;
    }
  }
  const safeIndex = currentIndex >= 0 ? currentIndex : 0;

  // Sync track position when location changes (e.g., via bottom nav click)
  useEffect(() => {
    if (!touchState.current.isDragging && trackRef.current) {
      gsap.to(trackRef.current, {
        x: -safeIndex * window.innerWidth,
        xPercent: 0,
        duration: 0.35,
        ease: "power3.out"
      });
    }
  }, [safeIndex]);

  const handleTouchStart = (e: React.TouchEvent) => {
    // Disable swipe if inside a chat room
    if (activeChatFriendId) return;
    
    // Disable if not on a main tab (e.g., sub pages like /profile/account)
    if (currentIndex === -1) return;

    // Check if we are touching a horizontally scrollable element (like a code block or message container)
    let el = e.target as HTMLElement | null;
    let isInsideScrollable = false;
    while (el && el !== viewportRef.current) {
      if (el.scrollWidth > el.clientWidth && window.getComputedStyle(el).overflowX !== 'hidden') {
         isInsideScrollable = true;
         break;
      }
      el = el.parentElement;
    }
    if (isInsideScrollable) return;

    const touch = e.touches[0];
    touchState.current = {
      ...touchState.current,
      startX: touch.clientX,
      startY: touch.clientY,
      currentX: touch.clientX,
      startTime: Date.now(),
      isDragging: true,
      isHorizontal: false,
      startIndex: safeIndex
    };
    
    // Kill any active GSAP animations on the track
    if (trackRef.current) {
      gsap.killTweensOf(trackRef.current);
    }
  };

  const handleTouchMove = (e: React.TouchEvent) => {
    if (!touchState.current.isDragging || !trackRef.current) return;

    const touch = e.touches[0];
    const deltaX = touch.clientX - touchState.current.startX;
    const deltaY = touch.clientY - touchState.current.startY;

    // If we haven't locked in a direction yet, check if it's horizontal
    if (!touchState.current.isHorizontal) {
      if (Math.abs(deltaX) > 5 && Math.abs(deltaX) > Math.abs(deltaY)) {
        touchState.current.isHorizontal = true;
      } else if (Math.abs(deltaY) > 5) {
        // Vertical scroll, cancel swipe
        touchState.current.isDragging = false;
        return;
      }
    }

    if (touchState.current.isHorizontal) {
      // Prevent default scrolling
      if (e.cancelable) e.preventDefault();
      
      touchState.current.currentX = touch.clientX;
      let targetX = -touchState.current.startIndex * window.innerWidth + deltaX;

      // Apply rubber band effect if trying to swipe past edges
      if (touchState.current.startIndex === 0 && deltaX > 0) {
        targetX = deltaX * 0.3;
      } else if (touchState.current.startIndex === TABS.length - 1 && deltaX < 0) {
        targetX = -touchState.current.startIndex * window.innerWidth + deltaX * 0.3;
      }

      gsap.set(trackRef.current, { x: targetX });
    }
  };

  const handleTouchEnd = () => {
    if (!touchState.current.isDragging || !touchState.current.isHorizontal) {
      touchState.current.isDragging = false;
      return;
    }

    touchState.current.isDragging = false;
    if (!trackRef.current) return;

    const deltaX = touchState.current.currentX - touchState.current.startX;
    const duration = Date.now() - touchState.current.startTime;
    const velocity = deltaX / duration;
    
    let targetIndex = touchState.current.startIndex;
    const thresholdX = window.innerWidth * 0.25;
    const velocityThreshold = 0.4;

    if (deltaX < -thresholdX || velocity < -velocityThreshold) {
      targetIndex = Math.min(targetIndex + 1, TABS.length - 1);
    } else if (deltaX > thresholdX || velocity > velocityThreshold) {
      targetIndex = Math.max(targetIndex - 1, 0);
    }

    // Animate to the resolved index
    gsap.to(trackRef.current, {
      x: -targetIndex * window.innerWidth,
      duration: 0.35,
      ease: "power4.out",
      onComplete: () => {
        if (targetIndex !== touchState.current.startIndex) {
          navigate(TABS[targetIndex]);
        }
      }
    });
  };

  // Check window size
  const [isMobileView, setIsMobileView] = useState(window.innerWidth <= 768);

  useEffect(() => {
    const handleResize = () => setIsMobileView(window.innerWidth <= 768);
    window.addEventListener('resize', handleResize);
    return () => window.removeEventListener('resize', handleResize);
  }, []);

  // If not mobile OR inside a specific sub-page that isn't a main tab
  if (!isMobileView || currentIndex === -1) {
    return <Outlet />;
  }

  // Pre-calculate initial transform in pixels (GSAP parses vw poorly and can
  // mis-position the track for tabs past the first one).
  const initialTransform = `translate3d(${-safeIndex * window.innerWidth}px, 0, 0)`;

  return (
    <div 
      className="swipe-viewport" 
      ref={viewportRef}
      onTouchStart={handleTouchStart}
      onTouchMove={handleTouchMove}
      onTouchEnd={handleTouchEnd}
      onTouchCancel={handleTouchEnd}
    >
      <div className="swipe-track" ref={trackRef} style={{ transform: initialTransform }}>
        <div className="swipe-page">
          <ChatPage />
        </div>
        <div className="swipe-page">
          <ContactsPage />
        </div>
        <div className="swipe-page">
          <DiskPage />
        </div>
        <div className="swipe-page">
          <ProfilePage />
        </div>
      </div>
    </div>
  );
}
