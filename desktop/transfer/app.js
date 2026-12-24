'use strict';
const $ = (id) => document.getElementById(id);
const tasks = new Map(),
  nearby = new Map();
const textEncoder = new TextEncoder(),
  textDecoder = new TextDecoder();
const uuid = () => crypto.randomUUID();
const bytes = (n) => {
  const i = Math.min(4, Math.floor(Math.log(Math.max(1, n)) / Math.log(1024)));
  return (n / 1024 ** i).toFixed(i ? 1 : 0) + ' ' + ['B', 'KB', 'MB', 'GB', 'TB'][i];
};
let account,
  token,
  base,
  device,
  pair,
  me,
  ws,
  lan,
  preferences,
  active = false,
  online = false,
  wsRelay = false,
  selected = [],
  friends = [],
  mine = [],
  linked,
  ice = [],
  saved = '',
  retry = 0;
const notice = (s) => {
  $('notice').textContent = s || '';
};
const fail = (e) => notice(e.message || String(e));
const terminal = (t) => ['done', 'cancel', 'reject', 'closed', 'expired', 'error'].includes(t.state);
const states = {
  invited: '等待接收',
  waiting: '等待对方接收',
  link: '正在连接',
  moving: '传输中',
  reconnecting: '正在重连',
  paused: '已暂停',
  cancel: '已取消',
  reject: '已拒绝',
  expired: '邀请已过期',
  error: '未完成',
  closed: '其他设备已处理',
  done: '已完成',
};
const current = (t) => t.files[t.index];
const total = (t) => t.files.reduce((a, b) => a + b.size, 0);
function updateTargets() {
  const target = $('target'),
    prev = target.value;
  target.replaceChildren(new Option('选择接收设备或好友', ''));
  function group(name, items) {
    if (!items.length) return;
    const node = document.createElement('optgroup');
    node.label = name;
    for (const [id, label] of items) node.append(new Option(label, id));
    target.append(node);
  }
  group(
    '我的设备',
    mine.map((p) => ['d' + p.device, p.name]),
  );
  group(
    '附近的已验证设备',
    [...nearby.values()]
      .filter((p) => !mine.some((m) => m.device === p.device))
      .map((p) => ['l' + p.device, p.name]),
  );
  if (online)
    group(
      '好友',
      friends.map((p) => ['f' + p.id, p.remark || p.nickname || p.username]),
    );
  target.value = prev;
  if (!target.value) target.selectedIndex = 0;
  deviceViews();
}
function pick(files) {
  if(files.length>64){releaseSources([...files]);notice('每批最多选择 64 个文件');return}
  const previous=selected;
  selected = [...files];
  releaseUnused(previous);
  $('selection').textContent = selected.length === 0 ? '选择文件' : selected.length + ' 个文件';
  $('hint').textContent = selected.length
    ? bytes(total({ files: selected })) + ' · 点击重新选择'
    : '也可拖放多个文件到这里';
  fileList();
}
function releaseUnused(files){
  const retained=new Set(selected);
  for(const task of tasks.values())for(const f of task.sources||[])retained.add(f);
  releaseSources(files.filter(f=>!retained.has(f)));
}
$('drop').onclick = async () => {
  try {
    const files=await chooseFiles();
    if(files.length){notice('');pick(files)}
  } catch(e){fail(e)}
};
$('target').onchange = () => {
  notice('');
  targetSummary();
  if ($('target').value.startsWith('f')) send({ type: 'list', target: $('target').value.slice(1) });
};
document.ondragover = (e) => {
  e.preventDefault();
  $('drop').classList.add('hover');
};
document.ondragleave = () => $('drop').classList.remove('hover');
document.ondrop = (e) => {
  e.preventDefault();
  $('drop').classList.remove('hover');
  pick(e.dataTransfer.files);
};
$('clear').onclick = () => {
  for (const [id, t] of tasks) if (terminal(t) && !(t.saved.length && !native)) tasks.delete(id);
  render();
};
function node(tag, label, parent) {
  const n = document.createElement(tag);
  if (label) n.textContent = label;
  parent.append(n);
  return n;
}
const rendered = new Map();
function render() {
  const list = $('tasks');
  let pending = 0;
  const rows = [];
  for (const t of [...tasks.values()].reverse()) {
    if (
      t.state !== 'invited' &&
      ((filter === 'done' && t.state !== 'done') || (filter === 'running' && terminal(t)))
    )
      continue;
    const previous = rendered.get(t.id);
    const sameState =
      previous?.dataset.state === t.state && previous.dataset.files === String(t.saved.length);
    const card = sameState ? previous : document.createElement('article');
    card.dataset.state = t.state;
    card.dataset.files = String(t.saved.length);
    if (!previous || previous.dataset.state !== t.state) card.className = 'enter';
    rendered.set(t.id, card);
    const size = total(t),
      offset = t.files.slice(0, t.index).reduce((a, f) => a + f.size, 0) + t.offset;
    const action = (label, fn, primary = false) => {
      const b = node('button', label, actions);
      if (primary) b.className = 'primary';
      b.onclick = () => {
        b.disabled = true;
        Promise.resolve()
          .then(fn)
          .catch(fail)
          .finally(() => (b.disabled = false));
      };
    };
    if (!sameState) {
      node('small', (t.out ? '发送至 ' : '来自 ') + t.label + ' · ' + states[t.state], card);
      node('b', t.files.map((f) => f.name).join('、'), card);
    }
    const busy = ['link', 'moving', 'reconnecting'].includes(t.state);
    if (busy || t.state === 'paused') {
      const meter = card.querySelector('.meter') || document.createElement('div');
      meter.className = 'meter' + (busy && t.state !== 'moving' ? ' searching' : '');
      const bar = meter.firstChild || node('i', '', meter);
      bar.style.width = (offset / Math.max(1, size)) * 100 + '%';
      if (!meter.parentNode) card.append(meter);
    }
    const speed = busy && t.speed > 0 ? t.speed : 0;
    const details = card.querySelector('p') || node('p', '', card);
    details.textContent = [
      (busy || t.state === 'paused' ? bytes(offset) + ' / ' : '') + bytes(size),
      t.path,
      busy && size ? Math.floor((offset / size) * 100) + '%' : '',
      speed ? bytes(speed) + '/s · 约 ' + Math.ceil((size - offset) / speed) + ' 秒' : '',
      t.note,
    ]
      .filter(Boolean)
      .join(' · ');
    if (sameState) {
      if (t.state === 'invited') {
        pending++;
        rows.unshift(card);
      } else rows.push(card);
      continue;
    }
    const actions = node('div', '', card);
    actions.className = 'row';
    if (t.state === 'invited') {
      pending++;
      action('接收', () => accept(t), true);
      action('拒绝', () => stop(t, 'reject'));
    } else if (!terminal(t)) {
      if (t.state === 'paused' && t.out && !t.sources)
        action(
          '重新选择原文件',
          async () => {
              const sources = await chooseFiles();
              if(!sources.length)return;
              if(t.state!=='paused'){releaseSources(sources);return}
              if (
                sources.length !== t.files.length ||
                sources.some(
                  (f, i) =>
                    f.name !== t.files[i].name ||
                    f.size !== t.files[i].size ||
                    f.lastModified !== t.files[i].modified,
                )
              ) {
                releaseSources(sources);
                notice('文件已变化，请按原顺序选择未修改的文件');
                return;
              }
              t.sources = sources;
              resume(t);
          },
          true,
        );
      else if (t.state === 'paused') action('继续', () => resume(t), true);
      if (busy) action('暂停', () => pause(t));
      action('取消', () => stop(t, 'cancel'));
    }
    t.saved.forEach((id, i) => {
      if (fileKind(t.files[i].name))
        action('预览 · ' + t.files[i].name, () => preview(t.files[i], () => receivedFile(t, i)));
      if (!native) action('另存 ' + t.files[i].name, () => saveAs(id, t.files[i].name));
      else node('small', '已保存至 ' + id, actions);
    });
    if (!native && t.saved.length && terminal(t))
      action('移除本地文件', async () => {
        if (!confirm('删除本收件箱中的文件？已另存的副本不受影响。')) return;
        const dir = await inbox();
        for (const id of t.saved) await dir.removeEntry(id).catch(() => {});
        tasks.delete(t.id);
        render();
      });
    if (t.state === 'invited') rows.unshift(card);
    else rows.push(card);
  }
  for (const key of rendered.keys()) if (!tasks.has(key)) rendered.delete(key);
  rows.forEach((card, i) => {
    if (list.children[i] !== card) list.insertBefore(card, list.children[i] || null);
  });
  while (list.children.length > rows.length) list.lastElementChild.remove();
  $('empty').hidden = rows.length > 0;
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
  $('queueTitle').textContent = pending ? '待接收 · ' + pending : '传输记录';
  $('clear').hidden = ![...tasks.values()].some((t) => terminal(t) && !(t.saved.length && !native));
  $('queue').classList.toggle('incoming', pending > 0);
  if (window.parent !== window)
    window.parent.postMessage(
      { brandyTransfer: pending },
      location.origin === 'null' ? '*' : location.origin,
    );
  const history = [...tasks.values()].filter(terminal).map((t) => ({
    id: t.id,
    files: t.files,
    index: t.index,
    offset: t.offset,
    out: t.out,
    label: t.label,
    state: t.state,
    saved: t.saved,
    note: t.note,
  }));
  try {
    localStorage.setItem(
      'xfer:history:' + account,
      JSON.stringify(
        history
          .filter((t) => t.saved.length && !native)
          .concat(history.filter((t) => !t.saved.length || native).slice(-40)),
      ),
    );
  } catch {}
}
function progress(t) {
  const now = performance.now();
  if (now - (t.tick || 0) > 500) {
    t.speed = t.tick ? (Math.max(0, t.offset - t.last) * 1000) / (now - t.tick) : 0;
    t.tick = now;
    t.last = t.offset;
    render();
  }
}
function send(e) {
  if (!online || ws?.readyState !== 1) return false;
  ws.send(JSON.stringify(e));
  return true;
}
async function aes(key, body, context, open = false) {
  const additionalData = textEncoder.encode(context);
  if (open) {
    const b = decode(body);
    return JSON.parse(
      textDecoder.decode(
        await crypto.subtle.decrypt(
          { name: 'AES-GCM', iv: b.slice(0, 12), additionalData },
          key,
          b.slice(12),
        ),
      ),
    );
  }
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const cipher = await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv, additionalData },
    key,
    textEncoder.encode(JSON.stringify(body)),
  );
  return encode(new Uint8Array([...iv, ...new Uint8Array(cipher)]));
}
async function peerKey(peer) {
  const pub = await crypto.subtle.importKey(
    'raw',
    decode(peer.key),
    { name: 'ECDH', namedCurve: 'P-256' },
    false,
    [],
  );
  const key = await crypto.subtle.deriveKey(
    { name: 'ECDH', public: pub },
    pair.privateKey,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt'],
  );
  return key;
}
async function box(peer, body, id, open = false) {
  return aes(await peerKey(peer), body, id, open);
}
const seen = new Map();
async function localSend(to, msg) {
  if (!lan || lan.expires <= Date.now()) throw Error('离线验证已过期，请联网');
  const body = { from: me, to, msg, time: Date.now(), nonce: uuid() };
  const packet = await aes(lan.key, body, 'brandy-v1');
  await bridge('send', { packet });
}
async function localRead(packet) {
  if (!lan || lan.expires <= Date.now()) return;
  let b;
  try {
    b = await aes(lan.key, packet, 'brandy-v1', true);
  } catch {
    return;
  }
  if (
    b.from.user !== account ||
    b.from.device === device ||
    (b.to && b.to !== device) ||
    Math.abs(b.time - Date.now()) > 30000 ||
    seen.has(b.nonce)
  )
    return;
  seen.set(b.nonce, Date.now());
  if (b.msg.type === 'beacon') {
    nearby.set(b.from.device, { ...b.from, at: Date.now() });
    updateTargets();
    return;
  }
  const t = tasks.get(b.msg.id);
  if (t && (!t.local || t.peer.device !== b.from.device || t.peer.key !== b.from.key)) return;
  await receive({ ...b.msg, from: b.from }, true);
}
async function tell(t, type, payload) {
  const e = { id: t.id, type, payload };
  if (t.local) return localSend(t.peer.device, e);
  if (!send(e)) throw Error('连接中断');
}
function makeTask(id, files, out, label, local, peer) {
  if (
    !/^[a-f0-9-]{36}$/.test(id) ||
    !Array.isArray(files) ||
    !files.length ||
    files.length > 64 ||
    files.some(
      (f) =>
        typeof f.name !== 'string' || f.name.length > 255 || !Number.isSafeInteger(f.size) || f.size < 0,
    )
  )
    throw Error('文件信息无效，每批最多 64 个文件');
  const t = {
    id,
    files,
    out,
    label,
    local,
    peer,
    index: 0,
    offset: 0,
    saved: [],
    state: out ? 'waiting' : 'invited',
    generation: 0,
    queue: Promise.resolve(),
  };
  tasks.set(id, t);
  t.inviteTimer = setTimeout(() => {
    if (['waiting', 'invited'].includes(t.state)) stop(t, 'expired', '', false);
  }, 90000);
  return t;
}
async function invite(peers, target, self, local, label) {
  if (!peers.length) throw Error('对方当前不在线');
  if (peers.length > 32) throw Error('在线设备过多，请先退出不使用的设备');
  const files = selected.map((f) => ({ name: f.name, size: f.size, modified: f.lastModified }));
  const t = makeTask(uuid(), files, true, label, local, self ? peers[0] : null);
  t.sources = selected;
  const boxes = {};
  try {
    for (const p of peers) boxes[p.device] = await box(p, { files }, 'invite:' + t.id);
    if (JSON.stringify(boxes).length > (local ? 32000 : 500000)) throw Error('本批文件名过长，请分批发送');
    if (local) await localSend(t.peer.device, { type: 'invite', id: t.id, box: boxes[t.peer.device] });
    else if (!send({ type: 'invite', target, device: self ? t.peer.device : '', boxes, id: t.id }))
      throw Error('连接中断');
    pick([]);
    render();
  } catch (e) {
    stop(t, 'error', e.message, false);
  }
}
$('send').onclick = async () => {
  try {
    const el = $('target'),
      kind = el.value[0],
      id = el.value.slice(1),
      label = el.selectedOptions[0].text;
    if (!id || !selected.length) return;
    notice('');
    if (kind === 'f') {
      if (!linked || linked.target !== id) {
        send({ type: 'list', target: id });
        throw Error('正在刷新好友状态，请稍后再试');
      }
      await invite(linked.peers, id, false, false, label);
    } else
      await invite(
        (kind === 'l' ? [nearby.get(id)] : mine.filter((p) => p.device === id)).filter(Boolean),
        account,
        true,
        kind === 'l',
        label,
      );
    $('filters').firstElementChild.click();
    if (matchMedia('(max-width:780px)').matches)
      $('queue').scrollIntoView({
        behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth',
      });
  } catch (e) {
    fail(e);
  }
};
async function accept(t) {
  try {
    await checkSpace(total(t));
    if (t.state !== 'invited') return;
    t.state = 'waiting';
    if (t.local) {
      await tell(t, 'accepted');
      begin(t);
    } else await tell(t, 'accept');
    render();
  } catch (e) {
    stop(t, 'reject', e.message);
  }
}
async function receive(e, local = false) {
  if (e.type === 'hello') {
    if (e.user !== account) throw Error('账号不匹配');
    online = true;
    wsRelay = e.relay === true;
    retry = 0;
    ice = e.ice;
    if (native && e.lan) await setLAN(e.lan).catch(fail);
    if ($('notice').textContent.includes('传输服务')) notice('');
    for (const task of tasks.values()) {
      if (!task.local && !terminal(task) && task.peer && !['waiting', 'invited'].includes(task.state))
        send({ type: 'credentials', id: task.id });
    }
    refresh();
    return;
  }
  if (e.type === 'list') {
    if (e.target === account) {
      mine = e.peers;
      updateTargets();
    } else if ($('target').value === 'f' + e.target) {
      linked = e;
      targetSummary();
      notice(e.peers.length ? '' : '好友当前离线');
    }
    return;
  }
  const t = tasks.get(e.id);
  if (e.type === 'invite') {
    if (t || (local && e.from.user !== account)) return;
    const self = e.from.user === account;
    if (!self) await refreshFriends();
    const f = friends.find((f) => f.id === e.from.user);
    if (!self && !f) {
      send({ type: 'reject', id: e.id });
      return;
    }
    const { files } = await box(e.from, e.box, 'invite:' + e.id, true);
    if (tasks.has(e.id)) return;
    const task = makeTask(
      e.id,
      files,
      false,
      self ? e.from.name : f.remark || f.nickname || f.username,
      local,
      e.from,
    );
    if (self) await accept(task);
    else render();
    return;
  }
  if (!t || terminal(t) || local !== t.local) return;
  switch (e.type) {
    case 'credentials':
      t.ice = e.ice;
      break;
    case 'accepted':
      if (t.state !== 'waiting') return;
      t.peer = e.from;
      t.ice = e.ice || [];
      begin(t);
      break;
    case 'signal': {
      const msg = await box(t.peer, e.payload, 'signal:' + t.id, true);
      if (t.state === 'paused' || terminal(t)) return;
      if (!t.out && msg.sdp.type === 'offer' && msg.round > t.round) {
        t.round = msg.round;
        await negotiate(t, msg);
      } else if (
        t.out &&
        msg.sdp.type === 'answer' &&
        t.round === msg.round &&
        t.pc?.signalingState === 'have-local-offer'
      ) {
        await t.pc.setRemoteDescription(msg.sdp);
      }
      break;
    }
    case 'resume':
      if (t.out && t.state === 'paused') resume(t, false);
      else if (!t.out && t.state === 'paused') {
        t.state = 'link';
        watch(t);
        render();
      }
      break;
    case 'pause':
      pause(t, false);
      break;
    case 'done':
      if (t.out) {
        t.index = t.files.length;
        t.offset = 0;
        stop(t, 'done', '', false);
      }
      break;
    case 'cancel':
    case 'closed':
    case 'reject':
    case 'error':
      stop(t, e.type, e.reason, false);
      break;
  }
}
function closeChannel(t) {
  clearTimeout(t.timer);
  clearTimeout(t.watchdog);
  t.generation++;
  t.relayChannel?.close();
  t.relayChannel = null;
  const pc = t.pc;
  t.pc = null;
  t.dc = null;
  if (pc) pc.close();
  t.speed = 0;
  t.tick = 0;
}
function stop(t, state, note = '', notify = true) {
  if (terminal(t)) return;
  if (notify && state === 'cancel' && t.dc?.readyState === 'open') control(t.dc, { op: 'cancel' });
  clearTimeout(t.inviteTimer);
  closeChannel(t);
  t.state = state;
  t.note = note;
  localStorage.removeItem(preferences + ':part:' + t.id);
  if (notify) tell(t, state === 'error' ? 'cancel' : state).catch(() => {});
  if (state !== 'done' && !t.out) {
    t.queue = t.queue.then(async () => {
      await t.sink?.close().catch(() => {});
      if (t.index < t.files.length) await discard(t).catch(() => {});
    });
  }
  const sources = t.sources;
  t.sources = null;
  if(sources)releaseUnused(sources);
  render();
}
function pause(t, notify = true, note = '') {
  if (terminal(t)) return;
  if (notify && t.dc?.readyState === 'open') control(t.dc, { op: 'pause' });
  closeChannel(t);
  t.state = 'paused';
  t.note = note;
  checkpoint(t);
  if (notify) tell(t, 'pause').catch(() => {});
  render();
}
function resume(t, notify = true) {
  if (terminal(t)) return;
  if (t.out && !t.sources) {
    tell(t, 'pause').catch(() => {});
    return;
  }
  t.since = 0;
  t.attempt = 0;
  t.useSocket = false;
  t.note = '';
  t.state = 'link';
  if (!t.local) send({ type: 'credentials', id: t.id });
  if (notify) tell(t, 'resume').catch(() => reconnect(t));
  if (t.out) negotiate(t).catch(() => reconnect(t));
  else watch(t);
  render();
}
function begin(t) {
  clearTimeout(t.inviteTimer);
  t.round = 0;
  t.attempt = 0;
  checkpoint(t);
  resume(t, false);
}
function watch(t, ms = 18000) {
  clearTimeout(t.watchdog);
  t.watchdog = setTimeout(() => reconnect(t), ms);
}
function reconnect(t) {
  if (terminal(t) || t.state === 'paused' || (t.timer && t.state === 'reconnecting')) return;
  closeChannel(t);
  t.since ||= Date.now();
  if (Date.now() - t.since >= 120000) {
    pause(t, true, '长时间未连接，请手动继续');
    return;
  }
  t.state = 'reconnecting';
  render();
  if (!t.local) send({ type: 'credentials', id: t.id });
  t.timer = setTimeout(
    () => {
      t.timer = null;
      if (t.out) negotiate(t).catch(() => reconnect(t));
      else {
        tell(t, 'resume').catch(() => {});
        watch(t);
      }
    },
    Math.min(15000, 1000 * 2 ** t.attempt++),
  );
}
async function negotiate(t, offer) {
  closeChannel(t);
  const g = t.generation;
  const relay = offer ? offer.relay : t.attempt > 0;
  const canTunnel = !t.local && wsRelay && t.peer.relay;
  const turn = t.ice?.some((s) => s.urls.some((url) => /^turns?:/.test(url)));
  const fallback = offer ? offer.sdp.transport === 'wss' : t.useSocket || t.attempt >= (turn ? 2 : 1);
  if (canTunnel && fallback) {
    const round = offer ? offer.round : ++t.round;
    t.useSocket = true;
    t.state = 'link';
    t.path = '正在连接加密中转';
    watch(t, 15000);
    checkpoint(t);
    render();
    const nonce = offer ? offer.sdp.nonce : uuid();
    const key = await peerKey(t.peer);
    if (g !== t.generation) return;
    if (!offer) {
      const signal = { sdp: { type: 'offer', transport: 'wss', nonce }, round };
      const payload = await box(t.peer, signal, 'signal:' + t.id);
      if (g !== t.generation) return;
      await tell(t, 'signal', payload);
    }
    if (g !== t.generation) return;
    const dc = (t.relayChannel = relayChannel(t, key, nonce, ws));
    t.path = '加密中转 · WebSocket';
    attach(t, dc, g);
    return;
  }
  if (offer?.sdp.transport === 'wss') throw Error('双方需更新后才能使用加密中转');
  t.path = t.local
    ? '正在连接附近设备'
    : relay && turn
      ? '尝试 TURN 中转'
      : relay && !canTunnel
        ? '直连失败 · 请检查网络或更新两端'
        : '正在尝试直连';
  const pc = (t.pc = new RTCPeerConnection({ iceServers: t.local ? [] : relay ? t.ice : ice }));
  t.state = 'link';
  watch(t, relay ? 15000 : 9000);
  render();
  pc.onconnectionstatechange = () => {
    if (t.pc !== pc) return;
    if (pc.connectionState === 'failed') reconnect(t);
    if (pc.connectionState === 'disconnected') watch(t, 4000);
  };
  const round = offer ? offer.round : ++t.round;
  checkpoint(t);
  if (!offer) {
    attach(t, pc.createDataChannel('brandy-v1', { ordered: true }), g);
  } else {
    pc.ondatachannel = (e) => {
      if (g === t.generation && !t.dc) attach(t, e.channel, g);
    };
    await pc.setRemoteDescription(offer.sdp);
  }
  await pc.setLocalDescription(offer ? await pc.createAnswer() : await pc.createOffer());
  if (pc.iceGatheringState !== 'complete')
    await new Promise((ok) => {
      const timer = setTimeout(ok, relay ? 5500 : 3000);
      pc.onicegatheringstatechange = () => {
        if (pc.iceGatheringState === 'complete') {
          clearTimeout(timer);
          ok();
        }
      };
    });
  if (t.pc !== pc) return;
  const payload = await box(t.peer, { sdp: pc.localDescription.toJSON(), round, relay }, 'signal:' + t.id);
  if (t.pc === pc) await tell(t, 'signal', payload);
}
async function refreshFriends() {
  if (!token) return;
  const res = await fetch(base + '/api/friends', { headers: { Authorization: 'Bearer ' + token } });
  if (res.ok) friends = (await res.json()) || [];
}
function refresh() {
  send({ type: 'list', target: account });
  const value = $('target').value;
  if (value.startsWith('f')) send({ type: 'list', target: value.slice(1) });
  updateTargets();
}
let connecting = false,
  retryTimer = null,
  refreshTimer = null;
