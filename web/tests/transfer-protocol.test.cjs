// Exercise transfer and storage interfaces without a WebView, device, or network.
const test = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const vm = require('node:vm');
const { createHash } = require('node:crypto');
test('web receiver checks sync access inside the storage worker', async () => {
  const window = {};
  window.parent = window;
  const context = vm.createContext({
    window,
    Worker: class {},
    navigator: { storage: { getDirectory() {}, estimate: async () => ({ quota: 100, usage: 20 }) } },
  });
  vm.runInContext(readFileSync(join(__dirname, '../../desktop/transfer/store.js'), 'utf8'), context);
  const self = {
    FileSystemFileHandle: class {
      createSyncAccessHandle() {}
    },
  };
  let closed = 0;
  context.storageClient = () => {
    const worker = vm.createContext({ self });
    vm.runInContext('(' + context.storageWorker.toString() + ')()', worker);
    return {
      w: {
        terminate() {
          closed++;
        },
      },
      request: (data) =>
        new Promise((resolve, reject) => {
          worker.postMessage = (error) => (error ? reject(Error(error)) : resolve());
          worker.onmessage({ data });
        }),
    };
  };
  await context.checkSpace(80);
  await assert.rejects(context.checkSpace(81), /空间不足/);
  delete self.FileSystemFileHandle;
  await assert.rejects(context.checkSpace(1), /不支持自动接收/);
  assert.equal(closed, 3);
});

