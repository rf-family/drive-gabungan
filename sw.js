// Service Worker: (1) streaming video Drive dengan header Authorization + Range, (2) cache cangkang aplikasi
const CACHE='dg-v5',SHELL=['./','index.html','manifest.webmanifest','icon-192.png','icon-512.png'];
self.addEventListener('install',e=>{
  e.waitUntil(caches.open(CACHE).then(c=>c.addAll(SHELL)).catch(()=>{}).then(()=>self.skipWaiting()));
});
self.addEventListener('activate',e=>{
  e.waitUntil(caches.keys().then(ks=>Promise.all(ks.filter(k=>k!==CACHE).map(k=>caches.delete(k)))).then(()=>self.clients.claim()));
});
self.addEventListener('fetch',e=>{
  const u=new URL(e.request.url);
  if(u.origin!==location.origin)return;
  const m=u.pathname.match(/\/_stream\/([^/]+)$/);
  if(m){e.respondWith(stream(e.request,u,m[1]));return}
  const d=u.pathname.match(/\/_dl\/([^/]+)$/);
  if(d){e.respondWith(download(u,d[1]));return}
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
  const res=await fetch('https://www.googleapis.com/drive/v3/files/'+id+'?alt=media',{headers:{Authorization:'Bearer '+tok,Range:'bytes='+start+'-'+end}});
  if(res.status!==206&&res.status!==200)return new Response('Drive HTTP '+res.status,{status:res.status});
  return new Response(res.body,{status:206,headers:{'Content-Type':type,'Content-Length':String(end-start+1),'Content-Range':'bytes '+start+'-'+end+'/'+size,'Accept-Ranges':'bytes'}});
}
async function download(u,id){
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
