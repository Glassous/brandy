import { memo, useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Cat, Clock, Flag, Lightbulb, Search, Shapes, Smile, Trophy, Utensils, Car, X } from 'lucide-react';
import type { LucideIcon } from 'lucide-react';
import './emoji-picker.css';

/** [emoji, keywords (zh + en), skin tone variants | 0, Unicode version needing a support check | 0, Chinese display name] */
type EmojiItem = [string, string, string[] | 0, number, string];
interface EmojiGroup {
  id: string;
  name: string;
  items: EmojiItem[];
}

const GROUP_ICONS: Record<string, LucideIcon> = {
  smileys_people: Smile,
  animals_nature: Cat,
  food_drink: Utensils,
  travel_places: Car,
  activities: Trophy,
  objects: Lightbulb,
  symbols: Shapes,
  flags: Flag,
};

const RECENT_KEY = 'brandy_emoji_recent';
const TONE_KEY = 'brandy_emoji_tone';
const RECENT_MAX = 32;
const TONES = ['#FFC83D', '#F7DDC3', '#E4B98E', '#C48E5F', '#8F5A36', '#4E3322'];

// ---- support detection (avoids showing tofu for emoji newer than the OS font) ----
let probeCtx: CanvasRenderingContext2D | null | undefined;
const supportCache = new Map<string, boolean>();

function isSupported(emoji: string): boolean {
  const hit = supportCache.get(emoji);
  if (hit !== undefined) return hit;
  if (probeCtx === undefined) {
    const canvas = document.createElement('canvas');
    canvas.width = canvas.height = 24;
    probeCtx = canvas.getContext('2d', { willReadFrequently: true });
    if (probeCtx) probeCtx.font = '16px sans-serif';
  }
  let ok = true;
  if (probeCtx) {
    const ctx = probeCtx;
    // Unsupported ZWJ sequences fall back to several glyphs -> noticeably wider than one.
    const wide = ctx.measureText(emoji).width > ctx.measureText('😀').width * 1.4;
    let colored = false;
    if (!wide) {
      ctx.clearRect(0, 0, 24, 24);
      ctx.textBaseline = 'top';
      ctx.fillText(emoji, 0, 2);
      const px = ctx.getImageData(0, 0, 24, 24).data;
      for (let i = 0; i < px.length; i += 4) {
        if (px[i + 3] > 0 && (Math.abs(px[i] - px[i + 1]) > 12 || Math.abs(px[i + 1] - px[i + 2]) > 12)) {
          colored = true;
          break;
        }
      }
    }
    ok = !wide && colored;
  }
  supportCache.set(emoji, ok);
  return ok;
}

function readJSON<T>(key: string, fallback: T): T {
  try {
    const v = localStorage.getItem(key);
    return v ? (JSON.parse(v) as T) : fallback;
  } catch {
    return fallback;
  }
}

function resolve(item: EmojiItem, tone: number): string {
  return tone > 0 && item[2] ? item[2][tone - 1] ?? item[0] : item[0];
}

interface CellProps {
  item: EmojiItem;
  tone: number;
  onPick: (emoji: string) => void;
  onHover: (item: EmojiItem | null) => void;
}

const Cell = memo(function Cell({ item, tone, onPick, onHover }: CellProps) {
  const emoji = resolve(item, tone);
  return (
    <button
      type="button"
      className="ep-cell"
      title={item[4]}
      onClick={() => onPick(emoji)}
      onMouseEnter={() => onHover(item)}
      onFocus={() => onHover(item)}
    >
      {emoji}
    </button>
  );
});

export interface EmojiPickerProps {
  onSelect: (emoji: string) => void;
  placeholder?: string;
}

