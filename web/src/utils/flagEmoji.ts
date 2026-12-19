/**
 * Global flag-emoji -> SVG replacement.
 *
 * Many systems (e.g. Windows) cannot render flag emoji. This watches the DOM and,
 * for every text node containing a flag emoji, renders an <img src="/flags/xx.svg">
 * in place of the emoji. The original text node stays in the DOM (emptied) so React's
 * own bookkeeping keeps working: when React rewrites the node we simply re-render.
 */

const FLAG_RE = /[\u{1F1E6}-\u{1F1FF}]{2}|\u{1F3F4}[\u{E0061}-\u{E007A}]+\u{E007F}/gu;
const SKIP_TAGS = new Set(['SCRIPT', 'STYLE', 'TEXTAREA', 'INPUT', 'OPTION', 'NOSCRIPT', 'TITLE']);

const rendered = new WeakMap<Text, HTMLElement>();

function codeOf(emoji: string): string {
  const cps = Array.from(emoji).map((c) => c.codePointAt(0)!);
  if (cps[0] === 0x1f3f4) {
    // Subdivision flags: tag letters, e.g. gbeng -> gb-eng
    const letters = cps
      .slice(1, -1)
      .map((c) => String.fromCharCode(c - 0xe0000))
      .join('');
    return `${letters.slice(0, 2)}-${letters.slice(2)}`;
  }
  return cps.map((c) => String.fromCharCode(97 + c - 0x1f1e6)).join('');
}

function makeImg(emoji: string): HTMLElement {
  const img = document.createElement('img');
  img.src = `${import.meta.env.BASE_URL}flags/${codeOf(emoji)}.svg`;
  img.alt = emoji; // keeps copy/paste and screen readers working
  img.draggable = false;
  img.setAttribute('data-flag-emoji', '');
  img.style.cssText =
    'display:inline-block;width:1.25em;height:1em;object-fit:contain;vertical-align:-0.15em;';
  img.onerror = () => {
    const span = document.createElement('span');
    span.setAttribute('data-no-flag', '');
    span.textContent = emoji;
    img.replaceWith(span);
  };
  return img;
}

function skipped(node: Text): boolean {
  const parent = node.parentElement;
  if (!parent) return true;
  if (SKIP_TAGS.has(parent.tagName)) return true;
  return !!parent.closest('[data-no-flag],[data-flag-render],[contenteditable="true"]');
}

function clear(node: Text) {
  const span = rendered.get(node);
  if (span) {
    span.remove();
    rendered.delete(node);
  }
}

function processText(node: Text) {
  if (!node.isConnected) return;
  const data = node.data;
  FLAG_RE.lastIndex = 0;
  if (!FLAG_RE.test(data)) {
    if (data !== '') clear(node); // React rewrote the node without flags
    return;
  }
  if (skipped(node)) return;

  FLAG_RE.lastIndex = 0;
  const frag = document.createDocumentFragment();
  let last = 0;
  for (const m of data.matchAll(FLAG_RE)) {
    if (m.index! > last) frag.append(data.slice(last, m.index));
    frag.append(makeImg(m[0]));
    last = m.index! + m[0].length;
  }
  if (last < data.length) frag.append(data.slice(last));

  clear(node);
  const wrap = document.createElement('span');
  wrap.setAttribute('data-flag-render', '');
  wrap.append(frag);
  node.parentNode!.insertBefore(wrap, node);
  rendered.set(node, wrap);
  node.data = '';
}

function scan(root: Node) {
  if (root.nodeType === Node.TEXT_NODE) {
    processText(root as Text);
    return;
  }
  if (root.nodeType !== Node.ELEMENT_NODE) return;
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  const found: Text[] = [];
  let n: Node | null;
  while ((n = walker.nextNode())) {
    const t = n as Text;
    FLAG_RE.lastIndex = 0;
    if (FLAG_RE.test(t.data)) found.push(t);
  }
  found.forEach(processText);
}

export function initFlagEmoji() {
  const pending = new Set<Node>();
  let scheduled = false;

  const flush = () => {
    scheduled = false;
    const nodes = Array.from(pending);
    pending.clear();
    nodes.forEach(scan);
  };
  const queue = (n: Node) => {
    pending.add(n);
    if (!scheduled) {
      scheduled = true;
      requestAnimationFrame(flush);
    }
  };

  new MutationObserver((records) => {
    for (const r of records) {
      if (r.type === 'characterData') {
        queue(r.target);
      } else {
        r.removedNodes.forEach((n) => {
          if (n.nodeType === Node.TEXT_NODE) clear(n as Text);
        });
        r.addedNodes.forEach((n) => {
          if (n instanceof HTMLElement && n.hasAttribute('data-flag-render')) return;
          queue(n);
        });
      }
    }
  }).observe(document.body, { childList: true, subtree: true, characterData: true });

  queue(document.body);
}
