const glyphs = {
  phone: 'M9 2h6q3 0 3 3v14q0 3-3 3H9q-3 0-3-3V5q0-3 3-3M11 18h2',
  laptop: 'M4 16V6q0-2 2-2h12q2 0 2 2v10M2 17h20l-2 3H4z',
  person: 'M16 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0M4 21a8 7 0 0 1 16 0',
  check: 'M4 12l5 5L20 6',
  close: 'm6 6 12 12M18 6 6 18',
  edit: 'm15 5 4 4M4 20l4-1L21 6l-3-3L5 16z',
  refresh: 'M20 10a8 8 0 1 0-1 7M20 4v6h-6',
  send: 'M3 3l18 9-18 9 3-9zM6 12h14',
  upload: 'M3 10V6q0-2 2-2h5l3 3h6q2 0 2 2v8q0 3-3 3H6q-3 0-3-3zM12 17v-6m-3 3 3-3 3 3',
  photo: 'M3 6q0-3 3-3h12q3 0 3 3v12q0 3-3 3H6q-3 0-3-3zM3 17l5-5 4 4 4-5 5 5M9 8h.1',
  media: 'M9 17V6l11-2v11M4 18a3 2 0 1 0 6 0 3 2 0 1 0-6 0M15 16a3 2 0 1 0 6 0 3 2 0 1 0-6 0',
  doc: 'M5 3h9l5 5v13H5zM14 3v6h5M9 13h6M9 17h4',
  view: 'M2 12Q12-3 22 12 12 27 2 12M9 12a3 3 0 1 0 6 0 3 3 0 1 0-6 0',
};
function icon(el, name) {
  const ns = 'http://www.w3.org/2000/svg';
  const svg = document.createElementNS(ns, 'svg');
  for (const [key, value] of Object.entries({
    viewBox: '0 0 24 24',
    fill: 'none',
    stroke: 'currentColor',
    'stroke-linecap': 'round',
    'stroke-linejoin': 'round',
    'stroke-width': 1.8,
    'aria-hidden': 'true',
  }))
    svg.setAttribute(key, value);
  const path = document.createElementNS(ns, 'path');
  path.setAttribute('d', glyphs[name]);
  svg.append(path);
  el.append(svg);
}
let showFriends = false,
  filter = 'all',
  listKey = '',
  previewURL,
  previewVersion = 0,
  offlineName = '';
