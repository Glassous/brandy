import { createContext, useContext, useState, useEffect, useRef, useCallback, useMemo, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { useToast } from '../components/shared/Toast';
import { API_BASE, getWsUrl } from '../config';
import { LocalChatDB } from '../utils/indexedDB';

const MAX_TIMEOUT_MS = 2_147_483_647;

function getJwtExpMs(token: string): number | null {
  try {
    const payload = token.split('.')[1];
    if (!payload) return null;
    const json = JSON.parse(atob(payload.replace(/-/g, '+').replace(/_/g, '/')));
    return typeof json.exp === 'number' ? json.exp * 1000 : null;
  } catch {
    return null;
  }
}

function isJwtExpired(token: string): boolean {
  const expMs = getJwtExpMs(token);
  return expMs == null || expMs <= Date.now();
}

export interface User {
  id: string;
  username: string;
  nickname: string;
  avatar?: string;
  custom_transfer_path?: string;
  bio?: string;
  gender?: string;
  birthday?: string;
  country?: string;
  city?: string;
  website?: string;
  job?: string;
  email?: string;
  /** 持久化的 VIP 字段(来自用户资料, 可能与服务端当前状态略有延迟) */
  is_vip?: boolean;
  vip_expires_at?: string | null;
  /** 当前角色: free / vip, 由 vip status 决定 */
  role?: 'free' | 'vip' | 'admin';
}

export interface VipStatus {
  is_vip: boolean;
  effective: boolean;
  level: 'free' | 'vip';
  vip_expires_at: string | null;
  permanent: boolean;
  main_quota_bytes: number;
  recycle_quota_bytes: number;
  recycle_days: number;
}

export interface SystemDiskSettings {
  effective: {
    free_main_quota_bytes: number;
    vip_main_quota_bytes: number;
    free_recycle_quota_bytes: number;
    vip_recycle_quota_bytes: number;
    free_recycle_days: number;
    vip_recycle_days: number;
  };
}

export interface Message {
  id: string;
  sender_id: string;
  receiver_id?: string;
  group_id?: string;
  content: string;
  sender_name?: string;
  sender_avatar?: string;
  is_recalled?: boolean;
  recalled_at?: string;
  is_edited?: boolean;
  quote_id?: string;
  quote_sender_name?: string;
  quote_content?: string;
  reactions?: Record<string, string[]>;
  created_at: string;
}

export interface ChatSession {
  friend_id?: string;
  friend_name?: string;
  friend_remark?: string;
  friend_avatar?: string;
  group_id?: string;
  group_name?: string;
  group_avatar?: string;
  is_group?: boolean;
  last_message: string;
  last_msg_time: string;
  unread_count: number;
}

export interface Friend {
  id: string;
  username: string;
  nickname: string;
  remark?: string;
  avatar?: string;
}

export interface FriendRequest {
  request_id: string;
  sender_id: string;
  sender_username: string;
  sender_nickname: string;
  sender_avatar?: string;
  created_at: string;
}

interface AppCtx {
  token: string | null;
  user: User | null;
  chats: ChatSession[];
  friends: Friend[];
  friendRequests: FriendRequest[];
  messages: Message[];
  groupUpdateTrigger: number;
  activeChatFriendId: string | null;
  setActiveChatFriendId: (id: string | null) => void;
  login: (token: string, user: User) => void;
  logout: () => void;
  sendMessage: (receiverId: string, content: string, isGroup?: boolean) => void;
  sendQuoteMessage: (receiverId: string, content: string, quoteId: string, quoteSenderName: string, quoteContent: string, isGroup?: boolean) => void;
  recallMessage: (messageId: string) => Promise<boolean>;
  editMessage: (messageId: string, newContent: string) => Promise<boolean>;
  loadChatMessages: (friendId: string, isGroup?: boolean) => Promise<void>;
  addFriend: (username: string) => Promise<boolean>;
  handleFriendRequest: (requestId: string, status: 'accepted' | 'rejected') => Promise<void>;
  deleteFriend: (friendId: string) => Promise<void>;
  updateNickname: (newNickname: string) => Promise<boolean>;
  updateCustomTransferPath: (path: string) => Promise<boolean>;
  updateProfile: (profileData: Partial<User>) => Promise<boolean>;
  uploadAvatar: (file: File) => Promise<string | null>;
  startChat: (friendId: string, friendName: string, isGroup?: boolean) => void;
  fetchChats: () => Promise<void>;
  fetchFriends: () => Promise<void>;
  fetchFriendRequests: () => Promise<void>;
  hiddenChats: string[];
  remarks: Record<string, string>;
  pinnedChats: string[];
  hideChat: (friendId: string) => void;
  updateRemark: (friendId: string, remarkName: string) => void;
  togglePinChat: (friendId: string) => void;
  deleteLocalChatHistory: (friendId: string, isGroup?: boolean) => Promise<void>;
  deleteAllLocalChatHistories: () => Promise<void>;
  deleteLocalMessage: (messageId: string) => Promise<void>;
  deleteLocalMessages: (messageIds: string[]) => Promise<void>;
  createGroup: (name: string, members: string[]) => Promise<any>;
  fetchGroupDetail: (groupId: string) => Promise<any>;
  updateGroupName: (groupId: string, name: string) => Promise<boolean>;
  addGroupMembers: (groupId: string, members: string[]) => Promise<boolean>;
  removeGroupMember: (groupId: string, userId: string) => Promise<boolean>;
  addGroupAdmin: (groupId: string, userId: string) => Promise<boolean>;
  removeGroupAdmin: (groupId: string, userId: string) => Promise<boolean>;
  addAIMember: (groupId: string, name: string, personality: string) => Promise<boolean>;
  getAIMembers: (groupId: string) => Promise<any[]>;
  removeAIMember: (groupId: string, aiId: string) => Promise<boolean>;
  updateGroupAnnouncement: (groupId: string, announcement: string) => Promise<boolean>;
  dissolveGroup: (groupId: string) => Promise<boolean>;
  muteAllGroup: (groupId: string, muteAll: boolean) => Promise<boolean>;
  muteGroupMember: (groupId: string, userId: string, mute: boolean) => Promise<boolean>;
  fetchTrashItems: () => Promise<any[]>;
  restoreTrashItem: (itemId: string) => Promise<boolean>;
  deleteTrashItemPermanently: (itemId: string) => Promise<boolean>;
  clearTrashPermanently: () => Promise<boolean>;
  batchDeleteDiskItems: (itemIds: string[]) => Promise<boolean>;
  moveDiskItems: (itemIds: string[], targetParentId: string) => Promise<boolean>;
  copyDiskItems: (itemIds: string[], targetParentId: string) => Promise<boolean>;

  // === VIP & Settings ===
  vipStatus: VipStatus | null;
  systemDiskSettings: SystemDiskSettings | null;
  refreshVipStatus: () => Promise<VipStatus | null>;
  refreshSystemSettings: () => Promise<SystemDiskSettings | null>;
  redeemInviteCode: (code: string) => Promise<{ ok: boolean; message: string; is_vip?: boolean; vip_expires_at?: string | null; permanent?: boolean; added_months?: number }>;
}

const AppContext = createContext<AppCtx | null>(null);

export function AppProvider({ children }: { children: ReactNode }) {
  const { showToast } = useToast();
  const navigate = useNavigate();

  const [token, setToken] = useState<string | null>(localStorage.getItem('token'));
  const [user, setUser] = useState<User | null>(() => {
    try {
      const s = localStorage.getItem('user');
      return s ? JSON.parse(s) : null;
    } catch { return null; }
  });

  const [activeChatFriendId, setActiveChatFriendId] = useState<string | null>(null);
  const [chats, setChats] = useState<ChatSession[]>([]);

  const activeChatFriendIdRef = useRef<string | null>(null);
  const userRef = useRef<User | null>(null);

  useEffect(() => {
    activeChatFriendIdRef.current = activeChatFriendId;
  }, [activeChatFriendId]);

  useEffect(() => {
    userRef.current = user;
  }, [user]);
  const [friends, setFriends] = useState<Friend[]>([]);
  const [friendRequests, setFriendRequests] = useState<FriendRequest[]>([]);
  const [messages, setMessages] = useState<Message[]>([]);
  const [groupUpdateTrigger, setGroupUpdateTrigger] = useState(0);

  const [hiddenChats, setHiddenChats] = useState<string[]>([]);
  const [remarks, setRemarks] = useState<Record<string, string>>({});
  const [pinnedChats, setPinnedChats] = useState<string[]>([]);

  // VIP & 系统配置缓存
  const [vipStatus, setVipStatus] = useState<VipStatus | null>(null);
  const [systemDiskSettings, setSystemDiskSettings] = useState<SystemDiskSettings | null>(null);

  // Sync state with localStorage based on logged-in user
  useEffect(() => {
    if (user) {
      try {
        const h = localStorage.getItem(`brandy_hidden_chats_${user.id}`);
        setHiddenChats(h ? JSON.parse(h) : []);
      } catch { setHiddenChats([]); }

      try {
        const r = localStorage.getItem(`brandy_remarks_${user.id}`);
        setRemarks(r ? JSON.parse(r) : {});
      } catch { setRemarks({}); }

      try {
        const p = localStorage.getItem(`brandy_pinned_chats_${user.id}`);
        setPinnedChats(p ? JSON.parse(p) : []);
      } catch { setPinnedChats([]); }
    } else {
      setHiddenChats([]);
      setRemarks({});
      setPinnedChats([]);
    }
  }, [user]);

  const wsRef = useRef<WebSocket | null>(null);
  const reconnectRef = useRef<number | null>(null);
  const localDbRef = useRef<LocalChatDB | null>(null);
  const fetchChatsTimerRef = useRef<any>(null);
  const tokenRef = useRef(token);
  const logoutRef = useRef<() => void>(() => {});

  useEffect(() => {
    tokenRef.current = token;
  }, [token]);

  // Manage IndexedDB connection based on logged-in user
  useEffect(() => {
    if (user) {
      const db = new LocalChatDB(user.id);
      db.open()
        .then(() => {
          localDbRef.current = db;
        })
        .catch((err) => {
          console.error("Failed to open IndexedDB", err);
        });
      return () => {
        db.close();
        localDbRef.current = null;
      };
    } else {
      localDbRef.current = null;
    }
  }, [user]);

  const getHeaders = useMemo(() => ({
    'Content-Type': 'application/json',
    Authorization: `Bearer ${token}`,
  }), [token]);

  const authFetch = useCallback(async (input: RequestInfo | URL, init?: RequestInit) => {
    const res = await fetch(input, init);
    if (res.status === 401) {
      logoutRef.current();
    }
    return res;
  }, []);

  const fetchChats = useCallback(async () => {
    if (!token) return;
    try {
      const res = await authFetch(`${API_BASE}/api/chats`, { headers: getHeaders });
      if (res.ok) setChats(await res.json());
    } catch { /* ignore */ }
  }, [token, getHeaders]);

  const throttledFetchChats = useCallback(() => {
    if (fetchChatsTimerRef.current) {
      clearTimeout(fetchChatsTimerRef.current);
    }
    fetchChatsTimerRef.current = setTimeout(() => {
      fetchChats();
    }, 250);
  }, [fetchChats]);

  const fetchFriends = useCallback(async () => {
    if (!token) return;
    try {
      const res = await authFetch(`${API_BASE}/api/friends`, { headers: getHeaders });
      if (res.ok) {
        const data: Friend[] = await res.json();
        setFriends(data);
        // Sync remarks from backend
        const r: Record<string, string> = {};
        data.forEach(f => {
          if (f.remark) {
            r[f.id] = f.remark;
          }
        });
        setRemarks(r);
      }
    } catch { /* ignore */ }
  }, [token, getHeaders]);

  const fetchFriendRequests = useCallback(async () => {
    if (!token) return;
    try {
      const res = await authFetch(`${API_BASE}/api/friends/requests`, { headers: getHeaders });
      if (res.ok) setFriendRequests(await res.json());
    } catch { /* ignore */ }
  }, [token, getHeaders]);

  const loadChatMessages = useCallback(async (friendId: string, isGroup?: boolean) => {
    if (!token) return;

    const db = localDbRef.current;
    let localMsgs: Message[] = [];
    let deletedBefore: string | null = null;
    let lastSyncTime: string | null = null;

    if (db) {
      try {
        const syncState = await db.getSyncState(friendId);
        deletedBefore = syncState.deleted_before;
        lastSyncTime = syncState.last_sync_time;
        if (isGroup) {
          localMsgs = await db.getGroupMessages(friendId, deletedBefore);
        } else {
          localMsgs = await db.getMessages(friendId, deletedBefore);
        }
        setMessages(localMsgs);
        setChats(prev => prev.map(c => {
          const cId = c.is_group ? c.group_id : c.friend_id;
          return cId === friendId ? { ...c, unread_count: 0 } : c;
        }));
      } catch (err) {
        console.error("Failed to load local chat history", err);
      }
    }

    try {
      const since = lastSyncTime || "";

      const url = isGroup
        ? `${API_BASE}/api/groups/${friendId}/messages${since ? `?since=${since}` : ""}`
        : `${API_BASE}/api/chats/${friendId}/messages${since ? `?since=${since}` : ""}`;

      const res = await authFetch(url, { headers: getHeaders });
      if (res.ok) {
        const serverMsgs: Message[] = await res.json();
        if (db && serverMsgs.length > 0) {
          const messagesToSave = serverMsgs.map(m => isGroup ? { ...m, group_id: friendId } : { ...m, friend_id: friendId });
          await db.saveMessages(messagesToSave);
          
          const maxTime = serverMsgs.reduce((max, m) => !max || m.created_at > max ? m.created_at : max, since);
          await db.updateSyncState({
            friend_id: friendId,
            last_sync_time: maxTime,
            deleted_before: deletedBefore
          });
        }

        if (db) {
          const updatedMsgs = isGroup
            ? await db.getGroupMessages(friendId, deletedBefore)
            : await db.getMessages(friendId, deletedBefore);
          setMessages(updatedMsgs);
        } else {
          setMessages(serverMsgs);
        }

        setChats(prev => prev.map(c => {
          const cId = c.is_group ? c.group_id : c.friend_id;
          return cId === friendId ? { ...c, unread_count: 0 } : c;
        }));
        fetchChats();
      }
    } catch (err) {
      console.warn("Failed to fetch incremental history, offline mode", err);
    }
  }, [token, getHeaders, fetchChats]);

  const addFriend = useCallback(async (targetUsername: string): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/friends/request`, {
        method: 'POST',
        headers: getHeaders,
        body: JSON.stringify({ username: targetUsername }),
      });
      const data = await res.json();
      if (!res.ok) { showToast(data.error || '发送失败', 'error'); return false; }
      showToast(data.message || '申请已发送', 'success');
      fetchFriendRequests();
      return true;
    } catch { showToast('网络错误', 'error'); return false; }
  }, [token, getHeaders, fetchFriendRequests, showToast]);

  const handleFriendRequest = useCallback(async (requestId: string, status: 'accepted' | 'rejected') => {
    if (!token) return;
    try {
      const res = await authFetch(`${API_BASE}/api/friends/requests/${requestId}`, {
        method: 'PUT',
        headers: getHeaders,
        body: JSON.stringify({ status }),
      });
      if (!res.ok) { showToast((await res.json()).error || '处理失败', 'error'); return; }
      showToast(status === 'accepted' ? '已接受' : '已拒绝', 'success');
      fetchFriendRequests();
      fetchFriends();
      fetchChats();
    } catch { showToast('网络错误', 'error'); }
  }, [token, getHeaders, fetchFriendRequests, fetchFriends, fetchChats, showToast]);

  const hideChat = useCallback((friendId: string) => {
    if (!user) return;
    setHiddenChats(prev => {
      const next = prev.includes(friendId) ? prev : [...prev, friendId];
      localStorage.setItem(`brandy_hidden_chats_${user.id}`, JSON.stringify(next));
      return next;
    });
  }, [user]);

  const updateRemark = useCallback(async (friendId: string, remarkName: string) => {
    if (!token || !user) return;
    try {
      const res = await authFetch(`${API_BASE}/api/friends/${friendId}/remark`, {
        method: 'PUT',
        headers: getHeaders,
        body: JSON.stringify({ remark: remarkName.trim() }),
      });
      if (res.ok) {
        setRemarks(prev => {
          const next = { ...prev };
          if (remarkName.trim() === '') {
            delete next[friendId];
          } else {
            next[friendId] = remarkName.trim();
          }
          localStorage.setItem(`brandy_remarks_${user.id}`, JSON.stringify(next));
          return next;
        });
        fetchFriends();
        fetchChats();
      } else {
        showToast('更新备注失败', 'error');
      }
    } catch {
      showToast('更新备注失败，网络异常', 'error');
    }
  }, [token, user, getHeaders, fetchFriends, fetchChats, showToast]);

  const togglePinChat = useCallback((friendId: string) => {
    if (!user) return;
    setPinnedChats(prev => {
      const next = prev.includes(friendId)
        ? prev.filter(id => id !== friendId)
        : [...prev, friendId];
      localStorage.setItem(`brandy_pinned_chats_${user.id}`, JSON.stringify(next));
      return next;
    });
  }, [user]);

  const deleteFriend = useCallback(async (friendId: string) => {
    if (!token || !user) return;
    try {
      const res = await authFetch(`${API_BASE}/api/friends/${friendId}`, { method: 'DELETE', headers: getHeaders });
      if (!res.ok) { showToast((await res.json()).error || '删除失败', 'error'); return; }
      showToast('已删除', 'success');
      setActiveChatFriendId(null);

      // Clean up local friend metadata
      hideChat(friendId);
      
      // Clean up remark locally
      setRemarks(prev => {
        const next = { ...prev };
        delete next[friendId];
        localStorage.setItem(`brandy_remarks_${user.id}`, JSON.stringify(next));
        return next;
      });

      setPinnedChats(prev => {
        const next = prev.filter(id => id !== friendId);
        localStorage.setItem(`brandy_pinned_chats_${user.id}`, JSON.stringify(next));
        return next;
      });

      fetchFriends();
      fetchChats();
    } catch { showToast('网络错误', 'error'); }
  }, [token, user, getHeaders, fetchFriends, fetchChats, showToast, hideChat]);

  const updateProfile = useCallback(async (profileData: Partial<User>): Promise<boolean> => {
    if (!token || !user) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/user/profile`, {
        method: 'PUT',
        headers: getHeaders,
        body: JSON.stringify({
          nickname: profileData.nickname ?? user.nickname,
          custom_transfer_path: profileData.custom_transfer_path ?? user.custom_transfer_path ?? '',
          bio: profileData.bio ?? user.bio ?? '',
          gender: profileData.gender ?? user.gender ?? '',
          birthday: profileData.birthday ?? user.birthday ?? '',
          country: profileData.country ?? user.country ?? '',
          city: profileData.city ?? user.city ?? '',
          website: profileData.website ?? user.website ?? '',
          job: profileData.job ?? user.job ?? '',
        }),
      });
      const data = await res.json();
      if (!res.ok) { showToast(data.error || '修改失败', 'error'); return false; }
      const u = { ...user, ...profileData };
      setUser(u);
      localStorage.setItem('user', JSON.stringify(u));
      fetchChats();
      return true;
    } catch { showToast('网络错误', 'error'); return false; }
  }, [token, user, getHeaders, fetchChats, showToast]);

  const updateNickname = useCallback(async (newNickname: string): Promise<boolean> => {
    return updateProfile({ nickname: newNickname });
  }, [updateProfile]);

  const updateCustomTransferPath = useCallback(async (path: string): Promise<boolean> => {
    return updateProfile({ custom_transfer_path: path.trim() });
  }, [updateProfile]);

  const uploadAvatar = useCallback(async (file: File): Promise<string | null> => {
    if (!token || !user) return null;
    try {
      const formData = new FormData();
      formData.append('avatar', file);

      const res = await authFetch(`${API_BASE}/api/user/avatar`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${token}`,
        },
        body: formData,
      });

      const data = await res.json();
      if (!res.ok) {
        showToast(data.error || '上传头像失败', 'error');
        return null;
      }

      const u = { ...user, avatar: data.avatar };
      setUser(u);
      localStorage.setItem('user', JSON.stringify(u));
      
      showToast('头像已更新', 'success');
      fetchChats();
      fetchFriends();
      return data.avatar;
    } catch {
      showToast('网络错误，上传失败', 'error');
      return null;
    }
  }, [token, user, fetchChats, fetchFriends, showToast]);

  const startChat = useCallback((friendId: string, friendName: string, isGroup?: boolean) => {
    if (user) {
      setHiddenChats(prev => {
        if (prev.includes(friendId)) {
          const next = prev.filter(id => id !== friendId);
          localStorage.setItem(`brandy_hidden_chats_${user.id}`, JSON.stringify(next));
          return next;
        }
        return prev;
      });
    }
    setChats(prev => {
      const exists = prev.some(c => (isGroup ? c.group_id : c.friend_id) === friendId);
      if (exists) return prev;
      const newSession = isGroup ? {
        group_id: friendId,
        group_name: friendName,
        is_group: true,
        last_message: '',
        last_msg_time: new Date().toISOString(),
        unread_count: 0,
      } : {
        friend_id: friendId,
        friend_name: friendName,
        last_message: '',
        last_msg_time: new Date().toISOString(),
        unread_count: 0,
      };
      return [newSession, ...prev];
    });
    setActiveChatFriendId(friendId);
  }, [user]);

  const sendMessage = useCallback((receiverId: string, content: string, isGroup?: boolean) => {
    if (wsRef.current?.readyState === WebSocket.OPEN) {
      wsRef.current.send(JSON.stringify({
        event: 'message',
        data: isGroup ? { group_id: receiverId, content } : { receiver_id: receiverId, content },
      }));
    } else {
      showToast('消息发送失败，正在重连...', 'error');
    }
  }, [showToast]);

  const sendQuoteMessage = useCallback((receiverId: string, content: string, quoteId: string, quoteSenderName: string, quoteContent: string, isGroup?: boolean) => {
    if (wsRef.current?.readyState === WebSocket.OPEN) {
      wsRef.current.send(JSON.stringify({
        event: 'message',
        data: isGroup ? {
          group_id: receiverId,
          content,
          quote_id: quoteId,
          quote_sender_name: quoteSenderName,
          quote_content: quoteContent
        } : {
          receiver_id: receiverId,
          content,
          quote_id: quoteId,
          quote_sender_name: quoteSenderName,
          quote_content: quoteContent
        },
      }));
    } else {
      showToast('消息发送失败，正在重连...', 'error');
    }
  }, [showToast]);

  const recallMessage = useCallback(async (messageId: string): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/chats/messages/${messageId}/recall`, {
        method: 'POST',
        headers: getHeaders,
      });
      const data = await res.json();
      if (res.ok) {
        showToast('消息已撤回', 'success');
        return true;
      } else {
        showToast(data.error || '撤回失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误，撤回失败', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const editMessage = useCallback(async (messageId: string, newContent: string): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/chats/messages/${messageId}/edit`, {
        method: 'PUT',
        headers: getHeaders,
        body: JSON.stringify({ content: newContent }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast('消息已修改', 'success');
        return true;
      } else {
        showToast(data.error || '编辑失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误，编辑失败', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const createGroup = useCallback(async (name: string, members: string[]) => {
    if (!token) return null;
    try {
      const res = await authFetch(`${API_BASE}/api/groups`, {
        method: 'POST',
        headers: getHeaders,
        body: JSON.stringify({ name, members }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast('群聊创建成功', 'success');
        fetchChats();
        return data;
      } else {
        showToast(data.error || '创建群聊失败', 'error');
        return null;
      }
    } catch {
      showToast('网络错误，创建群聊失败', 'error');
      return null;
    }
  }, [token, getHeaders, fetchChats, showToast]);

  const fetchGroupDetail = useCallback(async (groupId: string) => {
    if (!token) return null;
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}`, { headers: getHeaders });
      if (res.ok) {
        return await res.json();
      }
    } catch { /* ignore */ }
    return null;
  }, [token, getHeaders]);

  const updateGroupName = useCallback(async (groupId: string, name: string) => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}`, {
        method: 'PUT',
        headers: getHeaders,
        body: JSON.stringify({ name }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast('群名已更新', 'success');
        fetchChats();
        return true;
      } else {
        showToast(data.error || '修改群名失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误，修改失败', 'error');
      return false;
    }
  }, [token, getHeaders, fetchChats, showToast]);

  const addGroupMembers = useCallback(async (groupId: string, members: string[]) => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}/members`, {
        method: 'POST',
        headers: getHeaders,
        body: JSON.stringify({ members }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast('邀请成功', 'success');
        return true;
      } else {
        showToast(data.error || '邀请失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误，邀请失败', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const removeGroupMember = useCallback(async (groupId: string, userId: string) => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}/members/${userId}`, {
        method: 'DELETE',
        headers: getHeaders,
      });
      const data = await res.json();
      if (res.ok) {
        showToast(userId === user?.id ? '已退群' : '已移出群聊', 'success');
        fetchChats();
        return true;
      } else {
        showToast(data.error || '移出群聊失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误，操作失败', 'error');
      return false;
    }
  }, [token, user, getHeaders, fetchChats, showToast]);

  const addGroupAdmin = useCallback(async (groupId: string, userId: string) => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}/admins`, {
        method: 'POST',
        headers: getHeaders,
        body: JSON.stringify({ user_id: userId }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast('设置管理员成功', 'success');
        return true;
      } else {
        showToast(data.error || '设置管理员失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const removeGroupAdmin = useCallback(async (groupId: string, userId: string) => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}/admins/${userId}`, {
        method: 'DELETE',
        headers: getHeaders,
      });
      const data = await res.json();
      if (res.ok) {
        showToast('取消管理员成功', 'success');
        return true;
      } else {
        showToast(data.error || '操作失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const addAIMember = useCallback(async (groupId: string, name: string, personality: string) => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}/ai-members`, {
        method: 'POST',
        headers: getHeaders,
        body: JSON.stringify({ name, personality }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast('AI成员添加成功', 'success');
        return true;
      } else {
        showToast(data.error || '添加AI成员失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const getAIMembers = useCallback(async (groupId: string) => {
    if (!token) return [];
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}/ai-members`, { headers: getHeaders });
      if (res.ok) {
        return await res.json();
      }
    } catch { /* ignore */ }
    return [];
  }, [token, getHeaders]);

  const removeAIMember = useCallback(async (groupId: string, aiId: string) => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}/ai-members/${aiId}`, {
        method: 'DELETE',
        headers: getHeaders,
      });
      const data = await res.json();
      if (res.ok) {
        showToast('AI成员已移除', 'success');
        return true;
      } else {
        showToast(data.error || '移除AI成员失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const updateGroupAnnouncement = useCallback(async (groupId: string, announcement: string): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}/announcement`, {
        method: 'PUT',
        headers: getHeaders,
        body: JSON.stringify({ announcement }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast('群公告已更新', 'success');
        return true;
      } else {
        showToast(data.error || '更新失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const dissolveGroup = useCallback(async (groupId: string): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}/dissolve`, {
        method: 'DELETE',
        headers: getHeaders,
      });
      const data = await res.json();
      if (res.ok) {
        showToast('群聊已解散', 'success');
        setActiveChatFriendId(null);
        fetchChats();
        return true;
      } else {
        showToast(data.error || '操作失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, fetchChats, showToast]);

  const muteAllGroup = useCallback(async (groupId: string, muteAll: boolean): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}/mute-all`, {
        method: 'POST',
        headers: getHeaders,
        body: JSON.stringify({ mute_all: muteAll }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast(muteAll ? '已开启全体禁言' : '已解除全体禁言', 'success');
        return true;
      } else {
        showToast(data.error || '操作失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const muteGroupMember = useCallback(async (groupId: string, userId: string, mute: boolean): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/groups/${groupId}/mute-member`, {
        method: 'POST',
        headers: getHeaders,
        body: JSON.stringify({ user_id: userId, mute }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast(mute ? '已禁言该成员' : '已解除禁言', 'success');
        return true;
      } else {
        showToast(data.error || '操作失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const fetchTrashItems = useCallback(async (): Promise<any[]> => {
    if (!token) return [];
    try {
      const res = await authFetch(`${API_BASE}/api/disk/trash`, { headers: getHeaders });
      if (res.ok) return await res.json();
    } catch { /* ignore */ }
    return [];
  }, [token, getHeaders]);

  const restoreTrashItem = useCallback(async (itemId: string): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/disk/trash/${itemId}/restore`, {
        method: 'POST',
        headers: getHeaders,
      });
      const data = await res.json();
      if (res.ok) {
        showToast('已还原文件', 'success');
        return true;
      } else {
        showToast(data.error || '还原失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const deleteTrashItemPermanently = useCallback(async (itemId: string): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/disk/trash/${itemId}`, {
        method: 'DELETE',
        headers: getHeaders,
      });
      const data = await res.json();
      if (res.ok) {
        showToast('已彻底删除', 'success');
        return true;
      } else {
        showToast(data.error || '删除失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const clearTrashPermanently = useCallback(async (): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/disk/trash/clear`, {
        method: 'POST',
        headers: getHeaders,
      });
      const data = await res.json();
      if (res.ok) {
        showToast('回收站已清空', 'success');
        return true;
      } else {
        showToast(data.error || '清空失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const batchDeleteDiskItems = useCallback(async (itemIds: string[]): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/disk/items/batch-delete`, {
        method: 'POST',
        headers: getHeaders,
        body: JSON.stringify({ item_ids: itemIds }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast('已移入回收站', 'success');
        return true;
      } else {
        showToast(data.error || '删除失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const moveDiskItems = useCallback(async (itemIds: string[], targetParentId: string): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/disk/items/move`, {
        method: 'POST',
        headers: getHeaders,
        body: JSON.stringify({ item_ids: itemIds, target_parent_id: targetParentId }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast('移动成功', 'success');
        return true;
      } else {
        showToast(data.error || '移动失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  const copyDiskItems = useCallback(async (itemIds: string[], targetParentId: string): Promise<boolean> => {
    if (!token) return false;
    try {
      const res = await authFetch(`${API_BASE}/api/disk/items/copy`, {
        method: 'POST',
        headers: getHeaders,
        body: JSON.stringify({ item_ids: itemIds, target_parent_id: targetParentId }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast('复制成功', 'success');
        return true;
      } else {
        showToast(data.error || '复制失败', 'error');
        return false;
      }
    } catch {
      showToast('网络错误', 'error');
      return false;
    }
  }, [token, getHeaders, showToast]);

  // ============ VIP & 系统设置 ============
  const refreshVipStatus = useCallback(async (): Promise<VipStatus | null> => {
    if (!token) return null;
    try {
      const res = await authFetch(`${API_BASE}/api/vip/status`, { headers: getHeaders });
      if (res.ok) {
        const data: VipStatus = await res.json();
        setVipStatus(data);
        // 同步到 user (便于其它组件单点读取)
        setUser(prev => prev ? { ...prev, is_vip: data.is_vip, vip_expires_at: data.vip_expires_at, role: data.level as any } : prev);
        return data;
      }
    } catch { /* ignore */ }
    return null;
  }, [token, getHeaders]);

  const refreshSystemSettings = useCallback(async (): Promise<SystemDiskSettings | null> => {
    if (!token) return null;
    try {
      const res = await authFetch(`${API_BASE}/api/system/settings`, { headers: getHeaders });
      if (res.ok) {
        const data: SystemDiskSettings = await res.json();
        setSystemDiskSettings(data);
        return data;
      }
    } catch { /* ignore */ }
    return null;
  }, [token, getHeaders]);

  const redeemInviteCode = useCallback(async (code: string) => {
    if (!token) return { ok: false, message: '未登录' };
    try {
      const res = await authFetch(`${API_BASE}/api/vip/redeem`, {
        method: 'POST',
        headers: getHeaders,
        body: JSON.stringify({ code }),
      });
      const data = await res.json();
      if (res.ok) {
        showToast(data.permanent ? '已升级为永久VIP' : 'VIP 时间已叠加', 'success');
        await refreshVipStatus();
        return { ok: true, message: data.permanent ? '已升级为永久VIP' : 'VIP 时间已叠加', ...data };
      }
      return { ok: false, message: data.error || '兑换失败' };
    } catch (err) {
      return { ok: false, message: '网络错误' };
    }
  }, [token, getHeaders, showToast, refreshVipStatus]);

  const login = useCallback((newToken: string, loggedUser: User) => {
    tokenRef.current = newToken;
    setToken(newToken);
    setUser(loggedUser);
    localStorage.setItem('token', newToken);
    localStorage.setItem('user', JSON.stringify(loggedUser));
    setActiveChatFriendId(null);
  }, []);

  const logout = useCallback(() => {
    const hadSession = !!tokenRef.current || !!localStorage.getItem('token');
    if (!hadSession) {
      navigate('/login', { replace: true });
      return;
    }
    tokenRef.current = null;
    wsRef.current?.close();
    wsRef.current = null;
    if (reconnectRef.current) { clearTimeout(reconnectRef.current); reconnectRef.current = null; }
    setToken(null);
    setUser(null);
    setChats([]);
    setFriends([]);
    setFriendRequests([]);
    setMessages([]);
    setActiveChatFriendId(null);
    localStorage.removeItem('token');
    const host = window as Window & { mygo?: { call: (method: string, arg: string) => Promise<unknown> } };
    void host.mygo?.call('Transfer.Call', '{"op":"logout"}').catch(() => {});
    localStorage.removeItem('user');
    showToast('已登出', 'info');
    navigate('/login', { replace: true });
  }, [showToast, navigate]);

  useEffect(() => {
    logoutRef.current = logout;
  }, [logout]);

  useEffect(() => {
    if (!token) return;
    if (isJwtExpired(token)) {
      logout();
      return;
    }
    let timeoutId: number;
    const schedule = () => {
      const remaining = (getJwtExpMs(token) ?? 0) - Date.now();
      if (remaining <= 0) {
        logout();
        return;
      }
      timeoutId = window.setTimeout(schedule, Math.min(remaining, MAX_TIMEOUT_MS));
    };
    schedule();
    return () => clearTimeout(timeoutId);
  }, [token, logout]);

  const deleteLocalChatHistory = useCallback(async (friendId: string, isGroup?: boolean) => {
    const db = localDbRef.current;
    if (!db) return;
    try {
      const session = chats.find(c => (isGroup ? c.group_id : c.friend_id) === friendId);
      const nowStr = session?.last_msg_time || new Date().toISOString();
      if (isGroup) {
        await db.clearGroupMessages(friendId);
      } else {
        await db.clearMessages(friendId);
      }
      const current = await db.getSyncState(friendId);
      await db.updateSyncState({
        ...current,
        deleted_before: nowStr
      });
      if (activeChatFriendId === friendId) {
        setMessages([]);
      }
      hideChat(friendId);
      showToast("本地聊天记录已清除", "success");
      fetchChats();
    } catch (err) {
      console.error(err);
      showToast("清除聊天记录失败", "error");
    }
  }, [activeChatFriendId, chats, hideChat, fetchChats, showToast]);

  const deleteAllLocalChatHistories = useCallback(async () => {
    const db = localDbRef.current;
    if (!db || !user) return;
    try {
      const bufferTime = new Date(Date.now() - 5000).toISOString();
      await db.clearAllMessages();
      await db.updateAllSyncStates(bufferTime);
      setMessages([]);
      
      const allChatIds = chats.map(c => c.group_id || c.friend_id).filter((id): id is string => !!id);
      setHiddenChats(allChatIds);
      localStorage.setItem(`brandy_hidden_chats_${user.id}`, JSON.stringify(allChatIds));

      showToast("所有本地聊天记录已清除", "success");
      fetchChats();
    } catch (err) {
      console.error(err);
      showToast("清除所有聊天记录失败", "error");
    }
  }, [user, chats, fetchChats, showToast]);

  const deleteLocalMessage = useCallback(async (messageId: string) => {
    const db = localDbRef.current;
    if (!db) return;
    try {
      await db.deleteMessage(messageId);
      setMessages(prev => prev.filter(m => m.id !== messageId));
      showToast("消息已删除", "success");
      fetchChats();
    } catch (err) {
      console.error(err);
      showToast("删除消息失败", "error");
    }
  }, [fetchChats, showToast]);

  const deleteLocalMessages = useCallback(async (messageIds: string[]) => {
    const db = localDbRef.current;
    if (!db) return;
    try {
      await db.deleteMessages(messageIds);
      setMessages(prev => prev.filter(m => !messageIds.includes(m.id)));
      showToast("选中的消息已删除", "success");
      fetchChats();
    } catch (err) {
      console.error(err);
      showToast("删除消息失败", "error");
    }
  }, [fetchChats, showToast]);

  // WebSocket connection
  useEffect(() => {
    if (!token) return;

    const connect = async () => {
      if (wsRef.current) return;
      let wsUrl = getWsUrl(token, false);
      try {
        const ticketRes = await fetch(`${API_BASE}/api/ws/ticket`, {
          method: 'POST',
          headers: { Authorization: `Bearer ${token}` },
        });
        if (ticketRes.ok) {
          const data = await ticketRes.json();
          if (data?.ticket) {
            wsUrl = getWsUrl(data.ticket, true);
          }
        }
      } catch {
        // Fallback to legacy token query if ticket endpoint is temporarily unreachable
      }
      if (!tokenRef.current || wsRef.current) return;
      const ws = new WebSocket(wsUrl);
      wsRef.current = ws;

      const handleWSPayload = (raw: string) => {
        try {
          const msg = JSON.parse(raw);
          if (msg.event === 'message') {
            const m: Message = msg.data;
            const currentUser = userRef.current;
            const currentActiveFriendId = activeChatFriendIdRef.current;

            if (currentUser) {
              const isGroupMsg = !!m.group_id;
              const partnerId = isGroupMsg ? m.group_id! : (m.sender_id === currentUser.id ? m.receiver_id! : m.sender_id);
              
              // Save received message to IndexedDB and update sync_states
              const db = localDbRef.current;
              if (db) {
                const savePayload = isGroupMsg ? { ...m, group_id: partnerId } : { ...m, friend_id: partnerId };
                db.saveMessages([savePayload]).then(async () => {
                  const state = await db.getSyncState(partnerId);
                  await db.updateSyncState({
                    ...state,
                    last_sync_time: m.created_at
                  });
                }).catch(err => {
                  console.error("Failed to save real-time message to IndexedDB", err);
                });
              }

              // Auto show hidden chat on new message
              setHiddenChats(prev => {
                if (prev.includes(partnerId)) {
                  const next = prev.filter(id => id !== partnerId);
                  localStorage.setItem(`brandy_hidden_chats_${currentUser.id}`, JSON.stringify(next));
                  return next;
                }
                return prev;
              });

              // Only append to active chat room messages to avoid cross-chat bleeding (replace streaming placeholder if same id)
              if (partnerId === currentActiveFriendId) {
                setMessages(prev => {
                  const idx = prev.findIndex(x => x.id === m.id);
                  if (idx >= 0) {
                    const next = [...prev];
                    next[idx] = m;
                    return next;
                  }
                  return [...prev, m];
                });
              }
            }
            throttledFetchChats();
          } else if (msg.event === 'ai_stream_start') {
            const d = msg.data;
            if (d?.group_id === activeChatFriendIdRef.current) {
              setMessages(prev => prev.some(x => x.id === d.id) ? prev : [...prev, {
                id: d.id,
                sender_id: d.sender_id,
                group_id: d.group_id,
                content: '',
                sender_name: d.sender_name,
                sender_avatar: d.sender_avatar,
                created_at: d.created_at || new Date().toISOString(),
              }]);
            }
          } else if (msg.event === 'ai_stream_delta') {
            const d = msg.data;
            if (d?.group_id === activeChatFriendIdRef.current) {
              setMessages(prev => prev.map(m => m.id === d.id ? { ...m, content: (m.content || '') + (d.delta || '') } : m));
            }
          } else if (msg.event === 'ai_stream_done') {
            const d: Message = msg.data;
            if (d?.group_id === activeChatFriendIdRef.current) {
              setMessages(prev => prev.map(m => m.id === d.id ? d : m));
            }
          } else if (msg.event === 'message_reaction') {
            const d = msg.data;
            setMessages(prev => prev.map(m => m.id === d.message_id ? { ...m, reactions: d.reactions } : m));
          } else if (msg.event === 'friend_request' || msg.event === 'friend_update') {
            fetchFriendRequests();
            fetchFriends();
            throttledFetchChats();
          } else if (msg.event === 'messages_read' || msg.event === 'typing' || msg.event === 'group_pins_update' || msg.event === 'group_space_update') {
            window.dispatchEvent(new CustomEvent(`brandy-${msg.event}`, { detail: msg.data }));
          } else if (msg.event === 'message_recall') {
            const data = msg.data;
            const messageId = data.message_id;
            setMessages(prev => prev.map(m => m.id === messageId ? { ...m, is_recalled: true, recalled_at: data.recalled_at || new Date().toISOString() } : m));
            const db = localDbRef.current;
            if (db) {
              db.getMessage(messageId).then(m => {
                if (m) {
                  m.is_recalled = true;
                  m.recalled_at = data.recalled_at || new Date().toISOString();
                  db.saveMessages([m]).catch(err => console.error("Recall DB update failed", err));
                }
              });
            }
            throttledFetchChats();
          } else if (msg.event === 'message_edit') {
            const data = msg.data;
            const messageId = data.message_id;
            const content = data.content;
            setMessages(prev => prev.map(m => m.id === messageId ? { ...m, content, is_edited: true } : m));
            const db = localDbRef.current;
            if (db) {
              db.getMessage(messageId).then(m => {
                if (m) {
                  m.content = content;
                  m.is_edited = true;
                  db.saveMessages([m]).catch(err => console.error("Edit DB update failed", err));
                }
              });
            }
            throttledFetchChats();
          } else if (msg.event === 'group_dissolved') {
            const data = msg.data;
            const dissolvedGroupId = data.group_id;
            showToast('该群聊已解散', 'info');
            if (activeChatFriendIdRef.current === dissolvedGroupId) {
              setActiveChatFriendId(null);
            }
            fetchChats();
          } else if (msg.event === 'group_mute_all' || msg.event === 'group_mute_member' || msg.event === 'group_announcement_update') {
            setGroupUpdateTrigger(prev => prev + 1);
            fetchChats();
          } else if (msg.event === 'game_update') {
            window.dispatchEvent(new CustomEvent('brandy-game-update', { detail: msg.data }));
          } else if (msg.event === 'error') {
            showToast(msg.data.message, 'error');
          }
        } catch (err) {
          console.error('WS message parse error:', err);
        }
      };

      ws.onmessage = (e) => {
        if (typeof e.data !== 'string') return;
        const lines = e.data.split('\n');
        for (const line of lines) {
          const trimmed = line.trim();
          if (trimmed) handleWSPayload(trimmed);
        }
      };

      ws.onclose = () => {
        wsRef.current = null;
        const currentToken = tokenRef.current;
        if (!currentToken || isJwtExpired(currentToken)) {
          if (currentToken) logoutRef.current();
          return;
        }
        reconnectRef.current = window.setTimeout(connect, 3000);
      };

      ws.onerror = () => ws.close();
    };

    connect();

    return () => {
      wsRef.current?.close();
      wsRef.current = null;
      if (reconnectRef.current) { clearTimeout(reconnectRef.current); reconnectRef.current = null; }
      if (fetchChatsTimerRef.current) { clearTimeout(fetchChatsTimerRef.current); fetchChatsTimerRef.current = null; }
    };
  }, [token, fetchChats]);

  // Initial data load
  const initialLoadDone = useRef(false);
  useEffect(() => {
    if (token && !initialLoadDone.current) {
      initialLoadDone.current = true;
      fetchChats();
      fetchFriends();
      fetchFriendRequests();
      refreshVipStatus();
      refreshSystemSettings();
    }
    if (!token) initialLoadDone.current = false;
  }, [token, fetchChats, fetchFriends, fetchFriendRequests, refreshVipStatus, refreshSystemSettings]);

  // 定时刷新 VIP 状态(每 60 秒)  // 不阻塞启动, 仅在 token 存在时启用
  useEffect(() => {
    if (!token) return;
    const i = setInterval(() => {
      refreshVipStatus();
    }, 60_000);
    return () => clearInterval(i);
  }, [token, refreshVipStatus]);

  // Fallback poll friend requests at a relaxed interval (real-time pushes arrive via WS)
  useEffect(() => {
    if (!token) return;
    const i = setInterval(fetchFriendRequests, 120_000);
    return () => clearInterval(i);
  }, [token, fetchFriendRequests]);

  return (
    <AppContext.Provider value={{
      token, user, chats, friends, friendRequests, messages,
      activeChatFriendId, setActiveChatFriendId, groupUpdateTrigger,
      login, logout, sendMessage, sendQuoteMessage, recallMessage, editMessage, loadChatMessages,
      addFriend, handleFriendRequest, deleteFriend, updateNickname, updateCustomTransferPath, updateProfile, startChat,
      fetchChats, fetchFriends, fetchFriendRequests,
      hiddenChats, remarks, pinnedChats, hideChat, updateRemark, togglePinChat,
      uploadAvatar,
      deleteLocalChatHistory,
      deleteAllLocalChatHistories,
      deleteLocalMessage,
      deleteLocalMessages,
      createGroup,
      fetchGroupDetail,
      updateGroupName,
      addGroupMembers,
      removeGroupMember,
      addGroupAdmin,
      removeGroupAdmin,
      addAIMember,
      getAIMembers,
      removeAIMember,
      updateGroupAnnouncement,
      dissolveGroup,
      muteAllGroup,
      muteGroupMember,
      fetchTrashItems,
      restoreTrashItem,
      deleteTrashItemPermanently,
      clearTrashPermanently,
      batchDeleteDiskItems,
      moveDiskItems,
      copyDiskItems,
      vipStatus,
      systemDiskSettings,
      refreshVipStatus,
      refreshSystemSettings,
      redeemInviteCode,
    }}>
      {children}
    </AppContext.Provider>
  );
}

export function useApp() {
  const ctx = useContext(AppContext);
  if (!ctx) throw new Error('useApp must be inside AppProvider');
  return ctx;
}
