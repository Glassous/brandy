import { useMemo, useCallback, useState, useEffect } from 'react';
import { useApp, type ChatSession } from '../contexts/AppContext';
import { ChatList } from '../components/Chat/ChatList';
import { ChatRoom } from '../components/Chat/ChatRoom';
import { Avatar } from '../components/shared/Avatar';
import { CloseIcon } from '../components/shared/Icons';
import { AnimatedPortal } from '../components/shared/AnimatedPortal';
import { API_BASE } from '../config';
export function ChatPage() {
  const {
    chats,
    friends,
    activeChatFriendId,
    setActiveChatFriendId,
    user,
    messages,
    sendMessage,
    loadChatMessages,
    hiddenChats,
    remarks,
    pinnedChats,
    hideChat,
    togglePinChat,
    createGroup,
    startChat,
    token,
  } = useApp();

  const [showCreateGroupModal, setShowCreateGroupModal] = useState(false);
  const [groupName, setGroupName] = useState('');
  const [selectedFriends, setSelectedFriends] = useState<string[]>([]);

  // Global search states
  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<any[]>([]);
  const [isSearching, setIsSearching] = useState(false);
  const [showSearchDropdown, setShowSearchDropdown] = useState(false);
  const [highlightedMessageId, setHighlightedMessageId] = useState<string | null>(null);

  // Detail modal states
  const [detailModalSession, setDetailModalSession] = useState<ChatSession | null>(null);
  const [detailModalUser, setDetailModalUser] = useState<any | null>(null);
  const [detailModalGroup, setDetailModalGroup] = useState<any | null>(null);
  const [loadingDetail, setLoadingDetail] = useState(false);

  const handleAvatarClick = async (session: ChatSession) => {
    setDetailModalSession(session);
    setLoadingDetail(true);
    setDetailModalUser(null);
    setDetailModalGroup(null);
    try {
      if (session.is_group) {
        const res = await fetch(`${API_BASE}/api/groups/${session.group_id}`, {
          headers: {
            'Content-Type': 'application/json',
            Authorization: `Bearer ${token}`,
          }
        });
        if (res.ok) {
          const groupData = await res.json();
          setDetailModalGroup(groupData);
        }
      } else {
        const res = await fetch(`${API_BASE}/api/users/search?id=${session.friend_id}`, {
          headers: {
            'Content-Type': 'application/json',
            Authorization: `Bearer ${token}`,
          }
        });
        if (res.ok) {
          const userData = await res.json();
          setDetailModalUser(userData);
        }
      }
    } catch (e) {
      console.error(e);
    } finally {
      setLoadingDetail(false);
    }
  };

  useEffect(() => {
    const handleClick = () => setShowSearchDropdown(false);
    window.addEventListener('click', handleClick);
    return () => window.removeEventListener('click', handleClick);
  }, []);

  const handleSearch = async (query: string) => {
    if (!query.trim()) {
      setSearchResults([]);
      setIsSearching(false);
      return;
    }
    setIsSearching(true);
    try {
      const res = await fetch(`${API_BASE}/api/chats/search?query=${encodeURIComponent(query)}`, {
        headers: { Authorization: `Bearer ${token}` }
      });
      if (res.ok) {
        setSearchResults(await res.json());
      }
    } catch { /* ignore */ }
    finally { setIsSearching(false); }
  };

  const handleSelectFriend = (friendId: string | null) => {
    if (activeChatFriendId === friendId) {
      setActiveChatFriendId(null);
    } else {
      setActiveChatFriendId(friendId);
    }
  };

  // Filter out hidden chats, but always keep active chat visible
  const displayedChats = useMemo(() => {
    const visibleChats = chats.filter(c => {
      const id = c.is_group ? c.group_id! : c.friend_id!;
      return !hiddenChats.includes(id) || id === activeChatFriendId;
    });
    const hasActiveChatInChats = visibleChats.some(c => (c.is_group ? c.group_id : c.friend_id) === activeChatFriendId);
    if (activeChatFriendId && !hasActiveChatInChats) {
      const activeFriend = friends.find(f => f.id === activeChatFriendId);
      if (activeFriend) {
        const tempSession: ChatSession = {
          friend_id: activeFriend.id,
          friend_name: remarks[activeFriend.id] || activeFriend.nickname || activeFriend.username,
          friend_avatar: activeFriend.avatar,
          last_message: '',
          last_msg_time: new Date().toISOString(),
          unread_count: 0,
          is_group: false,
        };
        return [tempSession, ...visibleChats];
      }
    }
    return visibleChats;
  }, [chats, activeChatFriendId, friends, hiddenChats, remarks]);

  // Find active chat details
  const activeChat = useMemo(() => {
    if (!activeChatFriendId) return null;
    return displayedChats.find(c => (c.is_group ? c.group_id : c.friend_id) === activeChatFriendId) || null;
  }, [activeChatFriendId, displayedChats]);

  function formatSearchContent(content: string) {
    if (!content) return '';
    if (content.startsWith('{')) {
      try {
        const parsed = JSON.parse(content);
        if (parsed.type === 'sticker') return '[表情]';
        if (parsed.type === 'chat_file') {
          switch (parsed.file_type) {
            case 'image': return '[图片]';
            case 'video': return '[视频]';
            case 'audio': return '[音频]';
            default: return '[文件]';
          }
        }
        if (parsed.type === 'file_share' || parsed.type === 'chat_bundle') return '[文件]';
        return '[消息]';
      } catch { return '[消息]'; }
    }
    return content.replace(/https?:\/\/[^\s]+/g, '[链接]');
  }

  const handleSend = (chatId: string, content: string) => {
    sendMessage(chatId, content, activeChat?.is_group);
  };

  const handleLoad = useCallback(async (chatId: string, isGroup?: boolean) => {
    await loadChatMessages(chatId, isGroup);
  }, [loadChatMessages]);

  const toggleFriendSelection = (friendId: string) => {
    setSelectedFriends(prev =>
      prev.includes(friendId) ? prev.filter(id => id !== friendId) : [...prev, friendId]
    );
  };

  const handleCreateGroupSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (selectedFriends.length === 0) {
      alert("请选择至少一个好友加入群聊");
      return;
    }
    const newGroup = await createGroup(groupName.trim(), selectedFriends);
    if (newGroup) {
      setShowCreateGroupModal(false);
      setGroupName('');
      setSelectedFriends([]);
      const fallbackName = newGroup.name || newGroup.members.map((m: any) => m.nickname).join(', ');
      startChat(newGroup.id, fallbackName, true);
    }
  };

  return (
    <div className={`chat-page-container ${activeChatFriendId ? 'has-active-chat' : ''}`}>
      <style>{`
        .chat-page-container {
          display: flex;
          height: 100%;
          width: 100%;
          background: var(--md-sys-color-surface);
          overflow: hidden;
        }
        .chat-sidebar {
          width: 348px;
          height: 100%;
          border-right: 1px solid var(--md-sys-color-outline-variant);
          display: flex;
          flex-direction: column;
          flex-shrink: 0;
          background: var(--md-sys-color-surface);
        }
        .chat-header {
          display: flex;
          align-items: center;
          height: 56px;
          padding: 0 12px 0 16px;
          border-bottom: 1px solid var(--md-sys-color-outline-variant);
          flex-shrink: 0;
          background: var(--md-sys-color-surface);
        }
        .chat-header-title {
          font: var(--md-sys-typescale-title-large);
          color: var(--md-sys-color-on-surface);
        }
        .create-group-btn {
          background: none;
          border: none;
          color: var(--md-sys-color-on-surface-variant);
          padding: 8px;
          border-radius: var(--md-sys-shape-corner-full);
          cursor: pointer;
          display: flex;
          align-items: center;
          justify-content: center;
          transition: background-color var(--md-sys-motion-effects),
            color var(--md-sys-motion-effects),
            transform var(--md-sys-motion-duration-short3)
              var(--md-sys-motion-easing-expressive-spatial-fast);
        }
        .create-group-btn:hover {
          background: color-mix(in srgb, var(--md-sys-color-on-surface) 8%, transparent);
          color: var(--md-sys-color-primary);
        }
        .create-group-btn:active { transform: scale(0.9); }
        .chat-sidebar-list {
          flex: 1;
          overflow-y: auto;
        }
        .chat-content-pane {
          flex: 1;
          height: 100%;
          display: flex;
          flex-direction: column;
          overflow: hidden;
          background: var(--md-sys-color-surface-container-low);
        }
        
        @media (max-width: 768px) {
          .chat-sidebar {
            width: 100% !important;
          }
          .chat-page-container.has-active-chat .chat-sidebar {
            display: none !important;
          }
          .chat-page-container:not(.has-active-chat) .chat-content-pane {
            display: none !important;
          }
        }

        .chat-placeholder {
          flex: 1;
          display: flex;
          flex-direction: column;
          align-items: center;
          justify-content: center;
          color: var(--md-sys-color-on-surface-variant);
          text-align: center;
          padding: 32px;
          gap: 12px;
          background: var(--md-sys-color-surface-container-low);
          user-select: none;
        }
        .chat-placeholder-icon {
          width: 72px;
          height: 72px;
          padding: 18px;
          box-sizing: content-box;
          border-radius: var(--md-sys-shape-corner-full);
          background: var(--md-sys-color-primary-container);
          color: var(--md-sys-color-on-primary-container);
          animation: floatAnimation 3.6s var(--md-sys-motion-easing-emphasized) infinite;
        }
        @keyframes floatAnimation {
          0%, 100% { transform: translateY(0) rotate(-2deg); }
          50% { transform: translateY(-10px) rotate(2deg); }
        }
        .chat-placeholder-title {
          font: var(--md-sys-typescale-title-medium);
          color: var(--md-sys-color-on-surface);
        }
        .chat-placeholder-desc {
          font: var(--md-sys-typescale-body-medium);
          max-width: 320px;
          line-height: 1.5;
        }

        /* M3E dialog */
        .modal-overlay {
          position: fixed;
          top: 0;
          left: 0;
          right: 0;
          bottom: 0;
          background: color-mix(in srgb, var(--md-sys-color-scrim) 42%, transparent);
          backdrop-filter: blur(6px);
          display: flex;
          align-items: center;
          justify-content: center;
          z-index: 2000;
          animation: fadeIn var(--md-sys-motion-duration-short4)
            var(--md-sys-motion-easing-standard);
        }
        .modal-card {
          background: var(--md-sys-color-surface-container-high);
          border: none;
          border-radius: var(--md-sys-shape-corner-extra-large);
          width: 420px;
          max-width: 90%;
          max-height: 85vh;
          display: flex;
          flex-direction: column;
          box-shadow: var(--md-sys-elevation-3);
          animation: slideUp var(--md-sys-motion-duration-medium2)
            var(--md-sys-motion-easing-expressive-spatial);
          overflow: hidden;
        }
        .modal-header {
          display: flex;
          justify-content: space-between;
          align-items: center;
          padding: 24px 16px 8px 24px;
          border-bottom: none;
          gap: 12px;
        }
        .modal-title {
          font: var(--md-sys-typescale-headline-small);
          color: var(--md-sys-color-on-surface);
        }
        .modal-close-btn {
          background: none;
          border: none;
          color: var(--md-sys-color-on-surface-variant);
          width: 40px;
          height: 40px;
          display: inline-flex;
          align-items: center;
          justify-content: center;
          border-radius: var(--md-sys-shape-corner-full);
          font-size: 24px;
          cursor: pointer;
          line-height: 1;
          transition: background-color var(--md-sys-motion-effects);
        }
        .modal-close-btn:hover {
          background: color-mix(in srgb, var(--md-sys-color-on-surface) 8%, transparent);
        }
        .modal-body {
          padding: 8px 24px 24px;
          display: flex;
          flex-direction: column;
          gap: 16px;
          overflow-y: auto;
          max-height: 55vh;
          color: var(--md-sys-color-on-surface-variant);
          font: var(--md-sys-typescale-body-medium);
        }
        .form-group {
          display: flex;
          flex-direction: column;
          gap: 8px;
        }
        .form-group label {
          font: var(--md-sys-typescale-label-large);
          color: var(--md-sys-color-on-surface-variant);
        }
        .form-group input[type="text"] {
          border-radius: var(--md-sys-shape-corner-small);
          border: 1px solid var(--md-sys-color-outline);
          background: var(--md-sys-color-surface-container-lowest);
          padding: 12px 14px;
          font: var(--md-sys-typescale-body-medium);
          color: var(--md-sys-color-on-surface);
        }
        .friends-select-list {
          border: 1px solid var(--md-sys-color-outline-variant);
          border-radius: var(--md-sys-shape-corner-medium);
          max-height: 240px;
          overflow-y: auto;
          background: var(--md-sys-color-surface-container-lowest);
        }
        .friend-select-item {
          display: flex;
          align-items: center;
          gap: 12px;
          min-height: 56px;
          padding: 10px 14px;
          cursor: pointer;
          border-bottom: 1px solid var(--md-sys-color-outline-variant);
          transition: background-color var(--md-sys-motion-duration-short3)
            var(--md-sys-motion-easing-standard);
          color: var(--md-sys-color-on-surface);
        }
        .friend-select-item:last-child { border-bottom: none; }
        .friend-select-item:hover {
          background: color-mix(in srgb, var(--md-sys-color-on-surface) 6%, transparent);
        }
        .friend-select-item.selected {
          background: var(--md-sys-color-secondary-container);
          color: var(--md-sys-color-on-secondary-container);
        }
        .modal-footer {
          display: flex;
          justify-content: flex-end;
          gap: 8px;
          padding: 0 24px 24px;
          border-top: none;
          background: transparent;
        }
        @keyframes fadeIn {
          from { opacity: 0; }
          to { opacity: 1; }
        }
        @keyframes slideUp {
          from { transform: translateY(16px) scale(0.96); opacity: 0; }
          to { transform: translateY(0) scale(1); opacity: 1; }
        }
      `}</style>

      {/* Left Pane: Chat List */}
      <div className="chat-sidebar">
        <div className="chat-header" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', width: '100%' }}>
          <span className="chat-header-title">聊天</span>
          <button className="create-group-btn" onClick={() => setShowCreateGroupModal(true)} title="发起群聊">
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
              <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" />
              <circle cx="9" cy="7" r="4" />
              <path d="M23 21v-2a4 4 0 0 0-3-3.87" />
              <path d="M16 3.13a4 4 0 0 1 0 7.75" />
            </svg>
          </button>
        </div>
        
        {/* Global message search bar */}
        <div onClick={e => e.stopPropagation()} style={{ padding: '8px 12px', borderBottom: '1px solid var(--border)', background: 'var(--bg)', position: 'relative' }}>
          <input 
            placeholder="搜索全局消息..." 
            value={searchQuery}
            onChange={e => {
              const val = e.target.value;
              setSearchQuery(val);
              handleSearch(val);
              setShowSearchDropdown(true);
            }}
            onFocus={() => setShowSearchDropdown(true)}
            style={{ width: '100%', padding: '10px 16px', borderRadius: '999px', border: '1px solid transparent', background: 'var(--md-sys-color-surface-container-high)', color: 'var(--md-sys-color-on-surface)', fontSize: '13px', outline: 'none' }}
          />
          
          {showSearchDropdown && searchQuery.trim() && (
            <div style={{ position: 'absolute', top: '100%', left: 0, right: 0, background: 'var(--md-sys-color-surface-container)', border: 'none', borderRadius: '16px', boxShadow: 'var(--md-sys-elevation-2)', zIndex: 1000, maxHeight: '320px', overflowY: 'auto', margin: '6px 12px 0 12px', padding: '4px' }}>
              {isSearching ? (
                <div style={{ padding: '12px', textAlign: 'center', color: 'var(--text-dim)', fontSize: '12px' }}>搜索中...</div>
              ) : searchResults.length === 0 ? (
                <div style={{ padding: '12px', textAlign: 'center', color: 'var(--text-dim)', fontSize: '12px' }}>无匹配结果</div>
              ) : (
                searchResults.map((res: any) => {
                  const name = res.is_group ? (res.group_name ?? '未知') : (res.sender_name ?? '未知');
                  const avatar = res.is_group ? (res.group_avatar ?? '') : (res.sender_avatar ?? '');
                  return (
                    <div 
                      key={res.id} 
                      onClick={() => {
                        const targetId = res.is_group ? res.group_id : (res.sender_id === user?.id ? res.friend_id : res.sender_id);
                        startChat(targetId, res.is_group ? res.group_name : res.sender_name, res.is_group);
                        setHighlightedMessageId(res.id);
                        setShowSearchDropdown(false);
                        setSearchQuery('');
                      }}
                      style={{ display: 'flex', gap: '8px', padding: '10px 12px', cursor: 'pointer', borderBottom: '1px solid var(--border-light)', transition: 'background 0.2s' }}
                      onMouseEnter={e => e.currentTarget.style.background = 'var(--hover)'}
                      onMouseLeave={e => e.currentTarget.style.background = 'transparent'}
                    >
                      <Avatar name={name} url={avatar} size={28} />
                      <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', gap: '2px' }}>
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                          <span style={{ fontSize: '12px', fontWeight: 600, color: 'var(--text)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{name}</span>
                          <span style={{ fontSize: '10px', color: 'var(--text-dim)' }}>{new Date(res.created_at).toLocaleDateString()}</span>
                        </div>
                        <div style={{ fontSize: '11px', color: 'var(--text-dim)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                          <strong>{res.sender_name ?? '未知'}</strong>: {formatSearchContent(res.content ?? '')}
                        </div>
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          )}
        </div>

        <div className="chat-sidebar-list">
          <ChatList
            chats={displayedChats}
            remarks={remarks}
            pinnedChats={pinnedChats}
            onSelectFriend={handleSelectFriend}
            onHideChat={hideChat}
            onTogglePin={togglePinChat}
            activeFriendId={activeChatFriendId}
            onAvatarClick={handleAvatarClick}
          />
        </div>
      </div>

      {/* Right Pane: Chat Room or Empty State */}
      <div className="chat-content-pane">
        {activeChat && user ? (
          <ChatRoom
            currentUserId={user.id}
            chatId={activeChat.is_group ? activeChat.group_id! : activeChat.friend_id!}
            isGroup={activeChat.is_group}
            chatName={activeChat.is_group ? activeChat.group_name : (remarks[activeChat.friend_id!] || activeChat.friend_name)}
            chatAvatar={activeChat.is_group ? activeChat.group_avatar : activeChat.friend_avatar}
            messages={messages}
            onSend={handleSend}
            onLoad={handleLoad}
            onBack={() => setActiveChatFriendId(null)}
            highlightedMessageId={highlightedMessageId}
            onClearHighlight={() => setHighlightedMessageId(null)}
          />
        ) : (
          <div className="chat-placeholder">
            <svg className="chat-placeholder-icon" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth="1.5">
              <path strokeLinecap="round" strokeLinejoin="round" d="M8.625 12a.375.375 0 11-.75 0 .375.375 0 01.75 0zm0 0H8.25m4.125 0a.375.375 0 11-.75 0 .375.375 0 01.75 0zm0 0H12m4.125 0a.375.375 0 11-.75 0 .375.375 0 01.75 0zm0 0h-.375M21 12c0 4.556-4.03 8.25-9 8.25a9.764 9.764 0 01-2.555-.337A5.972 5.972 0 015.41 20.97a.75.75 0 01-1.074-.765 6 6 0 011.236-4.57 8.249 8.249 0 01-1.122-3.385C4.453 7.444 8.483 3.75 13.5 3.75S21 7.444 21 12z" />
            </svg>
            <div className="chat-placeholder-title">
              欢迎回来，{user?.nickname || 'Brandy 用户'}
            </div>
            <div className="chat-placeholder-desc">
              在左侧会话列表中选择一个联系人或群组开始聊天，或者点击侧栏进入“联系人”页面添加好友。
            </div>
          </div>
        )}
      </div>

      {/* Create Group Modal */}
      <AnimatedPortal isOpen={showCreateGroupModal}>
        <div className="modal-overlay" onClick={() => setShowCreateGroupModal(false)}>
          <div className="modal-card" onClick={e => e.stopPropagation()}>
            <div className="modal-header">
              <span className="modal-title">发起群聊</span>
              <button className="modal-close-btn" style={{ display: 'flex', alignItems: 'center', justifyContent: 'center' }} onClick={() => setShowCreateGroupModal(false)}><CloseIcon size={20} /></button>
            </div>
            <form onSubmit={handleCreateGroupSubmit}>
              <div className="modal-body">
                <div className="form-group">
                  <label>群聊名称 (选填)</label>
                  <input
                    type="text"
                    placeholder="不填则自动使用成员昵称生成"
                    value={groupName}
                    onChange={e => setGroupName(e.target.value)}
                  />
                </div>
                <div className="form-group" style={{ flex: 1, display: 'flex', flexDirection: 'column', overflow: 'hidden' }}>
                  <label>选择成员 ({selectedFriends.length})</label>
                  <div className="friends-select-list">
                    {friends.length === 0 ? (
                      <div style={{ textAlign: 'center', padding: 20, color: 'var(--text-dim)' }}>
                        暂无可选择的好友，请先添加好友。
                      </div>
                    ) : (
                      friends.map(f => (
                        <div
                          key={f.id}
                          className={`friend-select-item ${selectedFriends.includes(f.id) ? 'selected' : ''}`}
                          onClick={() => toggleFriendSelection(f.id)}
                        >
                          <input
                            type="checkbox"
                            checked={selectedFriends.includes(f.id)}
                            onChange={() => {}} // handled by container click
                            style={{ pointerEvents: 'none', marginRight: 8 }}
                          />
                          <Avatar name={remarks[f.id] || f.nickname} url={f.avatar} size={32} />
                          <span style={{ fontSize: 13, fontWeight: 500, marginLeft: 8 }}>
                            {remarks[f.id] || f.nickname} (@{f.username})
                          </span>
                        </div>
                      ))
                    )}
                  </div>
                </div>
              </div>
              <div className="modal-footer">
                <button type="button" className="btn btn-secondary" onClick={() => setShowCreateGroupModal(false)}>
                  取消
                </button>
                <button type="submit" className="btn btn-primary" disabled={selectedFriends.length === 0}>
                  确定
                </button>
              </div>
            </form>
          </div>
        </div>
        </AnimatedPortal>

      {/* Details Profile / Group Info Modal */}
      <AnimatedPortal isOpen={!!detailModalSession}>
        <div className="modal-overlay" onClick={() => setDetailModalSession(null)}>
          <div className="modal-card" onClick={e => e.stopPropagation()} style={{ maxWidth: '380px' }}>
            <div className="modal-header">
              <span className="modal-title">
                {detailModalSession?.is_group ? '群聊资料' : '详细资料'}
              </span>
              <button 
                className="modal-close-btn" 
                style={{ display: 'flex', alignItems: 'center', justifyContent: 'center' }} 
                onClick={() => setDetailModalSession(null)}
              >
                <CloseIcon size={20} />
              </button>
            </div>
            <div className="modal-body" style={{ padding: '24px 20px', display: 'flex', flexDirection: 'column', gap: '16px', alignItems: 'center', textAlign: 'center' }}>
              {loadingDetail ? (
                <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '12px', padding: '32px 0' }}>
                  <div className="spinner" style={{ width: '28px', height: '28px', borderRadius: '50%', border: '2px solid var(--border)', borderTopColor: 'var(--brand-blue)', animation: 'spin 0.8s linear infinite' }}></div>
                  <style>{`
                    @keyframes spin {
                      to { transform: rotate(360deg); }
                    }
                  `}</style>
                  <span style={{ fontSize: '13px', color: 'var(--text-dim)' }}>正在加载详情...</span>
                </div>
              ) : detailModalSession && detailModalSession.is_group && detailModalGroup ? (
                <>
                  <Avatar name={detailModalGroup.name} url={detailModalGroup.avatar} size={72} fontSize={28} />
                  <div style={{ display: 'flex', flexDirection: 'column', gap: '4px' }}>
                    <div style={{ fontSize: '18px', fontWeight: 700, color: 'var(--text)' }}>{detailModalGroup.name}</div>
                    <div style={{ fontSize: '12px', color: 'var(--text-dim)' }}>
                      群成员: {detailModalGroup.members?.length || 0} 人
                    </div>
                  </div>
                  <div style={{ width: '100%', height: '1px', background: 'var(--border)' }} />
                  <div style={{ width: '100%', display: 'flex', flexDirection: 'column', gap: '8px', fontSize: '13px', textAlign: 'left', background: 'var(--hover)', padding: '12px', borderRadius: '12px', border: '1px solid var(--border)' }}>
                    <div><strong>群公告：</strong><span style={{ color: detailModalGroup.announcement ? 'var(--text)' : 'var(--text-dim)' }}>{detailModalGroup.announcement || '暂无公告'}</span></div>
                    <div><strong>创建时间：</strong>{new Date(detailModalGroup.created_at).toLocaleDateString()}</div>
                  </div>
                  <button 
                    className="btn btn-primary" 
                    style={{ width: '100%', borderRadius: '20px', padding: '10px', fontWeight: 'bold', fontSize: '13px', marginTop: '8px' }}
                    onClick={() => {
                      startChat(detailModalGroup.id, detailModalGroup.name, true);
                      setDetailModalSession(null);
                    }}
                  >
                    进入群聊
                  </button>
                </>
              ) : detailModalSession && !detailModalSession.is_group && detailModalUser ? (
                <>
                  <Avatar name={remarks[detailModalUser.id] || detailModalUser.nickname || detailModalUser.username} url={detailModalUser.avatar} size={72} fontSize={28} />
                  <div style={{ display: 'flex', flexDirection: 'column', gap: '4px' }}>
                    <div style={{ fontSize: '18px', fontWeight: 700, color: 'var(--text)' }}>
                      {remarks[detailModalUser.id] || detailModalUser.nickname}
                    </div>
                    {remarks[detailModalUser.id] && (
                      <div style={{ fontSize: '12px', color: 'var(--text-dim)' }}>昵称: {detailModalUser.nickname}</div>
                    )}
                    <div style={{ fontSize: '12px', color: 'var(--text-dim)' }}>@{detailModalUser.username}</div>
                  </div>
                  <div style={{ width: '100%', height: '1px', background: 'var(--border)' }} />
                  <div 
                    style={{ 
                      width: '100%', 
                      fontSize: '13px', 
                      color: 'var(--text)', 
                      fontStyle: 'italic', 
                      background: 'var(--hover)', 
                      padding: '10px 14px', 
                      borderRadius: '12px', 
                      border: '1px solid var(--border)',
                      wordBreak: 'break-word'
                    }}
                  >
                    {detailModalUser.bio || '开启新的一天！🌟'}
                  </div>
                  <div style={{ width: '100%', display: 'flex', flexDirection: 'column', gap: '6px', fontSize: '12px', textAlign: 'left', background: 'var(--hover)', padding: '12px', borderRadius: '12px', border: '1px solid var(--border)' }}>
                    <div><strong>性别：</strong>{detailModalUser.gender || '（保密）'}</div>
                    <div><strong>生日：</strong>{detailModalUser.birthday || '（未设置）'}</div>
                    <div><strong>地区：</strong>{[detailModalUser.country, detailModalUser.city].filter(Boolean).join(' - ') || '（未知）'}</div>
                    <div><strong>网站：</strong>{detailModalUser.website ? <a href={detailModalUser.website} target="_blank" rel="noreferrer" style={{color: 'var(--brand-blue)', wordBreak: 'break-all'}}>{detailModalUser.website}</a> : '（无）'}</div>
                    <div><strong>职业：</strong>{detailModalUser.job || '（未设置）'}</div>
                  </div>
                  <button 
                    className="btn btn-primary" 
                    style={{ width: '100%', borderRadius: '20px', padding: '10px', fontWeight: 'bold', fontSize: '13px', marginTop: '8px' }}
                    onClick={() => {
                      startChat(detailModalUser.id, remarks[detailModalUser.id] || detailModalUser.nickname);
                      setDetailModalSession(null);
                    }}
                  >
                    发消息
                  </button>
                </>
              ) : (
                <div style={{ padding: '20px', color: 'var(--text-dim)', fontSize: '13px' }}>加载失败</div>
              )}
            </div>
          </div>
        </div>
        </AnimatedPortal>
    </div>
  );
}
