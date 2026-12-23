// Service Worker: (1) streaming video Drive dengan header Authorization + Range, (2) cache cangkang aplikasi
const CACHE='dg-v9',MEDIA='dg-media',PIN='dg-pin',PIDX='https://cache.local/_pinidx',CH=2*1024*1024,TTL=7*86400e3,IDX='https://cache.local/_index',SHELL=['./','index.html','manifest.webmanifest','icon-192.png','icon-512.png'];
self.addEventListener('install',e=>{
  e.waitUntil(caches.open(CACHE).then(c=>c.addAll(SHELL)).catch(()=>{}).then(()=>self.skipWaiting()));
});
self.addEventListener('activate',e=>{
  e.waitUntil(caches.keys().then(ks=>Promise.all(ks.filter(k=>k!==CACHE&&k!==MEDIA&&k!==PIN).map(k=>caches.delete(k)))).then(()=>self.clients.claim()));
});
self.addEventListener('fetch',e=>{
  const u=new URL(e.request.url);
  if(u.origin!==location.origin)return;
  const m=u.pathname.match(/\/_stream\/([^/]+)$/);
  if(m){e.respondWith(stream(e.request,u,m[1]));return}
  const d=u.pathname.match(/\/_dl\/([^/]+)$/);
  if(d){e.respondWith(download(u,d[1]));return}
  const pn=u.pathname.match(/\/_pin\/([^/]+)$/);
  if(pn){e.respondWith(pinStream(u,pn[1]));return}
  if(e.request.method!=='GET')return;
  e.respondWith(fetch(e.request).then(r=>{
    if(r.ok&&r.status===200){const cp=r.clone();caches.open(CACHE).then(c=>c.put(e.request,cp)).catch(()=>{})}
    return r;
  }).catch(()=>caches.match(e.request)));
});
async function stream(req,u,id){
  const tok=u.searchParams.get('t'),size=+u.searchParams.get('s')||0,type=u.searchParams.get('m')||'video/mp4';
  if(!tok||!size)return new Response('Parameter kurang',{status:400});
  let start=0,end=size-1;
  const rg=req.headers.get('range'),mm=rg&&/bytes=(\d*)-(\d*)/.exec(rg);
  if(mm){
    if(mm[1]!==''){start=+mm[1];if(mm[2]!=='')end=Math.min(+mm[2],size-1)}
    else if(mm[2]!==''){start=Math.max(0,size-(+mm[2]))}
  }
  if(start>=size)return new Response('',{status:416,headers:{'Content-Range':'bytes */'+size}});
  end=Math.min(end,start+16*1024*1024-1);
  const limit=+u.searchParams.get('c')||0;
  if(limit>0||isTg(id)||await isPinned(id))return cachedStream(id,tok,size,type,start,end,limit);
  const res=await fetch('https://www.googleapis.com/drive/v3/files/'+id+'?alt=media',{headers:{Authorization:'Bearer '+tok,Range:'bytes='+start+'-'+end}});
  if(res.status!==206&&res.status!==200)return new Response('Drive HTTP '+res.status,{status:res.status});
  return new Response(res.body,{status:206,headers:{'Content-Type':type,'Content-Length':String(end-start+1),'Content-Range':'bytes '+start+'-'+end+'/'+size,'Accept-Ranges':'bytes'}});
}
async function download(u,id){
  if(isTg(id)){
    const size=+u.searchParams.get('s')||0,name=u.searchParams.get('n')||'file';
    if(!size)return new Response('Parameter kurang',{status:400});
    const total=Math.ceil(size/CH);let i=0;
    const body=new ReadableStream({async pull(c){try{if(i>=total){c.close();return}c.enqueue(await getChunk(id,i,'tg',size,0));i++;if(i>=total)c.close()}catch(e){c.error(e)}}});
    const ascii=name.replace(/[^\x20-\x7e]/g,'_').replace(/["\\]/g,'_');
    return new Response(body,{status:200,headers:{'Content-Type':'application/octet-stream','Content-Length':String(size),'Cache-Control':'no-store','Content-Disposition':'attachment; filename="'+ascii+'"; filename*=UTF-8\'\''+encodeURIComponent(name).replace(/[\'()*]/g,c=>'%'+c.charCodeAt(0).toString(16).toUpperCase())}});
  }
  const tok=u.searchParams.get('t'),name=u.searchParams.get('n')||'file',exp=u.searchParams.get('e');
  if(!tok)return new Response('Parameter kurang',{status:400});
  const url=exp?'https://www.googleapis.com/drive/v3/files/'+id+'/export?mimeType='+encodeURIComponent(exp):'https://www.googleapis.com/drive/v3/files/'+id+'?alt=media';
  const res=await fetch(url,{headers:{Authorization:'Bearer '+tok}});
  if(!res.ok)return new Response('Drive HTTP '+res.status,{status:res.status});
  const h=new Headers();h.set('Content-Type','application/octet-stream');
  const cl=res.headers.get('content-length');if(cl)h.set('Content-Length',cl);
  const ascii=name.replace(/[^\x20-\x7e]/g,'_').replace(/["\\]/g,'_');
  h.set('Content-Disposition','attachment; filename="'+ascii+'"; filename*=UTF-8\'\''+encodeURIComponent(name).replace(/[\'()*]/g,c=>'%'+c.charCodeAt(0).toString(16).toUpperCase()));
  h.set('Cache-Control','no-store');
  return new Response(res.body,{status:200,headers:h});
}

/* ---- cache video sementara: potongan 2 MB, LRU, kedaluwarsa 7 hari ---- */
let chain=Promise.resolve();
const serial=fn=>{const p=chain.then(fn,fn);chain=p.catch(()=>{});return p};
const inflight=new Map();
const AHEAD_MAX=3;
let ev=[],lastSpd=0;
function noteSpeed(t0,t1,b){
  const n=Date.now();ev.push([t0,t1,b]);ev=ev.filter(x=>n-x[1]<8000);
  if(n-lastSpd<1000)return;lastSpd=n;
  const a=Math.min(...ev.map(x=>x[0])),z=Math.max(...ev.map(x=>x[1])),sum=ev.reduce((s,x)=>s+x[2],0);
  const bps=sum/Math.max(1,(z-a)/1000);
  self.clients.matchAll({type:'window'}).then(cs=>cs.forEach(c=>c.postMessage({dg:'spd',bps}))).catch(()=>{});
}
function prefetch(id,i,tok,size,limit){
  if(limit<=0)return;
  const ahead=limit>=16*CH?AHEAD_MAX:1,lastF=Math.floor((size-1)/CH);
  for(let k=i+1;k<=Math.min(i+ahead,lastF);k++){
    (async()=>{const c=await caches.open(MEDIA);if(await c.match('https://cache.local/'+id+'/'+k))return;await getChunk(id,k,tok,size,limit)})().catch(()=>{});
  }
}
async function loadIdx(c){try{const r=await c.match(IDX);if(r)return await r.json()}catch(e){}return{c:{},n:0}}
async function saveIdx(c,x){await c.put(IDX,new Response(JSON.stringify(x),{headers:{'Content-Type':'application/json'}}))}
function getChunk(id,i,tok,size,limit){
  const key='https://cache.local/'+id+'/'+i;
  if(inflight.has(key))return inflight.get(key);
  const p=(async()=>{
    const pc=await caches.open(PIN),ph=await pc.match(key);
    if(ph)return new Uint8Array(await ph.arrayBuffer());
    const c=await caches.open(MEDIA),hit=await c.match(key);
    if(hit){
      const b=new Uint8Array(await hit.arrayBuffer());
      serial(async()=>{const x=await loadIdx(c),m=x.c[key];if(m&&Date.now()-m[1]>60000){m[1]=Date.now();await saveIdx(c,x)}});
      return b;
    }
    const b=await netChunk(id,i,tok,size);
    if(limit>0)await serial(async()=>{
      const x=await loadIdx(c),now=Date.now();
      if(x.c[key]){x.n-=x.c[key][0];delete x.c[key]}
      for(const k of Object.keys(x.c))if(now-x.c[k][1]>TTL){x.n-=x.c[k][0];delete x.c[k];await c.delete(k)}
      while(x.n+b.length>limit&&Object.keys(x.c).length){
        let ok=null,ot=Infinity;for(const k in x.c)if(x.c[k][1]<ot){ot=x.c[k][1];ok=k}
        x.n-=x.c[ok][0];delete x.c[ok];await c.delete(ok);
      }
      if(b.length<=limit){await c.put(key,new Response(b,{headers:{'Content-Length':String(b.length)}}));x.n+=b.length;x.c[key]=[b.length,now]}
      await saveIdx(c,x);
    });
    return b;
  })();
  inflight.set(key,p);
  p.then(()=>inflight.delete(key),()=>inflight.delete(key));
  return p;
}
async function cachedStream(id,tok,size,type,start,end,limit){
  const first=Math.floor(start/CH),last=Math.floor(end/CH);
  prefetch(id,first,tok,size,limit);
  let b0;
  try{b0=await getChunk(id,first,tok,size,limit)}catch(e){return new Response(String(e.message),{status:e.status||502})}
  let i=first;
  const body=new ReadableStream({async pull(ctrl){
    try{
      if(i>last){ctrl.close();return}
      const b=i===first?b0:await getChunk(id,i,tok,size,limit);
      const off=i===first?start-i*CH:0,to=i===last?end-i*CH+1:b.length;
      prefetch(id,i,tok,size,limit);
      ctrl.enqueue(b.subarray(off,to));i++;
      if(i>last)ctrl.close();
    }catch(e){ctrl.error(e)}
  }});
  return new Response(body,{status:206,headers:{'Content-Type':type,'Content-Length':String(end-start+1),'Content-Range':'bytes '+start+'-'+end+'/'+size,'Accept-Ranges':'bytes'}});
}

/* ---- sematkan untuk offline: seluruh potongan disimpan di cache dg-pin (tidak dibuang otomatis) ---- */
async function isPinned(id){try{const c=await caches.open(PIN),r=await c.match(PIDX);if(!r)return false;const x=await r.json();return !!x[id]}catch(e){return false}}
async function pinLoad(c){try{const r=await c.match(PIDX);if(r)return await r.json()}catch(e){}return{}}
async function pinSave(c,x){await c.put(PIDX,new Response(JSON.stringify(x),{headers:{'Content-Type':'application/json'}}))}
const isTg=id=>String(id).startsWith('tg_');
/* Telegram: potongan diambil oleh halaman aplikasi (GramJS) lewat MessageChannel */
async function tgBridge(id,off,len){
  const cs=await self.clients.matchAll({type:'window',includeUncontrolled:true});
  const c=cs.find(x=>x.visibilityState==='visible')||cs[0];
  if(!c){const er=new Error('Aplikasi tidak terbuka');er.status=503;throw er}
  return new Promise((res,rej)=>{
    const ch=new MessageChannel(),t=setTimeout(()=>{ch.port1.onmessage=null;const er=new Error('Telegram tidak merespons');er.status=504;rej(er)},90000);
    ch.port1.onmessage=e=>{clearTimeout(t);const d=e.data;if(d&&d.ok)res(new Uint8Array(d.buf));else{const er=new Error((d&&d.err)||'Telegram gagal');er.status=502;rej(er)}};
    c.postMessage({dg:'tg',id,off,len},[ch.port2]);
  });
}
async function netChunk(id,i,tok,size){
  const s=i*CH,e=Math.min(s+CH-1,size-1),t0=Date.now();
  if(isTg(id)){
    const b=await tgBridge(id,s,e-s+1);noteSpeed(t0,Date.now(),b.length);
    if(b.length!==e-s+1){const er=new Error('Potongan tidak lengkap');er.status=502;throw er}
    return b;
  }
  const res=await fetch('https://www.googleapis.com/drive/v3/files/'+id+'?alt=media',{headers:{Authorization:'Bearer '+tok,Range:'bytes='+s+'-'+e}});
  if(res.status!==206&&res.status!==200){const er=new Error('Drive HTTP '+res.status);er.status=res.status;throw er}
  const b=new Uint8Array(await res.arrayBuffer());
  noteSpeed(t0,Date.now(),b.length);
  if(b.length!==e-s+1){const er=new Error('Potongan tidak lengkap');er.status=502;throw er}
  return b;
}
function pinStream(u,id){
  const tok=u.searchParams.get('t'),size=+u.searchParams.get('s')||0;
  if(!tok||!size)return new Response('Parameter kurang',{status:400});
  const meta={id,name:u.searchParams.get('n')||id,mime:u.searchParams.get('m')||'',acc:u.searchParams.get('a')||'',mod:u.searchParams.get('mt')||'',size};
  const total=Math.ceil(size/CH),enc=new TextEncoder();
  let need=null,done=0;
  const line=o=>enc.encode(JSON.stringify(o)+'\n');
  const body=new ReadableStream({async pull(ctrl){
    try{
      const c=await caches.open(PIN);
      if(need===null){
        need=[];
        for(let i=0;i<total;i++){if(await c.match('https://cache.local/'+id+'/'+i))done++;else need.push(i)}
        await serial(async()=>{const x=await pinLoad(c);x[id]=Object.assign({},x[id],meta,{total,done,ok:0,t:Date.now()});await pinSave(c,x)});
        ctrl.enqueue(line({d:done,n:total}));return;
      }
      if(!need.length){
        await serial(async()=>{const x=await pinLoad(c);if(x[id]){x[id].done=total;x[id].ok=1;x[id].t=Date.now()}await pinSave(c,x)});
        ctrl.enqueue(line({ok:1,d:total,n:total}));ctrl.close();return;
      }
      const batch=need.splice(0,3),bs=await Promise.all(batch.map(i=>netChunk(id,i,tok,size)));
      for(let k=0;k<batch.length;k++)await c.put('https://cache.local/'+id+'/'+batch[k],new Response(bs[k],{headers:{'Content-Length':String(bs[k].length)}}));
      done+=batch.length;
      await serial(async()=>{const x=await pinLoad(c);if(x[id]){x[id].done=done;x[id].t=Date.now()}await pinSave(c,x)});
      ctrl.enqueue(line({d:done,n:total}));
    }catch(e){try{ctrl.enqueue(line({err:String(e.message||e)}))}catch(_){}ctrl.close()}
  }});
  return new Response(body,{status:200,headers:{'Content-Type':'application/x-ndjson','Cache-Control':'no-store'}});
}