function deviceName() {
  const nick = offlineName || localStorage.getItem(preferences + ':nickname');
  return (nick ? nick + ' · ' : '') + (desktop ? '电脑' : '网页') + ' · ' + device.slice(0, 4);
}
function targetSummary() {
  const value = $('target').value;
  const friend = value.startsWith('f');
  const resolved = friend && linked?.target === value.slice(1);
  const n = resolved ? linked.peers.length : 0;
  $('tip').textContent = friend
    ? resolved
      ? n
        ? n + ' 台设备在线 · 任意一台确认后开始'
        : '好友离线，需对方打开 Brandy'
      : '正在检查好友在线状态…'
    : value
      ? '同账号设备将自动接收，文件会直接保存。'
      : showFriends
        ? '只向在线好友发送，需对方确认。'
        : '选择一台设备，再添加要发送的文件。';
  $('send').disabled = !value || !selected.length || (friend && !n);
  $('sendLabel').textContent = selected.length
    ? (friend ? '发送邀请' : '发送') + ' · ' + bytes(total({ files: selected }))
    : '发送文件';
}
function deviceViews() {
  $('name').textContent = me?.name || '本机';
  $('status').textContent = online ? '本机在线' : nearby.size ? '仅局域网' : '正在连接';
  $('status').classList.toggle('on', online || nearby.size > 0);
  $('emptyTitle').textContent =
    filter === 'done'
      ? '还没有完成的传输'
      : filter === 'running'
        ? '没有进行中的传输'
        : online || nearby.size
          ? '准备好接收文件了'
          : '等待设备连接';
  $('emptyTip').textContent =
    online || nearby.size
      ? '在另一台设备上选择本机，传输进度会显示在这里。'
      : '请保持此页面打开，等待连接恢复。';
  $('own').setAttribute('aria-pressed', !showFriends);
  $('people').setAttribute('aria-pressed', showFriends);
  $('search').hidden = !showFriends;
  const entries = [...$('target').options].filter(
    (o) =>
      o.value &&
      o.value.startsWith('f') === showFriends &&
      (!showFriends || o.text.toLowerCase().includes($('search').value.trim().toLowerCase())),
  );
  const key = JSON.stringify([
    showFriends,
    online,
    entries.map((o) => [o.value, o.text, nearby.has(o.value.slice(1))]),
  ]);
  if (key !== listKey) {
    listKey = key;
    const list = $('peers');
    list.replaceChildren();
    if (!entries.length) {
      const msg = node('div', '', list);
      msg.className = 'empty';
      node('b', showFriends ? (online ? '没有匹配的好友' : '好友传输需要联网') : '还没发现其他设备', msg);
      node(
        'small',
        showFriends ? '可切换到「我的设备」直接发送。' : '在另一台设备上打开 Brandy 并登录同一账号。',
        msg,
      );
    }
    entries.forEach((opt, i) => {
      const b = node('button', '', list);
      b.dataset.value = opt.value;
      b.className = 'device';
      b.style.animationDelay = Math.min(180, i * 32) + 'ms';
      const badge = node('span', '', b);
      badge.className = 'badge';
      icon(badge, showFriends ? 'person' : /手机|Android/.test(opt.text) ? 'phone' : 'laptop');
      const body = node('span', '', b);
      body.className = 'stretch';
      node('b', opt.text, body);
      const nearbyNow = nearby.has(opt.value.slice(1));
      const info = node(
        'small',
        showFriends ? '点击查看在线状态' : nearbyNow ? '同一局域网 · 免确认' : '在线 · 免确认',
        body,
      );
      if (!showFriends) info.className = 'live';
      icon(b, 'check');
      b.onclick = () => {
        $('target').value = opt.value;
        $('target').onchange();
        deviceViews();
      };
    });
  }
  for (const b of $('peers').querySelectorAll('button')) {
    const on = b.dataset.value === $('target').value;
    b.setAttribute('aria-pressed', on);
    b.lastElementChild.style.visibility = on ? 'visible' : 'hidden';
  }
  targetSummary();
}
function fileKind(name) {
  const ext = name.split('.').pop().toLowerCase();
  if (/^(png|jpe?g|gif|webp|bmp|avif)$/.test(ext)) return 'image';
  if (/^(mp4|webm|mov|m4v|ogv)$/.test(ext)) return 'video';
  if (/^(mp3|m4a|aac|flac|ogg|wav|opus)$/.test(ext)) return 'audio';
  if (/^(txt|log|csv|md|json|xml|yaml|yml|js|ts|css|html|py|go|kt|ini|srt)$/.test(ext)) return 'text';
  return ext === 'pdf' ? 'pdf' : '';
}
function fileList() {
  const list = $('picked');
  list.replaceChildren();
  $('drop').classList.toggle('filled', selected.length > 0);
  selected.forEach((f, i) => {
    const kind = fileKind(f.name);
    const row = node('div', '', list);
    row.className = 'file';
    const badge = node('span', '', row);
    const glyph = kind === 'image' ? 'photo' : ['video', 'audio'].includes(kind) ? 'media' : 'doc';
    badge.className = 'badge ' + glyph;
    icon(badge, glyph);
    const body = node('div', '', row);
    body.className = 'stretch';
    node('b', f.name, body);
    node('small', bytes(f.size), body);
    function control(label, glyph, fn) {
      const button = node('button', '', row);
      button.className = 'mini';
      button.title = label;
      button.setAttribute('aria-label', label + ' ' + f.name);
      icon(button, glyph);
      button.onclick = fn;
    }
    if (kind) control('预览', 'view', () => preview(f, () => sourcePreview(f)));
    control('移除', 'close', () => pick(selected.filter((_, j) => i !== j)));
  });
  targetSummary();
}
async function sourcePreview(f) {
  if(!nativeSources.has(f))return f;
  const limit=fileKind(f.name)==='text'?Math.min(f.size,256*1024):f.size;
  if(limit>64*1024*1024)throw Error('文件超过 64 MB，仍可正常分块发送。');
  const chunks=[];
  const version=previewVersion;
  for(let start=0; start<limit;start+=BLOCK){
    if(version!==previewVersion)throw Error('预览已关闭');
    chunks.push(await f.slice(start,Math.min(start+BLOCK,limit)).arrayBuffer());
  }
  return new Blob(chunks);
}
async function receivedFile(t, i) {
  if (!native) return (await (await inbox()).getFileHandle(t.saved[i])).getFile();
  const f = t.files[i];
  const text = fileKind(f.name) === 'text';
  const size = text ? Math.min(f.size, 256 * 1024) : f.size;
  if (size > 64 * 1024 * 1024) throw Error('文件较大，请在下载目录中打开。');
  const chunks = [];
  for (let offset = 0; offset < size; offset += 256 * 1024) {
    if (!$('viewer').open) throw Error('预览已关闭');
    const payload = await bridge('preview', { id: t.id + '-' + i, offset });
    if (!payload.bytes) throw Error('文件不可用');
    chunks.push(decode(payload.bytes));
  }
  return new Blob(chunks);
}
function clearPreview() {
  previewVersion++;
  $('media').replaceChildren();
  $('media').className = '';
  if (previewURL) URL.revokeObjectURL(previewURL);
  previewURL = null;
}
async function preview(meta, getFile) {
  clearPreview();
  const version = previewVersion,
    host = $('media'),
    kind = fileKind(meta.name);
  $('previewName').textContent = meta.name;
  $('viewer').showModal();
  host.textContent = '正在读取…';
  try {
    const file = await getFile();
    if (version !== previewVersion) return;
    if (kind === 'text') {
      const text = await file.slice(0, 256 * 1024).text();
      if (version !== previewVersion) return;
      host.replaceChildren();
      node('pre', (text || '空文件') + (meta.size > 256 * 1024 ? '\n… 仅展示前 256 KiB' : ''), host);
      return;
    }
    host.replaceChildren();
    const el = node(kind === 'image' ? 'img' : kind === 'pdf' ? 'iframe' : kind, '', host);
    el.title = meta.name;
    if (kind === 'image') {
      el.alt = meta.name;
      el.onclick = () => host.classList.toggle('zoom');
    }
    if (kind === 'video' || kind === 'audio') {
      el.controls = true;
      el.preload = 'metadata';
    }
    if (kind === 'pdf' && navigator.pdfViewerEnabled === false) throw Error('当前浏览器不支持 PDF 预览');
    el.onerror = () => {
      if (version === previewVersion) host.textContent = '无法预览此文件，可能已损坏或格式不支持。';
    };
    const ext = meta.name.split('.').pop().toLowerCase();
    const mime =
      kind === 'pdf'
        ? 'application/pdf'
        : kind + '/' + ({ jpg: 'jpeg', mp3: 'mpeg', m4a: 'mp4', mov: 'quicktime', m4v: 'mp4' }[ext] || ext);
    el.src = previewURL = URL.createObjectURL(file.slice(0, file.size, mime));
  } catch (e) {
    if (version !== previewVersion) return;
    host.textContent = e.message || '文件已被移走，请检查下载目录。';
    if (native) {
      const choose = node('button', '从下载目录选择文件', host);
      choose.onclick = async () => {
        let file;
        try {
          [file] = await chooseFiles(false);
          if (!file) return;
          if (!fileKind(file.name)) {
            host.textContent = '暂不支持此格式的预览';
            return;
          }
          await preview(file, () => sourcePreview(file));
        } catch(e){host.textContent=e.message}
        finally{if(file)releaseSources([file])}
      };
    }
  }
}
function initViews() {
  document.body.classList.toggle('desktop', !!desktop);
  document.querySelectorAll('[data-icon]').forEach((el) => icon(el, el.dataset.icon));
  $('identity').onclick = () => {
    if (!me) return;
    $('nick').value = offlineName || localStorage.getItem(preferences + ':nickname') || '';
    $('rename').returnValue = '';
    $('rename').showModal();
    $('nick').focus();
  };
  $('closeName').onclick = () => $('rename').close();
  $('reset').onclick = () => {
    $('nick').value = '';
    $('nick').focus();
  };
  $('rename').onclose = async () => {
    if ($('rename').returnValue !== 'save') return;
    offlineName = $('nick').value.trim();
    localStorage.setItem(preferences + ':nickname', offlineName);
    me.name = deviceName();
    send({ type: 'rename', name: me.name });
    deviceViews();
    if (native && lan?.raw)
      await bridge('remember', { account, device, lan: lan.raw, name: offlineName }).catch(fail);
  };
  $('own').onclick = $('people').onclick = (event) => {
    showFriends = event.currentTarget.id === 'people';
    $('target').value = '';
    $('search').value = '';
    linked = null;
    notice('');
    deviceViews();
    if (showFriends) refreshFriends().then(updateTargets).catch(fail);
  };
  $('search').oninput = () => {
    $('target').value = '';
    deviceViews();
  };
  $('refresh').onclick = () => {
    if (!matchMedia('(prefers-reduced-motion: reduce)').matches)
      $('refresh').animate([{ transform: 'rotate(0deg)' }, { transform: 'rotate(360deg)' }], {
        duration: 550,
        easing: 'ease-out',
      });
    if (online) refreshFriends().then(refresh).catch(fail);
    else if (token) connect();
  };
  for (const tab of $('filters').children)
    tab.onclick = () => {
      filter = tab.dataset.view;
      for (const btn of $('filters').children) btn.setAttribute('aria-pressed', btn === tab);
      render();
    };
  $('closePreview').onclick = () => $('viewer').close();
  $('viewer').onclose = clearPreview;
}
