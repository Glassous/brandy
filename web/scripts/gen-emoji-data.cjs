// Generates src/components/EmojiPicker/emojiData.json from emoji-picker-react's dataset (dev-time only).
const fs = require('fs'), path = require('path');
const d = path.join(__dirname, '../node_modules/emoji-picker-react/dist/data');
const zh = require(d + '/emojis-zh.json'), en = require(d + '/emojis-en.json');
const toStr = (u) => u.split('-').map((h) => String.fromCodePoint(parseInt(h, 16))).join('');
const groups = [
  ['smileys_people', '表情与人物'], ['animals_nature', '动物与自然'], ['food_drink', '食物与饮料'],
  ['travel_places', '旅行与地点'], ['activities', '活动'], ['objects', '物品'],
  ['symbols', '符号'], ['flags', '旗帜'],
];
let total = 0;
function pickName(names) {
  const flag = names.find((s) => s.startsWith('旗: '));
  if (flag) return flag.slice(3);
  const cands = names.filter((s) => /[^\x00-\x7f]/.test(s));
  return (cands.length ? cands : names).reduce((a, b) => (b.length > a.length ? b : a));
}
const out = groups.map(([id, name]) => ({
  id, name,
  items: en.emojis[id].map((e, i) => {
    const z = zh.emojis[id][i];
    if (z.u !== e.u) throw new Error('order mismatch ' + e.u);
    const kw = [...new Set([...z.n, ...e.n].map((s) => s.toLowerCase()))].join(' ');
    const ver = parseFloat(e.a);
    total++;
    return [toStr(e.u), kw, e.v ? e.v.map(toStr) : 0, ver >= 12 ? ver : 0, pickName(z.n)];
  }),
}));
fs.writeFileSync(path.join(__dirname, '../src/components/EmojiPicker/emojiData.json'), JSON.stringify({ groups: out }));
console.log('total', total);
