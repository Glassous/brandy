import '../styles/contacts.css';
import { useState } from 'react';
import { Search } from 'lucide-react';
import { useApp } from '../contexts/AppContext';
import { Link } from 'react-router-dom';
import { Avatar } from '../components/shared/Avatar';
import { BackIcon } from '../components/shared/Icons';
import { API_BASE } from '../config';

export function AddFriendPage() {
  const { addFriend, friends, user, token } = useApp();
  const [username, setUsername] = useState('');

  const [searching, setSearching] = useState(false);
  const [searchedUser, setSearchedUser] = useState<any>(null);
  const [searchError, setSearchError] = useState('');

  const [sending, setSending] = useState(false);

  const handleSearch = async (e: React.FormEvent) => {
    e.preventDefault();
    const queryName = username.trim();
    if (!queryName) return;

    setSearching(true);
    setSearchedUser(null);
    setSearchError('');

    try {
      const res = await fetch(`${API_BASE}/api/users/search?username=${encodeURIComponent(queryName)}`, {
        method: 'GET',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': `Bearer ${token}`
        }
      });

      if (res.status === 404) {
        setSearchError('未查找到该用户，请检查用户名拼写是否正确（系统不区分大小写）。');
      } else if (!res.ok) {
        setSearchError('搜索失败，网络连接异常或服务器错误。');
      } else {
        const data = await res.json();
        setSearchedUser(data);
      }
    } catch {
      setSearchError('网络故障，请稍后重试。');
    } finally {
      setSearching(false);
    }
  };

  const handleAddFriend = async () => {
    if (!searchedUser) return;
    setSending(true);
    const ok = await addFriend(searchedUser.username);
    if (ok) {
      setSearchedUser(null);
      setUsername('');
    }
    setSending(false);
  };

  const isSelf = searchedUser ? searchedUser.id === user?.id : false;
  const isAlreadyFriend = searchedUser ? friends.some(f => f.id === searchedUser.id) : false;

  const formatDate = (dateStr: string) => {
    if (!dateStr) return '';
    const d = new Date(dateStr);
    return `${d.getFullYear()}年${d.getMonth() + 1}月${d.getDate()}日`;
  };

  return (
    <div className="pane pane--plain ct-page">
      {/* Header */}
      <header className="pane__header">
        <div className="ct-head-start">
          <Link to="/contacts" className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm" title="返回联系人" aria-label="返回联系人">
            <BackIcon size={20} />
          </Link>
          <span className="pane__title">添加好友</span>
        </div>
      </header>

      <div className="pane__body">
        <div className="page__inner ct-inner--narrow">
          <div className="ct-intro">
            <div className="ct-intro__title">添加好友</div>
            <p className="ct-intro__desc">通过用户名搜索并查看账户信息</p>
          </div>

          {/* 搜索表单：填充式搜索框，无描边 */}
          <form onSubmit={handleSearch} className="ct-search">
            <div className="search-field">
              <Search size={18} />
              <input
                type="text"
                placeholder="输入好友用户名"
                aria-label="输入好友用户名"
                value={username}
                onChange={e => { setUsername(e.target.value); setSearchError(''); setSearchedUser(null); }}
                disabled={searching || sending}
                autoFocus
              />
            </div>
            <button type="submit" className="m3e-btn m3e-btn--filled m3e-btn--sm" disabled={searching || sending || !username.trim()}>
              {searching ? '搜索中...' : '搜索'}
            </button>
          </form>

          {/* 错误横幅 */}
          {searchError && (
            <div className="banner banner--danger ct-rise" role="alert">
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
                <path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z" />
                <line x1="12" y1="9" x2="12" y2="13" />
                <line x1="12" y1="17" x2="12.01" y2="17" />
              </svg>
              <div className="banner__body">
                <span className="banner__desc">{searchError}</span>
              </div>
            </div>
          )}

          {/* 搜索结果 */}
          {searchedUser && (
            <div className="list list--grouped ct-list--actions ct-result ct-rise">
              <div className="list-item list-item--three-line">
                <span className="list-item__leading">
                  <Avatar name={searchedUser.nickname} url={searchedUser.avatar} size={56} fontSize={22} />
                </span>
                <div className="list-item__body">
                  <span className="list-item__title">{searchedUser.nickname}</span>
                  <span className="list-item__subtitle">@{searchedUser.username}</span>
                  <span className="pill pill--neutral">加入社区：{formatDate(searchedUser.created_at)}</span>
                </div>
                <div className="list-item__trailing">
                  {isSelf ? (
                    <button type="button" className="m3e-btn m3e-btn--tonal m3e-btn--xs" disabled>
                      这是您自己
                    </button>
                  ) : isAlreadyFriend ? (
                    <button type="button" className="m3e-btn m3e-btn--tonal m3e-btn--xs" disabled>
                      已经是好友
                    </button>
                  ) : (
                    <button
                      type="button"
                      className="m3e-btn m3e-btn--filled m3e-btn--xs"
                      onClick={handleAddFriend}
                      disabled={sending}
                    >
                      {sending ? '发送中...' : '申请添加好友'}
                    </button>
                  )}
                </div>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
