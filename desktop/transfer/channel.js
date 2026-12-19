const BLOCK = 256 * 1024,
  FRAME = 16384;
function control(dc, body) {
  dc.send(JSON.stringify(body));
}
async function showPath(t, pc) {
  const stats = await pc.getStats();
  if (t.pc !== pc) return;
  stats.forEach((s) => {
    if (s.type !== 'candidate-pair' || !s.nominated || s.state !== 'succeeded') return;
    const types = [
      stats.get(s.localCandidateId)?.candidateType,
      stats.get(s.remoteCandidateId)?.candidateType,
    ];
    t.path = types.includes('relay')
      ? '加密中转'
      : t.local || types.every((v) => v === 'host')
        ? '局域网直连'
        : 'P2P 直连';
    render();
  });
}
function attach(t, dc, g) {
  t.dc = dc;
  dc.binaryType = 'arraybuffer';
  const valid = () => g === t.generation && dc.readyState === 'open';
  const enqueue = (fn) => {
    t.queue = t.queue
      .then(async () => {
        if (valid()) await fn();
      })
      .catch((e) => {
        if (valid()) stop(t, 'error', e.message);
      });
  };
  let started = false;
  const ready = () =>
    enqueue(async () => {
      if (started) return;
      started = true;
      t.state = 'moving';
      t.since = 0;
      t.attempt = 0;
      t.note = '';
      watch(t, 30000);
      if (t.pc) showPath(t, t.pc).catch(() => {});
      render();
      if (!t.out) {
        const prefix =
          t.hash && t.offset ? Object.assign(sha256.create(), structuredClone(t.hash)).hex() : null;
        control(dc, { op: 'ack', index: t.index, offset: t.offset, prefix });
      }
    });
  dc.onopen = ready;
  // A relay sender has no remote connection event. Its first authenticated
  // ACK proves the receiving device is there and can resume this transfer.
  if (dc.readyState === 'open' && !(t.out && dc === t.relayChannel)) ready();
  dc.onclose = () => {
    if (t.generation === g) reconnect(t);
  };
  let buf = null,
    received = 0,
    expected;
  dc.onmessage = (e) => {
    if (!started && dc === t.relayChannel) ready();
    enqueue(async () => {
      watch(t, 30000);
      if (typeof e.data === 'string') {
        if (e.data.length > 1024) throw Error('控制消息过长');
        const m = JSON.parse(e.data);
        if (m.op === 'checking') return;
        if (m.op === 'cancel') {
          stop(t, 'cancel', '', false);
          return;
        }
        if (m.op === 'pause') {
          pause(t, false);
          return;
        }
        if (t.out && m.op === 'ack') {
          if (m.index === t.files.length) {
            t.index = m.index;
            t.offset = 0;
            stop(t, 'done', '', false);
            return;
          }
          if (
            !Number.isInteger(m.index) ||
            m.index < t.index ||
            m.index > t.index + 1 ||
            m.index >= t.files.length
          )
            throw Error('文件编号异常');
          if (t.index !== m.index) {
            t.index = m.index;
            t.offset = 0;
            t.last = 0;
            t.hash = null;
          }
          const f = t.sources[t.index];
          if (
            !Number.isSafeInteger(m.offset) ||
            m.offset < 0 ||
            m.offset > f.size ||
            (m.offset !== f.size && m.offset % BLOCK)
          )
            throw Error('接收进度异常');
          t.offset = m.offset;
          progress(t);
          if (!t.hash || t.hashed !== t.offset) {
            t.hash = sha256.create();
            t.hashed = 0;
            while (t.hashed < t.offset) {
              const part = await f.slice(t.hashed, Math.min(t.offset, t.hashed + BLOCK)).arrayBuffer();
              if (!valid()) return;
              if (!part.byteLength) throw Error('源文件无法读取');
              t.hash.update(new Uint8Array(part));
              t.hashed += part.byteLength;
              if (t.hashed % (16 * 1024 * 1024) === 0) {
                control(dc, { op: 'checking' });
                watch(t, 30000);
              }
            }
          }
          if (m.prefix && Object.assign(sha256.create(), structuredClone(t.hash)).hex() !== m.prefix)
            throw Error('原文件与已传输部分不一致');
          if (t.offset === f.size) {
            control(dc, { op: 'end', digest: t.hash.hex() });
            return;
          }
          const raw = new Uint8Array(await f.slice(t.offset, t.offset + BLOCK).arrayBuffer());
          if (!valid()) return;
          if (raw.length !== Math.min(BLOCK, f.size - t.offset)) throw Error('源文件发生变化');
          t.hash.update(raw);
          t.hashed += raw.length;
          control(dc, { op: 'block', index: t.index, offset: t.offset, digest: sha256(raw) });
          const frame = Math.min(FRAME, t.pc?.sctp?.maxMessageSize || FRAME);
          for (let i = 0; i < raw.length; i += frame) dc.send(raw.subarray(i, i + frame));
          return;
        }
        if (t.out || buf) throw Error('传输顺序异常');
        if (!t.sink) t.sink = await sink(t);
        if (!valid()) return;
        t.hash ||= sha256.create();
        if (m.op === 'end') {
          if (t.offset !== current(t).size || m.digest !== t.hash.hex()) throw Error('文件校验失败');
          const keepalive = setInterval(() => {
            if (valid()) {
              watch(t, 30000);
              control(dc, { op: 'checking' });
            }
          }, 5000);
          try {
            t.saved.push(await t.sink.finish(m.digest));
          } finally {
            clearInterval(keepalive);
          }
          t.sink = null;
          t.hash = null;
          t.offset = 0;
          t.index++;
          t.last = 0;
          if (t.index < t.files.length) checkpoint(t);
          if (valid()) control(dc, { op: 'ack', index: t.index, offset: 0 });
          if (t.index === t.files.length) {
            stop(t, 'done');
            return;
          }
          render();
          return;
        }
        if (m.op !== 'block' || m.index !== t.index || m.offset !== t.offset || t.offset >= current(t).size)
          throw Error('分块位置异常');
        buf = new Uint8Array(Math.min(BLOCK, current(t).size - t.offset));
        received = 0;
        expected = m.digest;
        return;
      }
      if (t.out || !buf || e.data.byteLength > FRAME || received + e.data.byteLength > buf.length)
        throw Error('分块长度异常');
      buf.set(new Uint8Array(e.data), received);
      received += e.data.byteLength;
      if (received === buf.length) {
        if (sha256(buf) !== expected) throw Error('分块校验失败');
        await t.sink.write(buf, t.offset);
        t.hash.update(buf);
        t.offset += buf.length;
        buf = null;
        checkpoint(t);
        progress(t);
        if (valid()) control(dc, { op: 'ack', index: t.index, offset: t.offset });
      }
    });
  };
}

