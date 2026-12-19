import { useMemo, useCallback, useState, useEffect } from 'react';
import { Search, X, UserPlus, MessageSquareDashed } from 'lucide-react';
import { useApp, type ChatSession } from '../contexts/AppContext';
import { ChatList } from '../components/Chat/ChatList';
import { ChatRoom } from '../components/Chat/ChatRoom';
import { useToast } from '../components/shared/Toast';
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
  const { showToast } = useToast();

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
      showToast('请选择至少一个好友加入群聊', 'info');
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
    <div className={`chat-page ${activeChatFriendId ? 'has-active-chat' : ''}`}>
      {/* 左：会话列表面板（靠色阶差与右侧分离，不画分割线） */}
      <section className="pane pane--list chat-page__list">
        <div className="pane__header">
          <span className="pane__title">聊天</span>
          <div className="pane__toolbar">
            <button
              type="button"
              className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm"
              aria-label="发起群聊"
              onClick={() => setShowCreateGroupModal(true)}
            >
              <UserPlus />
            </button>
          </div>
        </div>

        <div className="pane__search" onClick={e => e.stopPropagation()}>
          <div className="search-field">
            <Search size={18} />
            <input
              placeholder="搜索全局消息…"
              value={searchQuery}
              aria-label="搜索全局消息"
              onChange={e => {
                const val = e.target.value;
                setSearchQuery(val);
                handleSearch(val);
                setShowSearchDropdown(true);
              }}
              onFocus={() => setShowSearchDropdown(true)}
            />
            {searchQuery && (
              <button
                type="button"
                className="search-field__clear"
                aria-label="清空搜索"
                onClick={() => {
                  setSearchQuery('');
                  setSearchResults([]);
                  setShowSearchDropdown(false);
                }}
              >
                <X size={15} />
              </button>
            )}
          </div>

          {showSearchDropdown && searchQuery.trim() && (
            <div className="search-dropdown">
              {isSearching ? (
                <div className="search-dropdown__hint">搜索中…</div>
              ) : searchResults.length === 0 ? (
                <div className="search-dropdown__hint">无匹配结果</div>
              ) : (
                searchResults.map((res: any) => {
                  const name = res.is_group ? (res.group_name ?? '未知') : (res.sender_name ?? '未知');
                  const avatar = res.is_group ? (res.group_avatar ?? '') : (res.sender_avatar ?? '');
                  return (
                    <div
                      key={res.id}
                      className="search-result"
                      onClick={() => {
                        const targetId = res.is_group ? res.group_id : (res.sender_id === user?.id ? res.friend_id : res.sender_id);
                        startChat(targetId, res.is_group ? res.group_name : res.sender_name, res.is_group);
                        setHighlightedMessageId(res.id);
                        setShowSearchDropdown(false);
                        setSearchQuery('');
                      }}
                    >
                      <Avatar name={name} url={avatar} size={32} />
                      <div className="search-result__body">
                        <div className="chat-item__top">
                          <span className="search-result__name truncate">{name}</span>
                          <span className="search-result__time tabular">
                            {new Date(res.created_at).toLocaleDateString()}
                          </span>
                        </div>
                        <div className="search-result__text">
                          <strong>{res.sender_name ?? '未知'}</strong>：{formatSearchContent(res.content ?? '')}
                        </div>
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          )}
        </div>

        <div className="pane__body">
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
      </section>

      {/* 右：聊天窗口或空态 */}
      <section className="pane pane--plain chat-page__room">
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
          <div className="pane-empty">
            <span className="icon-badge icon-badge--lg">
              <MessageSquareDashed />
            </span>
            <span className="pane-empty__title">
              欢迎回来，{user?.nickname || 'Brandy 用户'}
            </span>
            <span className="pane-empty__desc">
              在左侧会话列表中选择一个联系人或群组开始聊天，或者前往「联系人」页面添加好友。
            </span>
          </div>
        )}
      </section>

      {/* 发起群聊 */}
      <AnimatedPortal isOpen={showCreateGroupModal}>
        <div className="dialog-overlay" onClick={() => setShowCreateGroupModal(false)}>
          <div className="dialog" onClick={e => e.stopPropagation()} role="dialog" aria-modal="true" aria-label="发起群聊">
            <div className="dialog__header">
              <span className="dialog__title">发起群聊</span>
              <button
                type="button"
                className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm"
                aria-label="关闭"
                onClick={() => setShowCreateGroupModal(false)}
              >
                <CloseIcon size={18} />
              </button>
            </div>

            <form onSubmit={handleCreateGroupSubmit} style={{ display: 'contents' }}>
              <div className="dialog__body">
                <div className="field">
                  <label className="field-label" htmlFor="group-name">群聊名称（选填）</label>
                  <input
                    id="group-name"
                    type="text"
                    placeholder="不填则自动使用成员昵称生成"
                    value={groupName}
                    onChange={e => setGroupName(e.target.value)}
                  />
                </div>

                <div className="field">
                  <span className="field-label">选择成员（{selectedFriends.length}）</span>
                  <div className="pick-list">
                    {friends.length === 0 ? (
                      <div className="search-dropdown__hint">暂无可选择的好友，请先添加好友。</div>
                    ) : (
                      friends.map(f => {
                        const selected = selectedFriends.includes(f.id);
                        return (
                          <div
                            key={f.id}
                            className={`pick-item ${selected ? 'is-selected' : ''}`}
                            role="checkbox"
                            aria-checked={selected}
                            tabIndex={0}
                            onClick={() => toggleFriendSelection(f.id)}
                            onKeyDown={e => {
                              if (e.key === 'Enter' || e.key === ' ') {
                                e.preventDefault();
                                toggleFriendSelection(f.id);
                              }
                            }}
                          >
                            <input
                              type="checkbox"
                              checked={selected}
                              onChange={() => {}}
                              tabIndex={-1}
                              style={{ pointerEvents: 'none' }}
                            />
                            <Avatar name={remarks[f.id] || f.nickname} url={f.avatar} size={32} />
                            <span className="pick-item__name">
                              {remarks[f.id] || f.nickname}
                              <span className="pick-item__sub"> @{f.username}</span>
                            </span>
                          </div>
                        );
                      })
                    )}
                  </div>
                </div>
              </div>

              <div className="dialog__actions">
                <button
                  type="button"
                  className="m3e-btn m3e-btn--sm m3e-btn--text"
                  onClick={() => setShowCreateGroupModal(false)}
                >
                  取消
                </button>
                <button type="submit" className="m3e-btn m3e-btn--filled m3e-btn--sm" disabled={selectedFriends.length === 0}>
                  确定
                </button>
              </div>
            </form>
          </div>
        </div>
      </AnimatedPortal>

      {/* 详细资料 / 群聊资料 */}
      <AnimatedPortal isOpen={!!detailModalSession}>
        <div className="dialog-overlay" onClick={() => setDetailModalSession(null)}>
          <div
            className="dialog dialog--narrow dialog--detail"
            onClick={e => e.stopPropagation()}
            role="dialog"
            aria-modal="true"
            aria-label={detailModalSession?.is_group ? '群聊资料' : '详细资料'}
          >
            <div className="dialog__header">
              <span className="dialog__title">
                {detailModalSession?.is_group ? '群聊资料' : '详细资料'}
              </span>
              <button
                type="button"
                className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm"
                aria-label="关闭"
                onClick={() => setDetailModalSession(null)}
              >
                <CloseIcon size={18} />
              </button>
            </div>

            <div className="dialog__body">
              {loadingDetail ? (
                <div className="col" style={{ alignItems: 'center', gap: 12, padding: '32px 0' }}>
                  <div className="m3e-loading-indicator m3e-loading-indicator--sm" data-m3e="loading-indicator" role="progressbar" aria-label="正在加载详情">
                    <div className="m3e-loading-indicator__shape" />
                  </div>
                  <span className="t-body-small t-on-surface-variant">正在加载详情…</span>
                </div>
              ) : detailModalSession && detailModalSession.is_group && detailModalGroup ? (
                <>
                  <div className="profile-head">
                    <Avatar name={detailModalGroup.name} url={detailModalGroup.avatar} size={72} fontSize={28} />
                    <div className="col" style={{ gap: 4, alignItems: 'center' }}>
                      <span className="profile-head__name">{detailModalGroup.name}</span>
                      <span className="profile-head__sub tabular">
                        群成员 {detailModalGroup.members?.length || 0} 人
                      </span>
                    </div>
                  </div>

                  <div className="kv-card">
                    <div className="kv-row">
                      <span className="kv-row__key">群公告</span>
                      <span className="kv-row__val">
                        {detailModalGroup.announcement || '暂无公告'}
                      </span>
                    </div>
                    <div className="kv-row">
                      <span className="kv-row__key">创建时间</span>
                      <span className="kv-row__val tabular">
                        {new Date(detailModalGroup.created_at).toLocaleDateString()}
                      </span>
                    </div>
                  </div>

                  <button
                    type="button"
                    className="m3e-btn m3e-btn--filled m3e-btn--sm btn-block"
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
                  <div className="profile-head">
                    <Avatar
                      name={remarks[detailModalUser.id] || detailModalUser.nickname || detailModalUser.username}
                      url={detailModalUser.avatar}
                      size={72}
                      fontSize={28}
                    />
                    <div className="col" style={{ gap: 2, alignItems: 'center' }}>
                      <span className="profile-head__name">
                        {remarks[detailModalUser.id] || detailModalUser.nickname}
                      </span>
                      {remarks[detailModalUser.id] && (
                        <span className="profile-head__sub">昵称：{detailModalUser.nickname}</span>
                      )}
                      <span className="profile-head__sub">@{detailModalUser.username}</span>
                    </div>
                  </div>

                  <div className="kv-card">
                    <div className="kv-row">
                      <span className="kv-row__key">个性签名</span>
                      <span className="kv-row__val">{detailModalUser.bio || '开启新的一天！🌟'}</span>
                    </div>
                  </div>

                  <div className="kv-card">
                    <div className="kv-row">
                      <span className="kv-row__key">性别</span>
                      <span className="kv-row__val">{detailModalUser.gender || '（保密）'}</span>
                    </div>
                    <div className="kv-row">
                      <span className="kv-row__key">生日</span>
                      <span className="kv-row__val tabular">{detailModalUser.birthday || '（未设置）'}</span>
                    </div>
                    <div className="kv-row">
                      <span className="kv-row__key">地区</span>
                      <span className="kv-row__val">
                        {[detailModalUser.country, detailModalUser.city].filter(Boolean).join(' - ') || '（未知）'}
                      </span>
                    </div>
                    <div className="kv-row">
                      <span className="kv-row__key">网站</span>
                      <span className="kv-row__val">
                        {detailModalUser.website ? (
                          <a
                            href={detailModalUser.website}
                            target="_blank"
                            rel="noreferrer"
                            style={{ color: 'var(--md-sys-color-primary)', wordBreak: 'break-all' }}
                          >
                            {detailModalUser.website}
                          </a>
                        ) : (
                          '（无）'
                        )}
                      </span>
                    </div>
                    <div className="kv-row">
                      <span className="kv-row__key">职业</span>
                      <span className="kv-row__val">{detailModalUser.job || '（未设置）'}</span>
                    </div>
                  </div>

                  <button
                    type="button"
                    className="m3e-btn m3e-btn--filled m3e-btn--sm btn-block"
                    onClick={() => {
                      startChat(detailModalUser.id, remarks[detailModalUser.id] || detailModalUser.nickname);
                      setDetailModalSession(null);
                    }}
                  >
                    发消息
                  </button>
                </>
              ) : (
                <div className="search-dropdown__hint">加载失败</div>
              )}
            </div>
          </div>
        </div>
      </AnimatedPortal>
    </div>
  );
}
