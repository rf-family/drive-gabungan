// Service Worker: streaming video Google Drive dengan header Authorization + dukungan Range
self.addEventListener('install',()=>self.skipWaiting());
self.addEventListener('activate',e=>e.waitUntil(self.clients.claim()));
self.addEventListener('fetch',e=>{
  const u=new URL(e.request.url);
  const m=u.pathname.match(/\/_stream\/([^/]+)$/);
  if(u.origin!==location.origin||!m)return;
  e.respondWith((async()=>{
    const id=m[1],tok=u.searchParams.get('t'),size=+u.searchParams.get('s')||0,type=u.searchParams.get('m')||'video/mp4';
    if(!tok||!size)return new Response('Parameter kurang',{status:400});
    let start=0,end=size-1;
    const rg=e.request.headers.get('range'),mm=rg&&/bytes=(\d*)-(\d*)/.exec(rg);
    if(mm){
      if(mm[1]!==''){start=+mm[1];if(mm[2]!=='')end=Math.min(+mm[2],size-1)}
      else if(mm[2]!==''){start=Math.max(0,size-(+mm[2]))}
    }
    if(start>=size)return new Response('',{status:416,headers:{'Content-Range':'bytes */'+size}});
    end=Math.min(end,start+16*1024*1024-1);
    const res=await fetch('https://www.googleapis.com/drive/v3/files/'+id+'?alt=media',{headers:{Authorization:'Bearer '+tok,Range:'bytes='+start+'-'+end}});
    if(res.status!==206&&res.status!==200)return new Response('Drive HTTP '+res.status,{status:res.status});
    return new Response(res.body,{status:206,headers:{'Content-Type':type,'Content-Length':String(end-start+1),'Content-Range':'bytes '+start+'-'+end+'/'+size,'Accept-Ranges':'bytes'}});
  })());
});
