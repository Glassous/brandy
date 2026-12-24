// Native adapters accept opaque transfer IDs only, never client-supplied paths.
const desktop = window.parent !== window ? window.parent.mygo : window.mygo;
const platform = desktop ? 'desktop' : 'web';
const native = platform !== 'web';
async function bridge(op, data = {}) {
  const request = JSON.stringify({ op, ...data });
  const reply = JSON.parse(await desktop.call('Transfer.Call', request));
  if (reply.error) throw Error(reply.error);
  return reply;
}
function encode(bytes) {
  let s = '';
  for (let i = 0; i < bytes.length; i += 8192) s += String.fromCharCode(...bytes.subarray(i, i + 8192));
  return btoa(s);
}
const decode = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
// File-like sources for the existing incremental reader. Keep native handles
// out of metadata, checkpoints and invitations.
const nativeSources = new WeakMap();
function desktopSource({id,name,size,lastModified}) {
  const source = {name,size,lastModified,
    slice(start,end) {
      end=Math.min(end,size);
      return {async arrayBuffer() {
        const data=decode(await desktop.call('FilePicker.Read',id,start,end-start));
        if (data.byteLength!==end-start) throw Error('文件读取不完整，请重新选择');
        return data.buffer;
      }};
    },
  };
  nativeSources.set(source,id);
  return source;
}
function releaseSources(files) {
  const ids = files.map(f=>nativeSources.get(f)).filter(Boolean);
  if (ids.length) desktop.call('FilePicker.Release',ids).catch(()=>{});
}
async function chooseFiles(multiple=true) {
  if (desktop && window.parent.__brandyFilePicker === 1) {
    const results=await desktop.call('FilePicker.Open', multiple, document.documentElement.classList.contains('dark'));
    return (results||[]).map(desktopSource);
  }
  // Older builds do not have the local picker. Open the dialog from the
  // top-level document, where WebView2 receives the activation directly.
  const host=desktop?window.parent:window;
  if (desktop && typeof host.showOpenFilePicker === 'function') {
    try {
      const handles=await host.showOpenFilePicker({multiple});
      return await Promise.all(handles.map(h=>h.getFile()));
    } catch(e) {
      if(e.name==='AbortError')return [];
      if(e.name!=='SecurityError'&&e.name!=='NotAllowedError')throw e;
    }
  }
  return new Promise((resolve,reject)=>{
    const input=host.document.createElement('input');
    input.type='file';
    input.multiple=multiple;
    input.hidden=true;
    const done=()=>{resolve([...input.files]);input.remove()};
    input.onchange=done;
    input.oncancel=done;
    host.document.body.append(input);
    try {if(input.showPicker)input.showPicker();else input.click()}
    catch(e){input.remove();reject(e)}
  });
}
const safeName = (s) =>
  s
    .replace(/[<>:"/\\|?*\x00-\x1f\u202a-\u202e\u2066-\u2069]/g, '_')
    .replace(/^[. ]+|[. ]+$/g, '')
    .slice(-72) || '文件';
async function inbox() {
  const root = await navigator.storage.getDirectory();
  return root.getDirectoryHandle('brandy-' + account, { create: true });
}
// Sync access lives in a dedicated worker. Acknowledgements follow flush().
function storageWorker() {
  let f;
  onmessage = async ({ data: m }) => {
    try {
      if (m.op === 'probe' && typeof self.FileSystemFileHandle?.prototype.createSyncAccessHandle !== 'function')
        throw Error('浏览器不支持自动接收，请改用客户端');
      if (m.op === 'open') {
        f = await m.file.createSyncAccessHandle();
        if (f.getSize() < m.offset) throw Error('本地断点缺失');
        f.truncate(m.offset);
      }
      if (m.op === 'write') {
        if (f.write(m.bytes, { at: m.offset }) !== m.bytes.length) throw Error('空间不足');
        f.flush();
      }
      if (m.op === 'close') f.close();
      postMessage(null);
    } catch (e) {
      postMessage(e.message);
    }
  };
}
function storageClient() {
  const url = URL.createObjectURL(
    new Blob(['(' + storageWorker.toString() + ')()'], { type: 'text/javascript' }),
  );
  try {
    const w = new Worker(url);
    const request = (data) =>
      new Promise((ok, bad) => {
        w.onmessage = (e) => (e.data ? bad(Error(e.data)) : ok());
        w.onerror = () => bad(Error('浏览器不支持分块保存'));
        w.postMessage(data);
      });
    return { w, request };
  } finally {
    URL.revokeObjectURL(url);
  }
}
async function sink(t) {
  const meta = t.files[t.index],
    id = t.id + '-' + t.index,
    name = safeName(meta.name);
  if (native) {
    await bridge('open', { id, name, offset: t.offset, size: meta.size });
    return {
      write: (bytes, offset) => bridge('write', { id, bytes: encode(bytes), offset }),
      close: () => bridge('close', { id }),
      finish: async (digest) =>
        (await bridge('finish', { id, name, size: meta.size, digest, restored: !!t.restored })).name,
    };
  }
  const dir = await inbox();
  const handle = await dir.getFileHandle(id, { create: true });
  const { w, request } = storageClient();
  let closed = false;
  const close = async () => {
    if (closed) return;
    closed = true;
    try {
      await request({ op: 'close' });
    } finally {
      w.terminate();
    }
  };
  try {
    await request({ op: 'open', file: handle, offset: t.offset });
  } catch (e) {
    w.terminate();
    throw e;
  }
  return {
    write: (bytes, offset) => request({ op: 'write', bytes, offset }),
    close,
    finish: async (digest) => {
      await close();
      if (t.restored) {
        const hash = sha256.create();
        const file = await handle.getFile();
        for (let pos = 0; pos < file.size; pos += BLOCK)
          hash.update(new Uint8Array(await file.slice(pos, pos + BLOCK).arrayBuffer()));
        if (hash.hex() !== digest) throw Error('本地文件校验失败');
      }
      return id;
    },
  };
}
async function discard(t) {
  const id = t.id + '-' + t.index;
  if (native) await bridge('discard', { id });
  else await (await inbox()).removeEntry(id);
}
async function saveAs(id, name) {
  const dir = await inbox();
  const file = await (await dir.getFileHandle(id)).getFile();
  const url = URL.createObjectURL(file);
  const a = document.createElement('a');
  a.href = url;
  a.download = safeName(name);
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 60000);
}
async function checkSpace(size) {
  if (native) {
    await bridge('space', { size });
    return;
  }
  if (!navigator.storage?.getDirectory || typeof Worker === 'undefined')
    throw Error('浏览器不支持自动接收，请改用客户端');
  // Sync access is worker-only. Checking the window prototype rejects supported browsers.
  const { w, request } = storageClient();
  try {
    await request({ op: 'probe' });
  } finally {
    w.terminate();
  }
  const { usage, quota } = await navigator.storage.estimate();
  if (quota - usage < size) throw Error('浏览器空间不足，请释放空间');
}

// IndexedDB can clone a non-extractable CryptoKey without exporting its bytes.
async function identity() {
  const db = await new Promise((resolve, reject) => {
    const open = indexedDB.open('brandy-transfer-v1', 1);
    open.onupgradeneeded = () => open.result.createObjectStore('keys');
    open.onsuccess = () => resolve(open.result);
    open.onerror = () => reject(open.error);
  });
  const request = (r) =>
    new Promise((resolve, reject) => {
      r.onsuccess = () => resolve(r.result);
      r.onerror = () => reject(r.error);
    });
  try {
    const key = account + '/' + device;
    const existing = await request(db.transaction('keys').objectStore('keys').get(key));
    if (existing) return existing;
    const generated = await crypto.subtle.generateKey({ name: 'ECDH', namedCurve: 'P-256' }, false, [
      'deriveKey',
    ]);
    await request(db.transaction('keys', 'readwrite').objectStore('keys').put(generated, key));
    return generated;
  } finally {
    db.close();
  }
}

// The pinned SHA implementation exposes a clonable incremental state. Only the
// receiver records it and only alongside the last fully flushed block.
function checkpoint(t) {
  if (!t.peer || terminal(t)) return;
  const item = {
    id: t.id,
    files: t.files,
    label: t.label,
    out: t.out,
    peer: t.peer,
    local: t.local,
    index: t.index,
    offset: t.offset,
    saved: t.saved,
    round: t.round,
    updated: Date.now(),
    hash: t.out ? null : t.hash,
    key: me.key,
  };
  try {
    localStorage.setItem(preferences + ':part:' + t.id, JSON.stringify(item));
  } catch {
    notice('本地记录空间不足，关闭页面后将无法恢复');
  }
}
function restoreTasks() {
  const prefix = preferences + ':part:';
  for (const key of Object.keys(localStorage).filter((k) => k.startsWith(prefix))) {
    const raw = localStorage.getItem(key);
    if (!raw) continue;
    let item;
    try {
      item = JSON.parse(raw);
    } catch {
      localStorage.removeItem(key);
      continue;
    }
    if (!item || !item.id || tasks.has(item.id) || item.key !== me.key || Date.now() - item.updated > 7 * 86400000) {
      localStorage.removeItem(key);
      if (item && !item.out && item.id && !tasks.has(item.id)) discard(item).catch(() => {});
      continue;
    }
    const task = {
      ...item,
      hash: item.hash ? Object.assign(sha256.create(), item.hash) : null,
      state: 'paused',
      generation: 0,
      attempt: 0,
      queue: Promise.resolve(),
      restored: true,
      note: item.out ? '请重新选择原文件' : '等待原设备继续',
    };
    tasks.set(task.id, task);
  }
}
