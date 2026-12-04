import { useState, useEffect } from 'react';
import { Pin, EyeOff, MessageSquareDashed } from 'lucide-react';
import { Avatar } from '../shared/Avatar';
import type { ChatSession } from '../../contexts/AppContext';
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
      popupSize: { width: 200, height: 96 }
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

  if (sorted.length === 0) {
    return (
      <div className="pane-empty" style={{ background: 'transparent' }}>
        <span className="icon-badge icon-badge--lg icon-badge--secondary">
          <MessageSquareDashed />
        </span>
        <span className="pane-empty__title">暂无会话</span>
        <span className="pane-empty__desc">从联系人里选择一位好友，就能开始第一段对话。</span>
      </div>
    );
  }

  return (
    <>
      <div className="chat-list">
        {sorted.map(chat => {
          const id = chat.is_group ? chat.group_id! : chat.friend_id!;
          const isPinned = pinnedChats.includes(id);
          const displayName = chat.is_group ? chat.group_name! : (remarks[chat.friend_id!] || chat.friend_name!);
          const displayAvatar = chat.is_group ? chat.group_avatar : chat.friend_avatar;
          const active = activeFriendId === id;
          return (
            <div
              key={id}
              className={`chat-item ${active ? 'is-active' : ''}`}
              role="button"
              tabIndex={0}
              aria-selected={active}
              onClick={() => onSelectFriend(id)}
              onKeyDown={e => {
                if (e.key === 'Enter' || e.key === ' ') {
                  e.preventDefault();
                  onSelectFriend(id);
                }
              }}
              onContextMenu={e => handleContextMenu(e, id)}
            >
              <div
                className="chat-item__avatar"
                onClick={e => {
                  if (onAvatarClick) {
                    e.stopPropagation();
                    onAvatarClick(chat);
                  }
                }}
              >
                <Avatar name={displayName} url={displayAvatar} size={40} />
              </div>

              <div className="chat-item__body">
                <div className="chat-item__top">
                  <span className="chat-item__name">{displayName}</span>
                  <span className="chat-item__time">{formatTime(chat.last_msg_time)}</span>
                </div>
                <div className="chat-item__bottom">
                  <span className="chat-item__preview">{formatLastMessage(chat.last_message)}</span>
                  <span className="chat-item__meta">
                    {isPinned && <Pin className="chat-item__pin" aria-label="已置顶" />}
                    {chat.unread_count > 0 && (
                      <span className="badge tabular">
                        {chat.unread_count > 99 ? '99+' : chat.unread_count}
                      </span>
                    )}
                  </span>
                </div>
              </div>
            </div>
          );
        })}
      </div>

      {contextMenu && (
        <div
          className="menu"
          style={{ position: 'fixed', left: contextMenu.x, top: contextMenu.y, minWidth: 200, zIndex: 1500 }}
          onClick={e => e.stopPropagation()}
        >
          <button
            type="button"
            className="menu-item"
            onClick={() => {
              onTogglePin?.(contextMenu.friendId);
              setContextMenu(null);
            }}
          >
            <Pin />
            {pinnedChats.includes(contextMenu.friendId) ? '取消置顶' : '置顶对话'}
          </button>
          <button
            type="button"
            className="menu-item menu-item--danger"
            onClick={() => {
              onHideChat?.(contextMenu.friendId);
              setContextMenu(null);
            }}
          >
            <EyeOff />
            不在主页显示该对话
          </button>
        </div>
      )}
    </>
  );
}
