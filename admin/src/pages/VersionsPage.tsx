import { useCallback, useEffect, useRef, useState, type ChangeEvent, type FormEvent } from 'react';
import { Download, ExternalLink, Monitor, RefreshCw, Rocket, Smartphone, Upload } from 'lucide-react';
import {
  getCurrentAppVersion,
  getVersionHistory,
  publishAppVersion,
  uploadApk,
  type AppPlatform,
} from '../api/admin';
import { ApiError } from '../api/client';
import type { AppVersion } from '../api/types';
import { Badge } from '../components/ui/Badge';
import { Button } from '../components/ui/Button';
import { EmptyState } from '../components/ui/EmptyState';
import { Input } from '../components/ui/Input';
import { Spinner } from '../components/ui/Spinner';
import { useToast } from '../context/ToastContext';
import { formatDateTime, formatNumber } from '../utils/format';
import { isValidHttpUrl } from '../utils/validators';

interface PublishFormState {
  versionName: string;
  versionCode: string;
  downloadUrl: string;
  description: string;
  minSupported: string;
}

const EMPTY_FORM: PublishFormState = {
  versionName: '',
  versionCode: '',
  downloadUrl: '',
  description: '',
  minSupported: '',
};

const PLATFORM_META: Record<
  AppPlatform,
  {
    label: string;
    subtitle: string;
    accept: string;
    exts: string[];
    packageLabel: string;
    hint: string;
    versionPlaceholder: string;
    urlPlaceholder: string;
  }
> = {
  android: {
    label: 'Android 客户端',
    subtitle: '管理 Android 客户端安装包与版本更新策略',
    accept: '.apk',
    exts: ['.apk'],
    packageLabel: 'APK 安装包',
    hint: '仅支持上传 .apk 格式，上传后自动填入对象存储直链',
    versionPlaceholder: '例如 2.0.0',
    urlPlaceholder: 'https://… 或先上传 APK 自动填入',
  },
  desktop: {
    label: 'Windows 桌面端',
    subtitle: '管理 Windows 桌面端安装包（Web 端直接提供直链下载）',
    accept: '.exe,.zip',
    exts: ['.exe', '.zip'],
    packageLabel: '桌面端安装包 (.exe / .zip)',
    hint: '支持上传 .exe 安装程序或 .zip 便携包，上传后自动填入直链',
    versionPlaceholder: '例如 2.0.0',
    urlPlaceholder: 'https://… 或先上传 .exe/.zip 自动填入',
  },
};