async function connect() {
  if (connecting || (ws && ws.readyState < 2)) return;
  connecting = true;
  try {
    const res = await fetch(base + '/api/transfer/ticket', {
      method: 'POST',
      headers: { Authorization: 'Bearer ' + token },
    });
    if (!res.ok) throw Error('传输服务暂不可用');
    const { ticket } = await res.json();
    const url = new URL('/api/ws?channel=transfer', base);
    url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:';
    const socket = (ws = new WebSocket(url));
    socket.binaryType = 'arraybuffer';
    socket.onopen = () => socket.send(JSON.stringify({ ...me, ticket, platform }));
    let inbound = Promise.resolve();
    socket.onmessage = (e) => {
      inbound = inbound
        .then(() => {
          if (socket !== ws) return;
          if (typeof e.data === 'string') return receive(JSON.parse(e.data));
          if (e.data.byteLength <= 69 || e.data.byteLength > FRAME + 69) return;
          const id = textDecoder.decode(new Uint8Array(e.data, 0, 36));
          return tasks.get(id)?.relayChannel?.receive(e.data);
        })
        .catch(fail);
    };
    socket.onclose = () => {
      if (socket !== ws) return;
      online = false;
      for (const task of tasks.values()) task.relayChannel?.close();
      mine = [];
      linked = null;
      updateTargets();
      schedule();
    };
    refreshFriends()
      .then(updateTargets)
      .catch(() => {});
  } catch {
    if (!nearby.size) notice('暂时无法连接传输服务，将自动重试');
    schedule();
  } finally {
    connecting = false;
  }
}
function schedule() {
  if (!active || retryTimer) return;
  retryTimer = setTimeout(() => {
    retryTimer = null;
    if (active) connect();
  }, Math.min(30000, 1500 * 2 ** retry++));
}
async function setLAN(data) {
  if (!data || data.expires < Date.now()) return;
  lan = {
    raw: data,
    expires: data.expires,
    key: await crypto.subtle.importKey('raw', decode(data.secret), 'AES-GCM', false, [
      'encrypt',
      'decrypt',
    ]),
  };
  await bridge('remember', { account, device, lan: data, name: offlineName });
}
async function start(config) {
  if (active) return;
  active = true;
  if (!crypto.subtle || !window.RTCPeerConnection) {
    notice('需要 HTTPS 和支持 WebRTC 的浏览器');
    return;
  }
  account = config.account;
  token = config.token;
  base = config.base || location.origin;
  if (!/^[0-9a-f]{24}$/.test(account)) throw Error('请登录后使用文件传输');
  preferences = 'transfer:' + account;
  offlineName = config.nickname || localStorage.getItem(preferences + ':nickname') || '';
  device = config.device || localStorage.getItem(preferences) || uuid();
  localStorage.setItem(preferences, device);
  pair = await identity();
  const name = deviceName();
  me = {
    user: account,
    device,
    key: encode(new Uint8Array(await crypto.subtle.exportKey('raw', pair.publicKey))),
    name,
    relay: true,
  };
  $('storage').textContent = native
    ? '接收位置 · 下载 / Brandy'
    : '接收位置 · 浏览器本地收件箱。请及时另存，清除站点数据会删除未导出的文件。';
  try {
    const savedHistory = JSON.parse(localStorage.getItem('xfer:history:' + account) || '[]');
    if (Array.isArray(savedHistory)) {
      for (const t of savedHistory) if (t && t.id) tasks.set(t.id, t);
    }
  } catch {
    localStorage.removeItem('xfer:history:' + account);
  }
  restoreTasks();
  pick([]);
  render();
  updateTargets();
  if (token) {
    connect();
    refreshTimer = setInterval(() => {
      if (online) {
        send({ type: 'ping' });
        refresh();
      }
    }, 12000);
    window.addEventListener('pagehide', () => {
      if (refreshTimer) { clearInterval(refreshTimer); refreshTimer = null; }
      if (retryTimer) { clearTimeout(retryTimer); retryTimer = null; }
    }, { once: true });
    window.addEventListener('focus', () => {
      if (online)
        refreshFriends()
          .then(refresh)
          .catch(() => {});
    });
  }
  if (native) {
    if (config.lan) await setLAN(config.lan);
    let last = 0;
    async function poll() {
      try {
        const now = Date.now();
        if (lan && lan.expires > now) {
          if (now - last > 4000) {
            last = now;
            for (const [k, v] of nearby) if (now - v.at > 15000) nearby.delete(k);
            for (const [k, at] of seen) if (now - at > 60000) seen.delete(k);
            updateTargets();
            await localSend('', { type: 'beacon' });
          }
          const { packets } = await bridge('poll');
          for (const packet of packets || []) await localRead(packet);
        } else if (nearby.size) {
          nearby.clear();
          updateTargets();
        }
      } catch (e) {
        if (!online) fail(e);
      }
      if (active) setTimeout(poll, 400);
    }
    poll();
  }
}
initViews();
window.launchTransfer = (config) => {
  document.documentElement.classList.toggle(
    'dark',
    config.dark ?? matchMedia('(prefers-color-scheme: dark)').matches,
  );
  if (!config.account) {
    notice('请先联网登录并验证设备');
    return;
  }
  if (navigator.locks) {
    navigator.locks.request('brandy-transfer-' + config.account, async () => {
      await start(config).catch(fail);
      await new Promise((resolve) => window.addEventListener('pagehide', resolve, { once: true }));
    });
    setTimeout(() => {
      if (!active) notice('请在已打开的 Brandy 标签页中管理文件传输');
    }, 500);
  } else start(config).catch(fail);
};
if (desktop && window.parent === window) bridge('config').then(window.launchTransfer).catch(fail);