// Use the same ordered, acknowledged data-channel protocol over the live socket.
// The encrypted offer binds a fresh nonce to this attempt. Direction and sequence
// are authenticated so ciphertext cannot be reflected or reordered.
function relayChannel(t, key, nonce, socket) {
  const round = t.round;
  let sequence = 0,
    received = 0,
    queue = Promise.resolve();
  const params = (iv, outgoing, seq, type) => ({
    name: 'AES-GCM',
    iv,
    additionalData: textEncoder.encode(
      ['brandy-relay-v1', t.id, round, nonce, outgoing ? 's' : 'r', seq, type].join(':'),
    ),
  });
  const dc = {
    readyState: 'open',
    close() {
      if (dc.readyState !== 'open') return;
      dc.readyState = 'closed';
      dc.onclose?.();
    },
    send(value) {
      const type = typeof value === 'string' ? 0 : 1;
      const plain = type ? new Uint8Array(value) : textEncoder.encode(value);
      if (plain.length > FRAME || dc.readyState !== 'open') throw Error('中转已断开');
      queue = queue
        .then(async () => {
          if (dc.readyState !== 'open') return;
          const packet = new Uint8Array(69 + plain.length);
          packet.set(textEncoder.encode(t.id));
          new DataView(packet.buffer).setUint32(36, round);
          packet[40] = type;
          const iv = crypto.getRandomValues(packet.subarray(41, 53));
          const data = await crypto.subtle.encrypt(params(iv, t.out, sequence++, type), key, plain);
          if (dc.readyState !== 'open') return;
          if (socket.readyState !== 1 || socket.bufferedAmount > 8 * 1024 * 1024) return dc.close();
          packet.set(new Uint8Array(data), 53);
          socket.send(packet);
        })
        .catch(() => dc.close());
    },
    async receive(packet) {
      const view = new DataView(packet);
      if (view.getUint32(36) !== round || dc.readyState !== 'open') return;
      const type = view.getUint8(40);
      try {
        const plain = await crypto.subtle.decrypt(
          params(new Uint8Array(packet, 41, 12), !t.out, received++, type),
          key,
          packet.slice(53),
        );
        if (dc.readyState === 'open') dc.onmessage({ data: type ? plain : textDecoder.decode(plain) });
      } catch {
        dc.close();
      }
    },
  };
  return dc;
}
