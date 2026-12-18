import React, { useEffect, useState } from 'react';
import {
  createInviteCodes,
  listInviteCodes,
  revokeInviteCode,
} from '../api/admin';
import type { InviteCode } from '../api/types';

const PAGE_SIZE = 20;

const InviteCodesPage: React.FC = () => {
  const [list, setList] = useState<InviteCode[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState<'all' | 'unused' | 'used' | 'revoked'>('all');
  const [loading, setLoading] = useState(false);

  // 生成表单
  const [count, setCount] = useState(5);
  const [durationType, setDurationType] = useState<'permanent' | 'timed'>('permanent');
  const [durationMonths, setDurationMonths] = useState(1);
  const [prefix, setPrefix] = useState('');
  const [creating, setCreating] = useState(false);

  // 生成结果弹窗
  const [createdCodes, setCreatedCodes] = useState<{ code: string; duration_months: number }[] | null>(null);

  const fetch = async () => {
    setLoading(true);
    try {
      const r = await listInviteCodes({
        page,
        limit: PAGE_SIZE,
        search: search.trim() || undefined,
        status: status === 'all' ? undefined : status,
      });
      setList(r.codes);
      setTotal(r.total);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetch();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [page, status]);

  const onGenerate = async () => {
    if (count < 1 || count > 500) {
      alert('生成数量必须在 1-500 之间');
      return;
    }
    if (durationType === 'timed' && durationMonths < 1) {
      alert('限时卡月数必须大于 0');
      return;
    }
    setCreating(true);
    try {
      const res = await createInviteCodes({
        count,
        duration_months: durationType === 'permanent' ? 0 : durationMonths,
        prefix: prefix.trim() || undefined,
      });
      setCreatedCodes(res.codes);
      await fetch();
    } catch (e) {
      alert((e as Error).message ?? '生成失败');
    } finally {
      setCreating(false);
    }
  };

  const onRevoke = async (id: string) => {
    if (!confirm('确定作废该邀请码？此操作不可恢复。')) return;
    try {
      await revokeInviteCode(id);
      await fetch();
    } catch (e) {
      alert((e as Error).message ?? '作废失败');
    }
  };

  const copy = async (text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      alert('已复制到剪贴板');
    } catch {
      alert('复制失败');
    }
  };

  const copyAll = () => {
    if (!createdCodes) return;
    const txt = createdCodes.map((c) => c.code).join('\n');
    copy(txt);
  };

  const exportCSV = () => {
    if (!createdCodes) return;
    const header = 'code,duration_months\n';
    const body = createdCodes.map((c) => `${c.code},${c.duration_months}`).join('\n');
    const blob = new Blob([header + body], { type: 'text/csv' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `invite_codes_${Date.now()}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  };

  const pageCount = Math.max(1, Math.ceil(total / PAGE_SIZE));

  return (
    <div className="invite-codes-page">
      <div className="page-header">
        <h2>邀请码管理</h2>
        <p className="page-subtitle">
          为普通用户生成 VIP 升级邀请码。限时卡按月计。一次性生成后明文仅显示一次，请妥善保存。
        </p>
      </div>

      <div className="settings-section">
        <h3>生成邀请码</h3>
        <div className="generator-form">
          <div className="form-row">
            <label>数量</label>
            <input
              type="number"
              min={1}
              max={500}
              value={count}
              onChange={(e) => setCount(parseInt(e.target.value || '5', 10))}
            />
            <span className="hint">1-500 个, 默认 5</span>
          </div>
          <div className="form-row">
            <label>类型</label>
            <label className="radio">
              <input
                type="radio"
                name="dur-type"
                checked={durationType === 'permanent'}
                onChange={() => setDurationType('permanent')}
              />
              永久卡(不限时)
            </label>
            <label className="radio">
              <input
                type="radio"
                name="dur-type"
                checked={durationType === 'timed'}
                onChange={() => setDurationType('timed')}
              />
              限时卡
            </label>
            {durationType === 'timed' && (
              <>
                <input
                  type="number"
                  min={1}
                  max={120}
                  value={durationMonths}
                  onChange={(e) => setDurationMonths(parseInt(e.target.value || '1', 10))}
                />
                <span className="unit-text">月</span>
              </>
            )}
          </div>
          <div className="form-row">
            <label>前缀(可选)</label>
            <input
              type="text"
              maxLength={8}
              placeholder="如 VIP, 用于标识批次"
              value={prefix}
              onChange={(e) => setPrefix(e.target.value.replace(/\s+/g, '').toUpperCase())}
            />
          </div>
          <div className="form-row">
            <button type="button" className="btn btn-primary" onClick={onGenerate} disabled={creating}>
              {creating ? '生成中...' : `生成 ${count} 个邀请码`}
            </button>
          </div>
        </div>
      </div>

      <div className="settings-section">
        <h3>历史邀请码</h3>
        <div className="filter-bar">
          <input
            type="text"
            placeholder="搜索码内容"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter') {
                setPage(1);
                fetch();
              }
            }}
          />
          <button type="button" onClick={() => { setPage(1); fetch(); }}>搜索</button>
          <select value={status} onChange={(e) => { setStatus(e.target.value as typeof status); setPage(1); }}>
            <option value="all">全部</option>
            <option value="unused">未使用</option>
            <option value="used">已使用</option>
            <option value="revoked">已作废</option>
          </select>
        </div>

        <div className="codes-table">
          {loading ? (
            <div className="loading">加载中...</div>
          ) : list.length === 0 ? (
            <div className="empty">暂无数据</div>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>邀请码</th>
                  <th>类型</th>
                  <th>状态</th>
                  <th>创建时间</th>
                  <th>使用者</th>
                  <th>使用时间</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {list.map((r) => (
                  <tr key={r.id}>
                    <td><code>{r.code_masked || r.code}</code></td>
                    <td>{r.duration_months === 0 ? '永久' : `${r.duration_months} 月`}</td>
                    <td>
                      {r.revoked ? (
                        <span className="status status-revoked">已作废</span>
                      ) : r.used_by ? (
                        <span className="status status-used">已使用</span>
                      ) : (
                        <span className="status status-unused">未使用</span>
                      )}
                    </td>
                    <td>{new Date(r.created_at).toLocaleString()}</td>
                    <td>{r.used_by ? <code>{r.used_by.slice(0, 8)}…</code> : '—'}</td>
                    <td>{r.used_at ? new Date(r.used_at).toLocaleString() : '—'}</td>
                    <td>
                      <button type="button" onClick={() => copy(r.code)} className="btn btn-small">复制</button>
                      {!r.used_by && !r.revoked && (
                        <button type="button" onClick={() => onRevoke(r.id)} className="btn btn-small btn-secondary">
                          作废
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}

          {pageCount > 1 && (
            <div className="pagination">
              <button type="button" disabled={page <= 1} onClick={() => setPage(page - 1)}>上一页</button>
              <span>第 {page} / {pageCount} 页</span>
              <button type="button" disabled={page >= pageCount} onClick={() => setPage(page + 1)}>下一页</button>
            </div>
          )}
        </div>
      </div>

      {createdCodes && (
        <div className="modal-mask" onClick={() => setCreatedCodes(null)}>
          <div className="modal" onClick={(e) => e.stopPropagation()}>
            <h3>已生成 {createdCodes.length} 个邀请码</h3>
            <p className="modal-warn">
              ⚠ 请妥善保存下方明文邀请码！关闭此对话框后只能看到带星号的遮罩版本。
            </p>
            <div className="codes-list">
              {createdCodes.map((c, idx) => (
                <div key={idx} className="code-row">
                  <code>{c.code}</code>
                  <span className="code-meta">{c.duration_months === 0 ? '永久' : `${c.duration_months} 月`}</span>
                  <button type="button" className="btn btn-small" onClick={() => copy(c.code)}>复制</button>
                </div>
              ))}
            </div>
            <div className="modal-actions">
              <button type="button" onClick={copyAll}>复制全部</button>
              <button type="button" onClick={exportCSV}>导出 CSV</button>
              <button type="button" className="btn btn-primary" onClick={() => setCreatedCodes(null)}>我已保存</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default InviteCodesPage;
