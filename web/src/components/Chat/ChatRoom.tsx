import React, { useState, useEffect, useRef, useMemo, useCallback } from 'react';
import { Avatar } from '../shared/Avatar';
import { CloseIcon, BackIcon, InviteIcon, AdminIcon, KickIcon, BotIcon, HorizontalDotsIcon } from '../shared/Icons';
import { useApp, type Message } from '../../contexts/AppContext';
import { useToast } from '../shared/Toast';
import { confirmDialog, promptDialog } from '../shared/GlobalDialogs';
import { API_BASE } from '../../config';
import COS from 'cos-js-sdk-v5';
import { calculateContextMenuPosition, calculatePopoverPosition } from '../../utils/popupPosition';
import CloudFilePicker from './CloudFilePicker';
import PendingFilesBar, { type PendingFile } from './PendingFilesBar';
import ChatBundleCard from './ChatBundleCard';
import { usePreview } from '../preview/PreviewContext';
import { inferPreviewType, type PreviewItem } from '../preview/previewTypes';
import { ChatMediaContext, type MediaItem } from './ChatMediaContext';
import { Folder, File, Trash2, Upload, Plus, Edit3, ArrowLeft } from 'lucide-react';
import GameRoomModal from './GameRoomModal';
import EmojiPicker from '../EmojiPicker/EmojiPicker';
import { AnimatedPortal } from '../shared/AnimatedPortal';
import { Portal } from '../shared/Portal';
import '../../styles/chat-room.css';
interface ChatRoomProps {

  currentUserId: string;
  chatId: string;
  isGroup?: boolean;
  chatName?: string;
  chatAvatar?: string;
  messages: Message[];
  onSend: (chatId: string, content: string) => void;
  onLoad: (chatId: string, isGroup?: boolean) => Promise<void>;
  onBack?: () => void;
  highlightedMessageId?: string | null;
  onClearHighlight?: () => void;
}

interface FileShareData {
  type: string;
  file_id: string;
  file_name: string;
  file_size: number;
  url?: string;
  is_folder?: boolean;
}

function FileShareCard({ fileShareData, isOwn }: { fileShareData: FileShareData; isOwn: boolean }) {
  const { token } = useApp();
  const { showToast } = useToast();
  const [transferred, setTransferred] = useState(false);
  const [checking, setChecking] = useState(true);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (isOwn) {
      setChecking(false);
      return;
    }
    const checkStatus = async () => {
      try {
        const res = await fetch(`${API_BASE}/api/disk/check-transfer/${fileShareData.file_id}`, {
          headers: {
            'Content-Type': 'application/json',
            Authorization: `Bearer ${token}`,
          },
        });
        if (res.ok) {
          const data = await res.json();
          setTransferred(data.transferred);
        }
      } catch { /* ignore */ }
      finally {
        setChecking(false);
      }
    };
    checkStatus();
  }, [fileShareData.file_id, isOwn, token]);

  const handleTransfer = async () => {
    setSaving(true);
    try {
      const res = await fetch(`${API_BASE}/api/disk/transfer`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify(
          fileShareData.is_folder
            ? { folder_id: fileShareData.file_id }
            : { file_id: fileShareData.file_id }
        ),
      });
      const data = await res.json();
      if (res.ok) {
        setTransferred(true);
        showToast('转存成功并已物理复制为您的独立文件！', 'success');
      } else {
        showToast(data.error || '转存失败', 'error');
      }
    } catch {
      showToast('网络错误，转存失败', 'error');
    } finally {
      setSaving(false);
    }
  };

  const formatBytes = (bytes: number, decimals = 1) => {
    if (bytes === 0) return '0 B';
    const k = 1024;
    const dm = decimals < 0 ? 0 : decimals;
    const sizes = ['B', 'KB', 'MB', 'GB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return parseFloat((bytes / Math.pow(k, i)).toFixed(dm)) + ' ' + sizes[i];
  };

  const getFileIcon = (fileName: string) => {
    const ext = fileName.split('.').pop()?.toLowerCase();
    if (['jpg', 'jpeg', 'png', 'gif', 'webp', 'svg'].includes(ext || '')) {
      return (
        <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <rect x="3" y="3" width="18" height="18" rx="2" ry="2" />
          <circle cx="8.5" cy="8.5" r="1.5" />
          <polyline points="21 15 16 10 5 21" />
        </svg>
      );
    }
    if (['zip', 'rar', '7z', 'tar', 'gz'].includes(ext || '')) {
      return (
        <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <rect x="3" y="3" width="18" height="18" rx="2" />
          <line x1="12" y1="6" x2="12" y2="18" />
          <line x1="8" y1="10" x2="16" y2="10" />
          <line x1="8" y1="14" x2="16" y2="14" />
        </svg>
      );
    }
    return (
      <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <path d="M13 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z" />
        <polyline points="13 2 13 9 20 9" />
      </svg>
    );
  };

  return (
    <div className="share-card-container">
      <div className="share-card-info">
        <div style={{ color: 'var(--md-sys-color-primary)', display: 'flex', alignItems: 'center', flexShrink: 0 }}>
          {fileShareData.is_folder ? <Folder size={24} /> : getFileIcon(fileShareData.file_name)}
        </div>
        <div className="share-card-details">
          <span className="share-card-name" title={fileShareData.file_name}>{fileShareData.file_name}</span>
          <span className="share-card-size">
            {fileShareData.is_folder ? `文件夹 · ${formatBytes(fileShareData.file_size)}` : formatBytes(fileShareData.file_size)}
          </span>
        </div>
      </div>
      <div className="share-card-actions">
        {!fileShareData.is_folder && fileShareData.url && (
          <a href={fileShareData.url} target="_blank" rel="noopener noreferrer" style={{ flex: 1, textDecoration: 'none' }}>
            <button className="share-card-btn" style={{ width: '100%' }}>
              <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" style={{ marginRight: '4px' }}>
                <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
                <polyline points="7 10 12 15 17 10" />
                <line x1="12" y1="15" x2="12" y2="3" />
              </svg>
              下载
            </button>
          </a>
        )}

        {isOwn ? (
          <button className="share-card-btn" disabled style={{ flex: 1 }}>
            已分享的文件
          </button>
        ) : checking ? (
          <button className="share-card-btn" disabled style={{ flex: 1 }}>
            检测中...
          </button>
        ) : transferred ? (
          <button className="share-card-btn" disabled style={{ flex: 1 }}>
            <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="3" style={{ color: 'var(--md-sys-color-tertiary)', marginRight: '4px' }}>
              <polyline points="20 6 9 17 4 12" />
            </svg>
            已转存
          </button>
        ) : (
          <button
            className="share-card-btn primary"
            onClick={handleTransfer}
            disabled={saving}
            style={{ flex: 1 }}
          >
            {saving ? '转存中...' : '转存至云盘'}
          </button>
        )}
      </div>
    </div>
  );
}

function formatTime(ts: string) {
  if (!ts) return '';
  const d = new Date(ts);
  const now = new Date();
  
  const isToday = d.toDateString() === now.toDateString();
  
  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  const isYesterday = d.toDateString() === yesterday.toDateString();
  
  const timeStr = `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
  
  if (isToday) {
    return timeStr;
  } else if (isYesterday) {
    return `昨天 ${timeStr}`;
  } else if (d.getFullYear() === now.getFullYear()) {
    return `${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${timeStr}`;
  } else {
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${timeStr}`;
  }
}

interface ChatFileData {
  type: 'chat_file';
  file_name: string;
  file_size: number;
  file_type: 'image' | 'video' | 'audio' | 'file';
  url: string;
  cos_key: string;
  uploading?: boolean;
  progress?: number;
}

export const getThumbnailUrl = (url: string, fileType: string) => {
  if (!url) return '';
  if (fileType !== 'image') return url;
  if (url.startsWith('blob:')) return url;
  if (url.includes('myqcloud.com') || url.includes('/api/chat/download') || url.startsWith('http')) {
    if (url.includes('?')) {
      return url.includes('imageMogr2') ? url : `${url}&imageMogr2/thumbnail/360x`;
    }
    return `${url}?imageMogr2/thumbnail/360x`;
  }
  return url;
};

