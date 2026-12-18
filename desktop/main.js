const {app,BrowserWindow,WebContentsView,ipcMain,session,Menu,powerMonitor} = require('electron')
const fs = require('node:fs')
const path = require('node:path')
const {web,destination,derive,seal,open} = require('./core')
const video = fs.readFileSync(path.join(__dirname,'../shared/video.js'),'utf8')
app.enableSandbox()
app.commandLine.appendSwitch('disable-background-networking')
app.commandLine.appendSwitch('disable-component-update')
if(!app.requestSingleInstanceLock()) app.quit()
let win, profile, secret, file, panel, timer, fullscreen=false
const tabs=[]
const current=()=>tabs[profile.index]
const read=()=>JSON.parse(fs.readFileSync(file,'utf8'))
function save(){
  if(!profile) return
  profile.urls=tabs.map(tab=>tab.url)
  fs.writeFileSync(file+'.tmp',seal(profile,secret),{mode:0o600})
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
  win.webContents.send('state',profile?{...profile,panel,message,protected:!!secret,titles:tabs.map(tab=>tab.view.webContents.getTitle()||tab.url||'New tab'),url:current()?.url}:{locked:true,message})
}
function navigate(tab,url){
  if(!web(url))return
  tab.url=url
  tab.view.webContents.loadURL(url).catch(error=>{
    if(profile && tab===current() && error.code!=='ERR_ABORTED')render('Page could not load. Check the address or connection.')
  })
}
function create(url=''){
  const view=new WebContentsView({webPreferences:{partition:'persist:sites',sandbox:true,contextIsolation:true,nodeIntegration:false,webSecurity:true}})
  const tab={view,url}
  tabs.push(tab)
  win.contentView.addChildView(view)
  view.setVisible(false)
  const page=view.webContents
  page.setWindowOpenHandler(({url})=>{
    if(profile && tab===current() && web(url))action('new',url)
    return {action:'deny'}
  })
  for(const event of ['will-navigate','will-redirect'])page.on(event,(event,url)=>{if(!web(url))event.preventDefault()})
  function visited(event,url,main=true){
    if(!main || !profile || !web(url))return
    tab.url=url
    profile.history=[url,...profile.history.filter(item=>item!==url)].slice(0,500)
    save();render()
  }
  page.on('did-navigate',(event,url)=>visited(event,url))
  page.on('did-navigate-in-page',visited)
  page.on('page-title-updated',()=>render())
  page.on('enter-html-full-screen',()=>{
    if(profile && current()===tab){fullscreen=true;layout();page.executeJavaScriptInIsolatedWorld(1001,[{code:video}]).catch(()=>{})}
  })
  page.on('leave-html-full-screen',()=>{fullscreen=false;layout()})
  page.on('before-input-event',shortcut)
  if(url)navigate(tab,url)
}
function dispose(tab){
  win.contentView.removeChildView(tab.view)
  tab.view.webContents.close()
}
function lock(){
  if(!profile||!secret)return
  save();secret.key.fill(0);secret=profile=panel=null
  fullscreen=false;win.setFullScreen(false)
  tabs.splice(0).forEach(dispose);render()
}
function restore(password){
  const record=read()
  const key=record.salt?derive(password,record.salt):null
  try{profile=open(record,key)}catch{return render('Wrong password or damaged profile.')}
  secret=key
  profile.urls.forEach(create);render()
}
function action(name,value){
  if(!profile){if(name==='unlock')restore(value);return}
  const tab=current(),page=tab.view.webContents,nav=page.navigationHistory
  panel=null
  switch(name){
    case 'new':create(value||'');profile.index=tabs.length-1;break
    case 'close':dispose(tabs.splice(profile.index,1)[0]);if(!tabs.length)create();profile.index=Math.min(profile.index,tabs.length-1);break
    case 'select':if(tabs[value])profile.index=value;break
    case 'go':navigate(tab,destination(value));break
    case 'back':if(nav.canGoBack())nav.goBack();break
    case 'next':if(nav.canGoForward())nav.goForward();break
    case 'reload':if(tab.url)page.reload();break
    case 'star':if(tab.url)profile.bookmarks=profile.bookmarks.includes(tab.url)?profile.bookmarks.filter(item=>item!==tab.url):[tab.url,...profile.bookmarks];break
    case 'bookmarks':case 'history':case 'password':panel=name;break
    case 'clear':profile.history=[];break
    case 'protect':if(!secret && value.length>=8){secret=derive(value);lock();return}break
    case 'lock':return lock()
  }
  save();render()
}
function shortcut(event,input){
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
  win=new BrowserWindow({width:1180,height:820,minWidth:740,minHeight:400,title:'Quietfin',icon:path.join(__dirname,'../assets/fin.png'),webPreferences:{preload:path.join(__dirname,'preload.js'),sandbox:true,contextIsolation:true}})
  win.webContents.on('will-navigate',event=>event.preventDefault())
  win.webContents.setWindowOpenHandler(()=>({action:'deny'}))
  win.webContents.on('before-input-event',shortcut)
  ipcMain.on('action',(event,...args)=>{if(event.senderFrame===win.webContents.mainFrame)action(...args)})
  win.on('resize',layout)
  win.on('blur',()=>{clearTimeout(timer);timer=setTimeout(lock,60000)})
  win.on('focus',()=>clearTimeout(timer))
  powerMonitor.on('lock-screen',lock)
  win.on('close',()=>{clearTimeout(timer);save();profile=null;tabs.splice(0).forEach(dispose)})
  win.on('closed',()=>app.quit())
  win.loadFile(path.join(__dirname,'index.html')).then(()=>{
    if(!fs.existsSync(file)){profile={index:0,bookmarks:[],history:[]};create();save();render()}
    else if(read().salt)render()
    else restore('')
  })
})
