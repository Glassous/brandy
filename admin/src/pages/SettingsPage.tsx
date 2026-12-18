import React, { useEffect, useMemo, useState } from 'react';
import {
  getAdminSystemSettings,
  updateAdminSystemSettings,
} from '../api/admin';
import type {
  SystemSettingsDefaults,
  SystemSettingsEffective,
} from '../api/types';

/* MB ↔ Bytes 工具 */
const MB = 1024 * 1024;
const GB = 1024 * 1024 * 1024;

function bytesToMB(b: number): number {
  return b / MB;
}
function mbToBytes(mb: number): number {
  return Math.round(mb * MB);
}
function formatGB(mb: number): string {
  return (mb * MB / GB).toFixed(2);
}

interface QuotaFieldProps {
  label: string;
  /** 字节值 */
  currentBytes: number;
  /** 默认字节值 */
  defaultBytes: number;
  /** 单位(MB) 更新时 */
  onMBChange: (mb: number | null) => void;
  /** 默认值是否已被覆盖 */
  customized: boolean;
}

const QuotaField: React.FC<QuotaFieldProps> = ({ label, currentBytes, defaultBytes, onMBChange, customized }) => {
  // 内部态: 用 MB 表示
  const [mbText, setMbText] = useState<string>(bytesToMB(currentBytes).toFixed(0));
  const [gbText, setGbText] = useState<string>(formatGB(bytesToMB(currentBytes)));
  const [touched, setTouched] = useState(false);

  // 当 currentBytes 来自服务端且本地未触碰时同步
  useEffect(() => {
    if (!touched) {
      setMbText(bytesToMB(currentBytes).toFixed(0));
      setGbText(formatGB(bytesToMB(currentBytes)));
    }
  }, [currentBytes, touched]);

  const onMBInput = (v: string) => {
    setTouched(true);
    setMbText(v);
    const num = parseFloat(v);
    if (!isNaN(num) && num >= 0) {
      setGbText((num / 1024).toFixed(2));
      onMBChange(num);
    } else {
      onMBChange(null);
    }
  };

  const onGBInput = (v: string) => {
    setTouched(true);
    setGbText(v);
    const num = parseFloat(v);
    if (!isNaN(num) && num >= 0) {
      const mb = num * 1024;
      setMbText(mb.toFixed(mb % 1 === 0 ? 0 : 2));
      onMBChange(mb);
    } else {
      onMBChange(null);
    }
  };

  const insertToForm = () => {
    // 该函数等于当前 onMBChange, 提供点击反馈
    const num = parseFloat(mbText);
    if (!isNaN(num)) {
      onMBChange(num);
      setTouched(false); // 同步后重置 touched 让 currentBytes 重新同步
      setTimeout(() => setTouched(true), 50);
    }
  };

  const resetToDefault = () => {
    setTouched(true);
    const defMB = bytesToMB(defaultBytes);
    setMbText(defMB.toFixed(0));
    setGbText((defMB / 1024).toFixed(2));
    onMBChange(defMB);
  };

  return (
    <div className="quota-field">
      <div className="quota-field-label">
        <span>{label}</span>
        {customized ? (
          <span className="badge-custom">已自定义</span>
        ) : (
          <span className="badge-default">使用默认值</span>
        )}
      </div>
      <div className="quota-calculator">
        <div className="calc-row">
          <label>MB</label>
          <input
            type="number"
            step="1"
            min="0"
            value={mbText}
            onChange={(e) => onMBInput(e.target.value)}
            placeholder="MB"
          />
        </div>
        <div className="calc-row">
          <label>GB</label>
          <input
            type="number"
            step="0.01"
            min="0"
            value={gbText}
            onChange={(e) => onGBInput(e.target.value)}
            placeholder="GB"
          />
        </div>
        <div className="calc-result">
          <button type="button" className="btn btn-small" onClick={insertToForm}>
            应用换算结果
          </button>
          <button type="button" className="btn btn-small btn-secondary" onClick={resetToDefault}>
            重置为默认
          </button>
        </div>
        <div className="calc-hint">
          ↔ 1024 MB = 1 GB(支持小数, 如 2.5GB = {2.5 * 1024}MB)
        </div>
      </div>
    </div>
  );
};

