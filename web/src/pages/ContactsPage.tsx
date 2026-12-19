import '../styles/contacts.css';
import { useState, useEffect, useMemo } from 'react';
import { useNavigate, Link, useLocation } from 'react-router-dom';
import { UserPlus, MessageSquareDashed } from 'lucide-react';
import { useApp } from '../contexts/AppContext';
import { Avatar } from '../components/shared/Avatar';
import { useToast } from '../components/shared/Toast';
import { confirmDialog, promptDialog } from '../components/shared/GlobalDialogs';
import { BackIcon, ChevronRightIcon, GroupIcon } from '../components/shared/Icons';
import { API_BASE } from '../config';

function getFirstLetter(name: string): string {
  if (!name) return '#';
  const ch = name.charAt(0);
  if (/[A-Za-z]/.test(ch)) return ch.toUpperCase();
  if (/[0-9]/.test(ch)) return '#';
  if (/[\u4e00-\u9fff]/.test(ch)) {
    const code = ch.charCodeAt(0) - 0x4e00;
    const index = code % 26;
    return String.fromCharCode(65 + index);
  }
  return '#';
}

export function ContactsPage() {
  const { token, friends, friendRequests, handleFriendRequest, startChat, remarks, updateRemark, deleteFriend, deleteLocalChatHistory } = useApp();
  const navigate = useNavigate();
  const { showToast } = useToast();

  const [currentView, setCurrentView] = useState<'list' | 'requests' | 'detail' | 'groups'>('list');
  const [selectedFriend, setSelectedFriend] = useState<any>(null);
  const [groups, setGroups] = useState<any[]>([]);
  const [loadingGroups, setLoadingGroups] = useState(false);

  useEffect(() => {
    if (currentView === 'groups' && token) {
      setLoadingGroups(true);
      fetch(`${API_BASE}/api/groups`, {
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        }
      })
      .then(res => res.json())
      .then(data => {
        if (Array.isArray(data)) {
          setGroups(data);
        }
      })
      .catch(err => console.error(err))
      .finally(() => setLoadingGroups(false));
    }
  }, [currentView, token]);

  const location = useLocation();
  const state = location.state as { showDetailOfFriendId?: string } | null;

  const groupedFriends = useMemo(() => {
    const groups: Record<string, any[]> = {};
    for (const f of friends) {
      const remark = remarks[f.id];
      const displayName = remark ? `${remark} (${f.nickname})` : f.nickname;
      const letter = getFirstLetter(displayName);
      if (!groups[letter]) groups[letter] = [];
      groups[letter].push({ ...f, displayName });
    }
    const sortedKeys = Object.keys(groups).sort((a, b) => {
      if (a === '#') return 1;
      if (b === '#') return -1;
      return a.localeCompare(b);
    });
    for (const key of sortedKeys) {
      groups[key].sort((a, b) => a.displayName.localeCompare(b.displayName));
    }
    return { keys: sortedKeys, groups };
  }, [friends, remarks]);

  const availableLetters = useMemo(() => {
    const all = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ#'.split('');
    return all.map(l => ({ letter: l, available: groupedFriends.keys.includes(l) }));
  }, [groupedFriends]);

  // Handle Android/browser back button for sub-views
  useEffect(() => {
    const onPopState = () => {
      if (currentView !== 'list') {
        setCurrentView('list');
        setSelectedFriend(null);
      }
    };
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, [currentView]);

  const fetchDetailedFriend = async (friendId: string, baseFriend: any) => {
    if (!token) return;
    try {
      const res = await fetch(`${API_BASE}/api/users/search?id=${friendId}`, {
        headers: {
          'Content-Type': 'application/json',
          'Authorization': `Bearer ${token}`
        }
      });
      if (res.ok) {
        const fullUser = await res.json();
        setSelectedFriend({
          ...baseFriend,
          ...fullUser,
          status: fullUser.bio || '开启新的一天！🌟'
        });
      }
    } catch (e) {
      console.error("Failed to fetch detailed profile", e);
    }
  };

  useEffect(() => {
    if (state?.showDetailOfFriendId) {
      const found = friends.find(f => f.id === state.showDetailOfFriendId) as any;
      if (found) {
        const detailedFriend = {
          ...found,
          status: found.status || '开启新的一天！🌟'
        };
        setSelectedFriend(detailedFriend);
        setCurrentView('detail');
        window.history.pushState({ view: 'detail' }, '');
        navigate(location.pathname, { replace: true, state: null });
        fetchDetailedFriend(found.id, detailedFriend);
      }
    }
  }, [state, friends, navigate, location.pathname, token]);

  const handleStartChat = (friendId: string, friendName: string) => {
    startChat(friendId, friendName);
    navigate('/chat');
  };

  const handleAcceptRequest = async (req: any) => {
    await handleFriendRequest(req.request_id, 'accepted');
    if (friendRequests.length <= 1) {
      setCurrentView('list');
    }
  };

  const handleIgnoreRequest = async (req: any) => {
    await handleFriendRequest(req.request_id, 'rejected');
    if (friendRequests.length <= 1) {
      setCurrentView('list');
    }
  };

  const handleFriendClick = (friend: any) => {
    const detailedFriend = {
      ...friend,
      status: friend.status || '开启新的一天！🌟'
    };
    setSelectedFriend(detailedFriend);
    setCurrentView('detail');
    window.history.pushState({ view: 'detail' }, '');
    fetchDetailedFriend(friend.id, detailedFriend);
  };

  const handleSetRemark = async () => {
    if (!selectedFriend) return;
    const currentRemark = remarks[selectedFriend.id] || '';
    const newRemark = await promptDialog({
      title: '设置备注',
      message: '请输入好友备注名（留空则取消备注）',
      defaultValue: currentRemark,
      confirmText: '保存',
      maxLength: 32,
    });
    if (newRemark !== null) {
      updateRemark(selectedFriend.id, newRemark);
      showToast('备注设置成功', 'success');
      setSelectedFriend((prev: any) => ({
        ...prev,
        remarkName: newRemark.trim() || undefined
      }));
    }
  };

  const handleDelete = async () => {
    if (!selectedFriend) return;
    const name = remarks[selectedFriend.id] || selectedFriend.nickname;
    const ok = await confirmDialog({
      title: '删除好友',
      message: `确定要删除好友 ${name} 吗？`,
      confirmText: '删除',
      danger: true,
    });
    if (ok) {
      await deleteFriend(selectedFriend.id);
      setCurrentView('list');
      setSelectedFriend(null);
    }
  };

  return (
    <div className="pane pane--plain ct-page">
      {/* RENDER VIEW: LIST */}
      {currentView === 'list' && (
        <>
          <header className="pane__header">
            <span className="pane__title">联系人</span>
            <div className="pane__toolbar">
              {friendRequests.length > 0 && (
                <button
                  type="button"
                  className="m3e-btn m3e-btn--sm m3e-btn--tonal"
                  title="查看好友申请"
                  onClick={() => { setCurrentView('requests'); window.history.pushState({ view: 'requests' }, ''); }}
                >
                  <span>新申请</span>
                  <span className="badge tabular">{friendRequests.length}</span>
                </button>
              )}
              <Link to="/add-friend" className="m3e-icon-btn m3e-icon-btn--sm m3e-icon-btn--filled" title="添加好友" aria-label="添加好友">
                <UserPlus />
              </Link>
            </div>
          </header>

          <div className="pane__body">
            <div className={`ct-scroll ${friends.length > 0 ? 'ct-scroll--index' : ''}`}>
              <div className="page__inner">
                {/* 群聊入口 */}
                <div className="list list--grouped">
                  <div
                    className="list-item"
                    role="button"
                    tabIndex={0}
                    onClick={() => { setCurrentView('groups'); window.history.pushState({ view: 'groups' }, ''); }}
                    onKeyDown={e => {
                      if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault();
                        setCurrentView('groups');
                        window.history.pushState({ view: 'groups' }, '');
                      }
                    }}
                  >
                    <span className="list-item__leading">
                      <GroupIcon size={20} />
                    </span>
                    <div className="list-item__body">
                      <span className="list-item__title">群聊</span>
                    </div>
                    <span className="list-item__trailing">
                      <ChevronRightIcon size={18} />
                    </span>
                  </div>
                </div>

                {friends.length === 0 ? (
                  <div className="empty-state">
                    <span className="icon-badge icon-badge--secondary">
                      <UserPlus />
                    </span>
                    <span className="empty-state__title">暂无联系人</span>
                    <span className="empty-state__desc">
                      添加好友后，会按首字母在这里分组显示。
                    </span>
                  </div>
                ) : (
                  <>
                    {groupedFriends.keys.map(letter => (
                      <section key={letter} id={`section-${letter}`} className="ct-group">
                        <div className="section-header ct-group__head">
                          <span className="section-header__title">{letter}</span>
                        </div>
                        <div className="list list--grouped">
                          {groupedFriends.groups[letter].map((f: any) => (
                            <div
                              key={f.id}
                              className="list-item"
                              role="button"
                              tabIndex={0}
                              onClick={() => handleFriendClick(f)}
                              onKeyDown={e => {
                                if (e.key === 'Enter' || e.key === ' ') {
                                  e.preventDefault();
                                  handleFriendClick(f);
                                }
                              }}
                            >
                              <span className="list-item__leading">
                                <Avatar name={f.displayName} url={f.avatar} size={40} />
                              </span>
                              <div className="list-item__body">
                                <span className="list-item__title">{f.displayName}</span>
                                <span className="list-item__subtitle">@{f.username}</span>
                              </div>
                            </div>
                          ))}
                        </div>
                      </section>
                    ))}
                    <div className="ct-footer">共 {friends.length} 位联系人</div>
                  </>
                )}
              </div>

              {friends.length > 0 && (
                <nav className="ct-az" aria-label="字母索引">
                  {availableLetters.map(({ letter, available }) => (
                    <span
                      key={letter}
                      className={`ct-az__letter ${available ? '' : 'is-disabled'}`}
                      onClick={() => {
                        if (available) {
                          document.getElementById(`section-${letter}`)?.scrollIntoView({ behavior: 'smooth' });
                        }
                      }}
                    >
                      {letter}
                    </span>
                  ))}
                </nav>
              )}
            </div>
          </div>
        </>
      )}

      {/* RENDER VIEW: REQUESTS */}
      {currentView === 'requests' && (
        <>
          <header className="pane__header">
            <div className="ct-head-start">
              <button type="button" className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm" onClick={() => navigate(-1)} title="返回" aria-label="返回">
                <BackIcon size={20} />
              </button>
              <span className="pane__title">好友申请</span>
            </div>
          </header>

          <div className="pane__body">
            <div className="page__inner">
              {friendRequests.length === 0 ? (
                <div className="empty-state">
                  <span className="icon-badge icon-badge--secondary">
                    <MessageSquareDashed />
                  </span>
                  <span className="empty-state__title">暂无好友申请</span>
                  <span className="empty-state__desc">新的好友申请会出现在这里。</span>
                </div>
              ) : (
                <div className="list list--grouped ct-list--actions">
                  {friendRequests.map(req => (
                    <div key={req.request_id} className="list-item">
                      <span className="list-item__leading">
                        <Avatar name={req.sender_nickname} url={req.sender_avatar} size={40} />
                      </span>
                      <div className="list-item__body">
                        <span className="list-item__title">{req.sender_nickname}</span>
                        <span className="list-item__subtitle">@{req.sender_username}</span>
                      </div>
                      <div className="list-item__trailing">
                        <button type="button" className="m3e-btn m3e-btn--filled m3e-btn--xs" onClick={() => handleAcceptRequest(req)}>同意</button>
                        <button type="button" className="m3e-btn m3e-btn--text m3e-btn--xs" onClick={() => handleIgnoreRequest(req)}>忽略</button>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        </>
      )}

      {/* RENDER VIEW: DETAIL */}
      {currentView === 'detail' && selectedFriend && (
        <>
          <header className="pane__header">
            <div className="ct-head-start">
              <button type="button" className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm" onClick={() => navigate(-1)} title="返回" aria-label="返回">
                <BackIcon size={20} />
              </button>
              <span className="pane__title">详细资料</span>
            </div>
          </header>

          <div className="pane__body">
            <div className="page__inner ct-inner--narrow">
              <article className="card card--hero ct-profile">
                <div className="profile-head">
                  <Avatar name={remarks[selectedFriend.id] || selectedFriend.nickname} url={selectedFriend.avatar} size={80} fontSize={32} />
                  <div className="ct-profile__text">
                    <span className="profile-head__name">{remarks[selectedFriend.id] || selectedFriend.nickname}</span>
                    {remarks[selectedFriend.id] && (
                      <span className="profile-head__sub">昵称：{selectedFriend.nickname}</span>
                    )}
                    <span className="profile-head__sub">@{selectedFriend.username}</span>
                  </div>
                </div>

                <p className="ct-status">{selectedFriend.status}</p>

                <div className="kv-card">
                  <div className="kv-row">
                    <span className="kv-row__key">性别</span>
                    <span className="kv-row__val">{selectedFriend.gender || '（保密）'}</span>
                  </div>
                  <div className="kv-row">
                    <span className="kv-row__key">生日</span>
                    <span className="kv-row__val tabular">{selectedFriend.birthday || '（未设置）'}</span>
                  </div>
                  <div className="kv-row">
                    <span className="kv-row__key">地区</span>
                    <span className="kv-row__val">
                      {[selectedFriend.country, selectedFriend.city].filter(Boolean).join(' - ') || '（未知）'}
                    </span>
                  </div>
                  <div className="kv-row">
                    <span className="kv-row__key">网站</span>
                    <span className="kv-row__val">
                      {selectedFriend.website ? (
                        <a className="ct-link" href={selectedFriend.website} target="_blank" rel="noreferrer">
                          {selectedFriend.website}
                        </a>
                      ) : '（无）'}
                    </span>
                  </div>
                  <div className="kv-row">
                    <span className="kv-row__key">职业</span>
                    <span className="kv-row__val">{selectedFriend.job || '（未设置）'}</span>
                  </div>
                </div>
              </article>

              <div className="ct-actions">
                <button
                  type="button"
                  className="m3e-btn m3e-btn--filled m3e-btn--sm btn-block"
                  onClick={() => handleStartChat(selectedFriend.id, remarks[selectedFriend.id] || selectedFriend.nickname)}
                >
                  发消息
                </button>
                <button type="button" className="m3e-btn m3e-btn--sm m3e-btn--tonal btn-block" onClick={handleSetRemark}>
                  设置备注
                </button>
                <button
                  type="button"
                  className="m3e-btn m3e-btn--sm m3e-btn--text btn-block ct-danger-ghost"
                  onClick={async () => {
                    const ok = await confirmDialog({
                      title: '清除聊天记录',
                      message: '确定要清除与该好友在当前浏览器上的聊天记录吗？此操作不可恢复。',
                      confirmText: '清除',
                      danger: true,
                    });
                    if (ok) {
                      await deleteLocalChatHistory(selectedFriend.id);
                      showToast('本地聊天记录已清除', 'success');
                    }
                  }}
                >
                  清除本地聊天记录
                </button>
                <button type="button" className="m3e-btn m3e-btn--sm m3e-btn--tonal m3e-btn--error-tonal btn-block" onClick={handleDelete}>
                  删除好友
                </button>
              </div>
            </div>
          </div>
        </>
      )}

      {/* RENDER VIEW: GROUPS */}
      {currentView === 'groups' && (
        <>
          <header className="pane__header">
            <div className="ct-head-start">
              <button type="button" className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm" onClick={() => navigate(-1)} title="返回" aria-label="返回">
                <BackIcon size={20} />
              </button>
              <span className="pane__title">群聊</span>
            </div>
          </header>

          <div className="pane__body">
            <div className="page__inner">
              {loadingGroups ? (
                <div className="ct-loading">
                  <div className="m3e-loading-indicator m3e-loading-indicator--sm" data-m3e="loading-indicator" role="progressbar" aria-label="加载中">
                    <div className="m3e-loading-indicator__shape" />
                  </div>
                  <span>加载中…</span>
                </div>
              ) : groups.length === 0 ? (
                <div className="empty-state">
                  <span className="icon-badge icon-badge--secondary">
                    <MessageSquareDashed />
                  </span>
                  <span className="empty-state__title">暂无加入的群聊</span>
                  <span className="empty-state__desc">在聊天页发起群聊后，会在这里显示。</span>
                </div>
              ) : (
                <div className="list list--grouped">
                  {groups.map(group => (
                    <div
                      key={group.id}
                      className="list-item"
                      role="button"
                      tabIndex={0}
                      onClick={() => {
                        startChat(group.id, group.name, true);
                        navigate('/chat');
                      }}
                      onKeyDown={e => {
                        if (e.key === 'Enter' || e.key === ' ') {
                          e.preventDefault();
                          startChat(group.id, group.name, true);
                          navigate('/chat');
                        }
                      }}
                    >
                      <span className="list-item__leading">
                        <Avatar name={group.name} url={group.avatar} size={40} />
                      </span>
                      <div className="list-item__body">
                        <span className="list-item__title">{group.name}</span>
                        <span className="list-item__subtitle">成员: {group.members?.length || 0}人</span>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        </>
      )}
    </div>
  );
}