function api() {
  const store = [];
  const context = vm.createContext({
    window: {},
    setInterval,
    clearInterval,
    structuredClone,
    current: (t) => t.files[t.index],
    watch() {},
    render() {},
    progress() {},
    checkpoint() {},
    stop(t, state, reason) {
      t.state = state;
      t.reason = reason;
    },
    sink: async () => ({
      write: async (b, offset) => {
        assert.equal(offset, store.length);
        for (const v of b) store.push(v);
      },
      finish: async (digest) => {
        assert.equal(digest, createHash('sha256').update(Buffer.from(store)).digest('hex'));
        return 'test';
      },
    }),
  });
  for (const name of ['sha256.js', 'channel.js']) {
    vm.runInContext(readFileSync(join(__dirname, '../../desktop/transfer', name), 'utf8'), context);
    if (name === 'sha256.js') context.sha256 = context.window.sha256;
  }
  return { context, store };
}
test('encrypted relay carries binary frames and ACKs in order, rejecting replay', async () => {
  const { context } = api();
  const crypto = require('node:crypto').webcrypto;
  Object.assign(context, { crypto, textEncoder: new TextEncoder(), textDecoder: new TextDecoder() });
  const key = await crypto.subtle.importKey('raw', Buffer.alloc(32, 7), 'AES-GCM', false, [
    'encrypt',
    'decrypt',
  ]);
  const opts = { id: '00000000-0000-4000-8000-000000000001', round: 3 };
  const fixture = Buffer.from(
    'MDAwMDAwMDAtMDAwMC00MDAwLTgwMDAtMDAwMDAwMDAwMDAxAAAAAwG7Ix3xrOt4pa7aQ9vjO9GtdoMKKTAltZhq/wIRocy01tJn5A==',
    'base64',
  );
  const packets = [];
  const wire = {
    readyState: 1,
    bufferedAmount: 0,
    send(p) {
      packets.push(p.buffer);
    },
  };
  const open = (out) => context.relayChannel({ ...opts, out }, key, 'offer', wire);
  const a = open(true),
    b = open(false),
    reference = open(false);
  const frames = [];
  for (const dc of [a, b, reference]) dc.onmessage = ({ data }) => frames.push(data);
  await reference.receive(Uint8Array.from(fixture).buffer);
  assert.equal(Buffer.from(frames.shift()).toString(), 'payload');
  a.send('block');
  a.send(new Uint8Array(16384).fill(17));
  b.send('ack');
  for (let i = 0; i < 100 && packets.length < 3; i++) await new Promise((r) => setTimeout(r, 5));
  assert.equal(packets.length, 3);
  const binary = packets.find((p) => p.byteLength === 16384 + 69);
  await b.receive(packets.find((p) => p.byteLength === 74));
  await b.receive(binary);
  await a.receive(packets.find((p) => p.byteLength === 72));
  assert.equal(frames[0], 'block');
  assert.deepEqual(Buffer.from(frames[1]), Buffer.alloc(16384, 17));
  assert.equal(frames[2], 'ack');
  await b.receive(binary);
  assert.equal(b.readyState, 'closed');
  assert.equal(frames.length, 3);
});
function port(context, t) {
  const sent = [];
  const dc = {
    readyState: 'open',
    send(m) {
      sent.push(typeof m === 'string' ? m : new Uint8Array(m).buffer);
    },
  };
  context.attach(t, dc, t.generation);
  return {
    sent,
    async push(data) {
      dc.onmessage({ data });
      await t.queue;
    },
  };
}
const task = (size, out = false) => ({
  generation: 1,
  files: [{ size }],
  index: 0,
  offset: 0,
  out,
  queue: Promise.resolve(),
  saved: [],
});
test('failed direct connection negotiates WSS and commits a multiblock file', async () => {
  const crypto = require('node:crypto').webcrypto;
  const id = crypto.randomUUID();
  const bytes = Buffer.alloc(262145, 51);
  const packets = [];
  async function endpoint(out) {
    const { context, store } = api();
    const { stop, sink, progress, render, checkpoint, watch } = context;
    const pair = await crypto.subtle.generateKey({ name: 'ECDH', namedCurve: 'P-256' }, false, [
      'deriveKey',
    ]);
    const device = {
      relay: true,
      key: Buffer.from(await crypto.subtle.exportKey('raw', pair.publicKey)).toString('base64'),
    };
    const t = {
      ...task(bytes.length, out),
      id,
      local: false,
      state: 'link',
      attempt: 0,
      round: 0,
      ice: [],
    };
    if (out) t.sources = [new Blob([bytes])];
    const control = {
      readyState: 1,
      bufferedAmount: 0,
      send(message) {
        packets.push({ out, message });
      },
    };
    const window = {};
    window.parent = window;
    let timer;
    Object.assign(context, {
      window,
      crypto,
      mockSocket: control,
      t,
      localPair: pair,
      TextEncoder,
      TextDecoder,
      btoa,
      atob,
      document: {
        getElementById: () => ({ children: [] }),
        querySelectorAll: () => [],
        body: { classList: { toggle() {} } },
      },
      setTimeout(fn) {
        timer = fn;
        return 1;
      },
      clearTimeout() {},
      setInterval,
      clearInterval,
      RTCPeerConnection: class {
        constructor() {
          throw Error('no ICE route');
        }
      },
    });
    for (const name of ['store.js', 'views.js', 'app.js'])
      vm.runInContext(readFileSync(join(__dirname, '../../desktop/transfer', name), 'utf8'), context);
    Object.assign(context, { stop, sink, progress, render, checkpoint, watch });
    vm.runInContext('wsRelay = online = true; ws=mockSocket; pair=localPair; tasks.set(t.id,t);', context);
    return { context, store, t, device, retry: () => timer() };
  }
  const a = await endpoint(true),
    b = await endpoint(false);
  a.t.peer = b.device;
  b.t.peer = a.device;
  await assert.rejects(a.context.negotiate(a.t), /no ICE/);
  a.context.reconnect(a.t);
  a.retry();
  for (
    let attempt = 0;
    attempt < 200 && a.t.state !== 'done' && a.t.state !== 'error' && b.t.state !== 'error';
    attempt++
  ) {
    if (!packets.length) {
      await new Promise((resolve) => setTimeout(resolve, 5));
      continue;
    }
    const { out, message } = packets.shift();
    const receiver = out ? b : a;
    if (typeof message === 'string') {
      if (JSON.parse(message).type !== 'credentials') await receiver.context.receive(JSON.parse(message));
    } else await receiver.t.relayChannel.receive(message.buffer);
    await receiver.t.queue;
  }
  assert.equal(a.t.path, '加密中转 · WebSocket');
  assert.equal(b.t.state, 'done', b.t.reason || 'receiver stalled');
  assert.equal(a.t.state, 'done', a.t.reason || 'sender stalled');
  assert.deepEqual(Buffer.from(b.store), bytes);
});
for (const size of [0, 1, 16384, 262144, 262145, 525201]) {
  test('v1 ACK and committed digest for ' + size + ' bytes', async () => {
    const { context, store } = api();
    const bytes = Buffer.alloc(size, 42);
    const a = task(size, true),
      b = task(size);
    a.sources = [new Blob([bytes])];
    const sender = port(context, a),
      receiver = port(context, b);
    await b.queue;
    for (let i = 0; i < 10 && receiver.sent.length; i++) {
      await sender.push(receiver.sent.shift());
      while (sender.sent.length) await receiver.push(sender.sent.shift());
    }
    assert.equal(b.state, 'done', b.reason);
    assert.equal(a.state, 'done', a.reason);
    assert.deepEqual(Buffer.from(store), bytes);
  });
}
test('bad block digest is rejected before write', async () => {
  const { context, store } = api();
  const t = task(5),
    p = port(context, t);
  await p.push(JSON.stringify({ op: 'block', index: 0, offset: 0, digest: 'wrong' }));
  await p.push(new Uint8Array(5).buffer);
  assert.equal(t.state, 'error');
  assert.equal(store.length, 0);
});
test('resume at a confirmed boundary and skip the old prefix', async () => {
  const { context } = api();
  const t = task(262145, true),
    bytes = Buffer.alloc(262145, 9);
  t.sources = [new Blob([bytes])];
  const p = port(context, t);
  await p.push(
    JSON.stringify({
      op: 'ack',
      index: 0,
      offset: 262144,
      prefix: createHash('sha256').update(bytes.subarray(0, 262144)).digest('hex'),
    }),
  );
  assert.ok(p.sent.length, t.reason);
  assert.equal(JSON.parse(p.sent[0]).offset, 262144);
  assert.equal(p.sent[1].byteLength, 1);
});
test('a mismatched reselected file cannot append to an existing prefix', async () => {
  const { context } = api();
  const t = task(262145, true);
  t.sources = [new Blob([Buffer.alloc(262145, 9)])];
  const p = port(context, t);
  await p.push(JSON.stringify({ op: 'ack', index: 0, offset: 262144, prefix: 'different' }));
  assert.equal(t.state, 'error');
  assert.match(t.reason, /原文件/);
  assert.equal(p.sent.length, 0);
});
