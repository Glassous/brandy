import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Activity,
  FolderOpen,
  HardDrive,
  MessageCircle,
  MessagesSquare,
  RefreshCw,
  Users,
} from 'lucide-react';
import { getAdminGroups, getAdminUsers, getSystemStats } from '../api/admin';
import { ApiError } from '../api/client';
import type { AdminGroup, AdminUser, SystemStats } from '../api/types';
import { Avatar } from '../components/ui/Avatar';
import { Badge } from '../components/ui/Badge';
import { Button } from '../components/ui/Button';
import { EmptyState } from '../components/ui/EmptyState';
import { Spinner } from '../components/ui/Spinner';
import { StatCard } from '../components/ui/StatCard';
import { useToast } from '../context/ToastContext';
import { formatBytes, formatDateTime, formatNumber } from '../utils/format';

export function DashboardPage() {
  const toast = useToast();
  const [stats, setStats] = useState<SystemStats | null>(null);
  const [loading, setLoading] = useState(true);
  const [recentUsers, setRecentUsers] = useState<AdminUser[]>([]);
  const [recentGroups, setRecentGroups] = useState<AdminGroup[]>([]);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [s, u, g] = await Promise.all([
        getSystemStats(),
        getAdminUsers({ page: 1, limit: 5 }),
        getAdminGroups({ page: 1, limit: 5 }),
      ]);
      setStats(s);
      setRecentUsers(u.users);
      setRecentGroups(g.groups);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '统计数据加载失败');
    } finally {
      setLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    void load();
  }, [load]);

  return (
    <div className="page">
      <div className="page-head">
        <div>
          <h2>数据总览</h2>
          <p>Brandy 平台核心运行数据一览</p>
        </div>
        <Button variant="secondary" icon={<RefreshCw size={16} />} loading={loading} onClick={() => void load()}>
          刷新
        </Button>
      </div>

      {!stats && loading ? (
        <div className="page-loading">
          <Spinner size={36} />
        </div>
      ) : null}

      {stats ? (
        <div className="stats-grid">
          <StatCard
            label="注册用户"
            value={formatNumber(stats.total_users)}
            sub="全部用户账户"
            icon={<Users size={22} />}
            tone="blue"
          />
          <StatCard
            label="群聊总数"
            value={formatNumber(stats.total_groups)}
            sub="全部群组"
            icon={<MessagesSquare size={22} />}
            tone="green"
          />
          <StatCard
            label="消息总量"
            value={formatNumber(stats.total_messages)}
            sub="历史消息记录"
            icon={<MessageCircle size={22} />}
            tone="purple"
          />
          <StatCard
            label="当前在线"
            value={formatNumber(stats.online_users)}
            sub="WebSocket 在线连接"
            icon={<Activity size={22} />}
            tone="cyan"
          />
          <StatCard
            label="云端文件数"
            value={formatNumber(stats.total_disk_files)}
            sub="云盘文件条目"
            icon={<FolderOpen size={22} />}
            tone="orange"
          />
          <StatCard
            label="磁盘占用"
            value={formatBytes(stats.total_disk_size)}
            sub="云盘已用容量"
            icon={<HardDrive size={22} />}
            tone="red"
          />
        </div>
      ) : null}

      <div className="dashboard-row">
        <section className="panel">
          <div className="panel-head">
            <h3>最新注册用户</h3>
            <Link to="/users" className="panel-more">
              查看全部
            </Link>
          </div>
          <div className="panel-body">
            {recentUsers.length === 0 ? (
              <EmptyState title="暂无用户" description="平台中还没有注册用户" />
            ) : (
              recentUsers.map((u) => (
                <div className="list-row" key={u.id}>
                  <Avatar src={u.avatar} name={u.nickname || u.username} size={38} />
                  <div className="list-row-main">
                    <span className="list-row-title">{u.nickname || u.username}</span>
                    <span className="list-row-sub">@{u.username}</span>
                  </div>
                  {u.role === 'admin' && <Badge tone="blue">管理员</Badge>}
                  <span className="list-row-time">{formatDateTime(u.created_at)}</span>
                </div>
              ))
            )}
          </div>
        </section>

        <section className="panel">
          <div className="panel-head">
            <h3>最新群聊</h3>
            <Link to="/groups" className="panel-more">
              查看全部
            </Link>
          </div>
          <div className="panel-body">
            {recentGroups.length === 0 ? (
              <EmptyState title="暂无群聊" description="平台中还没有群组" />
            ) : (
              recentGroups.map((g) => (
                <div className="list-row" key={g.id}>
                  <Avatar src={g.avatar} name={g.name} size={38} />
                  <div className="list-row-main">
                    <span className="list-row-title">{g.name}</span>
                    <span className="list-row-sub">{g.members.length} 位成员</span>
                  </div>
                  <span className="list-row-time">{formatDateTime(g.created_at)}</span>
                </div>
              ))
            )}
          </div>
        </section>
      </div>
    </div>
  );
}