// ── ChatFileCard ─────────────────────────────────────────────────────────────
// Simplified: no local modal or transfer state — everything is handled by the
// global MediaPreviewModal (via ChatMediaContext) which lives in ChatRoom.
function ChatFileCard({ data }: { data: ChatFileData }) {
  const { openViewer } = React.useContext(ChatMediaContext);

  const formatBytes = (bytes: number, decimals = 1) => {
    if (bytes === 0) return '0 B';
    const k = 1024;
    const sizes = ['B', 'KB', 'MB', 'GB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return parseFloat((bytes / Math.pow(k, i)).toFixed(decimals)) + ' ' + sizes[i];
  };

  // ── Uploading states ──────────────────────────────────────────────────────
  if (data.uploading) {
    if (data.file_type === 'image') {
      return (
        <div className="chat-file-bubble media-preview uploading" style={{ position: 'relative', overflow: 'hidden', borderRadius: '16px' }}>
          <div style={{ position: 'relative', width: '220px', height: '180px' }}>
            <img src={data.url} alt={data.file_name} style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block', borderRadius: '16px', opacity: 0.7 }} />
            <div style={{ position: 'absolute', inset: 0, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', background: 'rgba(0,0,0,0.4)', borderRadius: '16px', gap: '8px' }}>
              <div style={{ width: 32, height: 32, border: '3px solid rgba(255,255,255,0.3)', borderTopColor: '#fff', borderRadius: '50%', animation: 'spin 1s linear infinite' }} />
              <span style={{ fontSize: 12, color: '#fff', fontWeight: 500 }}>{data.progress || 0}%</span>
            </div>
          </div>
        </div>
      );
    }
    if (data.file_type === 'video') {
      return (
        <div className="chat-file-bubble media-preview uploading" style={{ position: 'relative', overflow: 'hidden', borderRadius: '16px', width: '260px', height: '200px' }}>
          <video src={data.url} preload="metadata" style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block', opacity: 0.7 }} />
          <div style={{ position: 'absolute', inset: 0, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', background: 'rgba(0,0,0,0.4)', borderRadius: '16px', gap: '8px' }}>
            <div style={{ width: 32, height: 32, border: '3px solid rgba(255,255,255,0.3)', borderTopColor: '#fff', borderRadius: '50%', animation: 'spin 1s linear infinite' }} />
            <span style={{ fontSize: 12, color: '#fff', fontWeight: 500 }}>{data.progress || 0}%</span>
          </div>
        </div>
      );
    }
    // Audio / file uploading
    return (
      <div className="chat-file-bubble uploading" style={{ display: 'flex', flexDirection: 'column', gap: '8px', minWidth: '200px' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
          <div style={{ width: 16, height: 16, border: '2px solid rgba(0,0,0,0.1)', borderTopColor: 'var(--md-sys-color-primary)', borderRadius: '50%', animation: 'spin 1s linear infinite' }} />
          <span style={{ fontSize: 13, fontWeight: 500, color: 'var(--md-sys-color-on-surface)' }}>正在发送 {data.file_name} ...</span>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
          <div style={{ flex: 1, height: 4, background: 'var(--md-sys-color-outline-variant)', borderRadius: 2, overflow: 'hidden' }}>
            <div style={{ width: `${data.progress || 0}%`, height: '100%', background: 'var(--md-sys-color-primary)', transition: 'width 0.1s' }} />
          </div>
          <span style={{ fontSize: 11, color: 'var(--md-sys-color-on-surface-variant)' }}>{data.progress || 0}%</span>
        </div>
      </div>
    );
  }

  // ── Delivered states — open global viewer on click ─────────────────────────
  if (data.file_type === 'image') {
    return (
      <div
        className="chat-file-bubble media-preview"
        style={{ position: 'relative', overflow: 'hidden', borderRadius: '16px', cursor: 'pointer' }}
        onClick={(e) => openViewer(data.url, e.currentTarget)}
      >
        <div style={{ width: '220px', height: '180px' }}>
          <img
            src={getThumbnailUrl(data.url, 'image')}
            alt={data.file_name}
            style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block', borderRadius: '16px' }}
          />
        </div>
      </div>
    );
  }

  if (data.file_type === 'video') {
    return (
      <div
        className="chat-file-bubble media-preview"
        style={{ position: 'relative', overflow: 'hidden', borderRadius: '16px', width: '260px', height: '200px', cursor: 'pointer' }}
        onClick={(e) => openViewer(data.url, e.currentTarget)}
      >
        <video src={data.url} preload="metadata" style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }} />
        <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', background: 'rgba(0,0,0,0.3)' }}>
          <div style={{ width: 48, height: 48, borderRadius: '50%', background: 'rgba(0,0,0,0.6)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <svg width="20" height="20" viewBox="0 0 24 24" fill="#ffffff" stroke="none"><polygon points="5 3 19 12 5 21 5 3" /></svg>
          </div>
        </div>
      </div>
    );
  }

  if (data.file_type === 'audio') {
    // Inline compact bar with one-click upgrade to full M3E Expressive Audio Player + floating mode
    return (
      <div
        className="chat-file-bubble media-preview"
        style={{ minWidth: '240px', background: 'var(--md-sys-color-surface-container-high)', borderRadius: '16px', padding: '8px 10px', display: 'flex', flexDirection: 'column', gap: '6px' }}
      >
        <div
          style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '8px', cursor: 'pointer' }}
          onClick={(e) => openViewer(data.url, e.currentTarget)}
        >
          <span style={{ fontSize: '12px', fontWeight: 600, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', color: 'var(--md-sys-color-on-surface)' }} title={data.file_name}>
            {data.file_name}
          </span>
          <span style={{ fontSize: '11px', fontWeight: 600, color: 'var(--md-sys-color-primary)', whiteSpace: 'nowrap', flexShrink: 0 }}>
            展开播放器
          </span>
        </div>
        <audio src={data.url} controls style={{ width: '100%', height: '32px', display: 'block' }} />
      </div>
    );
  }

  // Generic file card
  return (
    <div
      className="chat-file-bubble file-card"
      style={{ cursor: 'pointer', minWidth: '200px', borderRadius: '16px', padding: '10px' }}
      onClick={(e) => openViewer(data.url, e.currentTarget)}
    >
      <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
        <div style={{ color: 'var(--md-sys-color-primary)' }}>
          <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
            <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
            <polyline points="14 2 14 8 20 8" />
          </svg>
        </div>
        <div style={{ display: 'flex', flexDirection: 'column', overflow: 'hidden' }}>
          <span style={{ fontSize: '13px', fontWeight: 600, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', color: 'var(--md-sys-color-on-surface)' }} title={data.file_name}>{data.file_name}</span>
          <span style={{ fontSize: '11px', color: 'var(--md-sys-color-on-surface-variant)' }}>{formatBytes(data.file_size)}</span>
        </div>
      </div>
    </div>
  );
}

interface GameCardData {
  type: 'game_card';
  game_id: string;
  game_type: 'rps' | 'dice';
  status: 'pending' | 'active' | 'finished';
  creator_id: string;
  creator_name: string;
  winner_name: string;
}

function GameCard({ data, isOwn, onOpenGame }: { data: GameCardData; isOwn: boolean; onOpenGame: (id: string) => void }) {
  const getStatusText = () => {
    switch (data.status) {
      case 'pending': return '等待加入...';
      case 'active': return '进行中';
      case 'finished': return '已结束';
      default: return '未知';
    }
  };

  const getGameTitle = () => {
    return data.game_type === 'rps' ? '猜拳挑战' : '骰子对决';
  };

  return (
    <div style={{
      display: 'flex',
      flexDirection: 'column',
      gap: '12px',
      minWidth: '240px',
      padding: '16px',
      background: 'var(--md-sys-color-surface-container-high)',
      border: 'none',
      borderRadius: '24px',
      color: 'var(--md-sys-color-on-surface)',
      cursor: 'default'
    }} onClick={e => e.stopPropagation()}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <span style={{ font: 'var(--md-sys-typescale-title-small)', color: 'var(--md-sys-color-primary)', display: 'flex', alignItems: 'center', gap: '6px' }}>
          {data.game_type === 'rps' ? '✊✌️✋' : '🎲'} {getGameTitle()}
        </span>
        <span style={{
          font: 'var(--md-sys-typescale-label-small)',
          padding: '2px 10px',
          borderRadius: '999px',
          background: data.status === 'pending' ? 'var(--md-sys-color-primary-container)' : data.status === 'active' ? 'var(--md-sys-color-tertiary-container)' : 'var(--md-sys-color-surface-container-highest)',
          color: data.status === 'pending' ? 'var(--md-sys-color-on-primary-container)' : data.status === 'active' ? 'var(--md-sys-color-on-tertiary-container)' : 'var(--md-sys-color-on-surface-variant)'
        }}>
          {getStatusText()}
        </span>
      </div>

      <div style={{ font: 'var(--md-sys-typescale-body-small)', color: 'var(--md-sys-color-on-surface-variant)', lineHeight: '1.45', textAlign: 'left' }}>
        {data.status === 'pending' && (
          isOwn ? '您发起了对战邀请，等待对手加入...' : `${data.creator_name} 发起了对战邀请，快来加入吧！`
        )}
        {data.status === 'active' && '对战正在火热进行中...'}
        {data.status === 'finished' && (
          data.winner_name === '平局' ? '比赛结束，双方握手言和（平局）！' : `比赛结束，获胜者是：${data.winner_name}`
        )}
      </div>

      <button
        onClick={(e) => { e.stopPropagation(); onOpenGame(data.game_id); }}
        style={{
          width: '100%',
          minHeight: '40px',
          padding: '10px 16px',
          border: 'none',
          borderRadius: '999px',
          background: data.status === 'pending' && !isOwn ? 'var(--md-sys-color-primary)' : 'var(--md-sys-color-secondary-container)',
          color: data.status === 'pending' && !isOwn ? 'var(--md-sys-color-on-primary)' : 'var(--md-sys-color-on-secondary-container)',
          font: 'var(--md-sys-typescale-label-large)',
          cursor: 'pointer',
          transition: 'opacity 150ms, background-color 150ms',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          gap: '4px'
        }}
        onMouseEnter={e => { e.currentTarget.style.opacity = '0.85'; }}
        onMouseLeave={e => { e.currentTarget.style.opacity = '1'; }}
      >
        {data.status === 'pending' && !isOwn ? '加入对战' : '查看详情'}
      </button>
    </div>
  );
}

export function ChatRoom({ currentUserId, chatId, isGroup, chatName, chatAvatar, messages, onSend, onLoad, onBack, highlightedMessageId, onClearHighlight }: ChatRoomProps) {
  const [text, setText] = useState('');
  // Group settings view tab state
  const [settingsTab, setSettingsTab] = useState<'main' | 'drive' | 'logs'>('main');

  // Group Shared Drive States
  const [driveFolderId, setDriveFolderId] = useState<string | null>(null);
  const [driveItems, setDriveItems] = useState<any[]>([]);
  const [driveBreadcrumbs, setDriveBreadcrumbs] = useState<any[]>([]);
  const [driveLoading, setDriveLoading] = useState(false);
  const [showNewDriveFolder, setShowNewDriveFolder] = useState(false);
  const [newDriveFolderName, setNewDriveFolderName] = useState('');
  const groupDriveFileInputRef = useRef<HTMLInputElement>(null);
  const [driveUploading, setDriveUploading] = useState(false);
  const [driveUploadProgress, setDriveUploadProgress] = useState(0);

  // Group Audit Logs States
  const [auditLogs, setAuditLogs] = useState<any[]>([]);
  const [logsLoading, setLogsLoading] = useState(false);

  // AI Member Editing States
  const [editingAI, setEditingAI] = useState<any>(null);
  const [editingAIName, setEditingAIName] = useState('');
  const [editingAIPersonality, setEditingAIPersonality] = useState('');
  const [editingAIAvatar, setEditingAIAvatar] = useState('');
  const editingAIAvatarInputRef = useRef<HTMLInputElement>(null);
  const [aiAvatarUploading, setAiAvatarUploading] = useState(false);

  // Group Avatar Input
  const groupAvatarInputRef = useRef<HTMLInputElement>(null);

  // Chat drag and drop upload
  const [chatDragging, setChatDragging] = useState(false);
  const bottomRef = useRef<HTMLDivElement>(null);
  const {
    deleteLocalMessage,
    deleteLocalMessages,
    chats,
    friends,
    remarks,
    sendMessage,
    sendQuoteMessage,
    recallMessage,
    editMessage,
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
    groupUpdateTrigger,
    fetchChats,
    token,
    user
  } = useApp();
  const { showToast } = useToast();

  const [tempMessages, setTempMessages] = useState<any[]>([]);
  const fileInputRef = useRef<HTMLInputElement>(null);

  const [contextMenu, setContextMenu] = useState<{ x: number, y: number, messageId: string, content: string, senderId: string, createdAt: string } | null>(null);
  const [isMultiSelect, setIsMultiSelect] = useState(false);
  const [selectedMessageIds, setSelectedMessageIds] = useState<Set<string>>(new Set());

  // Edit / Quote State
  const [editingMsg, setEditingMsg] = useState<Message | null>(null);
  const [quotedMsg, setQuotedMsg] = useState<Message | null>(null);

  // Group Details & Settings Drawer State
  const [groupDetail, setGroupDetail] = useState<any>(null);
  const [showGroupSettings, setShowGroupSettings] = useState(false);
  const [detailFriend, setDetailFriend] = useState<any>(null);
  const [detailFriendLoading, setDetailFriendLoading] = useState(false);

  // Invite Members Modal State
  const [showInviteModal, setShowInviteModal] = useState(false);
  const [selectedInviteFriends, setSelectedInviteFriends] = useState<string[]>([]);

  // Forward Modal State
  const [showForwardModal, setShowForwardModal] = useState(false);
  const [messagesToForward, setMessagesToForward] = useState<string[]>([]);
  const [forwardTargets, setForwardTargets] = useState<{ id: string, name: string, isGroup: boolean }[]>([]);

  // AI Members State
  const [aiMembers, setAIMembers] = useState<any[]>([]);
  const [showAddAIModal, setShowAddAIModal] = useState(false);
  const [aiName, setAIName] = useState('');
  const [aiPersonality, setAIPersonality] = useState('');

  // Member Action Popover State
  const [activeMemberMenuId, setActiveMemberMenuId] = useState<string | null>(null);
  const [popoverPos, setPopoverPos] = useState<{ top: number; left: number } | null>(null);

  // Upload Menu & Cloud Picker
  const [showUploadMenu, setShowUploadMenu] = useState(false);
  const [showCloudPicker, setShowCloudPicker] = useState(false);
  const uploadMenuRef = useRef<HTMLDivElement>(null);

  // Game Room Modal
  const [activeGameId, setActiveGameId] = useState<string | null>(null);

  // Game Config Modal
  const [showGameConfig, setShowGameConfig] = useState(false);
  const [pendingGameType, setPendingGameType] = useState<'rps' | 'dice' | 'random'>('rps');
  const [gameBestOf, setGameBestOf] = useState(3);
  const [gameDecisiveWin, setGameDecisiveWin] = useState(false);

  // Pending Files
  const [pendingFiles, setPendingFiles] = useState<PendingFile[]>([]);
  const [sendMode, setSendMode] = useState<'independent' | 'combined'>('independent');

  // Sticker States & Actions
  const [stickers, setStickers] = useState<{ id: string; url: string }[]>([]);
  const [showStickerPanel, setShowStickerPanel] = useState(false);
  const [stickerPanelTab, setStickerPanelTab] = useState<'emoji' | 'sticker'>('emoji');
  const [uploadingSticker, setUploadingSticker] = useState(false);
  const stickerInputRef = useRef<HTMLInputElement>(null);

  const fetchStickers = useCallback(async () => {
    if (!token) return;
    try {
      const res = await fetch(`${API_BASE}/api/stickers`, {
        headers: { Authorization: `Bearer ${token}` }
      });
      if (res.ok) {
        setStickers(await res.json());
      }
    } catch { /* ignore */ }
  }, [token]);

  useEffect(() => {
    if (token) {
      fetchStickers();
    }
  }, [token, fetchStickers]);

  const handleEmojiClick = (emoji: string) => {
    setText(prev => prev + emoji);
  };

  const handleAddStickerFromLocal = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setUploadingSticker(true);
    try {
      showToast('正在上传表情...', 'info');
      const result = await uploadFileToCOS(file, 'image');
      if (result && result.url) {
        const res = await fetch(`${API_BASE}/api/stickers`, {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            Authorization: `Bearer ${token}`
          },
          body: JSON.stringify({ url: result.url })
        });
        if (res.ok) {
          showToast('已添加到表情包', 'success');
          fetchStickers();
        } else {
          showToast('添加表情包失败', 'error');
        }
      }
    } catch (err: any) {
      showToast(`上传失败: ${err.message || ''}`, 'error');
    } finally {
      setUploadingSticker(false);
      if (stickerInputRef.current) stickerInputRef.current.value = '';
    }
  };

  const handleDeleteSticker = async (stickerId: string, e: React.MouseEvent) => {
    e.stopPropagation();
    const ok = await confirmDialog({
      title: '删除表情',
      message: '确定要删除这个表情吗？',
      confirmText: '删除',
      danger: true,
    });
    if (!ok) return;
    try {
      const res = await fetch(`${API_BASE}/api/stickers/${stickerId}`, {
        method: 'DELETE',
        headers: { Authorization: `Bearer ${token}` }
      });
      if (res.ok) {
        showToast('删除表情成功', 'success');
        fetchStickers();
      } else {
        showToast('删除表情失败', 'error');
      }
    } catch {
      showToast('网络错误', 'error');
    }
  };

  const handleSendSticker = (url: string) => {
    onSend(chatId, JSON.stringify({ type: 'sticker', url }));
    setShowStickerPanel(false);
  };

  const handleAddMessageImageToStickers = async (imageUrl: string) => {
    try {
      const res = await fetch(`${API_BASE}/api/stickers`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`
        },
        body: JSON.stringify({ url: imageUrl })
      });
      if (res.ok) {
        showToast('已添加到表情包', 'success');
        fetchStickers();
      } else {
        showToast('添加表情包失败', 'error');
      }
    } catch {
      showToast('网络错误，添加失败', 'error');
    }
  };


  // Mention List State
  const [showMentionList, setShowMentionList] = useState(false);
  const [mentionQuery, setMentionQuery] = useState('');
  const mentionListRef = useRef<HTMLDivElement>(null);

  // ── Global Media Viewer ─────────────────────────────────────────────────────
  // Collect all delivered media items (chat_file + chat_bundle files) in order.
  const allChatMedia = useMemo<MediaItem[]>(() => {
    const media: MediaItem[] = [];
    for (const m of messages) {
      if (!m.content?.startsWith('{')) continue;
      try {
        const parsed = JSON.parse(m.content);
        if (parsed.type === 'chat_file' && !parsed.uploading && parsed.url) {
          media.push({
            url: parsed.url,
            file_name: parsed.file_name,
            file_size: parsed.file_size,
            file_type: parsed.file_type as MediaItem['file_type'],
            cos_key: parsed.cos_key,
          });
        } else if (parsed.type === 'chat_bundle' && Array.isArray(parsed.files)) {
          for (const f of parsed.files) {
            if (!f.uploading && f.url) {
              media.push({
                url: f.url,
                file_name: f.file_name,
                file_size: f.file_size,
                file_type: f.file_type as MediaItem['file_type'],
                cos_key: f.cos_key,
              });
            }
          }
        }
      } catch { /* ignore malformed JSON */ }
    }
    return media;
  }, [messages]);

  const { openPreview } = usePreview();

  const openMediaViewer = useCallback((url: string, sourceEl?: HTMLElement | null) => {
    const idx = allChatMedia.findIndex(m => m.url === url);
    if (idx === -1 || allChatMedia.length === 0) return;
    const previewItems: PreviewItem[] = allChatMedia.map((m, i) => ({
      id: m.cos_key || `${m.url}-${i}`,
      url: m.url,
      name: m.file_name,
      size: m.file_size,
      type: inferPreviewType(m.file_name, m.file_type),
      cosKey: m.cos_key,
      source: 'chat',
      posterUrl: m.file_type === 'image' ? getThumbnailUrl(m.url, 'image') : undefined,
    }));
    openPreview({
      items: previewItems,
      index: idx,
      sourceEl: sourceEl ?? null,
      onSaveToCloud: async (it) => {
        if (!it.cosKey) {
          showToast('该文件不支持转存', 'info');
          return false;
        }
        try {
          const res = await fetch(`${API_BASE}/api/disk/save-chat-file`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
            body: JSON.stringify({ filename: it.name, size: it.size, cos_key: it.cosKey }),
          });
          const d = await res.json();
          if (res.ok) {
            showToast('已转存至云盘！', 'success');
            return true;
          }
          showToast(d.error || '转存失败', 'error');
          return false;
        } catch {
          showToast('网络错误', 'error');
          return false;
        }
      },
      onAddToStickers: async (it) => {
        try {
          const res = await fetch(`${API_BASE}/api/stickers`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
            body: JSON.stringify({ url: it.url }),
          });
          if (res.ok) showToast('已添加到表情包', 'success');
          else showToast('添加表情包失败', 'error');
        } catch {
          showToast('网络错误，添加失败', 'error');
        }
      },
    });
  }, [allChatMedia, openPreview, showToast, token]);

  // Initialize chat settings when switching channels
  useEffect(() => {
    onLoad(chatId, isGroup);
    setShowGroupSettings(false);
    setPendingFiles([]);
  }, [chatId, isGroup, onLoad]);

  // Handle Android/browser back button for group settings overlay
  useEffect(() => {
    const onPopState = () => {
      if (showGroupSettings) {
        setShowGroupSettings(false);
      }
    };
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, [showGroupSettings]);

  const refreshGroupDetail = useCallback(async () => {
    if (isGroup) {
      const detail = await fetchGroupDetail(chatId);
      setGroupDetail(detail);
      const aiMembersList = await getAIMembers(chatId);
      setAIMembers(aiMembersList || []);
    } else {
      setGroupDetail(null);
      setAIMembers([]);
    }
  }, [chatId, isGroup, fetchGroupDetail, getAIMembers]);

  // Load chat and fetch group info
  useEffect(() => {
    refreshGroupDetail();
    if (isGroup) {
      getAIMembers(chatId).then(list => setAIMembers(list || []));
    } else {
      setAIMembers([]);
    }
  }, [chatId, isGroup, refreshGroupDetail, getAIMembers, groupUpdateTrigger]);

  // Global message highlight and scrolling
  useEffect(() => {
    if (highlightedMessageId && messages.length > 0) {
      // Find the element and scroll to it
      setTimeout(() => {
        const el = document.getElementById(`msg-${highlightedMessageId}`);
        if (el) {
          el.scrollIntoView({ behavior: 'smooth', block: 'center' });
          el.classList.add('highlight-flash');
          setTimeout(() => {
            el.classList.remove('highlight-flash');
            onClearHighlight?.();
          }, 2000);
        }
      }, 300);
    }
  }, [highlightedMessageId, messages, onClearHighlight]);

  // Group Shared Drive fetch functions
  const fetchDriveItems = useCallback(async (folderId: string | null) => {
    if (!token || !isGroup) return;
    setDriveLoading(true);
    try {
      const parentId = folderId || 'root';
      const res = await fetch(`${API_BASE}/api/disk/items?parent_id=${parentId}&group_id=${chatId}`, {
        headers: { Authorization: `Bearer ${token}` }
      });
      if (res.ok) {
        setDriveItems(await res.json());
      }
    } catch { /* ignore */ }
    finally { setDriveLoading(false); }
  }, [token, chatId, isGroup]);

  const fetchDriveBreadcrumbs = useCallback(async (folderId: string | null) => {
    if (!token || !folderId) {
      setDriveBreadcrumbs([]);
      return;
    }
    try {
      const res = await fetch(`${API_BASE}/api/disk/folders/${folderId}/path`, {
        headers: { Authorization: `Bearer ${token}` }
      });
      if (res.ok) {
        setDriveBreadcrumbs(await res.json());
      }
    } catch { /* ignore */ }
  }, [token]);

  const openGameConfig = (gameType: 'rps' | 'dice' | 'random') => {
    setShowUploadMenu(false);
    setPendingGameType(gameType);
    setGameBestOf(3);
    setGameDecisiveWin(false);
    setShowGameConfig(true);
  };

  const handleInitiateGame = async (gameType: 'rps' | 'dice' | 'random', bestOf: number, decisiveWin: boolean) => {
    setShowGameConfig(false);
    try {
      const res = await fetch(`${API_BASE}/api/games`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`
        },
        body: JSON.stringify({
          type: gameType,
          chat_id: chatId,
          is_group: !!isGroup,
          best_of: bestOf,
          decisive_win: decisiveWin
        })
      });
      if (res.ok) {
        const gameData = await res.json();
        setActiveGameId(gameData.id);
        showToast('游戏发起成功，已进入对局室！', 'success');
      } else {
        const data = await res.json();
        showToast(data.error || '游戏发起失败', 'error');
      }
    } catch {
      showToast('网络错误，发起游戏失败', 'error');
    }
  };

  // Fetch drive items reactive
  useEffect(() => {
    if (isGroup && showGroupSettings && settingsTab === 'drive') {
      fetchDriveItems(driveFolderId);
      fetchDriveBreadcrumbs(driveFolderId);
    }
  }, [isGroup, showGroupSettings, settingsTab, driveFolderId, fetchDriveItems, fetchDriveBreadcrumbs]);

  // Group Audit Logs fetch
  const fetchAuditLogs = useCallback(async () => {
    if (!token || !isGroup) return;
    setLogsLoading(true);
    try {
      const res = await fetch(`${API_BASE}/api/groups/${chatId}/logs`, {
        headers: { Authorization: `Bearer ${token}` }
      });
      if (res.ok) {
        setAuditLogs(await res.json());
      }
    } catch { /* ignore */ }
    finally { setLogsLoading(false); }
  }, [token, chatId, isGroup]);

  useEffect(() => {
    if (isGroup && showGroupSettings && settingsTab === 'logs') {
      fetchAuditLogs();
    }
  }, [isGroup, showGroupSettings, settingsTab, fetchAuditLogs]);

  // Drag and drop event handlers for ChatRoom
  const handleChatDragOver = (e: React.DragEvent) => {
    e.preventDefault();
    setChatDragging(true);
  };

  const handleChatDragLeave = () => {
    setChatDragging(false);
  };

  const handleChatDrop = (e: React.DragEvent) => {
    e.preventDefault();
    setChatDragging(false);
    const files = e.dataTransfer.files;
    if (files && files.length > 0) {
      addToPendingFiles(files);
    }
  };

  // Group Shared Drive Actions
  const handleCreateDriveFolder = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newDriveFolderName.trim()) return;
    try {
      const res = await fetch(`${API_BASE}/api/disk/folders`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`
        },
        body: JSON.stringify({
          name: newDriveFolderName.trim(),
          parent_id: driveFolderId || 'root',
          group_id: chatId
        })
      });
      if (res.ok) {
        showToast('新建文件夹成功', 'success');
        setShowNewDriveFolder(false);
        setNewDriveFolderName('');
        fetchDriveItems(driveFolderId);
      } else {
        const data = await res.json();
        showToast(data.error || '新建文件夹失败', 'error');
      }
    } catch {
      showToast('网络错误', 'error');
    }
  };

  const handleDriveFileUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = e.target.files;
    if (!files || files.length === 0) return;
    const file = files[0];
    setDriveUploading(true);
    setDriveUploadProgress(0);
    try {
      const credentialRes = await fetch(`${API_BASE}/api/disk/upload-credential`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`
        },
        body: JSON.stringify({
          filename: file.name,
          size: file.size,
          parent_id: driveFolderId || 'root',
          group_id: chatId
        })
      });

      if (!credentialRes.ok) {
        const errData = await credentialRes.json();
        throw new Error(errData.error || '获取上传凭证失败');
      }

      const credentialData = await credentialRes.json();
      const { credentials, bucket, region, cosKey, url } = credentialData;

      // 临时密钥临近过期时带同一 cosKey 续期, 避免大文件上传中途 STS 过期
      let stsCred = {
        TmpSecretId: credentials.tmpSecretId,
        TmpSecretKey: credentials.tmpSecretKey,
        SecurityToken: credentials.sessionToken,
        StartTime: credentialData.startTime,
        ExpiredTime: credentialData.expiredTime,
      };
      const refreshStsCredential = async () => {
        const res = await fetch(`${API_BASE}/api/disk/upload-credential`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
          body: JSON.stringify({
            filename: file.name,
            size: file.size,
            parent_id: driveFolderId || 'root',
            group_id: chatId,
            cos_key: cosKey,
          }),
        });
        if (!res.ok) {
          const errData = await res.json();
          throw new Error(errData.error || '刷新上传凭证失败');
        }
        const data = await res.json();
        stsCred = {
          TmpSecretId: data.credentials.tmpSecretId,
          TmpSecretKey: data.credentials.tmpSecretKey,
          SecurityToken: data.credentials.sessionToken,
          StartTime: data.startTime,
          ExpiredTime: data.expiredTime,
        };
        return stsCred;
      };
      let refreshPromise: Promise<typeof stsCred> | null = null;

      const cos = new COS({
        getAuthorization: (_options, callback) => {
          const emitSts = (c: typeof stsCred) => callback({
            TmpSecretId: c.TmpSecretId,
            TmpSecretKey: c.TmpSecretKey,
            SecurityToken: c.SecurityToken,
            StartTime: c.StartTime,
            ExpiredTime: c.ExpiredTime,
          });
          const nowSec = Math.floor(Date.now() / 1000);
          if (stsCred.ExpiredTime - nowSec <= 300) {
            if (!refreshPromise) {
              refreshPromise = refreshStsCredential()
                .then(c => { stsCred = c; return c; })
                .finally(() => { refreshPromise = null; });
            }
            refreshPromise.then(emitSts).catch((err: unknown) => callback(err as never));
            return;
          }
          emitSts(stsCred);
        },
      });

      cos.uploadFile({
        Bucket: bucket,
        Region: region,
        Key: cosKey,
        Body: file,
        onProgress: (progressData) => {
          const percent = Math.round((progressData.loaded / progressData.total) * 100);
          setDriveUploadProgress(percent);
        }
      }, async (err) => {
        if (err) {
          showToast('上传失败', 'error');
          setDriveUploading(false);
          return;
        }

        try {
          const completeRes = await fetch(`${API_BASE}/api/disk/upload-complete`, {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              Authorization: `Bearer ${token}`
            },
            body: JSON.stringify({
              filename: file.name,
              size: file.size,
              parent_id: driveFolderId || 'root',
              group_id: chatId,
              cos_key: cosKey,
              url: url
            })
          });

          if (completeRes.ok) {
            showToast('上传成功', 'success');
            fetchDriveItems(driveFolderId);
          } else {
            const data = await completeRes.json();
            showToast(data.error || '保存文件元数据失败', 'error');
          }
        } catch {
          showToast('网络错误，保存文件元数据失败', 'error');
        } finally {
          setDriveUploading(false);
        }
      });
    } catch (err: any) {
      showToast(err.message || '上传初始化失败', 'error');
      setDriveUploading(false);
    }
    if (groupDriveFileInputRef.current) groupDriveFileInputRef.current.value = '';
  };

  const handleDeleteDriveItem = async (itemId: string, itemType: string) => {
    const ok = await confirmDialog({
      title: '删除项目',
      message: `确定要删除此${itemType === 'folder' ? '文件夹' : '文件'}吗？`,
      confirmText: '删除',
      danger: true,
    });
    if (!ok) return;
    try {
      const res = await fetch(`${API_BASE}/api/disk/items/${itemId}`, {
        method: 'DELETE',
        headers: { Authorization: `Bearer ${token}` }
      });
      if (res.ok) {
        showToast('删除成功', 'success');
        fetchDriveItems(driveFolderId);
      } else {
        const data = await res.json();
        showToast(data.error || '删除失败', 'error');
      }
    } catch {
      showToast('网络错误', 'error');
    }
  };

  const handleGroupAvatarChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      showToast('正在上传群头像...', 'info');
      const result = await uploadFileToCOS(file, 'image');
      if (result && result.url) {
        const res = await fetch(`${API_BASE}/api/groups/${chatId}`, {
          method: 'PUT',
          headers: {
            'Content-Type': 'application/json',
            Authorization: `Bearer ${token}`
          },
          body: JSON.stringify({ avatar: result.url })
        });
        if (res.ok) {
          showToast('群头像已更新', 'success');
          refreshGroupDetail();
          fetchChats();
        } else {
          const data = await res.json();
          showToast(data.error || '群头像更新失败', 'error');
        }
      }
    } catch (err: any) {
      showToast(`群头像更新失败: ${err.message || ''}`, 'error');
    }
    if (groupAvatarInputRef.current) groupAvatarInputRef.current.value = '';
  };

  const handleEditAIAvatarChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setAiAvatarUploading(true);
    try {
      const result = await uploadFileToCOS(file, 'image');
      if (result && result.url) {
        setEditingAIAvatar(result.url);
        showToast('AI头像上传成功', 'success');
      }
    } catch (err: any) {
      showToast(`AI头像上传失败: ${err.message || ''}`, 'error');
    } finally {
      setAiAvatarUploading(false);
    }
    if (editingAIAvatarInputRef.current) editingAIAvatarInputRef.current.value = '';
  };

  const handleSaveEditAI = async () => {
    if (!editingAIName.trim()) {
      showToast('请输入AI名字', 'error');
      return;
    }
    try {
      const res = await fetch(`${API_BASE}/api/groups/${chatId}/ai-members/${editingAI.id}`, {
        method: 'PUT',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`
        },
        body: JSON.stringify({
          name: editingAIName.trim(),
          personality: editingAIPersonality.trim(),
          avatar: editingAIAvatar
        })
      });
      if (res.ok) {
        showToast('修改AI资料成功', 'success');
        setEditingAI(null);
        refreshGroupDetail();
      } else {
        const data = await res.json();
        showToast(data.error || '修改AI资料失败', 'error');
      }
    } catch {
      showToast('网络错误', 'error');
    }
  };

  // useEffect(() => { bottomRef.current?.scrollIntoView({ behavior: 'smooth' }); }, [messages]);

  // AI Member Management
  const handleAddAI = async () => {
    if (!aiName.trim()) {
      showToast('请输入AI名字', 'error');
      return;
    }
    const success = await addAIMember(chatId, aiName.trim(), aiPersonality.trim());
    if (success) {
      setShowAddAIModal(false);
      setAIName('');
      setAIPersonality('');
      refreshGroupDetail();
    }
  };

  const handleRemoveAI = async (aiId: string) => {
    const ok = await confirmDialog({
      title: '移除 AI 成员',
      message: '确定要移除该AI成员吗？',
      confirmText: '移除',
      danger: true,
    });
    if (!ok) return;
    const success = await removeAIMember(chatId, aiId);
    if (success) {
      refreshGroupDetail();
    }
  };

  // Get mention list (group members + AI members, excluding current user)
  const getMentionList = () => {
    const members: { id: string; name: string; avatar?: string; isAI: boolean }[] = [];
    
    // Add regular members (excluding current user)
    if (groupDetail?.members) {
      groupDetail.members.forEach((m: any) => {
        if (m.id !== currentUserId && !m.is_ai) {
          members.push({ id: m.id, name: m.nickname, avatar: m.avatar, isAI: false });
        }
      });
    }
    
    // Add AI members
    aiMembers.forEach(ai => {
      members.push({ id: ai.id, name: ai.name, avatar: ai.avatar, isAI: true });
    });
    
    // Filter by query
    if (mentionQuery) {
      return members.filter(m => 
        m.name.toLowerCase().includes(mentionQuery.toLowerCase())
      );
    }
    
    return members;
  };

  // Close context menu and member popover on click elsewhere
  useEffect(() => {
    const handleCloseMenu = () => {
      setContextMenu(null);
      setActiveMemberMenuId(null);
      setPopoverPos(null);
      setShowUploadMenu(false);
      setShowStickerPanel(false);
    };
    window.addEventListener('click', handleCloseMenu);
    return () => window.removeEventListener('click', handleCloseMenu);
  }, []);

  const handleContextMenu = (e: React.MouseEvent, messageId: string, content: string, senderId: string, createdAt: string) => {
    e.preventDefault();
    if (isMultiSelect) return;
    const pos = calculateContextMenuPosition({
      x: e.clientX,
      y: e.clientY,
      popupSize: { width: 150, height: 250 }
    });
    setContextMenu({
      x: pos.left,
      y: pos.top,
      messageId,
      content,
      senderId,
      createdAt
    });
  };

  const handleEditSelect = (messageId: string) => {
    const msg = messages.find(m => m.id === messageId);
    if (msg) {
      setEditingMsg(msg);
      setQuotedMsg(null);
      setText(msg.content);
      setContextMenu(null);
    }
  };

  const handleQuoteSelect = (messageId: string) => {
    const msg = messages.find(m => m.id === messageId);
    if (msg) {
      setQuotedMsg({
        ...msg,
        sender_name: msg.sender_name || (msg.sender_id === currentUserId ? '我' : '对方')
      });
      setEditingMsg(null);
      setContextMenu(null);
    }
  };

  const handleReEdit = (content: string) => {
    setText(content);
  };

  const isUserMuted = () => {
    if (!isGroup || !groupDetail) return false;
    if (groupDetail.owner_id === currentUserId) return false;
    if (groupDetail.mute_all) return true;
    if (groupDetail.muted_members && groupDetail.muted_members[currentUserId]) return true;
    return false;
  };

  const handleToggleMute = async (userId: string, isMuted: boolean) => {
    const ok = await muteGroupMember(chatId, userId, !isMuted);
    if (ok) {
      refreshGroupDetail();
    }
  };

  const handleCopy = (content: string) => {
    navigator.clipboard.writeText(content);
    showToast("已复制到剪贴板", "success");
    setContextMenu(null);
  };

  const handleDeleteSingle = (messageId: string) => {
    deleteLocalMessage(messageId);
    setContextMenu(null);
  };

  const handleStartMultiSelect = (messageId: string) => {
    setIsMultiSelect(true);
    setSelectedMessageIds(new Set([messageId]));
    setContextMenu(null);
  };

  const handleToggleSelect = (messageId: string) => {
    setSelectedMessageIds(prev => {
      const next = new Set(prev);
      if (next.has(messageId)) {
        next.delete(messageId);
      } else {
        next.add(messageId);
      }
      return next;
    });
  };

  const handleCancelMultiSelect = () => {
    setIsMultiSelect(false);
    setSelectedMessageIds(new Set());
  };

  const handleConfirmDeleteMultiple = async () => {
    if (selectedMessageIds.size === 0) return;
    const ok = await confirmDialog({
      title: '删除消息',
      message: `确定要删除选中的 ${selectedMessageIds.size} 条消息吗？此操作仅对本地生效，云端记录仍保留。`,
      confirmText: '删除',
      danger: true,
    });
    if (ok) {
      deleteLocalMessages(Array.from(selectedMessageIds));
      setIsMultiSelect(false);
      setSelectedMessageIds(new Set());
    }
  };

  const handleShowDetails = () => {
    const next = !showGroupSettings;
    setShowGroupSettings(next);
    if (!next) return;
    window.history.pushState({ view: 'chatDetails' }, '');
    if (!isGroup) {
      const localFriend = friends.find(f => f.id === chatId);
      setDetailFriend(localFriend ? { ...localFriend, remark: remarks[chatId] } : null);
      setDetailFriendLoading(true);
      fetch(`${API_BASE}/api/users/search?id=${chatId}`, {
        headers: { Authorization: `Bearer ${token}` },
      })
        .then(res => (res.ok ? res.json() : null))
        .then(data => {
          if (data) setDetailFriend((prev: any) => ({ ...(prev || {}), ...data, remark: remarks[chatId] }));
        })
        .catch(() => {})
        .finally(() => setDetailFriendLoading(false));
    }
  };

  const handleSend = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!text.trim() && pendingFiles.length === 0) return;
    if (isUserMuted()) return;

    if (editingMsg) {
      const ok = await editMessage(editingMsg.id, text.trim());
      if (ok) { setEditingMsg(null); setText(''); }
      return;
    }

    const textContent = text.trim();

    if (textContent && (pendingFiles.length === 0 || sendMode === 'independent')) {
      if (quotedMsg) {
        sendQuoteMessage(chatId, textContent, quotedMsg.id, quotedMsg.sender_name || '?', quotedMsg.content, isGroup);
        setQuotedMsg(null);
      } else {
        onSend(chatId, textContent);
      }
    }
    if (quotedMsg) setQuotedMsg(null);
    setText('');

    if (pendingFiles.length === 0) return;

    const filesToSend = [...pendingFiles];
    setPendingFiles([]); // Clear pending files immediately to release input area!

    if (sendMode === 'independent') {
      filesToSend.forEach(pf => {
        if (pf.source === 'local' && pf.file) {
          uploadAndSendSingleFileBackground(pf);
        } else if (pf.source === 'cloud' && pf.cloudItem) {
          onSend(chatId, JSON.stringify({ type: 'file_share', ...pf.cloudItem }));
        }
      });
    } else {
      uploadAndSendBundleBackground(filesToSend, textContent);
    }
  };

  const addToPendingFiles = (files: FileList | File[]) => {
    const pending: PendingFile[] = Array.from(files).map(file => {
      let fileType: 'image' | 'video' | 'audio' | 'file' = 'file';
      if (file.type.startsWith('image/')) fileType = 'image';
      else if (file.type.startsWith('video/')) fileType = 'video';
      else if (file.type.startsWith('audio/')) fileType = 'audio';

      return {
        id: `pending-${Math.random().toString(36).substring(2, 9)}-${Date.now()}`,
        file,
        previewUrl: URL.createObjectURL(file),
        fileType,
        fileName: file.name,
        fileSize: file.size,
        source: 'local' as const,
        uploadStatus: 'pending' as const,
        uploadProgress: 0,
      };
    });
    setPendingFiles(prev => [...prev, ...pending]);
  };

  const removePendingFile = (id: string) => {
    setPendingFiles(prev => {
      const file = prev.find(f => f.id === id);
      if (file?.previewUrl) URL.revokeObjectURL(file.previewUrl);
      return prev.filter(f => f.id !== id);
    });
  };

  const uploadFileToCOS = (
    file: File,
    fileType: string,
    onProgressUpdate?: (percent: number) => void
  ): Promise<{ file_name: string; file_size: number; file_type: string; url: string; cos_key: string }> => {
    return new Promise(async (resolve, reject) => {
      try {
        const credRes = await fetch(`${API_BASE}/api/chat/upload-credential`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
          body: JSON.stringify({ filename: file.name, size: file.size })
        });
        if (!credRes.ok) {
          const errData = await credRes.json();
          throw new Error(errData.error || '获取上传凭证失败');
        }
        const credData = await credRes.json();
        const { credentials, bucket, region, cosKey, url } = credData;

        const cos = new COS({
          getAuthorization: (_options, callback) => {
            callback({
              TmpSecretId: credentials.tmpSecretId,
              TmpSecretKey: credentials.tmpSecretKey,
              SecurityToken: credentials.sessionToken,
              StartTime: credData.startTime,
              ExpiredTime: credData.expiredTime,
            });
          },
        });

        cos.uploadFile({
          Bucket: bucket,
          Region: region,
          Key: cosKey,
          Body: file,
          onProgress: (progressData) => {
            const percent = Math.round((progressData.loaded / progressData.total) * 100);
            if (onProgressUpdate) onProgressUpdate(percent);
          }
        }, (err) => {
          if (err) reject(err);
          else resolve({ file_name: file.name, file_size: file.size, file_type: fileType, url, cos_key: cosKey });
        });
      } catch (err) {
        reject(err);
      }
    });
  };

  const uploadAndSendSingleFileBackground = (pf: PendingFile) => {
    if (!pf.file) return;
    const file = pf.file;
    const fileType = pf.fileType;
    const tempId = `temp-${Math.random().toString(36).substring(2, 9)}-${Date.now()}`;
    const localUrl = pf.previewUrl;

    setTempMessages(prev => [...prev, {
      id: tempId,
      sender_id: currentUserId,
      content: JSON.stringify({ type: 'chat_file', file_name: file.name, file_size: file.size, file_type: fileType, url: localUrl, cos_key: '', uploading: true, progress: 0 }),
      created_at: new Date().toISOString()
    }]);

    uploadFileToCOS(file, fileType, (percent) => {
      setTempMessages(prev => prev.map(m => {
        if (m.id !== tempId) return m;
        return { ...m, content: JSON.stringify({ type: 'chat_file', file_name: file.name, file_size: file.size, file_type: fileType, url: localUrl, cos_key: '', uploading: true, progress: percent }) };
      }));
    }).then((result) => {
      const finalContent = JSON.stringify({ type: 'chat_file', file_name: result.file_name, file_size: result.file_size, file_type: result.file_type, url: result.url, cos_key: result.cos_key });
      onSend(chatId, finalContent);
      setTempMessages(prev => prev.filter(m => m.id !== tempId));
    }).catch((err) => {
      showToast(`${file.name} 上传失败: ${err.message || ''}`, 'error');
      setTempMessages(prev => prev.filter(m => m.id !== tempId));
    });
  };

  const uploadAndSendBundleBackground = (filesToSend: PendingFile[], textContent: string) => {
    const tempId = `temp-bundle-${Math.random().toString(36).substring(2, 9)}-${Date.now()}`;
    
    const filesForTemp = filesToSend.map(pf => {
      if (pf.source === 'local') {
        return {
          file_name: pf.fileName,
          file_size: pf.fileSize,
          file_type: pf.fileType,
          url: pf.previewUrl,
          uploading: true,
          progress: 0,
          id: pf.id
        };
      } else {
        const cloudItem = pf.cloudItem;
        return {
          file_id: cloudItem?.file_id || '',
          file_name: cloudItem?.file_name || pf.fileName,
          file_size: cloudItem?.file_size || pf.fileSize,
          file_type: pf.fileType,
          url: cloudItem?.url || pf.previewUrl,
          source: 'cloud'
        };
      }
    });

    setTempMessages(prev => [...prev, {
      id: tempId,
      sender_id: currentUserId,
      content: JSON.stringify({
        type: 'chat_bundle',
        text: textContent || undefined,
        files: filesForTemp,
        uploading: true
      }),
      created_at: new Date().toISOString()
    }]);

    const uploadPromises = filesToSend.map(async (pf) => {
      if (pf.source === 'local' && pf.file) {
        try {
          const result = await uploadFileToCOS(pf.file, pf.fileType, (percent) => {
            setTempMessages(prev => prev.map(m => {
              if (m.id !== tempId) return m;
              try {
                const parsed = JSON.parse(m.content);
                const updatedFiles = parsed.files.map((f: any) => {
                  if (f.id === pf.id) {
                    return { ...f, progress: percent };
                  }
                  return f;
                });
                return { ...m, content: JSON.stringify({ ...parsed, files: updatedFiles }) };
              } catch {
                return m;
              }
            }));
          });

          setTempMessages(prev => prev.map(m => {
            if (m.id !== tempId) return m;
            try {
              const parsed = JSON.parse(m.content);
              const updatedFiles = parsed.files.map((f: any) => {
                if (f.id === pf.id) {
                  return {
                    file_name: result.file_name,
                    file_size: result.file_size,
                    file_type: result.file_type,
                    url: result.url,
                    cos_key: result.cos_key,
                    uploading: false,
                    progress: 100
                  };
                }
                return f;
              });
              return { ...m, content: JSON.stringify({ ...parsed, files: updatedFiles }) };
            } catch {
              return m;
            }
          }));

          return result;
        } catch (err: any) {
          showToast(`${pf.fileName} 上传失败: ${err.message || ''}`, 'error');
          throw err;
        }
      } else if (pf.source === 'cloud' && pf.cloudItem) {
        return { ...pf.cloudItem, source: 'cloud' };
      }
      return null;
    });

    Promise.all(uploadPromises).then((results) => {
      const finalFiles = results.filter(Boolean).map((r: any) => ({
        file_name: r.file_name,
        file_size: r.file_size,
        file_type: r.file_type,
        url: r.url,
        cos_key: r.cos_key,
        source: r.source || undefined,
        file_id: r.file_id || undefined
      }));

      const bundleContent = JSON.stringify({
        type: 'chat_bundle',
        text: textContent || undefined,
        files: finalFiles
      });
      onSend(chatId, bundleContent);
      setTempMessages(prev => prev.filter(m => m.id !== tempId));
    }).catch(() => {
      setTempMessages(prev => prev.filter(m => m.id !== tempId));
    });
  };

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = e.target.files;
    if (!files || files.length === 0) return;
    addToPendingFiles(files);
    if (fileInputRef.current) fileInputRef.current.value = '';
  };

  const handlePaste = (e: React.ClipboardEvent<HTMLInputElement>) => {
    const items = e.clipboardData?.items;
    if (!items) return;
    const fileItems: File[] = [];
    for (let i = 0; i < items.length; i++) {
      const item = items[i];
      if (item.kind === 'file') {
        const file = item.getAsFile();
        if (file) fileItems.push(file);
      }
    }
    if (fileItems.length > 0) {
      e.preventDefault();
      addToPendingFiles(fileItems);
    }
  };

  // Group Details Management
  const handleRenameGroup = async () => {
    if (!groupDetail) return;
    const newName = await promptDialog({
      title: '修改群聊名称',
      message: '请输入新的群聊名称',
      defaultValue: groupDetail.name,
      confirmText: '保存',
      maxLength: 40,
    });
    if (newName !== null) {
      const ok = await updateGroupName(chatId, newName.trim());
      if (ok) {
        refreshGroupDetail();
      }
    }
  };

  const handleLeaveGroup = async () => {
    const ok = await confirmDialog({
      title: '退出群聊',
      message: '确定要退出该群聊吗？',
      confirmText: '退出',
      danger: true,
    });
    if (!ok) return;
    const removed = await removeGroupMember(chatId, currentUserId);
    if (removed) {
      onBack?.();
    }
  };

  const handleKickMember = async (userId: string, userNickname: string) => {
    const ok = await confirmDialog({
      title: '移出群成员',
      message: `确定要将 ${userNickname} 移出群聊吗？`,
      confirmText: '移除',
      danger: true,
    });
    if (!ok) return;
    const removed = await removeGroupMember(chatId, userId);
    if (removed) {
      refreshGroupDetail();
    }
  };

  const handleToggleAdmin = async (userId: string, isAdmin: boolean) => {
    let ok = false;
    if (isAdmin) {
      ok = await removeGroupAdmin(chatId, userId);
    } else {
      ok = await addGroupAdmin(chatId, userId);
    }
    if (ok) {
      refreshGroupDetail();
    }
  };

  const handleInviteSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (selectedInviteFriends.length === 0) return;
    const ok = await addGroupMembers(chatId, selectedInviteFriends);
    if (ok) {
      setShowInviteModal(false);
      setSelectedInviteFriends([]);
      refreshGroupDetail();
    }
  };

  // Forwarding Methods
  const handleForwardSingle = (content: string) => {
    setMessagesToForward([content]);
    setForwardTargets([]);
    setShowForwardModal(true);
    setContextMenu(null);
  };

  const handleForwardMultiple = () => {
    if (selectedMessageIds.size === 0) return;
    const selectedMsgs = messages.filter(m => selectedMessageIds.has(m.id)).map(m => m.content);
    setMessagesToForward(selectedMsgs);
    setForwardTargets([]);
    setShowForwardModal(true);
  };

  const handleForwardSubmit = async () => {
    if (forwardTargets.length === 0 || messagesToForward.length === 0) return;
    
    for (const target of forwardTargets) {
      for (const msgContent of messagesToForward) {
        sendMessage(target.id, msgContent, target.isGroup);
        await new Promise(r => setTimeout(r, 80));
      }
    }
    
    showToast(`消息已转发`, 'success');
    setShowForwardModal(false);
    setIsMultiSelect(false);
    setSelectedMessageIds(new Set());
  };

  const toggleForwardTarget = (id: string, name: string, isGroup: boolean) => {
    setForwardTargets(prev => {
      const exists = prev.some(t => t.id === id);
      if (exists) {
        return prev.filter(t => t.id !== id);
      } else {
        return [...prev, { id, name, isGroup }];
      }
    });
  };

  return (
    <ChatMediaContext.Provider value={{ openViewer: openMediaViewer }}>
    <div 
      style={{ display: 'flex', width: '100%', height: '100%', overflow: 'hidden', background: 'var(--md-sys-color-surface)', position: 'relative' }}
      onDragOver={handleChatDragOver}
      onDragLeave={handleChatDragLeave}
      onDrop={handleChatDrop}
    >
      {chatDragging && (
        <div style={{ position: 'absolute', inset: 12, background: 'color-mix(in srgb, var(--md-sys-color-primary) 14%, transparent)', border: '2.5px dashed var(--md-sys-color-primary)', borderRadius: '28px', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1000, pointerEvents: 'none' }}>
          <div style={{ background: 'var(--md-sys-color-surface-container-lowest)', padding: '18px 26px', borderRadius: '999px', boxShadow: 'var(--md-sys-elevation-2)', display: 'flex', alignItems: 'center', gap: '10px', color: 'var(--md-sys-color-primary)', fontWeight: 600 }}>
            <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="17 8 12 3 7 8"/><line x1="12" y1="3" x2="12" y2="15"/></svg>
            释放文件以发送到聊天
          </div>
        </div>
      )}

      {/* Main Chat Area */}
      <div className={`cr-main-area ${isGroup && groupDetail?.announcement ? 'has-announcement' : ''}`}>
        {/* Header Info：头像 + 昵称居中，点击呼出详情侧栏 */}
        <div className="cr-header">
          {onBack && (
            <button className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm cr-back-btn" onClick={onBack} title="返回会话列表" aria-label="返回会话列表">
              <BackIcon size={18} />
            </button>
          )}
          <button
            type="button"
            className="cr-profile"
            title={isGroup ? '群设置' : '查看资料'}
            aria-label={isGroup ? '群设置' : '查看资料'}
            onClick={handleShowDetails}
          >
            <span className="cr-header__avatar">
              <Avatar name={chatName || '聊天'} url={chatAvatar} size={56} fontSize={22} />
            </span>
            <span className="cr-name truncate">{chatName || '聊天'}</span>
          </button>
        </div>

        {/* Group Announcement Floating Pill：居中显示在昵称下方 */}
        {isGroup && groupDetail?.announcement && (
          <div className="group-announcement-banner" title={groupDetail.announcement}>
            <span className="group-announcement-banner__icon" aria-hidden="true">
              <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" />
                <path d="M13.73 21a2 2 0 0 1-3.46 0" />
              </svg>
            </span>
            <span className="group-announcement-banner__text">{groupDetail.announcement}</span>
          </div>
        )}
 
        {/* Messages Scroll Area */}
        <div className="cr-msgs">
          {(() => {
            const filteredTempMessages = tempMessages.filter(temp => {
              try {
                const tempParsed = JSON.parse(temp.content);
                const isAlreadyDelivered = messages.some(m => {
                  if (m.sender_id !== currentUserId) return false;
                  try {
                    const parsed = JSON.parse(m.content);
                    if (parsed.type === 'chat_file' && tempParsed.type === 'chat_file') {
                      return parsed.file_name === tempParsed.file_name && parsed.file_size === tempParsed.file_size;
                    }
                    if (parsed.type === 'chat_bundle' && tempParsed.type === 'chat_bundle') {
                      if (parsed.files?.length !== tempParsed.files?.length) return false;
                      return parsed.files.every((pf: any, idx: number) => {
                        const tpf = tempParsed.files[idx];
                        return pf.file_name === tpf.file_name && pf.file_size === tpf.file_size;
                      });
                    }
                    return false;
                  } catch {
                    return false;
                  }
                });
                return !isAlreadyDelivered;
              } catch {
                return true;
              }
            });
            const allMsgs = [...messages, ...filteredTempMessages];
            if (allMsgs.length === 0) {
              return <div className="cr-empty">打个招呼吧</div>;
            }

            const mappedMsgs = allMsgs.map((m, i) => {
              const isOwn = m.sender_id === currentUserId;
              const isFirstOfGroup = i === 0 || allMsgs[i - 1].sender_id !== m.sender_id;

              // Resolve sender nickname & avatar for group chats
              let senderNickname = m.sender_name || '';
              let senderAvatar = m.sender_avatar;
              let senderIsAI = false;

              if (isGroup) {
                // Determine if sender is AI (to set senderIsAI flag)
                if (aiMembers.length > 0) {
                  const aiMember = aiMembers.find((ai: any) => ai.user_id === m.sender_id);
                  if (aiMember) {
                    senderIsAI = true;
                    if (!senderNickname) {
                      senderNickname = aiMember.name;
                      senderAvatar = aiMember.avatar;
                    }
                  }
                }

                // Fallback for regular members if backend values are missing (e.g. legacy local cache)
                if (!senderNickname && groupDetail && groupDetail.members) {
                  const member = groupDetail.members.find((mb: any) => mb.id === m.sender_id);
                  if (member) {
                    senderNickname = member.nickname;
                    senderAvatar = member.avatar;
                  }
                }
              }
   
              let showTime = false;
              if (i === allMsgs.length - 1) {
                showTime = true;
              } else {
                const nextMsg = allMsgs[i + 1];
                const currentMs = new Date(m.created_at).getTime();
                const nextMs = new Date(nextMsg.created_at).getTime();
                showTime = (nextMs - currentMs) > 5 * 60 * 1000;
              }

              return {
                m,
                isOwn,
                isFirstOfGroup,
                senderNickname,
                senderAvatar,
                senderIsAI,
                showTime
              };
            });

            return mappedMsgs.reverse().map(({ m, isOwn, isFirstOfGroup, senderNickname, senderAvatar, senderIsAI, showTime }) => {
              if (m.is_recalled) {
                const showReEdit = isOwn && !m.content.startsWith('{') && (Date.now() - new Date(m.created_at).getTime()) < 5 * 60 * 1000;
                return (
                  <div key={m.id} id={`msg-${m.id}`} className="msg-container" style={{ margin: '8px 0', alignItems: 'center' }}>
                    <div style={{
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      background: 'var(--md-sys-color-surface-container-high)',
                      padding: '4px 12px',
                      borderRadius: '12px',
                      color: 'var(--md-sys-color-on-surface-variant)',
                      fontSize: '12px',
                      userSelect: 'none',
                      gap: '8px'
                    }}>
                      <span>
                        {isOwn ? "你撤回了一条消息" : (isGroup ? `${senderNickname || '某人'} 撤回了一条消息` : "对方撤回了一条消息")}
                      </span>
                      {showReEdit && (
                        <button
                          onClick={() => handleReEdit(m.content)}
                          style={{
                            background: 'none',
                            border: 'none',
                            color: 'var(--md-sys-color-primary)',
                            fontSize: '12px',
                            cursor: 'pointer',
                            padding: 0,
                            fontWeight: 600
                          }}
                        >
                          重新编辑
                        </button>
                      )}
                    </div>
                    {showTime && (
                      <div className="msg-time-container" style={{ marginTop: '6px' }}>
                        {formatTime(m.created_at)}
                      </div>
                    )}
                  </div>
                );
              }

              return (
                <div key={m.id} id={`msg-${m.id}`} className="msg-container">
                  <div className={`msg-row ${isOwn ? 'msg-own' : 'msg-other'}`}>
                    {isMultiSelect && (
                      <input
                        type="checkbox"
                        className="msg-checkbox"
                        checked={selectedMessageIds.has(m.id)}
                        onChange={() => handleToggleSelect(m.id)}
                      />
                    )}
                    {!isOwn && (
                      isFirstOfGroup ? (
                        <Avatar name={senderNickname || chatName || '?'} url={isGroup ? senderAvatar : chatAvatar} size={32} fontSize={13} />
                      ) : (
                        <div style={{ width: 32, flexShrink: 0 }} />
                      )
                    )}
                    <div style={{ display: 'flex', flexDirection: 'column', flex: 1, maxWidth: '70%', alignItems: isOwn ? 'flex-end' : 'flex-start' }}>
                      {isGroup && !isOwn && isFirstOfGroup && senderNickname && (
                        <span style={{ fontSize: 11, fontWeight: 600, color: 'var(--md-sys-color-on-surface-variant)', marginBottom: 2, marginLeft: 4, display: 'flex', alignItems: 'center', gap: '4px' }}>
                          {senderNickname}
                          {senderIsAI && (
                            <span style={{
                              fontSize: '9px',
                              background: 'var(--md-sys-color-primary)',
                              color: '#fff',
                              padding: '1px 4px',
                              borderRadius: '3px',
                              fontWeight: 700
                            }}>
                              AI
                            </span>
                          )}
                        </span>
                      )}
                        {(() => {
                          let fileShareData = null;
                          let chatFileData = null;
                          let chatBundleData = null;
                          let gameCardData = null;
                          let stickerData = null;
                          if (m.content.startsWith('{')) {
                            try {
                              const parsed = JSON.parse(m.content);
                              if (parsed) {
                                if (parsed.type === 'file_share' || parsed.type === 'folder_share') {
                                  fileShareData = parsed;
                                } else if (parsed.type === 'chat_file') {
                                  chatFileData = parsed;
                                } else if (parsed.type === 'chat_bundle') {
                                  chatBundleData = parsed;
                                } else if (parsed.type === 'game_card') {
                                  gameCardData = parsed;
                                } else if (parsed.type === 'sticker') {
                                  stickerData = parsed;
                                }
                              }
                            } catch { /* ignore */ }
                          }

                          const isMedia = (chatFileData && (chatFileData.file_type === 'image' || chatFileData.file_type === 'video')) || stickerData;
                          const bubbleStyle = isMedia ? {
                            cursor: isMultiSelect ? 'pointer' : 'default',
                            maxWidth: '100%',
                            background: 'transparent',
                            padding: 0,
                            boxShadow: 'none'
                          } : {
                            cursor: isMultiSelect ? 'pointer' : 'default',
                            maxWidth: '100%'
                          };

                          return (
                            <div
                              className={`msg-bubble ${isOwn ? 'bubble-own' : 'bubble-other'} ${isFirstOfGroup ? 'first-of-group' : 'consecutive'}`}
                              onContextMenu={(e) => handleContextMenu(e, m.id, m.content, m.sender_id, m.created_at)}
                              onClick={() => isMultiSelect && handleToggleSelect(m.id)}
                              style={bubbleStyle}
                            >
                              {m.quote_id && (
                                <div className="msg-quote-area" style={{
                                  fontSize: '11px',
                                  color: 'var(--md-sys-color-on-surface-variant)',
                                  background: isOwn ? 'rgba(0, 0, 0, 0.05)' : 'rgba(255, 255, 255, 0.05)',
                                  padding: '6px 10px',
                                  marginBottom: '6px',
                                  borderRadius: 'var(--md-sys-shape-corner-small)',
                                  opacity: 0.85,
                                  wordBreak: 'break-all',
                                  cursor: 'pointer'
                                }} onClick={() => {
                                  const el = document.getElementById(`msg-${m.quote_id}`);
                                  if (el) {
                                    el.scrollIntoView({ behavior: 'smooth', block: 'center' });
                                    el.classList.add('highlight-flash');
                                    setTimeout(() => el.classList.remove('highlight-flash'), 1500);
                                  } else {
                                    showToast('引用的消息在本地已不存在', 'info');
                                  }
                                }}>
                                  <strong>{m.quote_sender_name}</strong>: {
                                    m.quote_content?.startsWith('{') ? '[文件/媒体]' : m.quote_content
                                  }
                                </div>
                              )}
                              {fileShareData && <FileShareCard fileShareData={fileShareData} isOwn={isOwn} />}
                              {chatFileData && <ChatFileCard data={chatFileData} />}
                              {chatBundleData && <ChatBundleCard data={chatBundleData} />}
                              {gameCardData && <GameCard data={gameCardData} isOwn={m.sender_id === user?.id} onOpenGame={(gid) => setActiveGameId(gid)} />}
                              {stickerData && (
                                <div style={{ position: 'relative', overflow: 'hidden', borderRadius: '16px' }}>
                                  <img src={stickerData.url} alt="表情" style={{ maxWidth: '120px', maxHeight: '120px', objectFit: 'contain', display: 'block', borderRadius: '4px' }} />
                                </div>
                              )}

                              {!fileShareData && !chatFileData && !chatBundleData && !gameCardData && !stickerData && (
                                <span className="msg-text">
                                  {m.content}
                                  {m.is_edited && (
                                    <span style={{ fontSize: '10px', opacity: 0.6, marginLeft: '6px', verticalAlign: 'middle', userSelect: 'none' }}>
                                      (已编辑)
                                    </span>
                                  )}
                                </span>
                              )}
                            </div>
                          );
                        })()}
                    </div>
                  </div>
                  {showTime && (
                    <div className={`msg-time-container ${isOwn ? 'time-own' : 'time-other'}`}>
                      {formatTime(m.created_at)}
                    </div>
                  )}
                </div>
              );
            });
          })()}
          <div ref={bottomRef} />
        </div>
   
        {/* Input Sender Bar or Multi-Select Bar */}
        {isMultiSelect ? (
          <div className="cr-multi-select-bar">
            <span className="cr-multi-select-info">已选择 {selectedMessageIds.size} 条消息</span>
            <div className="cr-multi-select-actions">
              <button className="m3e-btn m3e-btn--sm m3e-btn--tonal" onClick={handleCancelMultiSelect}>
                取消
              </button>
              <button className="m3e-btn m3e-btn--sm m3e-btn--tonal" onClick={handleForwardMultiple} disabled={selectedMessageIds.size === 0}>
                转发
              </button>
              <button
                className="m3e-btn m3e-btn--filled m3e-btn--sm m3e-btn--error"
                onClick={handleConfirmDeleteMultiple}
                disabled={selectedMessageIds.size === 0}
              >
                删除
              </button>
            </div>
          </div>
        ) : (
          <div style={{ position: 'relative' }}>
            {/* Mention List */}
            {showMentionList && isGroup && (
              <div
                ref={mentionListRef}
                className="cr-mention-list"
                onMouseDown={e => e.preventDefault()}
                style={{
                  position: 'absolute',
                  bottom: '100%',
                  left: 0,
                  right: 0,
                  maxHeight: '200px',
                  overflowY: 'auto',
                  background: 'var(--md-sys-color-surface-container-high)',
                  borderRadius: '16px',
                  boxShadow: 'var(--md-sys-elevation-2)',
                  zIndex: 100,
                  marginBottom: '4px'
                }}
              >
                {getMentionList().length === 0 ? (
                  <div style={{ padding: '12px', textAlign: 'center', color: 'var(--md-sys-color-on-surface-variant)', fontSize: '13px' }}>
                    无匹配成员
                  </div>
                ) : (
                  getMentionList().map(member => (
                    <div
                      key={member.id}
                      className="cr-mention-item"
                      onMouseDown={(e) => {
                        e.preventDefault();
                        const lastAtIndex = text.lastIndexOf('@');
                        if (lastAtIndex !== -1) {
                          setText(text.substring(0, lastAtIndex) + '@' + member.name + ' ');
                        }
                        setShowMentionList(false);
                        setMentionQuery('');
                      }}
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        gap: '8px',
                        padding: '8px 12px',
                        cursor: 'pointer',
                        transition: 'background 0.2s'
                      }}
                      onMouseEnter={e => e.currentTarget.style.background = 'var(--md-sys-color-surface-container-high)'}
                      onMouseLeave={e => e.currentTarget.style.background = 'transparent'}
                    >
                      {member.isAI ? (
                        <span style={{ display: 'flex', alignItems: 'center', color: 'var(--md-sys-color-primary)' }}><BotIcon size={22} /></span>
                      ) : (
                        <Avatar name={member.name} url={member.avatar} size={28} />
                      )}
                      <span style={{ fontSize: '13px', fontWeight: 500 }}>{member.name}</span>
                      {member.isAI && (
                        <span style={{
                          fontSize: '10px',
                          background: 'var(--md-sys-color-primary)',
                          color: '#fff',
                          padding: '1px 4px',
                          borderRadius: '4px',
                          marginLeft: 'auto'
                        }}>
                          AI
                        </span>
                      )}
                    </div>
                  ))
                )}
              </div>
            )}
            
            {editingMsg && (
              <div className="cr-input-preview-bar" style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                padding: '8px 16px',
                background: 'var(--md-sys-color-surface-container-high)',
                borderRadius: 'var(--md-sys-shape-corner-large-increased) var(--md-sys-shape-corner-large-increased) 0 0',
                fontSize: '13px',
                color: 'var(--md-sys-color-on-surface)',
                gap: '12px'
              }}>
                <span style={{ flex: 1, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                  正在编辑消息: {editingMsg.content}
                </span>
                <button
                  type="button"
                  className="m3e-btn m3e-btn--text m3e-btn--xs"
                  onClick={() => {
                    setEditingMsg(null);
                    setText('');
                  }}
                >
                  取消编辑
                </button>
              </div>
            )}

            {quotedMsg && (
              <div className="cr-input-preview-bar" style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                padding: '8px 16px',
                background: 'var(--md-sys-color-surface-container-high)',
                borderRadius: 'var(--md-sys-shape-corner-large-increased) var(--md-sys-shape-corner-large-increased) 0 0',
                fontSize: '13px',
                color: 'var(--md-sys-color-on-surface)',
                gap: '12px'
              }}>
                <span style={{ flex: 1, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                  引用 <strong>{quotedMsg.sender_name || '?'}</strong>: {quotedMsg.content.startsWith('{') ? '[文件/媒体]' : quotedMsg.content}
                </span>
                <button
                  type="button"
                  className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm m3e-icon-btn--xs"
                  aria-label="取消引用"
                  onClick={() => setQuotedMsg(null)}
                >
                  <CloseIcon size={16} />
                </button>
              </div>
            )}

            <PendingFilesBar
              files={pendingFiles}
              sendMode={sendMode}
              onRemove={removePendingFile}
              onModeChange={setSendMode}
              isSending={false}
            />

            <form onSubmit={handleSend} className="cr-input-bar">
              <div style={{ position: 'relative' }}>
                <button
                  type="button"
                  className="m3e-btn m3e-btn--sm m3e-btn--tonal"
                  style={{ width: '44px', height: '44px', borderRadius: '50%', padding: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}
                  onClick={(e) => { e.stopPropagation(); setShowUploadMenu(prev => !prev); }}
                  disabled={isUserMuted()}
                  title={isUserMuted() ? "禁言中" : "发送文件/媒体"}
                >
                  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                    <path d="M21.44 11.05l-9.19 9.19a6 6 0 0 1-8.49-8.49l9.19-9.19a4 4 0 0 1 5.66 5.66l-9.2 9.19a2 2 0 0 1-2.83-2.83l8.49-8.48" />
                  </svg>
                </button>
                {showUploadMenu && (
                  <div ref={uploadMenuRef} onClick={(e) => e.stopPropagation()} style={{
                    position: 'absolute', bottom: '100%', left: 0, marginBottom: '4px',
                    background: 'var(--md-sys-color-surface-container-high)',
                    borderRadius: '10px', boxShadow: 'var(--md-sys-elevation-2)',
                    zIndex: 300, minWidth: '160px', padding: '6px 0',
                    animation: 'popoverFadeIn 0.15s ease-out'
                  }}>
                    <button
                      onClick={() => { fileInputRef.current?.click(); setShowUploadMenu(false); }}
                      style={{
                        display: 'flex', alignItems: 'center', gap: '10px', width: '100%',
                        padding: '10px 14px', fontSize: '13px', color: 'var(--md-sys-color-on-surface)',
                        cursor: 'pointer', background: 'none', border: 'none',
                        transition: 'background 0.15s'
                      }}
                      onMouseEnter={e => e.currentTarget.style.background = 'var(--md-sys-color-surface-container-high)'}
                      onMouseLeave={e => e.currentTarget.style.background = 'none'}
                    >
                      <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                        <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/>
                        <polyline points="17 8 12 3 7 8"/>
                        <line x1="12" y1="3" x2="12" y2="15"/>
                      </svg>
                      从本地选择
                    </button>
                    <button
                      onClick={() => { setShowCloudPicker(true); setShowUploadMenu(false); }}
                      style={{
                        display: 'flex', alignItems: 'center', gap: '10px', width: '100%',
                        padding: '10px 14px', fontSize: '13px', color: 'var(--md-sys-color-on-surface)',
                        cursor: 'pointer', background: 'none', border: 'none',
                        transition: 'background 0.15s'
                      }}
                      onMouseEnter={e => e.currentTarget.style.background = 'var(--md-sys-color-surface-container-high)'}
                      onMouseLeave={e => e.currentTarget.style.background = 'none'}
                    >
                      <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                        <path d="M17.5 19H9a7 7 0 1 1 6.71-9h1.79a4.5 4.5 0 1 1 0 9Z"/>
                      </svg>
                      从云盘上传
                    </button>
                    <div style={{ height: '1px', background: 'var(--md-sys-color-outline-variant)', margin: '6px 0' }} />
                    <button
                      onClick={() => openGameConfig('rps')}
                      style={{
                        display: 'flex', alignItems: 'center', gap: '10px', width: '100%',
                        padding: '10px 14px', fontSize: '13px', color: 'var(--md-sys-color-on-surface)',
                        cursor: 'pointer', background: 'none', border: 'none',
                        transition: 'background 0.15s'
                      }}
                      onMouseEnter={e => e.currentTarget.style.background = 'var(--md-sys-color-surface-container-high)'}
                      onMouseLeave={e => e.currentTarget.style.background = 'none'}
                    >
                      ✊ 发起猜拳对战
                    </button>
                    <button
                      onClick={() => openGameConfig('dice')}
                      style={{
                        display: 'flex', alignItems: 'center', gap: '10px', width: '100%',
                        padding: '10px 14px', fontSize: '13px', color: 'var(--md-sys-color-on-surface)',
                        cursor: 'pointer', background: 'none', border: 'none',
                        transition: 'background 0.15s'
                      }}
                      onMouseEnter={e => e.currentTarget.style.background = 'var(--md-sys-color-surface-container-high)'}
                      onMouseLeave={e => e.currentTarget.style.background = 'none'}
                    >
                      🎲 发起骰子对决
                    </button>
                    <button
                      onClick={() => openGameConfig('random')}
                      style={{
                        display: 'flex', alignItems: 'center', gap: '10px', width: '100%',
                        padding: '10px 14px', fontSize: '13px', color: 'var(--md-sys-color-on-surface)',
                        cursor: 'pointer', background: 'none', border: 'none',
                        transition: 'background 0.15s'
                      }}
                      onMouseEnter={e => e.currentTarget.style.background = 'var(--md-sys-color-surface-container-high)'}
                      onMouseLeave={e => e.currentTarget.style.background = 'none'}
                    >
                      🔀 发起随机对战
                    </button>
                  </div>
                )}
              </div>
              <input
                type="file"
                ref={fileInputRef}
                style={{ display: 'none' }}
                onChange={handleFileChange}
                multiple
              />
              <input
                type="text"
                placeholder={isUserMuted() ? (groupDetail?.mute_all ? "全体禁言中" : "您已被禁言") : "输入消息…"}
                value={text}
                disabled={isUserMuted()}
                onChange={e => {
                  setText(e.target.value);
                  const cursorPos = e.target.selectionStart || 0;
                  const textBeforeCursor = e.target.value.substring(0, cursorPos);
                  const lastAtIndex = textBeforeCursor.lastIndexOf('@');
                  if (lastAtIndex !== -1 && (lastAtIndex === 0 || textBeforeCursor[lastAtIndex - 1] === ' ')) {
                    const query = textBeforeCursor.substring(lastAtIndex + 1);
                    if (!query.includes(' ')) {
                      setMentionQuery(query);
                      setShowMentionList(true);
                      return;
                    }
                  }
                  setShowMentionList(false);
                  setMentionQuery('');
                }}
                onFocus={() => {
                  const cursorPos = text.length;
                  const textBeforeCursor = text.substring(0, cursorPos);
                  const lastAtIndex = textBeforeCursor.lastIndexOf('@');
                  if (lastAtIndex !== -1 && (lastAtIndex === 0 || textBeforeCursor[lastAtIndex - 1] === ' ')) {
                    const query = textBeforeCursor.substring(lastAtIndex + 1);
                    if (!query.includes(' ')) {
                      setMentionQuery(query);
                      setShowMentionList(true);
                    }
                  }
                }}
                onPaste={handlePaste}
              />

              {/* Emoji & Sticker Panel Trigger */}
              <div style={{ position: 'relative', display: 'flex', alignItems: 'center' }}>
                <button
                  type="button"
                  className="m3e-btn m3e-btn--sm m3e-btn--tonal"
                  style={{ width: '44px', height: '44px', borderRadius: '50%', padding: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}
                  onClick={(e) => { e.stopPropagation(); setShowStickerPanel(prev => !prev); }}
                  disabled={isUserMuted()}
                  title="选择表情/贴纸"
                >
                  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                    <circle cx="12" cy="12" r="10" />
                    <path d="M8 14s1.5 2 4 2 4-2 4-2" />
                    <line x1="9" y1="9" x2="9.01" y2="9" />
                    <line x1="15" y1="9" x2="15.01" y2="9" />
                  </svg>
                </button>

                {showStickerPanel && (
                  <div
                    className="cr-sticker-panel"
                    onClick={(e) => e.stopPropagation()}
                  >
                    <div className="cr-sticker-tabs">
                      <button
                        type="button"
                        className={`cr-sticker-tab-btn ${stickerPanelTab === 'emoji' ? 'active' : ''}`}
                        onClick={() => setStickerPanelTab('emoji')}
                      >
                        Emoji
                      </button>
                      <button
                        type="button"
                        className={`cr-sticker-tab-btn ${stickerPanelTab === 'sticker' ? 'active' : ''}`}
                        onClick={() => setStickerPanelTab('sticker')}
                      >
                        图片表情
                      </button>
                    </div>

                    <div className="cr-sticker-content" style={stickerPanelTab === 'emoji' ? { padding: 0, overflow: 'hidden' } : undefined}>
                      {stickerPanelTab === 'emoji' ? (
                        <EmojiPicker onSelect={handleEmojiClick} />
                      ) : (
                        <div className="cr-sticker-grid">
                          {/* Add Sticker Button */}
                          <div
                            className="cr-sticker-add-btn"
                            onClick={() => !uploadingSticker && stickerInputRef.current?.click()}
                            title="导入图片表情"
                          >
                            {uploadingSticker ? (
                              <div style={{ width: '20px', height: '20px', border: '2px solid rgba(255,255,255,0.2)', borderTopColor: 'var(--md-sys-color-primary)', borderRadius: '50%', animation: 'spin 1s linear infinite' }} />
                            ) : (
                              <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                                <line x1="12" y1="5" x2="12" y2="19" />
                                <line x1="5" y1="12" x2="19" y2="12" />
                              </svg>
                            )}
                          </div>

                          {stickers.map((sticker) => (
                            <div
                              key={sticker.id}
                              className="cr-sticker-item"
                              onClick={() => handleSendSticker(sticker.url)}
                            >
                              <img src={sticker.url} alt="sticker" className="cr-sticker-img" />
                              <button
                                type="button"
                                className="cr-sticker-delete-btn"
                                onClick={(e) => handleDeleteSticker(sticker.id, e)}
                                title="删除表情"
                              >
                                ×
                              </button>
                            </div>
                          ))}
                        </div>
                      )}
                    </div>
                  </div>
                )}
              </div>

              <input
                type="file"
                ref={stickerInputRef}
                style={{ display: 'none' }}
                accept="image/*"
                onChange={handleAddStickerFromLocal}
              />

              <button type="submit" className="m3e-btn m3e-btn--filled m3e-btn--sm cr-send" disabled={(!text.trim() && pendingFiles.length === 0) || isUserMuted()}>
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
                  <line x1="22" y1="2" x2="11" y2="13" />
                  <polygon points="22 2 15 22 11 13 2 9 22 2" />
                </svg>
              </button>
            </form>

            <CloudFilePicker
              isOpen={showCloudPicker}
              onClose={() => setShowCloudPicker(false)}
              onSelect={(selectedFiles) => {
                const cloudPending: PendingFile[] = selectedFiles.map(sf => ({
                  id: `pending-cloud-${Math.random().toString(36).substring(2, 9)}-${Date.now()}`,
                  previewUrl: '',
                  fileType: 'file' as const,
                  fileName: sf.file_name,
                  fileSize: sf.file_size,
                  source: 'cloud' as const,
                  cloudItem: { file_id: sf.file_id, file_name: sf.file_name, file_size: sf.file_size, url: sf.url },
                  uploadStatus: 'done' as const,
                  uploadProgress: 100,
                }));
                setPendingFiles(prev => [...prev, ...cloudPending]);
              }}
            />
          </div>
        )}
      </div>

      {/* 详情侧栏：群聊设置 / 好友资料 */}
      {showGroupSettings && (isGroup ? groupDetail : true) && (
        <div className="cr-settings-overlay">
          <div className="cr-settings-backdrop" onClick={() => setShowGroupSettings(false)} />
          <div className="cr-settings-panel m3e-side-sheet">
            <div className="m3e-side-sheet__header">
              <button
                type="button"
                className="m3e-icon-btn m3e-icon-btn--standard m3e-icon-btn--sm"
                aria-label={isGroup ? '关闭群设置' : '关闭详细资料'}
                onClick={() => setShowGroupSettings(false)}
              >
                <BackIcon size={18} />
              </button>
              <span className="m3e-side-sheet__title">{isGroup ? '群设置' : '详细资料'}</span>
            </div>

            {isGroup ? (
            <>
            {/* Tab navigation（胶囊标签，无下划线） */}
            <div className="pill-tabs" role="tablist" style={{ margin: '0 16px 4px', flexShrink: 0 }}>
              <button
                type="button"
                role="tab"
                aria-selected={settingsTab === 'main'}
                className={`pill-tab ${settingsTab === 'main' ? 'is-active' : ''}`}
                style={{ flex: 1 }}
                onClick={() => setSettingsTab('main')}
              >
                常规设置
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={settingsTab === 'drive'}
                className={`pill-tab ${settingsTab === 'drive' ? 'is-active' : ''}`}
                style={{ flex: 1 }}
                onClick={() => { setSettingsTab('drive'); setDriveFolderId(null); }}
              >
                共享云盘
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={settingsTab === 'logs'}
                className={`pill-tab ${settingsTab === 'logs' ? 'is-active' : ''}`}
                style={{ flex: 1 }}
                onClick={() => setSettingsTab('logs')}
              >
                审计日志
              </button>
            </div>

            <div style={{ flex: 1, overflowY: 'auto' }}>
              {settingsTab === 'main' && (
                <>
                  <div className="cr-settings-section" style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10 }}>
                    <div 
                      onClick={() => {
                        if (groupDetail.owner_id === currentUserId || groupDetail.admins?.includes(currentUserId)) {
                          groupAvatarInputRef.current?.click();
                        }
                      }}
                      style={{
                        position: 'relative',
                        cursor: (groupDetail.owner_id === currentUserId || groupDetail.admins?.includes(currentUserId)) ? 'pointer' : 'default',
                        borderRadius: '50%',
                        overflow: 'hidden'
                      }}
                    >
                      <Avatar name={groupDetail?.name || chatName || '群聊'} url={groupDetail?.avatar || chatAvatar} size={68} fontSize={24} />
                      {(groupDetail.owner_id === currentUserId || groupDetail.admins?.includes(currentUserId)) && (
                        <div style={{ position: 'absolute', inset: 0, background: 'rgba(0,0,0,0.4)', display: 'flex', alignItems: 'center', justifyContent: 'center', opacity: 0, transition: 'opacity 0.2s', color: '#fff' }} onMouseEnter={e => e.currentTarget.style.opacity = '1'} onMouseLeave={e => e.currentTarget.style.opacity = '0'}>
                          <Edit3 size={16} />
                        </div>
                      )}
                    </div>
                    <input type="file" ref={groupAvatarInputRef} style={{ display: 'none' }} accept="image/*" onChange={handleGroupAvatarChange} />
                    
                    <div className="cr-settings-group-name" style={{ fontWeight: 700, fontSize: 16 }}>
                      {groupDetail.name || '未命名群聊'}
                    </div>
                    {(groupDetail.owner_id === currentUserId || groupDetail.admins?.includes(currentUserId)) && (
                      <button className="m3e-btn m3e-btn--sm m3e-btn--tonal" style={{ fontSize: 12, padding: '4px 8px', borderRadius: 4 }} onClick={handleRenameGroup}>
                        修改群名
                      </button>
                    )}
                  </div>

                  {/* Group Announcement Panel */}
                  <div className="cr-settings-section">
                    <div className="cr-settings-title">群公告</div>
                    {groupDetail.announcement ? (
                      <div style={{ fontSize: '13px', color: 'var(--md-sys-color-on-surface)', background: 'var(--md-sys-color-surface-container-high)', padding: '10px', borderRadius: '6px', whiteSpace: 'pre-wrap', wordBreak: 'break-all' }}>
                        {groupDetail.announcement}
                      </div>
                    ) : (
                      <div style={{ fontSize: '12px', color: 'var(--md-sys-color-on-surface-variant)', fontStyle: 'italic' }}>暂无公告</div>
                    )}
                    {(groupDetail.owner_id === currentUserId || groupDetail.admins?.includes(currentUserId)) && (
                      <div style={{ display: 'flex', gap: '8px', marginTop: 8 }}>
                        <button
                          className="m3e-btn m3e-btn--sm m3e-btn--tonal"
                          style={{ flex: 1, fontSize: 12, padding: '6px' }}
                          onClick={async () => {
                            const ann = await promptDialog({
                              title: '修改群公告',
                              message: '请输入新的群公告',
                              defaultValue: groupDetail.announcement || '',
                              confirmText: '保存',
                            });
                            if (ann !== null) {
                              const ok = await updateGroupAnnouncement(chatId, ann.trim());
                              if (ok) refreshGroupDetail();
                            }
                          }}
                        >
                          修改公告
                        </button>
                        {groupDetail.announcement && (
                          <button
                            className="m3e-btn m3e-btn--filled m3e-btn--sm m3e-btn--error"
                            style={{ fontSize: 12, padding: '6px 12px' }}
                            onClick={async () => {
                              const ok = await confirmDialog({
                                title: '清除群公告',
                                message: '确定要清除群公告吗？',
                                confirmText: '清除',
                                danger: true,
                              });
                              if (ok) {
                                const updated = await updateGroupAnnouncement(chatId, '');
                                if (updated) refreshGroupDetail();
                              }
                            }}
                          >
                            删除
                          </button>
                        )}
                      </div>
                    )}
                  </div>

                  {/* Mute Control Panel */}
                  {(groupDetail.owner_id === currentUserId || groupDetail.admins?.includes(currentUserId)) && (
                    <div className="cr-settings-section" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                      <span style={{ fontSize: '13px', fontWeight: 600, color: 'var(--md-sys-color-on-surface)' }}>全体禁言</span>
                      <input
                        type="checkbox"
                        checked={!!groupDetail.mute_all}
                        onChange={async (e) => {
                          const ok = await muteAllGroup(chatId, e.target.checked);
                          if (ok) refreshGroupDetail();
                        }}
                        style={{ width: '16px', height: '16px', cursor: 'pointer', accentColor: 'var(--md-sys-color-primary)' }}
                      />
                    </div>
                  )}

                  <div className="cr-settings-section">
                    <div className="cr-settings-title">
                      <span>群成员 ({groupDetail.members?.filter((m: any) => !m.is_ai).length || 0})</span>
                      <button
                        className="member-action-btn"
                        title="邀请好友"
                        onClick={() => {
                          setSelectedInviteFriends([]);
                          setShowInviteModal(true);
                        }}
                        style={{ color: 'var(--md-sys-color-primary)', display: 'flex', alignItems: 'center' }}
                      >
                        <InviteIcon size={15} />
                      </button>
                    </div>
                    <div className="cr-settings-member-list">
                      {groupDetail.members?.filter((member: any) => !member.is_ai).map((member: any) => {
                        const isOwner = member.id === groupDetail.owner_id;
                        const isAdmin = groupDetail.admins?.includes(member.id);
                        const isMe = member.id === currentUserId;
                        const canKick = (groupDetail.owner_id === currentUserId && !isOwner) || (groupDetail.admins?.includes(currentUserId) && !isOwner && !isAdmin);
                        const canSetAdmin = groupDetail.owner_id === currentUserId && !isOwner;
                        
                        const isMuted = groupDetail.muted_members && !!groupDetail.muted_members[member.id];
                        const canMute = !isOwner && !isMe && (
                          groupDetail.owner_id === currentUserId ||
                          (groupDetail.admins?.includes(currentUserId) && !isAdmin)
                        );

                        const hasActions = canMute || canSetAdmin || (canKick && !isMe);
                        const isMenuOpen = activeMemberMenuId === member.id;

                        return (
                          <div key={member.id} className="cr-settings-member-item" style={{ position: 'relative' }}>
                            <div className="member-info">
                              <Avatar name={member.nickname} url={member.avatar} size={28} />
                              <span className="member-name">{member.nickname}</span>
                              {isOwner && <span className="member-badge badge-owner">群主</span>}
                              {isAdmin && <span className="member-badge badge-admin">管理员</span>}
                            </div>
                            {hasActions && (
                              <button
                                className="member-menu-btn"
                                title="更多操作"
                                onClick={(e) => {
                                  e.stopPropagation();
                                  if (isMenuOpen) {
                                    setActiveMemberMenuId(null);
                                    setPopoverPos(null);
                                  } else {
                                    const rect = e.currentTarget.getBoundingClientRect();
                                    setActiveMemberMenuId(member.id);
                                    const pos = calculatePopoverPosition({
                                      triggerRect: rect,
                                      popupSize: { width: 208, height: 176 },
                                      preferredDirection: 'left'
                                    });
                                    setPopoverPos(pos);
                                  }
                                }}
                              >
                                <HorizontalDotsIcon size={16} />
                              </button>
                            )}
                            {isMenuOpen && hasActions && popoverPos && (
                              <Portal>
                              <div className="member-popover" style={{ top: popoverPos.top, left: popoverPos.left }} onClick={(e) => e.stopPropagation()}>
                                {canMute && (
                                  <div className="member-popover-item">
                                    <span>禁言</span>
                                    <label className="toggle-switch">
                                      <input
                                        type="checkbox"
                                        checked={isMuted}
                                        onChange={() => {
                                          handleToggleMute(member.id, isMuted);
                                          setActiveMemberMenuId(null);
                                        }}
                                      />
                                      <span className="toggle-slider" />
                                    </label>
                                  </div>
                                )}
                                {canMute && (canSetAdmin || (canKick && !isMe)) && <div className="member-popover-divider" />}
                                {canSetAdmin && (
                                  <button
                                    className="member-popover-item"
                                    onClick={() => {
                                      handleToggleAdmin(member.id, isAdmin);
                                      setActiveMemberMenuId(null);
                                    }}
                                  >
                                    <span>{isAdmin ? '取消管理员' : '设为管理员'}</span>
                                    <AdminIcon size={15} />
                                  </button>
                                )}
                                {canSetAdmin && (canKick && !isMe) && <div className="member-popover-divider" />}
                                {canKick && !isMe && (
                                  <button
                                    className="member-popover-item danger"
                                    onClick={() => {
                                      handleKickMember(member.id, member.nickname);
                                      setActiveMemberMenuId(null);
                                    }}
                                  >
                                    <span>移出群聊</span>
                                    <KickIcon size={14} />
                                  </button>
                                )}
                              </div>
                              </Portal>
                            )}
                          </div>
                        );
                      })}
                    </div>
                  </div>

                  {/* AI Members Section */}
                  <div className="cr-settings-section">
                    <div className="cr-settings-title">
                      <span>AI成员 ({aiMembers.length || 0})</span>
                      <button
                        className="member-action-btn"
                        title="添加AI成员"
                        onClick={() => {
                          setAIName('');
                          setAIPersonality('');
                          setShowAddAIModal(true);
                        }}
                        style={{ color: 'var(--md-sys-color-primary)', display: 'flex', alignItems: 'center' }}
                      >
                        <InviteIcon size={15} />
                      </button>
                    </div>
                    <div className="cr-settings-member-list">
                      {aiMembers.length === 0 ? (
                        <div style={{ textAlign: 'center', padding: '12px', color: 'var(--md-sys-color-on-surface-variant)', fontSize: '12px' }}>
                          暂无AI成员
                        </div>
                      ) : (
                        aiMembers.map(ai => (
                          <div key={ai.id} className="cr-settings-member-item">
                            <div className="member-info">
                              <Avatar name={ai.name} url={ai.avatar} size={28} />
                              <span className="member-name">{ai.name}</span>
                              {ai.personality && (
                                <span style={{ fontSize: '10px', color: 'var(--md-sys-color-on-surface-variant)', marginLeft: '4px' }}>
                                  ({ai.personality})
                                </span>
                              )}
                            </div>
                            <div className="cr-settings-member-actions" style={{ display: 'flex', gap: '8px' }}>
                              {(groupDetail.owner_id === currentUserId || groupDetail.admins?.includes(currentUserId)) && (
                                <button
                                  className="member-action-btn"
                                  title="编辑AI"
                                  onClick={() => {
                                    setEditingAI(ai);
                                    setEditingAIName(ai.name);
                                    setEditingAIPersonality(ai.personality || '');
                                    setEditingAIAvatar(ai.avatar || '');
                                  }}
                                  style={{ display: 'flex', alignItems: 'center', color: 'var(--md-sys-color-primary)' }}
                                >
                                  <Edit3 size={14} />
                                </button>
                              )}
                              {(groupDetail.owner_id === currentUserId || groupDetail.admins?.includes(currentUserId)) && (
                                <button
                                  className="member-action-btn danger"
                                  title="移除AI"
                                  onClick={() => handleRemoveAI(ai.id)}
                                  style={{ display: 'flex', alignItems: 'center' }}
                                >
                                  <KickIcon size={14} />
                                </button>
                              )}
                            </div>
                          </div>
                        ))
                      )}
                    </div>
                  </div>

                  <div className="cr-settings-section" style={{ marginTop: 'auto', display: 'flex', flexDirection: 'column', gap: '8px' }}>
                    {groupDetail.owner_id === currentUserId ? (
                      <button
                        className="m3e-btn m3e-btn--filled m3e-btn--sm m3e-btn--error"
                        style={{ width: '100%', borderRadius: 8, padding: '10px' }}
                        onClick={async () => {
                          const ok = await confirmDialog({
                            title: '解散群聊',
                            message: '确定要解散该群聊吗？此操作不可撤销！',
                            confirmText: '解散',
                            danger: true,
                          });
                          if (ok) {
                            const done = await dissolveGroup(chatId);
                            if (done) onBack?.();
                          }
                        }}
                      >
                        解散群聊
                      </button>
                    ) : (
                      <button
                        className="m3e-btn m3e-btn--filled m3e-btn--sm m3e-btn--error"
                        style={{ width: '100%', borderRadius: 8, padding: '10px' }}
                        onClick={handleLeaveGroup}
                      >
                        退出群聊
                      </button>
                    )}
                  </div>
                </>
              )}

              {settingsTab === 'drive' && (
                <div style={{ padding: '16px', display: 'flex', flexDirection: 'column', gap: '16px' }}>
                  {/* Breadcrumbs Navigation */}
                  <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap', fontSize: '13px' }}>
                    <span 
                      style={{ cursor: 'pointer', color: 'var(--md-sys-color-primary)', fontWeight: 600 }}
                      onClick={() => setDriveFolderId(null)}
                    >
                      根目录
                    </span>
                    {driveBreadcrumbs.map((crumb, idx) => (
                      <React.Fragment key={crumb.id}>
                        <span style={{ color: 'var(--md-sys-color-on-surface-variant)' }}>/</span>
                        <span 
                          style={{ cursor: 'pointer', color: idx === driveBreadcrumbs.length - 1 ? 'var(--md-sys-color-on-surface)' : 'var(--md-sys-color-primary)' }}
                          onClick={() => setDriveFolderId(crumb.id)}
                        >
                          {crumb.name}
                        </span>
                      </React.Fragment>
                    ))}
                    {driveFolderId && (
                      <button 
                        type="button"
                        className="m3e-btn m3e-btn--tonal m3e-btn--xs"
                        style={{ marginLeft: 'auto' }}
                        onClick={() => {
                          if (driveBreadcrumbs.length <= 1) {
                            setDriveFolderId(null);
                          } else {
                            setDriveFolderId(driveBreadcrumbs[driveBreadcrumbs.length - 2].id);
                          }
                        }}
                      >
                        <ArrowLeft size={12} /> 返回上一级
                      </button>
                    )}
                  </div>

                  {/* Operation Bar */}
                  <div style={{ display: 'flex', gap: '10px' }}>
                    <button 
                      className="m3e-btn m3e-btn--filled m3e-btn--sm" 
                      style={{ flex: 1, padding: '8px 12px', fontSize: '12px', display: 'flex', alignItems: 'center', justifyContent: 'center', gap: '6px' }}
                      onClick={() => groupDriveFileInputRef.current?.click()}
                      disabled={driveUploading}
                    >
                      <Upload size={14} /> 上传文件
                    </button>
                    <button 
                      className="m3e-btn m3e-btn--sm m3e-btn--tonal" 
                      style={{ flex: 1, padding: '8px 12px', fontSize: '12px', display: 'flex', alignItems: 'center', justifyContent: 'center', gap: '6px' }}
                      onClick={() => setShowNewDriveFolder(v => !v)}
                    >
                      <Plus size={14} /> 新建文件夹
                    </button>
                    <input type="file" ref={groupDriveFileInputRef} style={{ display: 'none' }} onChange={handleDriveFileUpload} />
                  </div>

                  {showNewDriveFolder && (
                    <form onSubmit={handleCreateDriveFolder} style={{ display: 'flex', gap: '8px' }}>
                      <input 
                        placeholder="文件夹名称"
                        value={newDriveFolderName}
                        onChange={e => setNewDriveFolderName(e.target.value)}
                        style={{ flex: 1, padding: '8px 12px', border: '1px solid var(--md-sys-color-outline-variant)', borderRadius: '16px', background: 'var(--md-sys-color-surface)', color: 'var(--md-sys-color-on-surface)', fontSize: '13px' }}
                      />
                      <button type="submit" className="m3e-btn m3e-btn--filled m3e-btn--sm" style={{ padding: '8px 14px', fontSize: '12px' }}>创建</button>
                    </form>
                  )}

                  {driveUploading && (
                    <div style={{ background: 'var(--md-sys-color-surface-container-high)', padding: '10px 14px', borderRadius: '16px', fontSize: '12px' }}>
                      <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: '6px' }}>
                        <span>文件上传中...</span>
                        <span>{driveUploadProgress}%</span>
                      </div>
                      <div style={{ height: '4px', background: 'var(--md-sys-color-outline-variant)', borderRadius: '2px', overflow: 'hidden' }}>
                        <div style={{ width: `${driveUploadProgress}%`, height: '100%', background: 'var(--md-sys-color-primary)' }} />
                      </div>
                    </div>
                  )}

                  {driveLoading ? (
                    <div style={{ padding: '24px', textAlign: 'center', color: 'var(--md-sys-color-on-surface-variant)', fontSize: '13px' }}>加载中...</div>
                  ) : driveItems.length === 0 ? (
                    <div style={{ padding: '36px 12px', textAlign: 'center', color: 'var(--md-sys-color-on-surface-variant)', fontSize: '12px', background: 'var(--md-sys-color-surface-container-low)', borderRadius: '16px' }}>
                      暂无共享文件，点击上方按钮上传或新建。
                    </div>
                  ) : (
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '2px' }}>
                      {driveItems.map((item: any) => {
                        const isFolder = item.type === 'folder';
                        return (
                          <div 
                            key={item.id} 
                            style={{ display: 'flex', alignItems: 'center', padding: '10px 12px', borderRadius: '16px', background: 'var(--md-sys-color-surface-container-lowest)', gap: '10px', cursor: isFolder ? 'pointer' : 'default' }}
                            onClick={() => { if (isFolder) setDriveFolderId(item.id); }}
                          >
                            {isFolder ? <Folder size={20} style={{ color: 'var(--md-sys-color-tertiary)' }} /> : <File size={20} style={{ color: 'var(--md-sys-color-primary)' }} />}
                            <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column' }}>
                              <span style={{ fontSize: '13px', fontWeight: 500, color: 'var(--md-sys-color-on-surface)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                                {item.name}
                              </span>
                              {!isFolder && (
                                <span style={{ fontSize: '10px', color: 'var(--md-sys-color-on-surface-variant)' }}>
                                  {Math.round(item.size / 1024 * 10) / 10} KB • {new Date(item.created_at).toLocaleDateString()}
                                </span>
                              )}
                            </div>
                            <div style={{ display: 'flex', gap: '6px' }} onClick={e => e.stopPropagation()}>
                              {!isFolder && (
                                <a 
                                  href={item.url} 
                                  target="_blank" 
                                  rel="noopener noreferrer" 
                                  style={{ color: 'var(--md-sys-color-on-secondary-container)', fontSize: '11px', textDecoration: 'none', padding: '4px 10px', borderRadius: 'var(--md-sys-shape-corner-full)', background: 'var(--md-sys-color-secondary-container)' }}
                                >
                                  下载
                                </a>
                              )}
                              <button 
                                onClick={() => handleDeleteDriveItem(item.id, item.type)}
                                style={{ background: 'none', border: 'none', cursor: 'pointer', color: 'var(--md-sys-color-error)', padding: '4px' }}
                              >
                                <Trash2 size={15} />
                              </button>
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  )}
                </div>
              )}

              {settingsTab === 'logs' && (
                <div style={{ padding: '16px', display: 'flex', flexDirection: 'column', gap: '12px' }}>
                  {logsLoading ? (
                    <div style={{ padding: '24px', textAlign: 'center', color: 'var(--md-sys-color-on-surface-variant)', fontSize: '13px' }}>加载中...</div>
                  ) : auditLogs.length === 0 ? (
                    <div style={{ padding: '24px', textAlign: 'center', color: 'var(--md-sys-color-on-surface-variant)', fontSize: '12px' }}>暂无审计日志</div>
                  ) : (
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
                      {auditLogs.map((log: any) => (
                        <div key={log.id} style={{ position: 'relative', display: 'flex', flexDirection: 'column', gap: '4px' }}>
                          {/* Dot indicator */}
                          <div style={{ position: 'absolute', width: '8px', height: '8px', background: 'var(--md-sys-color-primary)', borderRadius: '50%', left: '-19px', top: '4px' }} />
                          
                          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                            <span style={{ fontSize: '12px', fontWeight: 700, color: 'var(--md-sys-color-on-surface)' }}>
                              {log.operator_nickname || '系统'}
                            </span>
                            <span style={{ fontSize: '10px', color: 'var(--md-sys-color-on-surface-variant)' }}>
                              {new Date(log.created_at).toLocaleString()}
                            </span>
                          </div>
                          <div style={{ fontSize: '12px', color: 'var(--md-sys-color-on-surface)' }}>
                            {log.action_text || log.details}
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              )}
            </div>
            </>
            ) : (
              <div className="m3e-side-sheet__content" style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
                {detailFriendLoading && !detailFriend ? (
                  <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 12, padding: '32px 0' }}>
                    <span className="m3e-loading-indicator m3e-loading-indicator--sm" data-m3e="loading-indicator" role="progressbar" aria-label="正在加载详情">
                      <span className="m3e-loading-indicator__shape" />
                    </span>
                    <span className="t-body-small t-on-surface-variant">正在加载详情…</span>
                  </div>
                ) : (
                  <>
                    <div className="profile-head" style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 8 }}>
                      <Avatar
                        name={detailFriend?.remark || detailFriend?.nickname || chatName || '?'}
                        url={detailFriend?.avatar || chatAvatar}
                        size={72}
                        fontSize={28}
                      />
                      <span className="profile-head__name">{detailFriend?.remark || detailFriend?.nickname || chatName}</span>
                      {detailFriend?.username && (
                        <span className="profile-head__sub">@{detailFriend.username}</span>
                      )}
                    </div>
                    <div className="kv-card">
                      <div className="kv-row">
                        <span className="kv-row__key">个性签名</span>
                        <span className="kv-row__val">{detailFriend?.bio || '开启新的一天！🌟'}</span>
                      </div>
                      {detailFriend?.remark && (
                        <div className="kv-row">
                          <span className="kv-row__key">备注</span>
                          <span className="kv-row__val">{detailFriend.remark}</span>
                        </div>
                      )}
                    </div>
                    <div className="kv-card">
                      <div className="kv-row">
                        <span className="kv-row__key">性别</span>
                        <span className="kv-row__val">{detailFriend?.gender || '（保密）'}</span>
                      </div>
                      <div className="kv-row">
                        <span className="kv-row__key">生日</span>
                        <span className="kv-row__val tabular">{detailFriend?.birthday || '（未设置）'}</span>
                      </div>
                      <div className="kv-row">
                        <span className="kv-row__key">地区</span>
                        <span className="kv-row__val">
                          {[detailFriend?.country, detailFriend?.city].filter(Boolean).join(' - ') || '（未知）'}
                        </span>
                      </div>
                      <div className="kv-row">
                        <span className="kv-row__key">职业</span>
                        <span className="kv-row__val">{detailFriend?.job || '（未设置）'}</span>
                      </div>
                    </div>
                  </>
                )}
              </div>
            )}
          </div>
        </div>
      )}

      {/* Invite Friends Modal */}
      <AnimatedPortal isOpen={showInviteModal}>
        <div className="modal-overlay" onClick={() => setShowInviteModal(false)}>
          <div className="modal-card" onClick={e => e.stopPropagation()}>
            <div className="modal-header">
              <span className="modal-title">邀请好友入群</span>
              <button className="modal-close-btn" style={{ display: 'flex', alignItems: 'center', justifyContent: 'center' }} onClick={() => setShowInviteModal(false)}><CloseIcon size={20} /></button>
            </div>
            <form onSubmit={handleInviteSubmit}>
              <div className="modal-body" style={{ maxHeight: '50vh' }}>
                <div className="friends-select-list">
                  {friends.filter(f => !groupDetail?.members?.some((mb: any) => mb.id === f.id)).length === 0 ? (
                    <div style={{ textAlign: 'center', padding: 20, color: 'var(--md-sys-color-on-surface-variant)' }}>
                      所有好友均已在群聊中。
                    </div>
                  ) : (
                    friends
                      .filter(f => !groupDetail?.members?.some((mb: any) => mb.id === f.id))
                      .map(f => (
                        <div
                          key={f.id}
                          className={`friend-select-item ${selectedInviteFriends.includes(f.id) ? 'selected' : ''}`}
                          onClick={() => {
                            setSelectedInviteFriends(prev =>
                              prev.includes(f.id) ? prev.filter(id => id !== f.id) : [...prev, f.id]
                            );
                          }}
                        >
                          <input
                            type="checkbox"
                            checked={selectedInviteFriends.includes(f.id)}
                            onChange={() => {}}
                            style={{ pointerEvents: 'none', marginRight: 8 }}
                          />
                          <Avatar name={remarks[f.id] || f.nickname} url={f.avatar} size={32} />
                          <span style={{ fontSize: 13, fontWeight: 500, marginLeft: 8 }}>
                            {remarks[f.id] || f.nickname}
                          </span>
                        </div>
                      ))
                  )}
                </div>
              </div>
              <div className="modal-footer">
                <button type="button" className="m3e-btn m3e-btn--sm m3e-btn--tonal" onClick={() => setShowInviteModal(false)}>
                  取消
                </button>
                <button type="submit" className="m3e-btn m3e-btn--filled m3e-btn--sm" disabled={selectedInviteFriends.length === 0}>
                  确定
                </button>
              </div>
            </form>
          </div>
        </div>
        </AnimatedPortal>

      {/* Forward Message Modal */}
      <AnimatedPortal isOpen={showForwardModal}>
        <div className="modal-overlay" onClick={() => setShowForwardModal(false)}>
          <div className="modal-card" onClick={e => e.stopPropagation()}>
            <div className="modal-header">
              <span className="modal-title">转发消息</span>
              <button className="modal-close-btn" style={{ display: 'flex', alignItems: 'center', justifyContent: 'center' }} onClick={() => setShowForwardModal(false)}><CloseIcon size={20} /></button>
            </div>
            <div className="modal-body" style={{ maxHeight: '60vh' }}>
              <div style={{ fontSize: 13, color: 'var(--md-sys-color-on-surface-variant)', marginBottom: 8 }}>
                选择要转发到的会话或联系人：
              </div>
              <div className="friends-select-list" style={{ maxHeight: '40vh' }}>
                {chats.length === 0 ? (
                  <div style={{ textAlign: 'center', padding: 20, color: 'var(--md-sys-color-on-surface-variant)' }}>
                    暂无可用会话
                  </div>
                ) : (
                  chats.map(c => {
                    const id = c.is_group ? c.group_id! : c.friend_id!;
                    const name = c.is_group ? c.group_name! : (remarks[c.friend_id!] || c.friend_name!);
                    const avatar = c.is_group ? c.group_avatar : c.friend_avatar;
                    return (
                      <div
                        key={`chat-${id}`}
                        className={`friend-select-item ${forwardTargets.some(t => t.id === id) ? 'selected' : ''}`}
                        onClick={() => toggleForwardTarget(id, name, !!c.is_group)}
                      >
                        <input
                          type="checkbox"
                          checked={forwardTargets.some(t => t.id === id)}
                          onChange={() => {}}
                          style={{ pointerEvents: 'none', marginRight: 8 }}
                        />
                        <Avatar name={name} url={avatar} size={32} />
                        <span style={{ fontSize: 13, fontWeight: 500, marginLeft: 8 }}>
                          {name} {c.is_group && <span style={{ fontSize: 10, color: 'var(--md-sys-color-on-surface-variant)' }}>(群组)</span>}
                        </span>
                      </div>
                    );
                  })
                )}
              </div>
            </div>
            <div className="modal-footer">
              <button type="button" className="m3e-btn m3e-btn--sm m3e-btn--tonal" onClick={() => setShowForwardModal(false)}>
                取消
              </button>
              <button
                type="button"
                className="m3e-btn m3e-btn--filled m3e-btn--sm"
                onClick={handleForwardSubmit}
                disabled={forwardTargets.length === 0}
              >
                确定 ({forwardTargets.length})
              </button>
            </div>
          </div>
        </div>
        </AnimatedPortal>

      {/* Right-click Floating Context Menu */}
      {contextMenu && (
        <div
          className="cr-context-menu"
          style={{ top: contextMenu.y, left: contextMenu.x }}
          onClick={(e) => e.stopPropagation()}
        >
          <button className="cr-context-menu-item" onClick={() => handleCopy(contextMenu.content)}>
            复制
          </button>
          <button className="cr-context-menu-item" onClick={() => handleForwardSingle(contextMenu.content)}>
            转发
          </button>
          {!contextMenu.content.startsWith('{') && (
            <button className="cr-context-menu-item" onClick={() => handleQuoteSelect(contextMenu.messageId)}>
              引用
            </button>
          )}
          {contextMenu.senderId === currentUserId && !contextMenu.content.startsWith('{') && (
            <button className="cr-context-menu-item" onClick={() => handleEditSelect(contextMenu.messageId)}>
              编辑
            </button>
          )}
          {contextMenu.senderId === currentUserId && (Date.now() - new Date(contextMenu.createdAt).getTime()) < 5 * 60 * 1000 && (
            <button className="cr-context-menu-item danger" onClick={() => {
              recallMessage(contextMenu.messageId);
              setContextMenu(null);
            }}>
              撤回
            </button>
          )}
          {(() => {
            if (contextMenu.content.startsWith('{')) {
              try {
                const parsed = JSON.parse(contextMenu.content);
                if (parsed && parsed.type === 'chat_file' && parsed.file_type === 'image' && parsed.url) {
                  return (
                    <button
                      className="cr-context-menu-item"
                      onClick={() => {
                        handleAddMessageImageToStickers(parsed.url);
                        setContextMenu(null);
                      }}
                    >
                      添加到表情包
                    </button>
                  );
                }
              } catch { /* ignore */ }
            }
            return null;
          })()}
          <button className="cr-context-menu-item" onClick={() => handleStartMultiSelect(contextMenu.messageId)}>
            多选
          </button>
          <button className="cr-context-menu-item danger" onClick={() => handleDeleteSingle(contextMenu.messageId)}>
            删除
          </button>
        </div>
      )}

      {/* Add AI Member Modal */}
      <AnimatedPortal isOpen={showAddAIModal}>
        <div className="modal-overlay" onClick={() => setShowAddAIModal(false)}>
          <div className="modal-card" onClick={e => e.stopPropagation()}>
            <div className="modal-header">
              <span className="modal-title">添加AI成员</span>
              <button className="modal-close-btn" style={{ display: 'flex', alignItems: 'center', justifyContent: 'center' }} onClick={() => setShowAddAIModal(false)}><CloseIcon size={20} /></button>
            </div>
            <div className="modal-body">
              <div style={{ marginBottom: '12px' }}>
                <label style={{ display: 'block', marginBottom: '4px', fontSize: '13px', fontWeight: 500, color: 'var(--md-sys-color-on-surface)' }}>
                  AI名字 <span style={{ color: 'var(--md-sys-color-error)' }}>*</span>
                </label>
                <input
                  type="text"
                  placeholder="输入AI名字（群内唯一）"
                  value={aiName}
                  onChange={e => setAIName(e.target.value)}
                  style={{ width: '100%' }}
                />
              </div>
              <div>
                <label style={{ display: 'block', marginBottom: '4px', fontSize: '13px', fontWeight: 500, color: 'var(--md-sys-color-on-surface)' }}>
                  性格描述（可选）
                </label>
                <input
                  type="text"
                  placeholder="例如：活泼开朗、幽默风趣、温柔体贴"
                  value={aiPersonality}
                  onChange={e => setAIPersonality(e.target.value)}
                  style={{ width: '100%' }}
                />
              </div>
            </div>
            <div className="modal-footer">
              <button type="button" className="m3e-btn m3e-btn--sm m3e-btn--tonal" onClick={() => setShowAddAIModal(false)}>
                取消
              </button>
              <button type="button" className="m3e-btn m3e-btn--filled m3e-btn--sm" onClick={handleAddAI} disabled={!aiName.trim()}>
                确定
            </button>
            </div>
          </div>
        </div>
        </AnimatedPortal>
      {/* Edit AI Member Modal */}
      <AnimatedPortal isOpen={!!editingAI}>
        <div className="modal-overlay" onClick={() => setEditingAI(null)}>
          <div className="modal-card" onClick={e => e.stopPropagation()}>
            <div className="modal-header">
              <span className="modal-title">编辑 AI 成员资料</span>
              <button className="modal-close-btn" style={{ display: 'flex', alignItems: 'center', justifyContent: 'center' }} onClick={() => setEditingAI(null)}><CloseIcon size={20} /></button>
            </div>
            <div className="modal-body">
              {/* AI Avatar Selector */}
              <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', marginBottom: '16px', gap: '8px' }}>
                <div 
                  onClick={() => editingAIAvatarInputRef.current?.click()}
                  style={{ position: 'relative', cursor: 'pointer', borderRadius: '50%', overflow: 'hidden', width: '64px', height: '64px', boxShadow: 'var(--md-sys-elevation-1)' }}
                >
                  <Avatar name={editingAIName || '?'} url={editingAIAvatar} size={64} fontSize={24} />
                  <div style={{ position: 'absolute', inset: 0, background: 'rgba(0,0,0,0.4)', display: 'flex', alignItems: 'center', justifyContent: 'center', opacity: 0, transition: 'opacity 0.2s', color: '#fff' }} onMouseEnter={e => e.currentTarget.style.opacity = '1'} onMouseLeave={e => e.currentTarget.style.opacity = '0'}>
                    <Edit3 size={16} />
                  </div>
                  {aiAvatarUploading && (
                    <div style={{ position: 'absolute', inset: 0, background: 'rgba(0,0,0,0.6)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: '#fff', fontSize: '11px' }}>上传中</div>
                  )}
                </div>
                <input type="file" ref={editingAIAvatarInputRef} style={{ display: 'none' }} accept="image/*" onChange={handleEditAIAvatarChange} />
                <span style={{ fontSize: '11px', color: 'var(--md-sys-color-on-surface-variant)' }}>点击更换头像</span>
              </div>

              <div style={{ marginBottom: '12px' }}>
                <label style={{ display: 'block', marginBottom: '4px', fontSize: '13px', fontWeight: 500, color: 'var(--md-sys-color-on-surface)' }}>
                  AI名字 <span style={{ color: 'var(--md-sys-color-error)' }}>*</span>
                </label>
                <input
                  type="text"
                  placeholder="输入AI名字"
                  value={editingAIName}
                  onChange={e => setEditingAIName(e.target.value)}
                  style={{ width: '100%' }}
                />
              </div>
              <div>
                <label style={{ display: 'block', marginBottom: '4px', fontSize: '13px', fontWeight: 500, color: 'var(--md-sys-color-on-surface)' }}>
                  性格描述
                </label>
                <input
                  type="text"
                  placeholder="例如：活泼开朗、幽默风趣"
                  value={editingAIPersonality}
                  onChange={e => setEditingAIPersonality(e.target.value)}
                  style={{ width: '100%' }}
                />
              </div>
            </div>
            <div className="modal-footer">
              <button type="button" className="m3e-btn m3e-btn--sm m3e-btn--tonal" onClick={() => setEditingAI(null)}>
                取消
              </button>
              <button type="button" className="m3e-btn m3e-btn--filled m3e-btn--sm" onClick={handleSaveEditAI} disabled={!editingAIName.trim() || aiAvatarUploading}>
                保存
              </button>
            </div>
          </div>
        </div>
        </AnimatedPortal>
    </div>

    {/* Game Config Modal */}
    <AnimatedPortal isOpen={showGameConfig}>
      <div className="modal-overlay" onClick={() => setShowGameConfig(false)}>
        <div className="modal-card" onClick={e => e.stopPropagation()} style={{ maxWidth: '380px' }}>
          <div className="modal-header">
            <span className="modal-title">{pendingGameType === 'rps' ? '✊ 发起猜拳对战' : pendingGameType === 'dice' ? '🎲 发起骰子对决' : '🔀 发起随机对战'}</span>
            <button className="modal-close-btn" style={{ display: 'flex', alignItems: 'center', justifyContent: 'center' }} onClick={() => setShowGameConfig(false)}><CloseIcon size={20} /></button>
          </div>
          <div className="modal-body">
            <div style={{ marginBottom: '16px' }}>
              <label style={{ display: 'block', marginBottom: '8px', fontSize: '13px', fontWeight: 500, color: 'var(--md-sys-color-on-surface)' }}>
                选择局数
              </label>
              <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
                {[1, 3, 5, 7, 9].map(n => (
                  <button
                    key={n}
                    onClick={() => setGameBestOf(n)}
                    style={{
                      flex: 1, minWidth: '56px', padding: '8px 12px',
                      borderRadius: '10px', border: gameBestOf === n ? '2px solid var(--md-sys-color-primary)' : '1px solid var(--md-sys-color-outline-variant)',
                      background: gameBestOf === n ? 'rgba(0, 122, 255, 0.12)' : 'rgba(255,255,255,0.04)',
                      color: gameBestOf === n ? 'var(--md-sys-color-primary)' : 'var(--md-sys-color-on-surface)',
                      fontWeight: gameBestOf === n ? 700 : 500,
                      fontSize: '13px',
                      cursor: 'pointer',
                      textAlign: 'center',
                      transition: 'all 0.15s'
                    }}
                  >
                    {n}局
                  </button>
                ))}
              </div>
              <div style={{ marginTop: '6px', fontSize: '12px', color: 'var(--md-sys-color-on-surface-variant)' }}>
                {gameBestOf === 1 ? '一局定胜负' : `先赢${Math.floor(gameBestOf / 2) + 1}局者胜`}
              </div>
            </div>
            <div style={{ display: 'flex', alignItems: 'center', gap: '10px', padding: '10px 0' }}>
              <label style={{ position: 'relative', display: 'inline-block', width: '40px', height: '22px', cursor: 'pointer' }}>
                <input
                  type="checkbox"
                  checked={gameDecisiveWin}
                  onChange={e => setGameDecisiveWin(e.target.checked)}
                  style={{ opacity: 0, width: 0, height: 0, position: 'absolute' }}
                />
                <span style={{
                  position: 'absolute', inset: 0, borderRadius: '22px',
                  background: gameDecisiveWin ? 'var(--md-sys-color-primary)' : 'rgba(255,255,255,0.15)',
                  transition: 'background 0.2s',
                  cursor: 'pointer'
                }}>
                  <span style={{
                    position: 'absolute', top: '2px', left: gameDecisiveWin ? '20px' : '2px',
                    width: '18px', height: '18px', borderRadius: '50%',
                    background: '#fff', transition: 'left 0.2s',
                    boxShadow: '0 1px 3px rgba(0,0,0,0.2)'
                  }} />
                </span>
              </label>
              <span style={{ fontSize: '13px', fontWeight: 500, color: 'var(--md-sys-color-on-surface)' }}>必须决出胜负</span>
              <span style={{ fontSize: '11px', color: 'var(--md-sys-color-on-surface-variant)' }}>{gameDecisiveWin ? '（平局将加赛直到分出胜负）' : '（允许平局）'}</span>
            </div>
          </div>
          <div className="modal-footer">
            <button type="button" className="m3e-btn m3e-btn--sm m3e-btn--tonal" onClick={() => setShowGameConfig(false)}>
              取消
            </button>
            <button type="button" className="m3e-btn m3e-btn--filled m3e-btn--sm" onClick={() => handleInitiateGame(pendingGameType, gameBestOf, gameDecisiveWin)}>
              开始对战
            </button>
          </div>
        </div>
      </div>
      </AnimatedPortal>

    {/* Global preview is handled by PreviewProvider (GSAP Flip + floating media player) */}
    {activeGameId !== null && (
      <GameRoomModal gameId={activeGameId} onClose={() => setActiveGameId(null)} />
    )}
    </ChatMediaContext.Provider>
  );
}
