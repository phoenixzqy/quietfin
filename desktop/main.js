const {app,BrowserWindow,WebContentsView,ipcMain,session,Menu,powerMonitor,nativeImage} = require('electron')
const fs = require('node:fs')
const path = require('node:path')
const {web,destination,derive,seal,open} = require('./core')
const video = fs.readFileSync(path.join(__dirname,'../shared/video.js'),'utf8')
app.enableSandbox()
app.commandLine.appendSwitch('disable-background-networking')
app.commandLine.appendSwitch('disable-component-update')
if(!app.requestSingleInstanceLock()) app.quit()
let win, profile, secret, file, panel, guest, fullscreen=false
const tabs=[]
const current=()=>tabs[profile.index]
const read=()=>JSON.parse(fs.readFileSync(file,'utf8'))
function gate(){
  if(!fs.existsSync(file))return 'setup'
  const record=read()
  return !record.salt?'setup':record.pin?'pin':'migrate'
}
function save(){
  if(!profile||guest) return
  profile.urls=tabs.map(tab=>tab.url)
  const retained=new Set([...profile.urls,...profile.bookmarks,...profile.history])
  for(const url of Object.keys(profile.details||{}))if(!retained.has(url))delete profile.details[url]
  fs.writeFileSync(file+'.tmp',JSON.stringify({...JSON.parse(seal(profile,secret)),pin:true,hint:secret.hint}),{mode:0o600})
  fs.renameSync(file+'.tmp',file)
}
function layout(){
  if(!profile || win.isDestroyed()) return
  const [width,height]=win.getContentSize()
  const top=fullscreen?0:96
  for(const tab of tabs){
    tab.view.setVisible(tab===current() && !!tab.url && !panel)
    tab.view.setBounds({x:0,y:top,width,height:Math.max(1,height-top)})
  }
}
function render(message=''){
  if(win.isDestroyed())return
  layout()
  if(!profile){
    const mode=gate()
    const hint=mode==='pin'?read().hint:null
    win.webContents.send('state',{locked:true,gate:mode,message,hint:typeof hint==='string'&&/^\d{2}$/.test(hint)?hint:null})
    return
  }
  win.webContents.send('state',{...profile,panel,message,guest:!!guest,titles:tabs.map(tab=>tab.view.webContents.getTitle()||tab.url||'New tab'),url:current()?.url})
}
function navigate(tab,url){
  if(!web(url))return
  tab.url=url
  tab.view.webContents.loadURL(url).catch(error=>{
    if(profile && tab===current() && error.code!=='ERR_ABORTED')render('Page could not load. Check the address or connection.')
  })
}
function create(url='',restoring=false){
  const view=new WebContentsView({webPreferences:{partition:guest?.partition||'persist:sites',sandbox:true,contextIsolation:true,nodeIntegration:false,webSecurity:true,devTools:!guest}})
  const tab={view,url,restoring:restoring&&!!url}
  tabs.push(tab)
  win.contentView.addChildView(view)
  view.setVisible(false)
  const page=view.webContents
  page.setWindowOpenHandler(({url})=>{
    if(profile && tab===current() && web(url))action(guest?'go':'new',url)
    return {action:'deny'}
  })
  for(const event of ['will-navigate','will-redirect'])page.on(event,(event,url)=>{if(!web(url))event.preventDefault()})
  function visited(event,url,main=true){
    if(!main || !profile || !tabs.includes(tab) || !web(url))return
    tab.url=url
    if(guest)return render()
    if(tab.restoring){tab.restoring=false;save();render();return}
    profile.details??={}
    profile.details[url]={...profile.details[url],visited:Date.now()}
    profile.history=[url,...profile.history.filter(item=>item!==url)].slice(0,500)
    save();render()
  }
  page.on('did-navigate',(event,url)=>visited(event,url))
  page.on('did-stop-loading',()=>{tab.restoring=false})
  page.on('did-navigate-in-page',visited)
  function metadata(url,fields){
    if(guest||!profile||!tabs.includes(tab)||tab.url!==url||!web(url))return
    profile.details??={}
    profile.details[url]={...profile.details[url],...fields}
    save();render()
  }
  page.on('page-title-updated',(_,title)=>metadata(page.getURL(),{title:title.slice(0,240)}))
  page.on('page-favicon-updated',async(_,icons)=>{
    if(guest||!tabs.includes(tab))return
    const url=page.getURL()
    if(!web(url))return
    const icon=icons.find(item=>web(item)&&new URL(item).origin===new URL(url).origin)
    if(!icon)return
    try{
      const encoded=await page.executeJavaScriptInIsolatedWorld(1002,[{code:`(async()=>{
        const response=await fetch(${JSON.stringify(icon)},{mode:'same-origin',redirect:'error',cache:'force-cache',referrerPolicy:'no-referrer'})
        if(!response.ok||!response.headers.get('content-type')?.startsWith('image/'))return
        const blob=await response.blob();if(blob.size>262144)return
        const bitmap=await createImageBitmap(blob,{resizeWidth:24,resizeHeight:24})
        const canvas=document.createElement('canvas');canvas.width=canvas.height=24
        canvas.getContext('2d').drawImage(bitmap,0,0);return canvas.toDataURL()
      })()`}])
      if(!encoded)return
      const image=nativeImage.createFromDataURL(encoded)
      if(!image.isEmpty())metadata(url,{icon:image.resize({width:24,height:24}).toDataURL()})
    }catch{return}
  })
  page.on('enter-html-full-screen',()=>{
    if(profile && current()===tab){fullscreen=true;layout();page.executeJavaScriptInIsolatedWorld(1001,[{code:video}]).catch(()=>{})}
  })
  page.on('leave-html-full-screen',()=>{fullscreen=false;layout()})
  if(!guest)page.on('context-menu',(_,params)=>{
    if(inspectableTab()!==tab)return
    Menu.buildFromTemplate([{label:'Inspect element',click:()=>{
      if(inspectableTab()===tab){
        page.openDevTools({mode:'right'})
        page.inspectElement(params.x,params.y)
      }
    }}]).popup({window:win})
  })
  page.on('before-input-event',shortcut)
  if(url)navigate(tab,url)
}
function dispose(tab){
  win.contentView.removeChildView(tab.view)
  tab.view.webContents.close()
}
function lock(){
  if(!profile)return
  save();secret?.key.fill(0);secret=profile=panel=null
  fullscreen=false;win.setFullScreen(false)
  tabs.splice(0).forEach(dispose)
  if(guest){guest.sites.clearStorageData();guest.sites.closeAllConnections();guest=null}
  render()
}
function restore({pin,previous,confirm,allowHint}){
  const mode=gate()
  if(!/^\d{6,12}$/.test(pin)||(mode!=='pin'&&pin!==confirm))return render(mode==='pin'?'Incorrect PIN.':'Use 6–12 matching digits.')
  const record=fs.existsSync(file)?read():{data:{index:0,urls:[''],bookmarks:[],history:[]}}
  const key=record.salt?derive(mode==='migrate'?previous:pin,record.salt):null
  try{profile=open(record,key)}catch{return render('Incorrect PIN or previous password.')}
  secret=mode==='pin'?key:derive(pin)
  if(allowHint===true)secret.hint=pin[0]+pin.at(-1)
  profile.urls.forEach(url=>create(url,true));save();render()
}
function action(name,value){
  if(!profile){
    if(name==='unlock')restore(value)
    if(name==='guest'){
      const partition='guest-'+require('node:crypto').randomUUID()
      const sites=session.fromPartition(partition,{cache:false})
      sites.on('will-download',event=>event.preventDefault())
      sites.setPermissionRequestHandler((page,permission,callback)=>callback(false))
      sites.setPermissionCheckHandler(()=>false)
      guest={partition,sites};profile={index:0,urls:[],bookmarks:[],history:[]};create();render()
    }
    return
  }
  if(guest&&!['go','lock','back','next','reload'].includes(name))return
  const tab=current(),page=tab.view.webContents,nav=page.navigationHistory
  const previousPanel=panel
  panel=null
  switch(name){
    case 'new':create(value||'');profile.index=tabs.length-1;break
    case 'close':{
      const target=value??profile.index
      if(!tabs[target])return
      dispose(tabs.splice(target,1)[0]);if(!tabs.length)create()
      profile.index=Math.min(profile.index-Number(target<profile.index),tabs.length-1)
      if(previousPanel==='tabs')panel='tabs'
      break
    }
    case 'select':if(tabs[value])profile.index=value;break
    case 'go':tab.restoring=false;navigate(tab,destination(value));break
    case 'back':if(nav.canGoBack())nav.goBack();break
    case 'next':if(nav.canGoForward())nav.goForward();break
    case 'reload':if(tab.url)page.reload();break
    case 'star':
      if(tab.url){
        if(profile.bookmarks.includes(tab.url)){
          profile.bookmarks=profile.bookmarks.filter(item=>item!==tab.url)
          if(profile.details?.[tab.url])delete profile.details[tab.url].label
        }else profile.bookmarks.unshift(tab.url)
      }
      break
    case 'bookmarks':case 'history':case 'export':case 'tabs':panel=name;break
    case 'rename':
      if(profile.bookmarks.includes(value.url)){
        profile.details??={};profile.details[value.url]={...profile.details[value.url],label:value.label.trim().slice(0,160)}
      }
      panel='bookmarks';break
    case 'remove':{
      const key=value.key==='history'?'history':'bookmarks'
      profile[key]=profile[key].filter(url=>url!==value.url);panel=key
      if(key==='history'&&profile.details?.[value.url])delete profile.details[value.url].visited
      if(key==='bookmarks'&&profile.details?.[value.url])delete profile.details[value.url].label
      break
    }
    case 'clear':
      if(previousPanel!=='history'){panel=previousPanel;return}
      profile.history=[]
      for(const entry of Object.values(profile.details||{}))delete entry.visited
      panel='history';break
    case 'lock':return lock()
  }
  save();render()
}
function inspectableTab(){
  if(!profile||guest||panel)return
  const tab=current()
  if(tab?.url)return tab
}
function shortcut(event,input){
  if(input.type==='keyDown'&&((input.key==='F12'&&!input.control&&!input.meta&&!input.alt&&!input.shift)||
    (input.key.toLowerCase()==='i'&&(process.platform==='darwin'?input.meta&&input.alt:input.control&&input.shift)))){
    const tab=inspectableTab()
    if(!tab)return
    event.preventDefault()
    if(input.isAutoRepeat)return
    const page=tab.view.webContents
    if(page.isDevToolsOpened())page.closeDevTools()
    else page.openDevTools({mode:'right'})
    return
  }
  if(guest&&(input.control||input.meta)&&['s','p','d'].includes(input.key.toLowerCase())){event.preventDefault();return}
  if(!profile||input.type!=='keyDown'||!(input.control||input.meta))return
  const name={l:'focus',t:'new',w:'close',r:'reload',d:'star',h:'history'}[input.key.toLowerCase()]
  if(!name)return
  event.preventDefault()
  if(name==='focus'){win.webContents.focus();win.webContents.send('focus')}else action(name)
}
app.whenReady().then(()=>{
  file=path.join(app.getPath('userData'),'library.json')
  const sites=session.fromPartition('persist:sites')
  sites.setPermissionRequestHandler((page,permission,callback)=>callback(permission==='fullscreen'))
  sites.setPermissionCheckHandler((page,permission)=>permission==='fullscreen')
  Menu.setApplicationMenu(process.platform==='darwin'?Menu.buildFromTemplate([{role:'appMenu'},{role:'editMenu'}]):null)
  win=new BrowserWindow({width:1180,height:820,minWidth:740,minHeight:400,title:'Quietfin',icon:path.join(__dirname,'../assets/fin.png'),webPreferences:{preload:path.join(__dirname,'preload.js'),sandbox:true,contextIsolation:true,devTools:false}})
  win.webContents.on('will-navigate',event=>event.preventDefault())
  win.webContents.setWindowOpenHandler(()=>({action:'deny'}))
  win.webContents.on('before-input-event',shortcut)
  ipcMain.on('action',(event,...args)=>{if(event.senderFrame===win.webContents.mainFrame)action(...args)})
  win.on('resize',layout)
  win.on('blur',lock)
  win.on('minimize',lock)
  powerMonitor.on('lock-screen',lock)
  win.on('close',lock)
  win.on('closed',()=>app.quit())
  win.loadFile(path.join(__dirname,'index.html')).then(()=>render())
})
