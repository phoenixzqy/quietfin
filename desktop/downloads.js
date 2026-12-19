const {shell}=require('electron')
const {randomUUID}=require('node:crypto')
const fs=require('node:fs')
const path=require('node:path')

function manageDownloads(session,window,personal,save,notice){
  const active=new Map(),pending=[]
  function publish(){
    if(window.isDestroyed())return
    const profile=personal()
    if(profile&&pending.length){
      profile.downloads=[...pending.splice(0),...(profile.downloads||[])].slice(0,100)
      save()
    }
    const live=profile?Array.from(active.values(),transfer=>transfer.record).reverse():[]
    const total=live.reduce((sum,entry)=>sum+entry.total,0)
    const received=live.reduce((sum,entry)=>sum+entry.received,0)
    const progress=!live.length?-1:live.some(entry=>!entry.total)?2:Math.min(1,received/total)
    window.setProgressBar(progress,{mode:live.length&&live.every(entry=>entry.state==='paused')?'paused':progress===2?'indeterminate':progress<0?'none':'normal'})
    window.webContents.send('downloads',{entries:[...live,...(profile?.downloads||[])],progress,count:live.length})
  }
  session.on('will-download',(event,item)=>{
    if(!personal()){event.preventDefault();return}
    const record={id:randomUUID(),name:item.getFilename(),started:Date.now(),active:true}
    active.set(record.id,{record,item})
    function update(state){
      record.received=item.getReceivedBytes()
      record.total=Math.max(0,item.getTotalBytes())
      record.state=item.isPaused()?'paused':state
      record.resumable=item.canResume()
      publish()
    }
    item.on('updated',(_,state)=>update(state))
    item.once('done',(_,state)=>{
      active.delete(record.id)
      record.active=false;record.state=state;record.received=item.getReceivedBytes()
      if(state==='completed'){
        record.path=item.getSavePath();record.name=path.basename(record.path)
      }
      pending.unshift(record);pending.length=Math.min(100,pending.length)
      publish()
      if(personal()&&state==='completed')notice('Download complete. Open Downloads to show the file.')
    })
    update('progressing')
  })
  function command({id,operation}){
    const profile=personal()
    if(!profile)return
    const transfer=active.get(id)
    if(transfer){
      const {item,record}=transfer
      if(operation==='cancel')return item.cancel()
      if(operation==='pause'&&!item.isPaused())item.pause()
      if(operation==='resume'&&(item.isPaused()||item.canResume()))item.resume()
      record.state=item.isPaused()?'paused':'progressing'
    }else if(operation==='clear'||operation==='remove'){
      profile.downloads=operation==='clear'?[]:(profile.downloads||[]).filter(entry=>entry.id!==id)
      save()
    }else if(operation==='show'){
      const file=profile.downloads?.find(entry=>entry.id===id&&entry.state==='completed')?.path
      if(file&&fs.existsSync(file))shell.showItemInFolder(file)
      else notice('File not found. It may have been moved or deleted.')
    }
    publish()
  }
  return {publish,command}
}
module.exports=manageDownloads
