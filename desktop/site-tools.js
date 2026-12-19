function siteWindow(pageUrl){
  if(!URL.canParse(pageUrl))return null
  const page=new URL(pageUrl)
  const local=page.protocol==='http:'&&['localhost','127.0.0.1','[::1]'].includes(page.hostname)
  if((page.protocol!=='https:'&&!local)||page.username||page.password)return null
  page.search='';page.hash=''
  return {name:page.hostname,start:page.href,scope:'/',id:page.href}
}
function webApp(pageUrl,descriptor){
  if(!descriptor)return null
  try{
    const page=new URL(pageUrl), manifest=new URL(descriptor.url)
    if(!siteWindow(pageUrl)||!siteWindow(manifest.href))return null
    const {name,short_name:shortName,start_url:startUrl,scope:scopeUrl,id:appId}=descriptor.manifest
    const title=[name,shortName].find(value=>typeof value==='string'&&value.trim())?.replace(/[\u0000-\u001f\u202a-\u202e\u2066-\u2069]/g,'').trim().slice(0,100)
    if(!title)return null
    const start=typeof startUrl==='string'&&startUrl?new URL(startUrl,manifest):page
    if(start.protocol!==page.protocol||start.origin!==page.origin||start.username||start.password)return null
    const defaultScope=new URL('.',start)
    const candidate=typeof scopeUrl==='string'?new URL(scopeUrl,manifest):defaultScope
    const scope=candidate.origin===page.origin&&start.pathname.startsWith(candidate.pathname)?candidate:defaultScope
    const id=typeof appId==='string'?new URL(appId,start.origin):new URL(start)
    id.hash=''
    return {name:title,start:start.href,scope:scope.pathname,id:id.origin===start.origin&&siteWindow(id.href)?id.href:start.href}
  }catch{return null}
}
async function readManifest(){
  const link=document.querySelector('link[rel~="manifest" i][href]')
  if(!link)return null
  const url=new URL(link.href)
  if((url.protocol!=='https:'&&url.origin!==location.origin)||url.username||url.password)return null
  const response=await fetch(url,{mode:'cors',credentials:'same-origin',signal:AbortSignal.timeout(6000)})
  if(!response.ok||!response.body)return null
  const reader=response.body.getReader(),decoder=new TextDecoder()
  let text='', bytes=0
  for(;;){
    const {value,done}=await reader.read()
    if(done)break
    bytes+=value.byteLength
    if(bytes>65536){await reader.cancel();return null}
    text+=decoder.decode(value,{stream:true})
  }
  const {name,short_name,start_url,scope,id}=JSON.parse(text+decoder.decode())
  const manifest={}
  for(const [key,value] of Object.entries({name,short_name,start_url,scope,id}))if(typeof value==='string')manifest[key]=value
  return {url:response.url,manifest}
}
async function pictureInPicture(){
  if(!document.pictureInPictureEnabled)return 'This page or its player does not allow picture-in-picture.'
  if(document.pictureInPictureElement){await document.exitPictureInPicture();return ''}
  const size=video=>{const box=video.getBoundingClientRect();return box.width*box.height}
  const videos=[...document.querySelectorAll('video')].filter(video=>video.readyState>0&&video.videoWidth>0&&!video.disablePictureInPicture&&size(video)>0)
  videos.sort((first,second)=>Number(first.paused)-Number(second.paused)||size(second)-size(first))
  if(!videos.length)return 'No compatible video found. Start playback and try again.'
  await videos[0].requestPictureInPicture()
  return ''
}
module.exports={webApp,siteWindow,readManifest,pictureInPicture}
