'use strict';
if(new URLSearchParams(location.search).get('dark')==='1')document.documentElement.classList.add('dark');
const $ = id => document.getElementById(id);
const call = (name,...args) => window.mygo.call('FilePicker.'+name,...args);
const glyphs = {
 folder:'M3 6q0-2 2-2h5l3 3h6q2 0 2 2v9q0 2-2 2H5q-2 0-2-2zM3 10h18',
 download:'M12 3v12m-5-5 5 5 5-5M4 15v4q0 2 2 2h12q2 0 2-2v-4',
 desktop:'M4 4h16q2 0 2 2v9q0 2-2 2H4q-2 0-2-2V6q0-2 2-2M12 17v4m-5 0h10',
 file:'M5 3h9l5 5v13H5zM14 3v6h5M9 13h6M9 17h4',
 image:'M3 6q0-3 3-3h12q3 0 3 3v12q0 3-3 3H6q-3 0-3-3zM3 17l5-5 4 4 4-5 5 5M9 8h.1',
 music:'M9 17V6l11-2v11M4 18a3 2 0 1 0 6 0 3 2 0 1 0-6 0M15 16a3 2 0 1 0 6 0 3 2 0 1 0-6 0',
 video:'M3 6q0-3 3-3h12q3 0 3 3v12q0 3-3 3H6q-3 0-3-3zM10 8l6 4-6 4z',
 zip:'M5 3h14v18H5zM10 3v2h3v2h-3v2h3v2h-3v2h3v4h-3v-4',
 home:'M3 11l9-8 9 8M5 10v11h5v-6h4v6h5V10',
 disk:'M2 13l4-9h12l4 9v6H2zM2 13h20M17 16h1',
 left:'M20 12H4l7-7M4 12l7 7',up:'M12 20V4l-7 7M12 4l7 7',
 right:'m9 6 6 6-6 6',close:'M6 6l12 12M18 6 6 18',
 check:'M4 12l5 5L20 6',external:'M11 5H5v14h14v-6M13 3h8v8M21 3 10 14',
 search:'M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0M15 15l6 6',
 refresh:'M20 10a8 8 0 1 0-1 7M20 4v6h-6',
};
function icon(target,key){
 const ns='http://www.w3.org/2000/svg', svg=document.createElementNS(ns,'svg');
 for(const [k,v] of Object.entries({viewBox:'0 0 24 24',fill:'none',stroke:'currentColor','stroke-width':'1.8','stroke-linecap':'round','stroke-linejoin':'round','aria-hidden':'true'})) svg.setAttribute(k,v);
 const path=document.createElementNS(ns,'path');path.setAttribute('d',glyphs[key]);svg.append(path);target.append(svg);
}
function append(parent,tag,cls,text){
 const el=document.createElement(tag);el.className=cls;
 if(text!==undefined)el.textContent=text;
 parent.append(el);return el;
}
const units=['B','KB','MB','GB','TB'];
function bytes(n){
 const i=Math.min(4,Math.floor(Math.log2(Math.max(1,n))/10));
 return (n/1024**i).toFixed(i?1:0)+' '+units[i];
}
function kind(item){
 if(item.folder)return 'folder';
 const ext=item.name.split('.').pop().toLowerCase();
 if(/^(png|gif|jpe?g|webp|svg|bmp|heic|avif)$/.test(ext))return 'image';
 if(/^(docx?|xlsx?|pptx?|pdf|txt|csv|md|rtf|odt|ods|wps)$/.test(ext))return 'doc';
 if(/^(mp3|flac|m4a|mp4|aac|ogg|wav|mov|mkv|webm|avi|opus)$/.test(ext))return 'av';
 if(/^(zip|rar|gz|tgz|tar|7z|xz|bz2)$/.test(ext))return 'zip';
 return 'file';
}
const selected=new Map(), historyStack=[];
let multiple=true, trail=[], entries=[], matching=[], inCart=false, request=0, sort='name', dir=1, type='all', shown=0, anchor=-1, busy=false;
const compare=new Intl.Collator('zh-CN',{numeric:true,sensitivity:'base'});
const hanStart=/^\p{Script=Han}/u;
const date=new Intl.DateTimeFormat('zh-CN',{year:'numeric',month:'2-digit',day:'2-digit'});
const fail=error=>{$('message').textContent=error.message||String(error)};
const current=()=>trail[0]?.path||'';
function update(){
 const count=selected.size;
 $('count').textContent=inCart?'返回文件夹':count?'已选 '+count+' 项 · '+bytes([...selected.values()].reduce((sum,f)=>sum+f.size,0)):'未选择文件';
 $('chosen').disabled=!count&&!inCart;
 $('clear').hidden=!count;
 $('confirm').disabled=busy||!count;
 $('confirm').textContent=count?'添加 '+count+' 项':'添加文件';
 for(const row of $('entries').querySelectorAll('[data-i]')){
   const item=matching[Number(row.dataset.i)];
   if(!item.folder)row.setAttribute('aria-pressed',selected.has(item.path));
 }
 $('info').textContent=inCart?'按选择顺序排列，点击可移除':matching.length+' 项'+(multiple?'  ·  单击勾选，Shift 连选，可跨文件夹添加':'  ·  请选择一个文件');
}
function choose(item,range=false,index=-1){
 if(item.folder){navigate(item.path);return}
 $('message').textContent='';
 if(inCart){selected.delete(item.path);if(!selected.size)inCart=false;render();return}
 if(!multiple)selected.clear();
 if(range&&multiple&&anchor>=0){
   for(const f of matching.slice(Math.min(anchor,index),Math.max(anchor,index)+1)){
     if(!f.folder&&!add(f))break;
   }
 } else if(selected.has(item.path))selected.delete(item.path);
 else add(item);
 anchor=index;
 update();
}
function add(f){
 if(selected.size>=64&&!selected.has(f.path)){fail('每次最多选择 64 个文件');return false}
 selected.set(f.path,f);return true;
}
function more(){
 const list=$('entries'),limit=Math.min(matching.length,shown+100);
 const batch=document.createDocumentFragment();
 for(;shown<limit;shown++){
   const i=shown,f=matching[i], category=kind(f);
   const row=append(batch,'button','item');
   row.dataset.i=i;row.title=f.path;
   const body=append(row,'span','file');
   const badge=append(body,'span','glyph '+(/\.pdf$/i.test(f.name)?'pdf':category));
   icon(badge,category==='av'?(/\.(mp3|flac|m4a|aac|ogg|wav|opus)$/i.test(f.name)?'music':'video'):category==='doc'?'file':category);
   append(body,'span','clip',f.name);
   append(row,'span','metadata',date.format(f.modified));
   append(row,'span','metadata',f.folder?'—':bytes(f.size));
   if(f.folder)icon(row,'right');
   else {
     icon(append(row,'span','tick'),'check');
     row.setAttribute('aria-pressed',selected.has(f.path));
   }
   row.onclick=event=>choose(f,event.shiftKey,i);
 }
 list.append(batch);
}
function render(){
 anchor=-1;
 const crumbs=$('crumbs'), list=$('entries');
 $('back').disabled=!inCart&&!historyStack.length;
 $('up').disabled=inCart||trail.length<2;
 $('query').disabled=inCart;
 $('kinds').hidden=inCart;
 $('refresh').disabled=inCart;
 crumbs.replaceChildren();
 if(inCart)append(crumbs,'b','', '已选文件');
 else for(const f of trail.slice().reverse()){
   if(crumbs.childElementCount)icon(crumbs,'right');
   const b=append(crumbs,'button','');b.title=f.path;append(b,'span','clip',f.label);
   b.onclick=()=>navigate(f.path);
 }
 crumbs.scrollLeft=crumbs.scrollWidth;
 for(const p of $('places').querySelectorAll('button'))p.setAttribute('aria-current',!inCart&&p.title===current());
 const q=$('query').value.trim().toLowerCase();
 const byName=(a,b)=>{
  const ah=hanStart.test(a.name),bh=hanStart.test(b.name);
  if(ah!==bh)return ah?1:-1;
  return compare.compare(a.name,b.name);
 };
 matching=inCart?[...selected.values()]:entries.filter(e=>e.name.toLowerCase().includes(q)&&(e.folder||type==='all'||type===kind(e)))
   .sort((a,b)=>Number(b.folder)-Number(a.folder)||dir*((sort==='name'?0:a[sort]-b[sort])||byName(a,b)));
 for(const b of document.querySelectorAll('[data-sort]')){
   b.disabled=inCart;
   if(!inCart && b.dataset.sort===sort)b.dataset.arrow=dir===1?'↑':'↓';else delete b.dataset.arrow;
 }
 for(const b of $('kinds').children)b.setAttribute('aria-pressed',type===b.dataset.type);
 list.replaceChildren();list.scrollTop=0;shown=0;
 if(!matching.length){
   const blank=append(list,'div','empty');
   icon(blank,'folder');append(blank,'span','',entries.length?'没有匹配的文件':'此文件夹为空');
 }else more();
 update();
}
async function navigate(path,remember=true){
 if(!path)return;
 const seq=++request;
 $('message').textContent='';
 $('info').textContent='正在读取…';
 try{
   const result=await call('List',path);
   if(seq!==request)return;
   if(current()&&current()!==path&&remember)historyStack.push(current());
   entries=result.entries;trail=result.trail;inCart=false;$('query').value='';
   render();
   if(!matchMedia('(prefers-reduced-motion: reduce)').matches)
     $('entries').animate([{opacity:.2,transform:'translateY(7px)'},{opacity:1,transform:'none'}],{duration:220,easing:'ease-out'});
 }catch(e){if(seq===request){fail(e);render()}}
}
function back(){
 if(inCart){inCart=false;render()}
 else if(historyStack.length)navigate(historyStack.pop(),false);
}
function closePicker(){window.mygo.window.close()}
async function confirmFiles(){
 if(busy||!selected.size)return;
 busy=true;update();
 try{await call('Confirm',[...selected.keys()])}
 catch(e){busy=false;fail(e);update()}
}
async function init(){
 document.querySelectorAll('[data-icon]').forEach(node=>icon(node,node.dataset.icon));
 $('close').onclick=$('cancel').onclick=closePicker;
 $('confirm').onclick=confirmFiles;
 $('system').onclick=async()=>{
   try{
     const files=await call('Browse',current());
     if(!files?.length)return;
     if(!multiple)selected.clear();
     for(const f of files)if(!add(f))break;
     inCart=true;render();
   }catch(e){fail(e)}
 };
 $('chosen').onclick=()=>{inCart=!inCart;render()};
 $('clear').onclick=()=>{selected.clear();inCart=false;render()};
 $('refresh').onclick=()=>navigate(current(),false);
 $('up').onclick=()=>navigate(trail[1]?.path);
 $('back').onclick=back;
 $('query').oninput=render;
 $('entries').onscroll=()=>{
   const list=$('entries');
   if(list.scrollTop+list.clientHeight>=list.scrollHeight-160)more();
 };
 for(const b of $('kinds').children)b.onclick=()=>{type=b.dataset.type;render()};
 for(const b of document.querySelectorAll('[data-sort]'))b.onclick=()=>{
   dir=sort===b.dataset.sort?-dir:b.dataset.sort==='name'?1:-1;sort=b.dataset.sort;render();
 };
 document.onkeydown=e=>{
   if(e.key==='Escape'){if(inCart)back();else closePicker();return}
   if(e.altKey&&e.key==='ArrowLeft'){e.preventDefault();back();return}
   if(e.altKey&&e.key==='ArrowUp'){e.preventDefault();$('up').click();return}
   if((e.ctrlKey||e.metaKey)&&e.key.toLowerCase()==='f'){e.preventDefault();$('query').focus();return}
   if((e.ctrlKey||e.metaKey)&&e.key==='Enter'){e.preventDefault();confirmFiles();return}
   if(e.target===$('query'))return;
   if(e.key==='ArrowDown'||e.key==='ArrowUp'){
     e.preventDefault();
     const index=Number(e.target.dataset.i??-1);
     const next=Math.max(0,Math.min(matching.length-1,index+(e.key==='ArrowDown'?1:-1)));
     if(next>=shown)more();
     $('entries').querySelector('[data-i="'+next+'"]')?.focus();
   }
 };
 const config=await call('Start');
 document.documentElement.classList.toggle('dark',config.dark);
 multiple=config.multiple;
 $('mode').textContent=multiple?'可多选 · 最多 64 个':'单选';
 let disks=false;
 for(const p of config.places||[]){
   if(!disks&&p.icon==='disk'){append($('places'),'h2','','磁盘');disks=true}
   const b=append($('places'),'button','');b.title=p.path;icon(b,p.icon);append(b,'span','clip',p.label);
   b.onclick=()=>navigate(p.path);
 }
 const first=config.places?.[0]?.path;
 await navigate(config.last||first);
 if(!current()&&config.last&&first!==config.last)await navigate(first);
}
init().catch(fail);
