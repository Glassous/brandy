import { useState, useEffect } from 'react';
import { Avatar } from '../shared/Avatar';
import type { ChatSession } from '../../contexts/AppContext';
import { PinIcon, CloseIcon } from '../shared/Icons';
import { calculateContextMenuPosition } from '../../utils/popupPosition';

interface ChatListProps {
  chats: ChatSession[];
  remarks: Record<string, string>;
  pinnedChats: string[];
  onSelectFriend: (id: string) => void;
  onHideChat?: (id: string) => void;
  onTogglePin?: (id: string) => void;
  activeFriendId?: string | null;
  onAvatarClick?: (chat: ChatSession) => void;
}

function formatTime(ts: string) {
  if (!ts) return '';
  const d = new Date(ts);
  const now = new Date();
  
  const isToday = d.toDateString() === now.toDateString();
  
  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  const isYesterday = d.toDateString() === yesterday.toDateString();
  
  if (isToday) {
    return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
  } else if (isYesterday) {
    return '昨天';
  } else if (d.getFullYear() === now.getFullYear()) {
    return `${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  } else {
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  }
}

function formatLastMessage(msg: string) {
  if (!msg) return '—';
  if (msg.startsWith('{')) {
    try {
      const parsed = JSON.parse(msg);
      if (parsed) {
        if (parsed.type === 'chat_file') {
          switch (parsed.file_type) {
            case 'image': return '[图片]';
            case 'video': return '[视频]';
            case 'audio': return '[音频]';
            default: return '[文件]';
          }
        }
        if (parsed.type === 'file_share') {
          return '[文件]';
        }
        if (parsed.type === 'sticker') {
          return '[表情]';
        }
        return '[消息]';
      }
    } catch {
      return '[消息]';
    }
  }
  return msg;
}

export function ChatList({
  chats,
  remarks,
  pinnedChats,
  onSelectFriend,
  onHideChat,
  onTogglePin,
  activeFriendId,
  onAvatarClick
}: ChatListProps) {
  const [contextMenu, setContextMenu] = useState<{ friendId: string; x: number; y: number } | null>(null);

  useEffect(() => {
    const handleClick = () => setContextMenu(null);
    document.addEventListener('click', handleClick);
    return () => document.removeEventListener('click', handleClick);
  }, []);

  const handleContextMenu = (e: React.MouseEvent, friendId: string) => {
    e.preventDefault();
    const pos = calculateContextMenuPosition({
      x: e.clientX,
      y: e.clientY,
      popupSize: { width: 200, height: 80 }
    });
    setContextMenu({ friendId, x: pos.left, y: pos.top });
  };

  // Sort pinned chats first, then sort by last message time
  const sorted = [...chats].sort((a, b) => {
    const aId = a.is_group ? a.group_id! : a.friend_id!;
    const bId = b.is_group ? b.group_id! : b.friend_id!;
    const aPinned = pinnedChats.includes(aId);
    const bPinned = pinnedChats.includes(bId);
    if (aPinned && !bPinned) return -1;
    if (!aPinned && bPinned) return 1;
    return new Date(b.last_msg_time).getTime() - new Date(a.last_msg_time).getTime();
  });

  return (
    <div style={{ height: '100%', display: 'flex', flexDirection: 'column' }}>
      <style>{`
        .chat-avatar-clickable {
          cursor: pointer;
          transition: transform 0.2s cubic-bezier(0.175, 0.885, 0.32, 1.275);
          position: relative;
          z-index: 5;
        }
        .chat-avatar-clickable:hover {
          transform: scale(1.08);
        }
        .chat-avatar-clickable:active {
          transform: scale(0.95);
        }
        .chat-item {
          display: flex;
          align-items: center;
          gap: 12px;
          min-height: 72px;
          padding: 10px 12px;
          margin: 2px 8px;
          cursor: pointer;
          border-radius: var(--md-sys-shape-corner-large);
          transition: background-color var(--md-sys-motion-duration-short3)
              var(--md-sys-motion-easing-standard),
            transform var(--md-sys-motion-duration-short3)
              var(--md-sys-motion-easing-expressive-spatial-fast);
          position: relative;
        }
        .chat-item:hover {
          background: color-mix(in srgb, var(--md-sys-color-on-surface) 6%, transparent);
        }
        .chat-item:active { transform: scale(0.99); }
        .chat-item.active {
          background: var(--md-sys-color-secondary-container);
        }
        .chat-item.active .chat-name,
        .chat-item.active .chat-preview,
        .chat-item.active .chat-time {
          color: var(--md-sys-color-on-secondary-container);
        }
        .chat-item.active .chat-preview,
        .chat-item.active .chat-time { opacity: 0.8; }
        .chat-info {
          flex: 1;
          min-width: 0;
          overflow: hidden;
          display: flex;
          flex-direction: column;
          gap: 2px;
        }
        .chat-info-top {
          display: flex;
          justify-content: space-between;
          align-items: center;
          gap: 8px;
        }
        .chat-name {
          font: var(--md-sys-typescale-title-small);
          letter-spacing: 0.1px;
          white-space: nowrap;
          overflow: hidden;
          text-overflow: ellipsis;
          color: var(--md-sys-color-on-surface);
        }
        .chat-time {
          font: var(--md-sys-typescale-label-small);
          color: var(--md-sys-color-on-surface-variant);
          flex-shrink: 0;
        }
        .chat-preview {
          font: var(--md-sys-typescale-body-small);
          color: var(--md-sys-color-on-surface-variant);
          white-space: nowrap;
          overflow: hidden;
          text-overflow: ellipsis;
        }
        .chat-badge {
          background: var(--md-sys-color-error);
          color: var(--md-sys-color-on-error);
          font: var(--md-sys-typescale-label-small);
          min-width: 18px;
          height: 18px;
          line-height: 1;
          text-align: center;
          border-radius: var(--md-sys-shape-corner-full);
          flex-shrink: 0;
          padding: 0 5px;
          display: inline-flex;
          align-items: center;
          justify-content: center;
        }

        .empty {
          flex: 1;
          display: flex;
          align-items: center;
          justify-content: center;
          padding: 48px 24px;
          color: var(--md-sys-color-on-surface-variant);
          font: var(--md-sys-typescale-body-medium);
        }
        /* M3E menu */
        .context-menu {
          position: fixed;
          min-width: 200px;
          background: var(--md-sys-color-surface-container);
          border: none;
          border-radius: var(--md-sys-shape-corner-medium);
          padding: 6px;
          box-shadow: var(--md-sys-elevation-2);
          z-index: 1000;
          animation: md-menu-in var(--md-sys-motion-duration-short4)
            var(--md-sys-motion-easing-expressive-spatial-fast);
        }
        .context-menu-item {
          display: flex;
          align-items: center;
          gap: 12px;
          width: 100%;
          min-height: 44px;
          padding: 10px 12px;
          border: none;
          background: none;
          cursor: pointer;
          text-align: left;
          font: var(--md-sys-typescale-body-medium);
          color: var(--md-sys-color-on-surface);
          border-radius: var(--md-sys-shape-corner-small);
          transition: background-color var(--md-sys-motion-duration-short2)
            var(--md-sys-motion-easing-standard);
        }
        .context-menu-item:hover {
          background: color-mix(in srgb, var(--md-sys-color-on-surface) 8%, transparent);
        }
        @keyframes md-menu-in {
          from { opacity: 0; transform: scale(0.94) translateY(-4px); }
          to { opacity: 1; transform: scale(1) translateY(0); }
        }
      `}</style>
      <div style={{ flex: 1, overflow: 'auto' }}>
        {sorted.length === 0 ? (
          <div className="empty">暂无聊天</div>
        ) : (
          sorted.map(chat => {
            const id = chat.is_group ? chat.group_id! : chat.friend_id!;
            const isPinned = pinnedChats.includes(id);
            const displayName = chat.is_group ? chat.group_name! : (remarks[chat.friend_id!] || chat.friend_name!);
            const displayAvatar = chat.is_group ? chat.group_avatar : chat.friend_avatar;
            return (
              <div
                key={id}
                className={`chat-item ${activeFriendId === id ? 'active' : ''} ${isPinned ? 'pinned' : ''}`}
                onClick={() => {
                  onSelectFriend(id);
                }}
                onContextMenu={(e) => handleContextMenu(e, id)}
              >
                <div
                  className="chat-avatar-clickable"
                  onClick={(e) => {
                    if (onAvatarClick) {
                      e.stopPropagation();
                      onAvatarClick(chat);
                    }
                  }}
                >
                  <Avatar name={displayName} url={displayAvatar} size={40} />
                </div>
                <div className="chat-info">
                  <div className="chat-info-top">
                    <span className="chat-name">{displayName}</span>
                    <span className="chat-time">{formatTime(chat.last_msg_time)}</span>
                  </div>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                    <span className="chat-preview">{formatLastMessage(chat.last_message)}</span>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                      {isPinned && <PinIcon size={12} style={{ color: 'var(--brand-yellow)', marginRight: 2 }} aria-label="已置顶" />}
                      {chat.unread_count > 0 && <span className="chat-badge">{chat.unread_count}</span>}
                    </div>
                  </div>
                </div>
              </div>
            );
          })
        )}
      </div>
      {contextMenu && (
        <div
          className="context-menu"
          style={{ left: contextMenu.x, top: contextMenu.y }}
          onClick={(e) => e.stopPropagation()}
        >
          <button
            className="context-menu-item"
            onClick={() => {
              onTogglePin?.(contextMenu.friendId);
              setContextMenu(null);
            }}
          >
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: '6px' }}>
              <PinIcon size={14} color="var(--text)" />
              {pinnedChats.includes(contextMenu.friendId) ? '取消置顶' : '置顶对话'}
            </span>
          </button>
          <button
            className="context-menu-item"
            onClick={() => {
              onHideChat?.(contextMenu.friendId);
              setContextMenu(null);
            }}
          >
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', color: 'var(--badge-unread)' }}>
              <CloseIcon size={14} color="var(--badge-unread)" />
              不在主页显示该对话
            </span>
          </button>
        </div>
      )}
    </div>
  );
}