export default function EmojiPicker({ onSelect, placeholder = '搜索表情...' }: EmojiPickerProps) {
  const [groups, setGroups] = useState<EmojiGroup[] | null>(null);
  const [query, setQuery] = useState('');
  const [recent, setRecent] = useState<string[]>(() => readJSON<string[]>(RECENT_KEY, []));
  const [tone, setTone] = useState<number>(() => readJSON<number>(TONE_KEY, 0));
  const [toneOpen, setToneOpen] = useState(false);
  const [active, setActive] = useState('');
  const [hover, setHover] = useState<EmojiItem | null>(null);
  const bodyRef = useRef<HTMLDivElement>(null);
  const sectionRefs = useRef<Record<string, HTMLElement | null>>({});
  const scrollLock = useRef(false);

  // Dataset is loaded lazily so it stays out of the main bundle.
  useEffect(() => {
    let alive = true;
    import('./emojiData.json').then((m) => {
      if (!alive) return;
      const raw = (m.default as unknown as { groups: EmojiGroup[] }).groups;
      const filtered = raw.map((g) => ({
        ...g,
        items: g.items.filter((it) => !it[3] || g.id === 'flags' || isSupported(it[0])),
      }));
      setGroups(filtered);
    });
    return () => {
      alive = false;
    };
  }, []);

  const byEmoji = useMemo(() => {
    const map = new Map<string, EmojiItem>();
    groups?.forEach((g) =>
      g.items.forEach((it) => {
        map.set(it[0], it);
        if (it[2]) it[2].forEach((v) => map.set(v, it));
      }),
    );
    return map;
  }, [groups]);

  const recentItems = useMemo(
    () => recent.map((e) => byEmoji.get(e)).filter((x): x is EmojiItem => !!x),
    [recent, byEmoji],
  );

  const results = useMemo(() => {
    const tokens = query.trim().toLowerCase().split(/\s+/).filter(Boolean);
    if (!tokens.length || !groups) return null;
    return groups.flatMap((g) => g.items).filter((it) => tokens.every((t) => it[1].includes(t) || it[0] === t));
  }, [query, groups]);

  const handlePick = useCallback(
    (emoji: string) => {
      onSelect(emoji);
      setRecent((prev) => {
        const next = [emoji, ...prev.filter((e) => e !== emoji)].slice(0, RECENT_MAX);
        try {
          localStorage.setItem(RECENT_KEY, JSON.stringify(next));
        } catch {
          /* ignore quota errors */
        }
        return next;
      });
    },
    [onSelect],
  );

  const chooseTone = (t: number) => {
    setTone(t);
    setToneOpen(false);
    try {
      localStorage.setItem(TONE_KEY, String(t));
    } catch {
      /* ignore */
    }
  };

  const navGroups = useMemo(() => {
    const list: { id: string; name: string; Icon: LucideIcon }[] = [];
    if (recentItems.length) list.push({ id: 'recent', name: '最近使用', Icon: Clock });
    groups?.forEach((g) => list.push({ id: g.id, name: g.name, Icon: GROUP_ICONS[g.id] ?? Smile }));
    return list;
  }, [groups, recentItems.length]);

  const jumpTo = (id: string) => {
    const el = sectionRefs.current[id];
    const body = bodyRef.current;
    if (!el || !body) return;
    setActive(id);
    scrollLock.current = true;
    window.setTimeout(() => {
      scrollLock.current = false;
    }, 600);
    body.scrollTo({ top: el.offsetTop, behavior: 'smooth' });
  };

  // Scroll-spy for the category tabs.
  const onScroll = () => {
    if (scrollLock.current || results) return;
    const body = bodyRef.current;
    if (!body) return;
    let current = '';
    for (const nav of navGroups) {
      const el = sectionRefs.current[nav.id];
      if (el && el.offsetTop <= body.scrollTop + 24) current = nav.id;
    }
    if (current && current !== active) setActive(current);
  };

  const currentActive = active || navGroups[0]?.id;
  const preview = hover ? { emoji: resolve(hover, tone), name: hover[4] } : null;

  const renderGrid = (items: EmojiItem[]) => (
    <div className="ep-grid">
      {items.map((it) => (
        <Cell key={it[0]} item={it} tone={tone} onPick={handlePick} onHover={setHover} />
      ))}
    </div>
  );

  return (
    <div className="ep-root" onMouseLeave={() => setHover(null)}>
      <div className="ep-search">
        <Search size={18} className="ep-search-icon" />
        <input
          type="text"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder={placeholder}
          aria-label={placeholder}
          autoComplete="off"
          spellCheck={false}
        />
        {query && (
          <button type="button" className="ep-search-clear" onClick={() => setQuery('')} aria-label="清除">
            <X size={16} />
          </button>
        )}
      </div>

      {!results && (
        <div className="ep-nav" role="tablist">
          {navGroups.map(({ id, name, Icon }) => (
            <button
              key={id}
              type="button"
              role="tab"
              aria-selected={currentActive === id}
              className={`ep-nav-btn ${currentActive === id ? 'active' : ''}`}
              title={name}
              onClick={() => jumpTo(id)}
            >
              <Icon size={18} />
            </button>
          ))}
        </div>
      )}

      <div className="ep-body" ref={bodyRef} onScroll={onScroll}>
        {!groups ? (
          <div className="ep-empty">加载中...</div>
        ) : results ? (
          results.length ? (
            renderGrid(results)
          ) : (
            <div className="ep-empty">没有找到相关表情</div>
          )
        ) : (
          <>
            {recentItems.length > 0 && (
              <section ref={(el) => { sectionRefs.current.recent = el; }} className="ep-section">
                <h3 className="ep-title">最近使用</h3>
                {renderGrid(recentItems)}
              </section>
            )}
            {groups.map((g) => (
              <section key={g.id} ref={(el) => { sectionRefs.current[g.id] = el; }} className="ep-section">
                <h3 className="ep-title">{g.name}</h3>
                {renderGrid(g.items)}
              </section>
            ))}
          </>
        )}
      </div>

      <div className="ep-footer">
        <div className="ep-preview">
          {preview ? (
            <>
              <span className="ep-preview-emoji">{preview.emoji}</span>
              <span className="ep-preview-name">{preview.name}</span>
            </>
          ) : (
            <span className="ep-preview-name muted">选择一个表情</span>
          )}
        </div>
        <div className="ep-tone">
          {toneOpen ? (
            TONES.map((c, i) => (
              <button
                key={c}
                type="button"
                className={`ep-tone-dot ${tone === i ? 'selected' : ''}`}
                style={{ background: c }}
                onClick={() => chooseTone(i)}
                aria-label={i === 0 ? '默认肤色' : `肤色 ${i}`}
              />
            ))
          ) : (
            <button
              type="button"
              className="ep-tone-dot selected"
              style={{ background: TONES[tone] }}
              onClick={() => setToneOpen(true)}
              title="选择肤色"
              aria-label="选择肤色"
            />
          )}
        </div>
      </div>
    </div>
  );
}
