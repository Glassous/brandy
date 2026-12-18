import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Pencil, RefreshCw, Search, Trash2 } from 'lucide-react';
import { deleteAdminUser, getAdminUsers, updateAdminUser } from '../api/admin';
import { ApiError } from '../api/client';
import type { AdminUser, PagedUsers } from '../api/types';
import { Avatar } from '../components/ui/Avatar';
import { Badge } from '../components/ui/Badge';
import { Button } from '../components/ui/Button';
import { ConfirmDialog } from '../components/ui/ConfirmDialog';
import { EmptyState } from '../components/ui/EmptyState';
import { Input } from '../components/ui/Input';
import { Modal } from '../components/ui/Modal';
import { Pagination } from '../components/ui/Pagination';
import { Select } from '../components/ui/Select';
import { Spinner } from '../components/ui/Spinner';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { formatBytes, formatDateTime } from '../utils/format';

const PAGE_SIZE = 10;

export function UsersPage() {
  const { user: me } = useAuth();
  const toast = useToast();

  const [data, setData] = useState<PagedUsers | null>(null);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(1);
  const [search, setSearch] = useState('');
  const [keyword, setKeyword] = useState('');
  const [refreshKey, setRefreshKey] = useState(0);

  const bump = useCallback(() => setRefreshKey((k) => k + 1), []);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const res = await getAdminUsers({ page, limit: PAGE_SIZE, search });
      setData(res);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '用户列表加载失败');
    } finally {
      setLoading(false);
    }
  }, [page, search, toast]);

  useEffect(() => {
    void load();
  }, [load, refreshKey]);

  const handleSearchSubmit = (e?: FormEvent) => {
    e?.preventDefault();
    setSearch(keyword.trim());
    setPage(1);
  };

  // ---- 编辑 ----
  const [editing, setEditing] = useState<AdminUser | null>(null);
  const [editNickname, setEditNickname] = useState('');
  const [editRole, setEditRole] = useState<'admin' | 'user'>('user');
  const [vipAction, setVipAction] = useState<'none' | 'permanent' | 'cancel' | 'extend'>('none');
  const [vipMonths, setVipMonths] = useState(1);
  const [saving, setSaving] = useState(false);

  const openEdit = (u: AdminUser) => {
    setEditing(u);
    setEditNickname(u.nickname || u.username);
    setEditRole(u.role === 'admin' ? 'admin' : 'user');
    setVipAction('none');
    setVipMonths(1);
  };

  const saveEdit = async () => {
    if (!editing) return;
    const nickname = editNickname.trim();
    if (nickname.length < 2 || nickname.length > 20) {
      toast.error('昵称长度需为 2-20 个字符');
      return;
    }
    if (vipAction === 'extend' && (vipMonths < 1 || vipMonths > 120)) {
      toast.error('VIP 延长月数必须在 1-120 之间');
      return;
    }
    setSaving(true);
    try {
      await updateAdminUser(editing.id, {
        nickname,
        role: editRole,
        vip_action: vipAction,
        vip_months: vipAction === 'extend' ? vipMonths : undefined,
      });
      toast.success('用户信息已更新');
      setEditing(null);
      bump();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '更新失败，请重试');
    } finally {
      setSaving(false);
    }
  };

  // ---- 删除 ----
  const [deleting, setDeleting] = useState<AdminUser | null>(null);
  const [deleteLoading, setDeleteLoading] = useState(false);

  const confirmDelete = async () => {
    if (!deleting) return;
    setDeleteLoading(true);
    try {
      await deleteAdminUser(deleting.id);
      toast.success('用户已删除');
      setDeleting(null);
      if (data && data.users.length === 1 && page > 1) {
        setPage((p) => p - 1);
      } else {
        bump();
      }
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '删除失败，请重试');
    } finally {
      setDeleteLoading(false);
    }
  };

  const users = data?.users ?? [];
  const isSelf = (id: string) => me?.id === id;

  const roleBadge = (u: AdminUser) => {
    // VIP 徽章优先
    if (u.is_vip) {
      const expired = u.vip_expires_at && new Date(u.vip_expires_at).getTime() < Date.now();
      if (!expired) {
        if (u.vip_expires_at == null) {
          return <Badge tone="gold">VIP · 永久</Badge>;
        }
        return (
          <Badge tone="gold">VIP · 至 {new Date(u.vip_expires_at).toLocaleDateString()}</Badge>
        );
      }
    }
    if (u.role === 'admin') return <Badge tone="blue">管理员</Badge>;
    if (u.is_ai) return <Badge tone="purple">AI 账号</Badge>;
    return <Badge tone="gray">普通用户</Badge>;
  };

  return (
    <div className="page">
      <div className="page-head">
        <div>
          <h2>用户管理</h2>
          <p>搜索、调整角色并管理平台注册用户</p>
        </div>
        <Button
          variant="secondary"
          icon={<RefreshCw size={16} />}
          loading={loading}
          onClick={() => {
            setPage(1);
            bump();
          }}
        >
          刷新
        </Button>
      </div>

      <div className="card">
        <form className="toolbar" onSubmit={handleSearchSubmit}>
          <Input
            placeholder="搜索用户名 / 昵称 / 邮箱"
            value={keyword}
            icon={<Search size={16} />}
            onChange={(e) => setKeyword(e.target.value)}
            className="toolbar-search"
          />
          <Button type="submit" icon={<Search size={16} />}>
            搜索
          </Button>
        </form>

        {loading && !data ? (
          <div className="page-loading">
            <Spinner size={32} />
          </div>
        ) : users.length === 0 ? (
          <EmptyState
            title={search ? '未找到匹配的用户' : '暂无用户'}
            description={search ? '换个关键词试试' : '平台中还没有注册用户'}
          />
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>用户</th>
                  <th>邮箱</th>
                  <th>角色</th>
                  <th>云盘空间</th>
                  <th>回收站</th>
                  <th>创建时间</th>
                  <th className="th-actions">操作</th>
                </tr>
              </thead>
              <tbody>
                {users.map((u) => (
                  <tr key={u.id}>
                    <td>
                      <div className="cell-user">
                        <Avatar src={u.avatar} name={u.nickname || u.username} size={36} />
                        <div className="cell-user-text">
                          <span className="cell-title">
                            {u.nickname || u.username}
                            {isSelf(u.id) && <span className="cell-self">（当前账号）</span>}
                          </span>
                          <span className="cell-sub">@{u.username}</span>
                        </div>
                      </div>
                    </td>
                    <td className="cell-email">{u.email ?? '—'}</td>
                    <td>{roleBadge(u)}</td>
                    <td>
                      <span>{formatBytes(u.disk_used ?? 0)}</span>
                      <span className="cell-sub"> / {formatBytes(u.disk_limit ?? 0)}</span>
                    </td>
                    <td>
                      <span>{formatBytes(u.recycle_used ?? 0)}</span>
                      <span className="cell-sub"> / {formatBytes(u.recycle_limit ?? 0)}</span>
                    </td>
                    <td>{formatDateTime(u.created_at)}</td>
                    <td>
                      <div className="row-actions">
                        <button
                          type="button"
                          className="icon-btn"
                          title="编辑用户"
                          onClick={() => openEdit(u)}
                        >
                          <Pencil size={16} />
                        </button>
                        {!isSelf(u.id) && (
                          <button
                            type="button"
                            className="icon-btn danger"
                            title="删除用户"
                            onClick={() => setDeleting(u)}
                          >
                            <Trash2 size={16} />
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        <div className="table-foot">
          <Pagination
            page={page}
            pageSize={PAGE_SIZE}
            total={data?.total ?? 0}
            onChange={setPage}
          />
        </div>
      </div>

      <Modal
        open={editing != null}
        title="编辑用户"
        onClose={() => setEditing(null)}
        footer={
          <>
            <Button variant="secondary" onClick={() => setEditing(null)} disabled={saving}>
              取消
            </Button>
            <Button loading={saving} onClick={() => void saveEdit()}>
              保存
            </Button>
          </>
        }
      >
        {editing && (
          <div className="modal-form">
            <div className="form-row">
              <label>邮箱（只读）</label>
              <Input value={editing.email ?? '—'} readOnly disabled />
            </div>
            <Input
              label="昵称"
              value={editNickname}
              onChange={(e) => setEditNickname(e.target.value)}
              placeholder="2-20 个字符"
            />
            <Select
              label="角色"
              value={editRole}
              disabled={isSelf(editing.id)}
              onChange={(v) => setEditRole(v as 'admin' | 'user')}
              options={[
                { value: 'admin', label: '管理员' },
                { value: 'user', label: '普通用户' },
              ]}
            />
            {isSelf(editing.id) && (
              <p className="modal-hint">当前账号不能修改自己的角色，避免失去管理权限。</p>
            )}

            <div className="vip-edit-block">
              <label className="vip-edit-title">VIP 状态</label>
              <div className="vip-current">
                当前状态:
                {editing.is_vip ? (
                  editing.vip_expires_at == null ? (
                    <Badge tone="gold">永久 VIP</Badge>
                  ) : (() => {
                    const expired = new Date(editing.vip_expires_at).getTime() < Date.now();
                    return expired ? (
                      <Badge tone="gray">已过期（{new Date(editing.vip_expires_at).toLocaleDateString()}）</Badge>
                    ) : (
                      <Badge tone="gold">VIP 至 {new Date(editing.vip_expires_at).toLocaleDateString()}</Badge>
                    );
                  })()
                ) : (
                  <Badge tone="gray">普通用户</Badge>
                )}
              </div>
              {!isSelf(editing.id) && (
                <>
                  <Select
                    label="VIP 操作"
                    value={vipAction}
                    onChange={(v) => setVipAction(v as typeof vipAction)}
                    options={[
                      { value: 'none', label: '不修改' },
                      { value: 'permanent', label: '设为 VIP（永久）' },
                      { value: 'extend', label: '设为 VIP（限时）' },
                      { value: 'cancel', label: '取消 VIP' },
                    ]}
                  />
                  {vipAction === 'extend' && (
                    <div className="form-row">
                      <label>延长月数</label>
                      <input
                        type="number"
                        min={1}
                        max={120}
                        value={vipMonths}
                        onChange={(e) => setVipMonths(parseInt(e.target.value || '1', 10))}
                      />
                      <span className="unit-text">月</span>
                    </div>
                  )}
                  {vipAction === 'extend' && editing.is_vip && editing.vip_expires_at == null && (
                    <p className="modal-hint warn">
                      ⚠ 该用户已是永久VIP，请先取消再延长。
                    </p>
                  )}
                  <p className="modal-hint">
                    「限时」会在当前到期时间基础上叠加；当前已过期时从今天起算。
                  </p>
                </>
              )}
            </div>
          </div>
        )}
      </Modal>

      <ConfirmDialog
        open={deleting != null}
        title="删除用户"
        message={
          deleting
            ? `确定要删除用户 “${deleting.nickname || deleting.username}” 吗？此操作会同时清除其好友关系、好友请求与云端文件，且不可恢复。`
            : ''
        }
        confirmText="删除"
        danger
        loading={deleteLoading}
        onConfirm={() => void confirmDelete()}
        onCancel={() => setDeleting(null)}
      />
    </div>
  );
}
