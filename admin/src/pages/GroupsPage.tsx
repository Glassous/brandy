import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Eye, RefreshCw, Search, Trash2 } from 'lucide-react';
import { deleteAdminGroup, getAdminGroups } from '../api/admin';
import { ApiError } from '../api/client';
import type { AdminGroup, PagedGroups } from '../api/types';
import { Avatar } from '../components/ui/Avatar';
import { Badge } from '../components/ui/Badge';
import { Button } from '../components/ui/Button';
import { ConfirmDialog } from '../components/ui/ConfirmDialog';
import { EmptyState } from '../components/ui/EmptyState';
import { Input } from '../components/ui/Input';
import { Modal } from '../components/ui/Modal';
import { Pagination } from '../components/ui/Pagination';
import { Spinner } from '../components/ui/Spinner';
import { useToast } from '../context/ToastContext';
import { formatDateTime, formatNumber } from '../utils/format';

const PAGE_SIZE = 10;

function ownerLabel(g: AdminGroup): string {
  const m = g.members.find((x) => x.id === g.owner_id);
  if (m) return m.nickname || m.username;
  return `${g.owner_id.slice(0, 8)}…`;
}

export function GroupsPage() {
  const toast = useToast();

  const [data, setData] = useState<PagedGroups | null>(null);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(1);
  const [search, setSearch] = useState('');
  const [keyword, setKeyword] = useState('');
  const [refreshKey, setRefreshKey] = useState(0);

  const bump = useCallback(() => setRefreshKey((k) => k + 1), []);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const res = await getAdminGroups({ page, limit: PAGE_SIZE, search });
      setData(res);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '群组列表加载失败');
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

  const [viewing, setViewing] = useState<AdminGroup | null>(null);
  const [deleting, setDeleting] = useState<AdminGroup | null>(null);
  const [deleteLoading, setDeleteLoading] = useState(false);

  const confirmDelete = async () => {
    if (!deleting) return;
    setDeleteLoading(true);
    try {
      await deleteAdminGroup(deleting.id);
      toast.success('群组已解散');
      setDeleting(null);
      if (data && data.groups.length === 1 && page > 1) {
        setPage((p) => p - 1);
      } else {
        bump();
      }
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '解散群组失败，请重试');
    } finally {
      setDeleteLoading(false);
    }
  };

  const groups = data?.groups ?? [];

  const memberTag = (g: AdminGroup, id: string) => {
    if (g.owner_id === id) return <Badge tone="orange">群主</Badge>;
    if (g.admins.includes(id)) return <Badge tone="blue">管理员</Badge>;
    return <Badge tone="gray">成员</Badge>;
  };

  return (
    <div className="page">
      <div className="page-head">
        <div>
          <h2>群组管理</h2>
          <p>查看平台群聊成员构成并处理违规群组</p>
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
            placeholder="按群聊名称搜索"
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
        ) : groups.length === 0 ? (
          <EmptyState
            title={search ? '未找到匹配的群组' : '暂无群组'}
            description={search ? '换个关键词试试' : '平台中还没有群聊'}
          />
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>群聊</th>
                  <th>群主</th>
                  <th>成员数</th>
                  <th>创建时间</th>
                  <th className="th-actions">操作</th>
                </tr>
              </thead>
              <tbody>
                {groups.map((g) => (
                  <tr key={g.id}>
                    <td>
                      <div className="cell-user">
                        <Avatar src={g.avatar} name={g.name} size={36} />
                        <div className="cell-user-text">
                          <span className="cell-title">{g.name}</span>
                          {g.mute_all && <Badge tone="red">全员禁言</Badge>}
                        </div>
                      </div>
                    </td>
                    <td>{ownerLabel(g)}</td>
                    <td>{formatNumber(g.members.length)} 人</td>
                    <td>{formatDateTime(g.created_at)}</td>
                    <td>
                      <div className="row-actions">
                        <button
                          type="button"
                          className="icon-btn"
                          title="查看成员"
                          onClick={() => setViewing(g)}
                        >
                          <Eye size={16} />
                        </button>
                        <button
                          type="button"
                          className="icon-btn danger"
                          title="解散群组"
                          onClick={() => setDeleting(g)}
                        >
                          <Trash2 size={16} />
                        </button>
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

      <Modal open={viewing != null} title="群组成员" onClose={() => setViewing(null)} width={520}>
        {viewing && (
          <div className="member-list">
            {viewing.members.length === 0 ? (
              <EmptyState title="暂无成员" />
            ) : (
              viewing.members.map((m) => (
                <div className="list-row" key={m.id}>
                  <Avatar src={m.avatar} name={m.nickname || m.username} size={36} />
                  <div className="list-row-main">
                    <span className="list-row-title">{m.nickname || m.username}</span>
                    <span className="list-row-sub">@{m.username}</span>
                  </div>
                  {memberTag(viewing, m.id)}
                </div>
              ))
            )}
          </div>
        )}
      </Modal>

      <ConfirmDialog
        open={deleting != null}
        title="解散群组"
        message={
          deleting
            ? `确定要解散群聊 “${deleting.name}” 吗？此操作会同时删除全部群消息与 AI 成员记录，且不可恢复。`
            : ''
        }
        confirmText="解散"
        danger
        loading={deleteLoading}
        onConfirm={() => void confirmDelete()}
        onCancel={() => setDeleting(null)}
      />
    </div>
  );
}
