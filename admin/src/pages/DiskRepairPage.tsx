import { useCallback, useEffect, useRef, useState } from 'react';
import { AlertTriangle, CheckCircle2, Play, RefreshCw, Trash2, XCircle } from 'lucide-react';
import {
  getCOSOrphanCleanupStatus,
  getDiskNameRefreshStatus,
  startCOSOrphanCleanup,
  startDiskNameRefresh,
  type COSOrphanCleanupTask,
  type DiskNameRefreshTask,
} from '../api/admin';
import { ApiError } from '../api/client';
import { ConfirmDialog } from '../components/ui/ConfirmDialog';
import { Button } from '../components/ui/Button';
import { useToast } from '../context/ToastContext';

export default function DiskRepairPage() {
  const toast = useToast();

  const [running, setRunning] = useState(false);
  const [starting, setStarting] = useState(false);
  const [task, setTask] = useState<DiskNameRefreshTask | null>(null);
  const pollRef = useRef<number | null>(null);

  const clearPoll = useCallback(() => {
    if (pollRef.current !== null) {
      window.clearInterval(pollRef.current);
      pollRef.current = null;
    }
  }, []);

  const stopPolling = useCallback(() => {
    clearPoll();
    setRunning(false);
  }, [clearPoll]);

  useEffect(() => () => clearPoll(), [clearPoll]);

  const poll = useCallback(
    async (taskId: string) => {
      try {
        const t = await getDiskNameRefreshStatus(taskId);
        setTask(t);
        if (t.status !== 'running') {
          stopPolling();
          if (t.status === 'completed') {
            toast.success(t.message || '批量修复完成');
          } else if (t.status === 'error') {
            toast.error(t.message || '修复任务出错');
          }
        }
      } catch (err) {
        toast.error(err instanceof ApiError ? err.message : '查询修复进度失败');
        stopPolling();
      }
    },
    [toast, stopPolling],
  );

  const handleStart = async () => {
    setStarting(true);
    try {
      const res = await startDiskNameRefresh();
      setRunning(true);
      setTask({ id: res.task_id, status: 'running', total: 0, processed: 0, succeeded: 0, failed: 0, message: '任务已启动', updated_at: new Date().toISOString() });
      clearPoll();
      pollRef.current = window.setInterval(() => void poll(res.task_id), 2000);
      void poll(res.task_id);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '启动修复任务失败');
    } finally {
      setStarting(false);
    }
  };

  const pct =
    task && task.total > 0 ? Math.min(100, Math.round((task.processed / task.total) * 100)) : 0;

  return (
    <div className="page">
      <div className="page-head">
        <div>
          <h2>云盘维护</h2>
          <p>修复历史文件下载名，并清理 COS 中失去数据库引用的冗余云盘文件</p>
        </div>
        {!running && (
          <Button variant="primary" icon={<Play size={16} />} loading={starting} onClick={() => void handleStart()}>
            开始一键修复
          </Button>
        )}
        {running && (
          <Button variant="secondary" icon={<RefreshCw size={16} />} onClick={() => task && void poll(task.id)}>
            刷新进度
          </Button>
        )}
      </div>

      <div className="dashboard-row">
        <section className="panel" style={{ flex: 1 }}>
          <div className="panel-head">
            <h3>任务状态</h3>
            <span
              style={{
                display: 'inline-flex',
                alignItems: 'center',
                gap: 6,
                fontSize: 12,
                padding: '3px 10px',
                borderRadius: 999,
                background:
                  !task ? 'var(--muted, #e5e7eb)' :
                  task.status === 'running' ? '#dbeafe' :
                  task.status === 'completed' ? '#dcfce7' : '#fee2e2',
                color:
                  !task ? 'var(--text-secondary, #6b7280)' :
                  task.status === 'running' ? '#1d4ed8' :
                  task.status === 'completed' ? '#15803d' : '#b91c1c',
              }}
            >
              {!task ? '尚未开始' : task.status === 'running' ? '修复中…' : task.status === 'completed' ? '已完成' : '出错'}
            </span>
          </div>
          <div className="panel-body">
            {!task ? (
              <div style={{ padding: '24px 8px', color: 'var(--text-secondary, #6b7280)', lineHeight: 1.8 }}>
                <p>
                  <AlertTriangle size={15} style={{ verticalAlign: -2, marginRight: 6 }} />
                  说明：历史上传的文件在 COS 中缺少「原始文件名」元数据，浏览器下载时会以随机 ID 命名（如
                  <code>f3a2...uuid.png</code>）。
                </p>
                <p style={{ marginTop: 8 }}>
                  点击<strong>「开始一键修复」</strong>后，系统会遍历云盘中全部文件，为每个对象补写下载名元数据。任务在后台执行，可随时刷新查看进度。新上传、改名、复制、转存的文件已自动写入，无需再次修复。
                </p>
              </div>
            ) : (
              <div>
                <div style={{ marginBottom: 18 }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 13, color: 'var(--text-secondary, #6b7280)', marginBottom: 6 }}>
                    <span>处理进度</span>
                    <span>{task.total > 0 ? `${task.processed} / ${task.total}（${pct}%）` : '统计中…'}</span>
                  </div>
                  <div style={{ height: 10, borderRadius: 999, background: '#e5e7eb', overflow: 'hidden' }}>
                    <div
                      style={{
                        height: '100%',
                        width: `${task.total > 0 ? pct : 4}%`,
                        borderRadius: 999,
                        background: task.status === 'error' ? '#ef4444' : '#3390ec',
                        transition: 'width .4s ease',
                      }}
                    />
                  </div>
                </div>

                <div className="stats-grid" style={{ gridTemplateColumns: 'repeat(3, minmax(0,1fr))' }}>
                  <div className="panel-body" style={{ background: '#f8fafc', textAlign: 'center', padding: '16px 8px' }}>
                    <div style={{ fontSize: 26, fontWeight: 700 }}>{task.succeeded}</div>
                    <div style={{ fontSize: 12, color: 'var(--text-secondary, #6b7280)', marginTop: 4 }}>成功</div>
                  </div>
                  <div className="panel-body" style={{ background: '#f8fafc', textAlign: 'center', padding: '16px 8px' }}>
                    <div style={{ fontSize: 26, fontWeight: 700, color: task.failed > 0 ? '#dc2626' : undefined }}>{task.failed}</div>
                    <div style={{ fontSize: 12, color: 'var(--text-secondary, #6b7280)', marginTop: 4 }}>失败</div>
                  </div>
                  <div className="panel-body" style={{ background: '#f8fafc', textAlign: 'center', padding: '16px 8px' }}>
                    <div style={{ fontSize: 26, fontWeight: 700 }}>{task.total}</div>
                    <div style={{ fontSize: 12, color: 'var(--text-secondary, #6b7280)', marginTop: 4 }}>待处理</div>
                  </div>
                </div>

                {task.status === 'completed' && task.succeeded > 0 && (
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginTop: 16, color: '#15803d', fontSize: 13 }}>
                    <CheckCircle2 size={17} />
                    {task.message}。存量文件下载名已恢复为原名。
                  </div>
                )}
                {task.status === 'error' && (
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginTop: 16, color: '#b91c1c', fontSize: 13 }}>
                    <XCircle size={17} />
                    {task.message}
                  </div>
                )}
                {task.failed_items && task.failed_items.length > 0 && (
                  <details style={{ marginTop: 16 }}>
                    <summary style={{ cursor: 'pointer', fontSize: 13, color: '#b91c1c' }}>
                      失败文件（前 {task.failed_items.length} 个，共 {task.failed} 个失败）
                    </summary>
                    <ul style={{ margin: '8px 0 0', paddingLeft: 18, fontSize: 12, color: 'var(--text-secondary, #6b7280)', wordBreak: 'break-all' }}>
                      {task.failed_items.map((f) => (
                        <li key={f.key} style={{ marginBottom: 6 }}>
                          <div>{f.key}</div>
                          <div style={{ color: '#b91c1c' }}>{f.error}</div>
                        </li>
                      ))}
                    </ul>
                  </details>
                )}
              </div>
            )}
          </div>
        </section>
      </div>

      <OrphanCleanupPanel />
    </div>
  );
}