const SettingsPage: React.FC = () => {
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [effective, setEffective] = useState<SystemSettingsEffective | null>(null);
  const [defaults, setDefaults] = useState<SystemSettingsDefaults | null>(null);
  const [customized, setCustomized] = useState<Record<string, boolean>>({});

  // 各字段修改态(0 表示使用默认值, >0 表示新值, 单位 MB)
  const [freeMainMB, setFreeMainMB] = useState<number | null>(null);
  const [vipMainMB, setVipMainMB] = useState<number | null>(null);
  const [freeRecycleMB, setFreeRecycleMB] = useState<number | null>(null);
  const [vipRecycleMB, setVipRecycleMB] = useState<number | null>(null);
  const [freeRecycleDays, setFreeRecycleDays] = useState<number | null>(null);
  const [vipRecycleDays, setVipRecycleDays] = useState<number | null>(null);

  const fetchData = async () => {
    setLoading(true);
    try {
      const resp = await getAdminSystemSettings();
      // 后端实际返回 { raw, defaults }, effective 需要从 raw 计算
      const raw = (resp.raw ?? {}) as Record<string, number | undefined>;
      const computed: SystemSettingsEffective = {
        free_main_quota_bytes: raw.free_main_quota_bytes || resp.defaults.free_main_quota_bytes,
        vip_main_quota_bytes: raw.vip_main_quota_bytes || resp.defaults.vip_main_quota_bytes,
        free_recycle_quota_bytes: raw.free_recycle_quota_bytes || resp.defaults.free_recycle_quota_bytes,
        vip_recycle_quota_bytes: raw.vip_recycle_quota_bytes || resp.defaults.vip_recycle_quota_bytes,
        free_recycle_days: raw.free_recycle_days || resp.defaults.free_recycle_days,
        vip_recycle_days: raw.vip_recycle_days || resp.defaults.vip_recycle_days,
      };
      setEffective(computed);
      setDefaults(resp.defaults);
      setCustomized({
        free_main: !!raw.free_main_quota_bytes,
        vip_main: !!raw.vip_main_quota_bytes,
        free_recycle: !!raw.free_recycle_quota_bytes,
        vip_recycle: !!raw.vip_recycle_quota_bytes,
        free_days: !!raw.free_recycle_days,
        vip_days: !!raw.vip_recycle_days,
      });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchData();
  }, []);

  const dirty = useMemo(() => {
    return (
      freeMainMB !== null ||
      vipMainMB !== null ||
      freeRecycleMB !== null ||
      vipRecycleMB !== null ||
      freeRecycleDays !== null ||
      vipRecycleDays !== null
    );
  }, [freeMainMB, vipMainMB, freeRecycleMB, vipRecycleMB, freeRecycleDays, vipRecycleDays]);

  const onSubmit = async () => {
    setSaving(true);
    try {
      const payload = {
        free_main_quota_mb: freeMainMB ?? undefined,
        vip_main_quota_mb: vipMainMB ?? undefined,
        free_recycle_quota_mb: freeRecycleMB ?? undefined,
        vip_recycle_quota_mb: vipRecycleMB ?? undefined,
        free_recycle_days: freeRecycleDays ?? undefined,
        vip_recycle_days: vipRecycleDays ?? undefined,
      };
      await updateAdminSystemSettings(payload);
      // 重置所有修改态
      setFreeMainMB(null);
      setVipMainMB(null);
      setFreeRecycleMB(null);
      setVipRecycleMB(null);
      setFreeRecycleDays(null);
      setVipRecycleDays(null);
      await fetchData();
      alert('系统设置已保存');
    } catch (e) {
      alert((e as Error).message ?? '保存失败');
    } finally {
      setSaving(false);
    }
  };

  const onReset = () => {
    setFreeMainMB(null);
    setVipMainMB(null);
    setFreeRecycleMB(null);
    setVipRecycleMB(null);
    setFreeRecycleDays(null);
    setVipRecycleDays(null);
  };

  if (loading || !effective || !defaults) {
    return <div className="page-loading">加载系统设置中...</div>;
  }

  return (
    <div className="settings-page">
      <div className="page-header">
        <h2>系统设置</h2>
        <p className="page-subtitle">
          配置云盘主盘与回收站的空间配额、自动清除策略。留空或设置为 0 表示使用代码默认的兜底值。
        </p>
      </div>

      <div className="settings-section">
        <h3>主盘配额</h3>
        <p className="section-hint">单位支持 MB / GB，可在小数输入。输入框会实时换算。</p>
        <div className="quota-grid">
          <QuotaField
            label="免费用户主盘容量"
            currentBytes={freeMainMB !== null ? mbToBytes(freeMainMB) : effective.free_main_quota_bytes}
            defaultBytes={defaults.free_main_quota_bytes}
            onMBChange={setFreeMainMB}
            customized={customized.free_main ?? false}
          />
          <QuotaField
            label="VIP 用户主盘容量"
            currentBytes={vipMainMB !== null ? mbToBytes(vipMainMB) : effective.vip_main_quota_bytes}
            defaultBytes={defaults.vip_main_quota_bytes}
            onMBChange={setVipMainMB}
            customized={customized.vip_main ?? false}
          />
        </div>
      </div>

      <div className="settings-section">
        <h3>回收站配额</h3>
        <p className="section-hint">
          回收站文件将被自动清理。每个文件单独计时，达到保留天数后将自动删除（含 COS 上的原文件）。
        </p>
        <div className="quota-grid">
          <QuotaField
            label="免费用户回收站容量"
            currentBytes={freeRecycleMB !== null ? mbToBytes(freeRecycleMB) : effective.free_recycle_quota_bytes}
            defaultBytes={defaults.free_recycle_quota_bytes}
            onMBChange={setFreeRecycleMB}
            customized={customized.free_recycle ?? false}
          />
          <QuotaField
            label="VIP 用户回收站容量"
            currentBytes={vipRecycleMB !== null ? mbToBytes(vipRecycleMB) : effective.vip_recycle_quota_bytes}
            defaultBytes={defaults.vip_recycle_quota_bytes}
            onMBChange={setVipRecycleMB}
            customized={customized.vip_recycle ?? false}
          />
        </div>
      </div>

      <div className="settings-section">
        <h3>回收站自动清除策略</h3>
        <p className="section-hint">
          单位为天。VIP 用户通常保留更长时间。当前默认: 免费 15 天 / VIP 30 天。
        </p>
        <div className="days-grid">
          <div className="quota-field">
            <div className="quota-field-label">
              <span>免费用户保留天数</span>
              {customized.free_days ? <span className="badge-custom">已自定义</span> : <span className="badge-default">使用默认值</span>}
            </div>
            <div className="calc-row">
              <input
                type="number"
                min="0"
                max="3650"
                value={freeRecycleDays ?? effective.free_recycle_days}
                onChange={(e) => setFreeRecycleDays(parseInt(e.target.value || '0', 10))}
              />
              <span className="unit-text">天</span>
            </div>
          </div>
          <div className="quota-field">
            <div className="quota-field-label">
              <span>VIP 用户保留天数</span>
              {customized.vip_days ? <span className="badge-custom">已自定义</span> : <span className="badge-default">使用默认值</span>}
            </div>
            <div className="calc-row">
              <input
                type="number"
                min="0"
                max="3650"
                value={vipRecycleDays ?? effective.vip_recycle_days}
                onChange={(e) => setVipRecycleDays(parseInt(e.target.value || '0', 10))}
              />
              <span className="unit-text">天</span>
            </div>
          </div>
        </div>
      </div>

      <div className="settings-actions">
        <button type="button" className="btn btn-secondary" onClick={onReset} disabled={!dirty || saving}>
          撤销修改
        </button>
        <button type="button" className="btn btn-primary" onClick={onSubmit} disabled={!dirty || saving}>
          {saving ? '保存中...' : '保存设置'}
        </button>
      </div>
    </div>
  );
};

export default SettingsPage;