export function VersionsPage() {
  const toast = useToast();
  const [platform, setPlatform] = useState<AppPlatform>('android');
  const meta = PLATFORM_META[platform];

  const [history, setHistory] = useState<AppVersion[] | null>(null);
  const [historyLoading, setHistoryLoading] = useState(true);
  const [current, setCurrent] = useState<AppVersion | null>(null);
  const [currentError, setCurrentError] = useState('');
  const [loadKey, setLoadKey] = useState(0);

  const loadVersionData = useCallback(async () => {
    setHistoryLoading(true);
    try {
      const h = await getVersionHistory(platform);
      setHistory(h);
    } catch (err) {
      setHistory([]);
      const msg = err instanceof ApiError ? err.message : '版本信息加载失败';
      setCurrentError(msg);
      toast.error(msg);
      setHistoryLoading(false);
      return;
    }

    try {
      const c = await getCurrentAppVersion(platform);
      setCurrent(c);
      setCurrentError('');
    } catch (err) {
      setCurrent(null);
      setCurrentError(err instanceof ApiError ? err.message : `暂无 ${PLATFORM_META[platform].label} 发布版本`);
    } finally {
      setHistoryLoading(false);
    }
  }, [platform, toast]);

  useEffect(() => {
    void loadVersionData();
  }, [loadVersionData, loadKey]);

  const maxCode =
    history && history.length > 0 ? Math.max(...history.map((v) => v.version_code)) : 0;

  const [form, setForm] = useState<PublishFormState>(EMPTY_FORM);
  const [forceUpdate, setForceUpdate] = useState(false);
  const [publishing, setPublishing] = useState(false);

  const [file, setFile] = useState<File | null>(null);
  const [uploading, setUploading] = useState(false);
  const [uploadedName, setUploadedName] = useState('');
  const fileRef = useRef<HTMLInputElement | null>(null);

  const switchPlatform = (next: AppPlatform) => {
    if (next === platform) return;
    setPlatform(next);
    setForm(EMPTY_FORM);
    setForceUpdate(false);
    setFile(null);
    setUploadedName('');
    setCurrent(null);
    setCurrentError('');
    if (fileRef.current) fileRef.current.value = '';
  };

  const update = (field: keyof PublishFormState) => (value: string) => {
    setForm((prev) => ({ ...prev, [field]: value }));
  };

  const handleFileSelect = (e: ChangeEvent<HTMLInputElement>) => {
    const f = e.target.files?.[0];
    if (!f) return;
    const lower = f.name.toLowerCase();
    if (!meta.exts.some((ext) => lower.endsWith(ext))) {
      toast.error(`仅支持上传 ${meta.exts.join(' / ')} 格式的安装包`);
      e.target.value = '';
      return;
    }
    setFile(f);
  };

  const handleUpload = async () => {
    if (!file) {
      toast.error(`请先选择 ${meta.exts.join(' / ')} 安装包`);
      return;
    }
    setUploading(true);
    try {
      const res = await uploadApk(file, platform);
      setForm((prev) => ({ ...prev, downloadUrl: res.url }));
      setUploadedName(res.filename);
      setFile(null);
      if (fileRef.current) fileRef.current.value = '';
      toast.success('安装包上传成功，直链地址已自动填入');
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '安装包上传失败');
    } finally {
      setUploading(false);
    }
  };

  const handlePublish = async (e?: FormEvent) => {
    e?.preventDefault();
    const versionName = form.versionName.trim();
    const codeNum = Number(form.versionCode);
    const downloadUrl = form.downloadUrl.trim();
    const minNum = form.minSupported.trim() === '' ? 0 : Number(form.minSupported);

    if (!versionName) {
      toast.error('请输入版本名称，例如 2.0.0');
      return;
    }
    if (!Number.isInteger(codeNum) || codeNum <= 0) {
      toast.error('请输入有效的版本号（正整数，需大于已有版本）');
      return;
    }
    if (maxCode > 0 && codeNum <= maxCode) {
      toast.error(`版本号需大于当前最高版本 ${maxCode}`);
      return;
    }
    if (!downloadUrl) {
      toast.error('请上传安装包或填写直链下载地址');
      return;
    }
    if (!isValidHttpUrl(downloadUrl)) {
      toast.error('下载地址需以 http:// 或 https:// 开头');
      return;
    }

    setPublishing(true);
    try {
      await publishAppVersion({
        platform,
        version_code: codeNum,
        version_name: versionName,
        download_url: downloadUrl,
        description: form.description.trim(),
        force_update: forceUpdate,
        min_supported_version_code: minNum,
      });
      toast.success(`${meta.label} 版本发布成功`);
      setForm(EMPTY_FORM);
      setForceUpdate(false);
      setUploadedName('');
      setLoadKey((k) => k + 1);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : '版本发布失败');
    } finally {
      setPublishing(false);
    }
  };

  return (
    <div className="page">
      <div className="page-head">
        <div>
          <h2>版本发布</h2>
          <p>{meta.subtitle}</p>
        </div>
        <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
          <Button
            variant={platform === 'android' ? 'primary' : 'secondary'}
            icon={<Smartphone size={16} />}
            onClick={() => switchPlatform('android')}
          >
            Android
          </Button>
          <Button
            variant={platform === 'desktop' ? 'primary' : 'secondary'}
            icon={<Monitor size={16} />}
            onClick={() => switchPlatform('desktop')}
          >
            桌面端
          </Button>
          <Button
            variant="secondary"
            icon={<RefreshCw size={16} />}
            loading={historyLoading}
            onClick={() => setLoadKey((k) => k + 1)}
          >
            刷新
          </Button>
        </div>
      </div>

      <section className="current-version">
        {current ? (
          <>
            <span className="current-version-icon">
              <Download size={22} />
            </span>
            <div className="current-version-main">
              <div className="current-version-title">
                当前 {meta.label} 线上版本 v{current.version_name}
                <Badge tone="blue">code {current.version_code}</Badge>
                {current.force_update && <Badge tone="red">强制更新</Badge>}
              </div>
              {current.description && (
                <p className="current-version-desc">{current.description}</p>
              )}
              <p className="cell-sub">
                发布于 {formatDateTime(current.created_at)} · 最低支持 code{' '}
                {current.min_supported_version_code}
              </p>
            </div>
            <a
              className="btn btn-secondary"
              href={current.download_url}
              target="_blank"
              rel="noreferrer"
            >
              <span className="btn-icon">
                <ExternalLink size={16} />
              </span>
              <span>直链下载</span>
            </a>
          </>
        ) : (
          <div className="current-version-empty">
            {currentError || `暂无 ${meta.label} 发布版本`}
          </div>
        )}
      </section>

      <div className="versions-grid">
        <section className="panel">
          <div className="panel-head">
            <h3>发布 {meta.label} 新版本</h3>
            {maxCode > 0 && <span className="panel-note">当前最高 code：{formatNumber(maxCode)}</span>}
          </div>
          <form className="panel-body version-form" onSubmit={handlePublish}>
            <div className="form-grid">
              <Input
                label="版本名称 *"
                placeholder={meta.versionPlaceholder}
                value={form.versionName}
                onChange={(e) => update('versionName')(e.target.value)}
              />
              <Input
                label="版本号 (code) *"
                type="number"
                min={1}
                placeholder="必须大于当前最高版本号"
                value={form.versionCode}
                onChange={(e) => update('versionCode')(e.target.value.replace(/\D/g, ''))}
              />
            </div>

            <div className="field">
              <label className="field-label">{meta.packageLabel}</label>
              <div className="upload-row">
                <input
                  ref={fileRef}
                  type="file"
                  accept={meta.accept}
                  className="upload-input"
                  onChange={handleFileSelect}
                />
                <Button
                  type="button"
                  variant="secondary"
                  icon={<Upload size={16} />}
                  loading={uploading}
                  onClick={() => void handleUpload()}
                  disabled={!file}
                >
                  上传并生成直链
                </Button>
              </div>
              <p className="field-hint">
                {uploadedName
                  ? `已上传：${uploadedName}，直链已填入下方输入框`
                  : file
                    ? `已选择：${file.name}`
                    : meta.hint}
              </p>
            </div>

            <Input
              label="直链下载地址 *"
              placeholder={meta.urlPlaceholder}
              value={form.downloadUrl}
              onChange={(e) => update('downloadUrl')(e.target.value)}
            />

            <div className="field">
              <label className="field-label" htmlFor="version-desc">更新说明</label>
              <textarea
                id="version-desc"
                className="textarea"
                rows={3}
                placeholder="本次更新内容，将展示给客户端用户"
                value={form.description}
                onChange={(e) => update('description')(e.target.value)}
              />
            </div>

            <div className="form-grid">
              <Input
                label="最低支持版本号 (code)"
                type="number"
                min={0}
                placeholder="选填，默认 0"
                value={form.minSupported}
                onChange={(e) => update('minSupported')(e.target.value.replace(/\D/g, ''))}
              />
              <div className="field">
                <label className="field-label">更新策略</label>
                <button
                  type="button"
                  className={`switch-row${forceUpdate ? ' on' : ''}`}
                  onClick={() => setForceUpdate((v) => !v)}
                >
                  <span className="switch">
                    <span className="switch-knob" />
                  </span>
                  <span>{forceUpdate ? '强制更新' : '非强制更新'}</span>
                </button>
              </div>
            </div>

            <Button type="submit" block loading={publishing} icon={<Rocket size={16} />}>
              发布 {meta.label} 版本
            </Button>
          </form>
        </section>

        <section className="panel">
          <div className="panel-head">
            <h3>{meta.label} 版本历史</h3>
            <span className="panel-note">共 {history?.length ?? 0} 个版本</span>
          </div>
          <div className="panel-body panel-body-plain">
            {historyLoading ? (
              <div className="page-loading">
                <Spinner size={30} />
              </div>
            ) : !history || history.length === 0 ? (
              <EmptyState title="暂无历史版本" description={`发布第一个 ${meta.label} 版本后会在此展示`} />
            ) : (
              <div className="table-wrap">
                <table className="table">
                  <thead>
                    <tr>
                      <th>版本</th>
                      <th>强制</th>
                      <th>最低支持</th>
                      <th>发布时间</th>
                      <th className="th-actions">操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    {history.map((v) => (
                      <tr key={v.id}>
                        <td>
                          <div className="cell-title">v{v.version_name}</div>
                          <div className="cell-sub">
                            code {v.version_code}
                            {v.description && <span className="cell-desc"> · {v.description}</span>}
                          </div>
                        </td>
                        <td>{v.force_update ? <Badge tone="red">强制</Badge> : <Badge tone="gray">否</Badge>}</td>
                        <td>{v.min_supported_version_code}</td>
                        <td>{formatDateTime(v.created_at)}</td>
                        <td>
                          <a
                            className="icon-btn"
                            href={v.download_url}
                            target="_blank"
                            rel="noreferrer"
                            title="打开下载直链"
                          >
                            <ExternalLink size={16} />
                          </a>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </section>
      </div>
    </div>
  );
}