function formatBytes(bytes: number) {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  const index = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
  const value = bytes / 1024 ** index;
  return `${value.toFixed(index === 0 || value >= 100 ? 0 : 2)} ${units[index]}`;
}

function OrphanCleanupPanel() {
  const toast = useToast();
  const [task, setTask] = useState<COSOrphanCleanupTask | null>(null);
  const [running, setRunning] = useState(false);
  const [starting, setStarting] = useState(false);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const pollRef = useRef<number | null>(null);

  const clearPoll = useCallback(() => {
    if (pollRef.current !== null) {
      window.clearInterval(pollRef.current);
      pollRef.current = null;
    }
  }, []);

  useEffect(() => () => clearPoll(), [clearPoll]);

  const poll = useCallback(async (taskId: string) => {
    try {
      const next = await getCOSOrphanCleanupStatus(taskId);
      setTask(next);
      if (next.status !== 'running') {
        clearPoll();
        setRunning(false);
        if (next.status === 'completed') {
          toast.success(`清理完成：删除 ${next.deleted} 个文件，释放 ${formatBytes(next.freed_bytes)}`);
        } else {
          toast.error(next.message || '冗余文件清理任务出错');
        }
      }
    } catch (err) {
      clearPoll();
      setRunning(false);
      toast.error(err instanceof ApiError ? err.message : '查询清理进度失败');
    }
  }, [clearPoll, toast]);

  const handleStart = async () => {
    setConfirmOpen(false);
    setStarting(true);
    try {
      const response = await startCOSOrphanCleanup();
      const initial: COSOrphanCleanupTask = {
        id: response.task_id,
        status: 'running',
        scanned: 0,
        total: 0,
        processed: 0,
        deleted: 0,
        failed: 0,
        skipped_recent: 0,
        freed_bytes: 0,
        message: '正在扫描 COS 云盘对象',
        updated_at: new Date().toISOString(),
      };
      setTask(initial);
      setRunning(true);
      clearPoll();
      pollRef.current = window.setInterval(() => void poll(response.task_id), 2000);
      void poll(response.task_id);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '启动清理任务失败');
    } finally {
      setStarting(false);
    }
  };

  const pct = task && task.total > 0
    ? Math.min(100, Math.round((task.processed / task.total) * 100))
    : 0;

  return (
    <>
      <div className="dashboard-row" style={{ marginTop: 20 }}>
        <section className="panel" style={{ flex: 1 }}>
          <div className="panel-head">
            <div>
              <h3>COS 冗余文件清理</h3>
              <p style={{ margin: '5px 0 0', color: 'var(--text-secondary, #6b7280)', fontSize: 13 }}>
                清除已从数据库永久删除、但仍残留在 COS 中的云盘文件
              </p>
            </div>
            {!running ? (
              <Button
                variant="danger"
                icon={<Trash2 size={16} />}
                loading={starting}
                onClick={() => setConfirmOpen(true)}
              >
                一键清除冗余文件
              </Button>
            ) : (
              <Button variant="secondary" icon={<RefreshCw size={16} />} onClick={() => task && void poll(task.id)}>
                刷新进度
              </Button>
            )}
          </div>
          <div className="panel-body">
            {!task ? (
              <div style={{ color: 'var(--text-secondary, #6b7280)', lineHeight: 1.8 }}>
                <p>
                  系统只扫描 COS 的 <code>disk/</code> 云盘目录。仍被正常文件或回收站记录引用的对象不会删除，聊天附件和安装包也不在清理范围内。
                </p>
                <p style={{ marginTop: 8 }}>
                  为保护正在上传的文件，最近 1 小时创建的无记录对象会自动跳过，可稍后再次清理。
                </p>
              </div>
            ) : (
              <div>
                <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12, fontSize: 13, marginBottom: 8 }}>
                  <span>{task.message}</span>
                  <span style={{ color: 'var(--text-secondary, #6b7280)' }}>
                    已扫描 {task.scanned} 个对象
                    {task.total > 0 ? ` · 已处理 ${task.processed}/${task.total}（${pct}%）` : ''}
                  </span>
                </div>
                <div style={{ height: 10, borderRadius: 999, background: '#e5e7eb', overflow: 'hidden', marginBottom: 18 }}>
                  <div
                    style={{
                      height: '100%',
                      width: `${task.total > 0 ? pct : task.status === 'running' ? 4 : 100}%`,
                      borderRadius: 999,
                      background: task.status === 'error' ? '#ef4444' : '#3390ec',
                      transition: 'width .4s ease',
                    }}
                  />
                </div>

                <div className="stats-grid" style={{ gridTemplateColumns: 'repeat(4, minmax(0,1fr))' }}>
                  {[
                    ['已删除', String(task.deleted), task.deleted > 0 ? '#15803d' : undefined],
                    ['释放空间', formatBytes(task.freed_bytes), undefined],
                    ['删除失败', String(task.failed), task.failed > 0 ? '#dc2626' : undefined],
                    ['近期跳过', String(task.skipped_recent), undefined],
                  ].map(([label, value, color]) => (
                    <div key={label} className="panel-body" style={{ background: '#f8fafc', textAlign: 'center', padding: '16px 8px' }}>
                      <div style={{ fontSize: 24, fontWeight: 700, color }}>{value}</div>
                      <div style={{ fontSize: 12, color: 'var(--text-secondary, #6b7280)', marginTop: 4 }}>{label}</div>
                    </div>
                  ))}
                </div>

                {task.status === 'completed' && (
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginTop: 16, color: '#15803d', fontSize: 13 }}>
                    <CheckCircle2 size={17} />
                    清理完成，共删除 {task.deleted} 个冗余文件，释放 {formatBytes(task.freed_bytes)}。
                  </div>
                )}
                {task.status === 'error' && (
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginTop: 16, color: '#b91c1c', fontSize: 13 }}>
                    <XCircle size={17} />
                    {task.message}
                  </div>
                )}
                {task.failed_items && task.failed_items.length > 0 && (
                  <details style={{ marginTop: 16 }}>
                    <summary style={{ cursor: 'pointer', fontSize: 13, color: '#b91c1c' }}>
                      删除失败文件（显示前 {task.failed_items.length} 个，共 {task.failed} 个）
                    </summary>
                    <ul style={{ margin: '8px 0 0', paddingLeft: 18, fontSize: 12, wordBreak: 'break-all' }}>
                      {task.failed_items.map((item) => (
                        <li key={item.key} style={{ marginBottom: 6 }}>
                          <div>{item.key}</div>
                          <div style={{ color: '#b91c1c' }}>{item.error}</div>
                        </li>
                      ))}
                    </ul>
                  </details>
                )}
              </div>
            )}
          </div>
        </section>
      </div>

      <ConfirmDialog
        open={confirmOpen}
        title="清除 COS 冗余文件"
        message="将永久删除 COS 中已无任何云盘数据库记录引用的文件，此操作不可恢复。确定开始扫描并清理吗？"
        confirmText="确认清理"
        danger
        loading={starting}
        onCancel={() => setConfirmOpen(false)}
        onConfirm={() => void handleStart()}
      />
    </>
  );
}
