const {app,BrowserWindow,WebContentsView,ipcMain,session,Menu,powerMonitor,nativeImage,dialog,clipboard,nativeTheme,safeStorage} = require('electron')
const autofill=require('./autofill')
const fs = require('node:fs')
const path = require('node:path')
const {web,destination,engines,derive,seal,open} = require('./core')
const configureNetwork=require('./network')
const visitedSites=require('./suggestions')
let dropdown,savedPanel,results=[],highlight=-1
const windows=process.platform==='win32'
const darkChrome=()=>profile?.theme==='Dark'||(!profile?.theme||profile.theme==='System')&&nativeTheme.shouldUseDarkColors
function caption(){
  const vertical=!!profile?.vertical,dark=darkChrome()
  return {color:dark?(vertical?'#071b46':'#020929'):(vertical?'#f3f5ff':'#e3e9ff'),symbolColor:dark?'#f8f8ff':'#102049',height:vertical?44:40}
}
let lastCaption=''
function syncCaption(){
  if(!windows||!win||win.isDestroyed())return
  const next=caption()
  if(lastCaption===next.color)return
  win.setTitleBarOverlay(next);lastCaption=next.color
}
function hideSaved(){
  if(!savedPanel?.getVisible())return
  savedPanel.setVisible(false)
  savedPanel.webContents.send('saved-list',null)
  win.webContents.send('saved-state',false)
}
function toggleSaved(anchor){
  if(!profile||guest||fullscreen)return
  if(savedPanel.getVisible())return hideSaved()
  dismissSites()
  const [width,height]=win.getContentSize(),top=profile.vertical?44:84
  const right=Number.isFinite(anchor)?Math.round(anchor):width-8
  savedPanel.setBounds({x:Math.max(0,Math.min(width-368,right-360)),y:top,width:360,height:Math.min(height-top-8,480,124+Math.max(1,profile.bookmarks.length)*52)})
  const entries=profile.bookmarks.filter(web).map(url=>({url,folder:profile.details?.[url]?.folder||'',title:profile.details?.[url]?.label||profile.details?.[url]?.title||new URL(url).host}))
  savedPanel.setVisible(true);savedPanel.webContents.focus()
  savedPanel.webContents.send('saved-list',entries,darkChrome(),profile.folders||[]);win.webContents.send('saved-state',true)
}
function dismissSites(){
  if(!results.length)return
  results=[];highlight=-1
  dropdown.setVisible(false);dropdown.webContents.send('matches',[],highlight,false)
  win.webContents.send('site-selection',false,'')
}
function suggestSites({input,left,top,width,dark,step}){
  if(!profile||guest||fullscreen||!win.isFocused())return dismissSites()
  const [windowWidth,windowHeight]=win.getContentSize()
  const limit=Math.min(6,Math.floor((windowHeight-top)/48))
  const matches=visitedSites(profile.history,profile.details,input).slice(0,Math.max(0,limit))
  const iconFor=siteIcons(profile)
  for(const match of matches)match.icon=iconFor(match.url)
  if(!matches.length)return dismissSites()
  results=matches
  highlight=step?(highlight+step+results.length+1)%(results.length+1):-1
  if(highlight===results.length)highlight=-1
  dropdown.setBounds({x:left,y:top,width:Math.min(width,windowWidth-left),height:results.length*48})
  dropdown.webContents.send('matches',results,highlight,dark)
  dropdown.setVisible(true)
  win.webContents.send('site-selection',true,results[highlight]?.url||'',input,step)
}
function siteIcons({details={},history=[]}){
  const origins=new Map()
  for(const url of new Set([...history,...Object.keys(details)])){
    const icon=details[url]?.icon
    if(!icon?.startsWith('data:image/png;base64,')||!web(url))continue
    const {origin}=new URL(url)
    if(!origins.has(origin))origins.set(origin,icon)
  }
  return url=>details[url]?.icon||(web(url)?origins.get(new URL(url).origin):undefined)
}
function chooseSite(url){
  if(!profile||guest||!results.some(entry=>entry.url===url)||!profile.history.includes(url))return
  dismissSites();action('go',url);current().view.webContents.focus()
}
const {webApp,siteWindow,readManifest,pictureInPicture} = require('./site-tools')
const video = fs.readFileSync(path.join(__dirname,'../shared/video.js'),'utf8')
app.enableSandbox()
app.commandLine.appendSwitch('disable-background-networking')
app.commandLine.appendSwitch('disable-component-update')
if(!app.requestSingleInstanceLock()) app.quit()
let win, profile, secret, file, guest, fullscreen=false
const internalPages={settings:'Settings',vault:'Passwords and autofill',tabs:'All tabs',bookmarks:'Saved',history:'History',downloads:'Downloads',apps:'Installed web apps',export:'Export bookmarks'}
let downloads
const tabs=[]
const closedTabs=[]
const icons={}
const separator={type:'separator'}
const item=(icon,label,click,enabled=true)=>({icon:icons[icon],label,click,enabled})
const panes=require('./panes')
const shown=[]
let split=null
let groupOptions={}
const groupOrder=()=>panes.groups(split??0)
let sidebar,sidebarPreview=false
const railWidth=48,sidebarWidth=224,toolbarHeight=44
function layoutSidebar(){
  const visible=!!profile?.vertical&&!fullscreen&&!guest
  if(!visible)sidebarPreview=false
  if(visible){
    const width=profile.sidebarPinned===false&&!sidebarPreview?railWidth:sidebarWidth
    sidebar.setBounds({x:0,y:toolbarHeight,width,height:Math.max(1,win.getContentSize()[1]-toolbarHeight)})
  }
  if(sidebar.getVisible()!==visible)sidebar.setVisible(visible)
}
const appWindows=new Map()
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
  profile.tabOptions=tabs.map(tab=>({internal:tab.internal,pinned:!!tab.pinned,muted:tab.view.webContents.isAudioMuted()}))
  profile.split=split?{tree:split,options:groupOptions,groups:tabs.map(tab=>tab.group),selected:shown.map(tab=>tabs.indexOf(tab))}:null
  const retained=new Set([...profile.urls,...profile.bookmarks,...profile.history])
  for(const url of Object.keys(profile.details||{}))if(!retained.has(url))delete profile.details[url]
  const record=JSON.parse(seal(profile,secret))
  if(secret){record.pin=true;record.hint=secret.hint}
  fs.writeFileSync(file+'.tmp',JSON.stringify(record),{mode:0o600})
  fs.renameSync(file+'.tmp',file)
}
function workspace(){
  const [fullWidth,height]=win.getContentSize()
  const left=!fullscreen&&profile.vertical?(profile.sidebarPinned===false?railWidth:sidebarWidth):0
  const width=fullWidth-left
  const top=fullscreen?0:profile.vertical?toolbarHeight:84
  return {left,top,width,height:height-top}
}
function layout(){
  if(win.isDestroyed())return
  layoutSidebar()
  if(!profile)return
  const {left,top,width,height}=workspace()
  const geometry=split&&!fullscreen?panes.measure(split,{width,height}):null
  if(geometry)win.webContents.send('pane-layout',geometry)
  for(const tab of tabs){
    tab.view.setVisible((split&&!fullscreen?shown[tab.group]===tab:tab===current()) && (!!tab.url||tab.child))
    const box=geometry?.boxes[tab.group]??{x:0,y:0,width,height}
    const inset=geometry?2:0
    tab.view.setBounds({x:left+box.x+inset,y:top+box.y+inset,width:box.width-2*inset,height:Math.max(1,box.height-2*inset)})
  }
}
function render(message=''){
  if(win.isDestroyed())return
  syncCaption()
  layout()
  if(!profile){
    sidebar.webContents.send('state',{locked:true})
    const mode=gate()
    const hint=mode==='pin'?read().hint:null
    win.webContents.send('state',{locked:true,gate:mode,message,hint:typeof hint==='string'&&/^\d{2}$/.test(hint)?hint:null})
    return
  }
  const candidate=!guest&&siteWindow(current()?.url)
  const tabState={ids:tabs.map(tab=>tab.view.webContents.id),titles:tabs.map(tab=>internalPages[tab.internal]||tab.view.webContents.getTitle()||tab.url||'New tab'),
    index:profile.index,split:split?{...profile.split,order:groupOrder()}:null,tabOptions:profile.tabOptions,vertical:profile.vertical,sidebarPinned:profile.sidebarPinned,theme:profile.theme}
  tabState.tabIcons=profile.urls.map(siteIcons(profile))
  sidebar.webContents.send('state',profile.vertical&&!guest?{...tabState,urls:profile.urls}:{locked:true})
  win.webContents.send('state',{...profile,vault:undefined,...tabState,panel:current()?.internal,message,guest:!!guest,protected:!!secret,engines:Object.keys(engines),
    canInstall:!!candidate,installedName:candidate?installedApp(candidate.start)?.name:null,
    url:current()?.url})
}
function activate(tab){
  hideSaved()
  dismissSites()
  profile.index=tabs.indexOf(tab)
  shown[tab.group]=tab
}
function mergeGroups(){
  split=null;groupOptions={}
  for(const tab of tabs)tab.group=0
  shown.length=1;shown[0]=current()
}
function syncGroups(){
  for(const group of groupOrder()){
    if(!tabs.includes(shown[group])||shown[group].group!==group)shown[group]=tabs.find(tab=>tab.group===group)||null
    if(!shown[group]&&split){split=panes.replace(split,group,null);delete groupOptions[group]}
  }
  if(Number.isInteger(split))mergeGroups()
}
function byId(id){return tabs.find(tab=>tab.view.webContents.id===id)}
function orderTabs(){
  const order=groupOrder()
  tabs.sort((first,second)=>order.indexOf(first.group)-order.indexOf(second.group)||Number(!!second.pinned)-Number(!!first.pinned))
}
function arrange(tab,target,after){
  if(!tab||!target||tab===target)return
  tabs.splice(tabs.indexOf(tab),1)
  tab.group=target.group
  tabs.splice(tabs.indexOf(target)+Number(!!after),0,tab)
  orderTabs()
  activate(tab);syncGroups();save();render()
}
function orientationItem(){
  return item(profile.vertical?'stacked':'vertical',profile.vertical?'Use horizontal tabs':'Use vertical tabs',()=>action('vertical'))
}
function tabMenu(tab){
  if(!tab)return
  const page=tab.view.webContents, muted=page.isAudioMuted()
  const siblings=tabs.filter(other=>other.group===tab.group)
  const others=siblings.filter(other=>other!==tab&&!other.pinned)
  const trailing=others.filter(other=>tabs.indexOf(other)>tabs.indexOf(tab))
  const run=callback=>()=>{if(tabs.includes(tab))callback()}
  const selected=(name,value)=>run(()=>{activate(tab);action(name,value)})
  const divideItem=(icon,label,mode)=>{
    const enabled=!!panes.divide(split??0,tab.group,mode,workspace())
    const reason=groupOrder().length===panes.limit?'four groups maximum':'not enough space'
    return item(icon,enabled?label:`${label} (${reason})`,selected('split',mode),enabled)
  }
  const moves=groupOrder().flatMap(id=>{
    if(id===tab.group)return []
    const target=shown[id]
    const title=internalPages[target.internal]||target.view.webContents.getTitle()||target.url||'New tab'
    const name=groupOptions[id]?.name||`Group ${id+1}`
    return [item('move',`Move to ${name}: ${title.slice(0,36)}`,selected('move-group',id))]
  })
  const insert=url=>run(()=>arrange(create(url,false,tab.group),tab,true))
  const closeMany=list=>run(()=>{for(const other of list.reverse())if(tabs.includes(other))action('close',tabs.indexOf(other))})
  Menu.buildFromTemplate([
    item('add',profile.vertical?'New tab below':'New tab to the right',insert('')),
    item('copy','Duplicate tab',insert(tab.url),!tab.internal),
    item('reload','Refresh',run(()=>page.reload()),!!tab.url),separator,
    divideItem('vertical','Split side by side','side-by-side'),
    divideItem('stacked','Split top and bottom','stacked'),
    ...(split?[...moves,item('merge','Merge groups',selected('merge-groups'))]:[]),
    separator,
    item('pin',tab.pinned?'Unpin tab':'Pin tab',run(()=>{
      tab.pinned=!tab.pinned
      const active=current()
      orderTabs()
      activate(active);save();render()
    })),
    item(muted?'sound':'mute',muted?'Unmute tab':'Mute tab',run(()=>{page.setAudioMuted(!muted);save();render()})),
    item('pip','Picture-in-picture',run(()=>togglePictureInPicture(tab)),!!tab.url),
    item('install',installedApp(tab.url)?'Open web app':'Install web app…',run(()=>{action('select',tabs.indexOf(tab));installApp(tab)}),!!siteWindow(tab.url)),separator,
    item('close','Close tab',run(()=>action('close',tabs.indexOf(tab)))),
    item('tabs','Close other tabs in group',closeMany(others),!!others.length),
    item('move',profile.vertical?'Close tabs below':'Close tabs to the right',closeMany(trailing),!!trailing.length),
    item('undo','Reopen closed tab',selected('reopen'),!!closedTabs.length),separator,orientationItem()
  ]).popup({window:win})
}
function moreMenu(anchor){
  if(!profile||guest)return
  const [width]=win.getContentSize()
  const x=Number.isFinite(anchor)?Math.max(0,Math.min(width-1,Math.round(anchor))):width-36
  Menu.buildFromTemplate([
    item('saved','Saved',()=>action('bookmarks')),item('history','History',()=>action('history')),
    item('install','Downloads',()=>action('downloads')),item('tabs','All tabs',()=>action('tabs')),item('apps','Installed web apps',()=>action('apps')),
    separator,orientationItem(),item('saved','Passwords and autofill',()=>action('vault')),item('settings','Settings',()=>action('settings')),
    item('guest','Browse as guest',()=>action('guest'))
  ]).popup({window:win,x,y:profile.vertical?43:82})
}
async function autofillMenu(tab,frame){
  const owner=profile,blob=owner.vault,page=tab.view.webContents,url=page.getURL(),origin=autofill.originOf(url)
  const valid=()=>profile===owner&&owner.vault===blob&&inspectableTab()===tab&&!page.isDestroyed()&&page.mainFrame===frame&&page.getURL()===url&&!page.isLoadingMainFrame()&&!page.isDevToolsOpened()
  if(!origin||!valid())return
  try{
    const entries=await autofill.read(safeStorage,owner.vault)
    if(!valid())return
    const choices=entries.filter(entry=>entry.kind==='contact'||entry.origin===origin)
    const rows=choices.map(entry=>({label:(entry.kind==='login'?`Login: ${entry.username}`:`Contact: ${entry.name}`).replaceAll('&','&&'),click:async()=>{
      if(!valid())return
      try{
        const data=JSON.stringify(entry)
        const code=`(${autofill.fillForm.toString()})(${JSON.stringify(origin)},${data})`
        const filled=await page.executeJavaScriptInIsolatedWorld(1002,[{code}])
        if(!filled&&valid())notice('Select a matching field in a secure form.')
      }catch{if(valid())notice('Could not fill this form.')}
    }}))
    Menu.buildFromTemplate([{label:`Fill on ${origin}`,enabled:false},...rows,separator,
      {label:'Manage passwords and autofill…',click:()=>{if(valid())action('vault')}}]).popup({window:win})
  }catch{if(valid())notice('Secure storage is unavailable. No data was filled.')}
}
function pageMenu(tab,params){
  if(!profile||!tabs.includes(tab)||!tab.view.getVisible())return
  if(tab!==current()){activate(tab);save();render()}
  const page=tab.view.webContents, nav=page.navigationHistory
  const {linkURL,srcURL,mediaType,editFlags={},isEditable,selectionText}=params
  const entries=[]
  function group(...rows){
    if(entries.length)entries.push(separator)
    entries.push(...rows)
  }
  if(web(linkURL))group(item('tabs','Open link in new tab',()=>action('new',linkURL)),
    item('link','Copy link address',()=>clipboard.writeText(linkURL)))
  if(mediaType==='image')group(item('image','Copy image',()=>page.copyImageAt(params.x,params.y)),
    ...(web(srcURL)?[item('tabs','Open image in new tab',()=>action('new',srcURL)),item('install','Save image as…',()=>page.downloadURL(srcURL))]:[]))
  const frame=params.frame
  if(isEditable&&frame===page.mainFrame&&autofill.originOf(page.getURL()))group(item('saved','Autofill…',()=>autofillMenu(tab,frame)))
  if(isEditable)group(...['undo','cut','copy','paste','selectAll'].map((command,index)=>
    item(['undo','cut','copy','paste','select'][index],['Undo','Cut','Copy','Paste','Select all'][index],()=>page[command](),!!editFlags['can'+command[0].toUpperCase()+command.slice(1)])))
  else if(selectionText)group(item('copy','Copy',()=>page.copy()))
  group(item('back','Back',()=>nav.goBack(),nav.canGoBack()),item('move','Forward',()=>nav.goForward(),nav.canGoForward()),item('reload','Refresh',()=>page.reload()))
  group(item('saved',profile.bookmarks.includes(tab.url)?'Remove bookmark':'Bookmark page',()=>action('star')),
    item('link','Copy page address',()=>clipboard.writeText(tab.url)),
    item('save','Save page as…',async()=>{
      const url=page.getURL()
      const result=await dialog.showSaveDialog(win,{defaultPath:'Page.html',filters:[{name:'HTML only',extensions:['html']}]})
      if(!result.canceled&&inspectableTab()===tab&&page.getURL()===url){
        try{await page.savePage(result.filePath,'HTMLOnly')}catch{notice('Could not save this page.')}
      }
    }),item('print','Print…',()=>page.print()),
    item('screenshot','Copy visible page as image',async()=>{
      try{const image=await page.capturePage();if(tabs.includes(tab))clipboard.writeImage(image)}catch{notice('Could not capture this page.')}
    }))
  group(item('pip','Picture-in-picture',()=>togglePictureInPicture(tab)),item('install',installedApp(tab.url)?'Open web app':'Install web app…',()=>installApp(tab),!!siteWindow(tab.url)))
  group(item('inspect','Inspect element',()=>{page.openDevTools({mode:'right'});page.inspectElement(params.x,params.y)}))
  for(const row of entries){
    if(!row.click)continue
    const callback=row.click
    row.click=()=>{if(inspectableTab()===tab)callback()}
  }
  Menu.buildFromTemplate(entries).popup({window:win})
}
function notice(message){
  if(profile&&!win.isDestroyed())win.webContents.send('notice',message)
}
function installedApp(url){
  const candidate=siteWindow(url)
  if(!candidate)return
  const page=new URL(candidate.start)
  return profile.apps?.filter(entry=>entry.fallback?entry.start===page.href:
    new URL(entry.start).origin===page.origin&&page.pathname.startsWith(entry.scope))
    .sort((first,second)=>second.scope.length-first.scope.length)[0]
}
async function installApp(tab){
  const owner=profile, page=tab?.view.webContents
  if(!page)return
  const url=page.getURL()
  const fallback=siteWindow(url)
  if(!fallback)return notice('Open a secure HTTPS page before installing a web app.')
  const installed=installedApp(url)
  if(installed)return launchApp(installed)
  if(tab.installing)return
  tab.installing=true
  const stillCurrent=()=>profile===owner&&!guest&&current()===tab&&!page.isDestroyed()&&page.getURL()===url
  try{
    const manifest=await page.executeJavaScriptInIsolatedWorld(1003,[{code:`(${readManifest})()`}]).catch(()=>null)
    if(!stillCurrent())return
    const descriptor=webApp(url,manifest)||fallback
    const existing=profile.apps?.find(entry=>entry.id===descriptor.id)
    if(existing)return launchApp(existing)
    if(descriptor===fallback)descriptor.fallback=true
    const explanation=descriptor===fallback?'No usable app manifest. This site will open in a separate Quietfin window without URL query parameters or fragments.':'This adds a web app inside Quietfin, not to your operating system.'
    const {response}=await dialog.showMessageBox(win,{type:'question',message:`Install ${descriptor.name}?`,
      detail:`Source: ${new URL(descriptor.start).origin}\n${explanation}`,
      buttons:['Cancel','Install'],defaultId:0,cancelId:0})
    if(response!==1||!stillCurrent())return
    profile.apps=[...(profile.apps||[]).filter(item=>item.id!==descriptor.id),descriptor]
    save();render()
    page.executeJavaScript(`window.dispatchEvent(new Event('appinstalled'))`).catch(()=>{})
    launchApp(descriptor)
  }catch{if(stillCurrent())notice('Could not install or open this web app. Check Installed web apps.')}
  finally{tab.installing=false}
}
function launchApp(entry){
  if(!entry||!web(entry.start))return
  const existing=appWindows.get(entry.id)
  if(existing&&!existing.isDestroyed()){existing.show();existing.focus();return}
  const origin=new URL(entry.start).origin
  const inScope=url=>web(url)&&new URL(url).origin===origin&&new URL(url).pathname.startsWith(entry.scope)
  const window=new BrowserWindow({width:1000,height:740,title:`Quietfin Web App — ${origin}`,autoHideMenuBar:true,
    webPreferences:{partition:'persist:sites',sandbox:true,contextIsolation:true,nodeIntegration:false,webSecurity:true}})
  window.removeMenu()
  appWindows.set(entry.id,window)
  window.on('closed',()=>appWindows.delete(entry.id))
  window.on('page-title-updated',event=>event.preventDefault())
  window.webContents.setWindowOpenHandler(({url})=>{
    if(web(url))action('new',url)
    return {action:'deny'}
  })
  window.webContents.on('will-navigate',(event,url)=>{
    if(inScope(url))return
    event.preventDefault()
    if(web(url))action('new',url)
  })
  window.webContents.on('will-redirect',(event,url)=>{
    if(!inScope(url))event.preventDefault()
  })
  window.loadURL(entry.start).catch(()=>notice('The installed web app could not load.'))
}
async function togglePictureInPicture(tab){
  const owner=profile, page=tab?.view.webContents
  if(!page)return
  try{
    const message=await page.executeJavaScriptInIsolatedWorld(1003,[{code:`(${pictureInPicture})()`}],true)
    if(profile===owner&&message)notice(message)
  }catch{if(profile===owner)notice('Picture-in-picture is not available on this page.')}
}
function navigate(tab,url){
  if(!web(url))return
  tab.url=url
  tab.view.webContents.loadURL(url).catch(error=>{
    if(profile && tab===current() && error.code!=='ERR_ABORTED')render('Page could not load. Check the address or connection.')
  })
}
function preparePopup(popup,tab){
  if(!profile||guest||!tabs.includes(tab)){popup.destroy();return}
  tab.popups.add(popup)
  popup.on('closed',()=>tab.popups.delete(popup))
  const page=popup.webContents
  page.setWindowOpenHandler(()=>({action:'deny'}))
  for(const event of ['will-navigate','will-redirect'])page.on(event,(event,url)=>{
    if(url!=='about:blank'&&!web(url))event.preventDefault()
  })
  popup.on('page-title-updated',event=>event.preventDefault())
  page.on('did-navigate',(_,url)=>popup.setTitle(web(url)?new URL(url).origin:'Quietfin — site popup'))
}
function sitePreferences(){
  return {partition:guest?.partition||'persist:sites',sandbox:true,contextIsolation:true,nodeIntegration:false,webSecurity:true,devTools:!guest}
}
function create(url='',restoring=false,group=0,webContents=null){
  const view=new WebContentsView(webContents?{webContents}:{webPreferences:sitePreferences()})
  const tab={view,url,group,child:!!webContents,restoring:restoring&&!!url,popups:new Set()}
  tabs.push(tab)
  win.contentView.addChildView(view,win.contentView.children.indexOf(sidebar))
  view.setVisible(false)
  const page=view.webContents
  page.on('focus',()=>{
    dismissSites()
    if(!profile||!split||fullscreen||shown[tab.group]!==tab||tab===current())return
    activate(tab);save();render()
  })
  page.setWindowOpenHandler(({url,disposition})=>{
    if(!profile||tab!==current()||tab.internal)return {action:'deny'}
    if(guest){
      if(web(url))action('go',url)
      return {action:'deny'}
    }
    if(url!=='about:blank'&&!web(url))return {action:'deny'}
    const separate=disposition==='new-window'
    return {action:'allow',outlivesOpener:!separate,overrideBrowserWindowOptions:{webPreferences:sitePreferences()},createWindow:({webContents:child})=>{
      if(separate){
        const popup=new BrowserWindow({webContents:child,parent:win,width:800,height:700,title:'Quietfin — site popup',fullscreenable:false})
        preparePopup(popup,tab)
      }else{
        const opened=create(web(url)?url:'',false,tab.group,child)
        const background=disposition==='background-tab'
        if(!background)activate(opened)
        save();render()
        if(!background)child.focus()
      }
      return child
    }}
  })
  if(webContents)page.once('destroyed',()=>closeTab(tab))
  for(const event of ['will-navigate','will-redirect'])page.on(event,(event,url)=>{if(!web(url))event.preventDefault()})
  function visited(event,url,main=true){
    if(!main || !profile || !tabs.includes(tab) || !web(url))return
    tab.url=url
    if(guest)return render()
    if(tab.restoring){tab.restoring=false;save();render();return}
    profile.details??={}
    const visits=profile.history.includes(url)?(profile.details[url]?.visits||1)+1:1
    profile.details[url]={...profile.details[url],visited:Date.now(),visits}
    if(profile.history.length>=500&&!profile.history.includes(url))delete profile.details[profile.history.at(-1)]?.visits
    profile.history=[url,...profile.history.filter(item=>item!==url)].slice(0,500)
    save();render()
  }
  let iconRequest=0
  page.on('did-navigate',(event,url)=>{iconRequest++;visited(event,url)})
  page.on('did-stop-loading',()=>{tab.restoring=false})
  page.on('did-navigate-in-page',(event,url,main)=>{
    if(main&&!guest&&profile&&tabs.includes(tab)&&web(tab.url)&&web(url)&&new URL(tab.url).origin===new URL(url).origin){
      const icon=profile.details?.[tab.url]?.icon
      if(icon&&!profile.details[url]?.icon)profile.details[url]={...profile.details[url],icon}
    }
    visited(event,url,main)
  })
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
    const origin=new URL(url).origin
    const request=++iconRequest
    const currentDocument=()=>request===iconRequest&&!page.isDestroyed()&&tabs.includes(tab)&&web(tab.url)&&new URL(tab.url).origin===origin&&page.getURL()===tab.url
    for(const icon of [...new Set([...icons,origin+'/favicon.ico'])].slice(0,4)){
      if(!web(icon))continue
      const source=new URL(icon)
      if(source.username||source.password||source.origin!==origin&&(source.protocol!=='https:'||source.port))continue
      if(!currentDocument())return
      try{
        const response=await page.session.fetch(icon,{credentials:'omit',redirect:'error',referrerPolicy:'no-referrer',signal:AbortSignal.timeout(5000)})
        const type=response.headers.get('content-type')?.split(';')[0].trim().toLowerCase()
        if(!response.ok||!response.body||!/^image\/(x-icon|vnd\.microsoft\.icon|ico|png|webp|jpeg|gif|svg\+xml)$/.test(type))continue
        const chunks=[]
        let size=0
        for await(const chunk of response.body){
          size+=chunk.length
          if(size>262144)break
          chunks.push(chunk)
        }
        if(!size||size>262144)continue
        if(!currentDocument())return
        const data=Buffer.concat(chunks).toString('base64')
        const encoded=await page.executeJavaScriptInIsolatedWorld(1002,[{code:`(async()=>{
          const bytes=Uint8Array.from(atob('${data}'),char=>char.charCodeAt(0))
          const image=new Image(),src=URL.createObjectURL(new Blob([bytes],{type:'${type}'}))
          try{
            image.src=src;await image.decode()
            const canvas=document.createElement('canvas');canvas.width=canvas.height=32
            canvas.getContext('2d').drawImage(image,0,0,32,32);return canvas.toDataURL()
          }finally{URL.revokeObjectURL(src)}
        })()`}])
        if(!currentDocument())return
        if(encoded?.startsWith('data:image/png;base64,')){metadata(tab.url,{icon:encoded});return}
      }catch{continue}
    }
  })
  page.on('enter-html-full-screen',()=>{
    if(profile && current()===tab){fullscreen=true;layout();page.executeJavaScriptInIsolatedWorld(1001,[{code:video}]).catch(()=>{})}
  })
  page.on('leave-html-full-screen',()=>{fullscreen=false;layout()})
  if(!guest)page.on('context-menu',(_,params)=>pageMenu(tab,params))
  page.on('before-input-event',shortcut)
  if(url&&!webContents)navigate(tab,url)
  return tab
}
function dispose(tab){
  for(const popup of tab.popups)popup.destroy()
  win.contentView.removeChildView(tab.view)
  const page=tab.view.webContents
  if(page&&!page.isDestroyed())page.close()
}
function closeTab(closing){
  const target=tabs.indexOf(closing)
  if(!profile||target<0)return
  const active=current()
  tabs.splice(target,1)
  if(closing.url){closedTabs.push(closing.url);if(closedTabs.length>20)closedTabs.shift()}
  if(!tabs.length)create()
  activate(closing!==active?active:tabs.slice(target).find(item=>item.group===closing.group)||
    tabs.slice(0,target).findLast(item=>item.group===closing.group)||shown.find(item=>tabs.includes(item))||tabs[0])
  syncGroups();dispose(closing);save();render()
}
function endSession(){
  if(!profile)return
  hideSaved()
  dismissSites()
  save();secret?.key.fill(0);secret=profile=null
  configureNetwork(app,'system')
  downloads.publish()
  fullscreen=false;win.setFullScreen(false)
  tabs.splice(0).forEach(dispose)
  for(const window of appWindows.values())window.destroy()
  shown.length=0;split=null;groupOptions={};sidebarPreview=false
  closedTabs.length=0
  if(guest){guest.sites.clearStorageData();guest.sites.closeAllConnections();guest=null}
}
function lock(){
  if(!secret&&!guest)return
  endSession();start()
}
function start(){
  if(gate()==='setup')restore({})
  else render()
}
function restore({pin,previous,confirm,allowHint}){
  const mode=gate()
  if(mode!=='setup'&&(!/^\d{6,12}$/.test(pin)||(mode!=='pin'&&pin!==confirm)))return render(mode==='pin'?'Incorrect PIN.':'Use 6–12 matching digits.')
  const record=fs.existsSync(file)?read():{data:{index:0,urls:[''],bookmarks:[],history:[]}}
  const key=record.salt?derive(mode==='migrate'?previous:pin,record.salt):null
  try{profile=open(record,key)}catch{return render('Incorrect PIN or previous password.')}
  configureNetwork(app,profile.secureDns)
  secret=mode==='migrate'?derive(pin):key
  if(secret&&allowHint===true)secret.hint=pin[0]+pin.at(-1)
  const saved=profile.split
  split=panes.restore(saved)
  groupOptions=split?saved.options||{}:{}
  const order=groupOrder()
  const urls=profile.urls.length?profile.urls:['']
  const restored=[]
  const isInternal=index=>!urls[index]&&Object.hasOwn(internalPages,profile.tabOptions?.[index]?.internal)
  const keep=isInternal(profile.index)?profile.index:urls.findIndex((_,index)=>isInternal(index))
  urls.forEach((url,index)=>{
    if(isInternal(index)&&index!==keep)return
    const group=saved?.groups?.[index]
    const tab=create(url,true,order.includes(group)?group:order[0])
    restored[index]=tab
    const internal=profile.tabOptions?.[index]?.internal
    if(!url&&Object.hasOwn(internalPages,internal))tab.internal=internal
    tab.pinned=!!profile.tabOptions?.[index]?.pinned
    tab.view.webContents.setAudioMuted(!!profile.tabOptions?.[index]?.muted)
  })
  if(split){
    for(const group of order)shown[group]=restored[saved.selected?.[group]]
  }
  activate(restored[profile.index]||tabs[0]);syncGroups();save();downloads.publish();render()
}
function setProtection({pin,confirm,enable}){
  if(current().internal!=='settings'||enable===!!secret)return
  if(enable){
    if(!/^\d{6,12}$/.test(pin)||pin!==confirm)return render('Enter two matching PINs of 6–12 digits.')
  }else{
    const candidate=derive(pin,secret.salt)
    const matches=candidate.key.equals(secret.key)
    candidate.key.fill(0)
    if(!matches)return render('Incorrect PIN. Protection is still on.')
  }
  const old=secret
  secret=enable?derive(pin):null
  try{save()}catch{
    secret?.key.fill(0);secret=old
    return render('Could not save the change. Protection is unchanged.')
  }
  old?.key.fill(0)
  render(enable?'PIN protection is on.':'PIN protection is off.')
}
function action(name,value){
  if(name==='guest'&&profile&&!guest)endSession()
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
  if(name==='saved-list')return toggleSaved(value)
  if(name==='suggest')return suggestSites(value)
  if(name==='dismiss-sites')return dismissSites()
  if(name==='submit-address'){
    if(results[highlight])return chooseSite(results[highlight].url)
    dismissSites();return action('go',value)
  }
  if(name!=='sidebar-preview')dismissSites()
  const tab=current(),page=tab.view.webContents,nav=page.navigationHistory
  if(Object.hasOwn(internalPages,name)){
    const target=tabs.find(entry=>entry.internal)||create('',false,tab.group)
    target.internal=name
    activate(target);save();render();return
  }
  if(name==='protection')return setProtection(value)
  if(name==='download-control'&&tab.internal==='downloads')return downloads.command(value)
  if(name==='preference'&&tab.internal==='settings'){
    if(value.key==='secureDns'&&['system','cloudflare'].includes(value.choice)){
      profile.secureDns=value.choice
      configureNetwork(app,value.choice)
      session.fromPartition('persist:sites').clearHostResolverCache().catch(()=>{})
      save();render();notice('Secure DNS updated. Reload the affected page to retry its connections.');return
    }
    if(value.key==='engine'&&Object.hasOwn(engines,value.choice))profile.engine=value.choice
    if(value.key==='theme'&&['System','Light','Dark'].includes(value.choice))profile.theme=value.choice
    save();render();return
  }
  if(name==='tab-menu')return tabMenu(byId(value))
  if(name==='group-options'){
    if(!split||!groupOrder().includes(value?.group))return
    const options=groupOptions[value.group]??={}
    if(typeof value.name==='string')options.name=value.name.trim().slice(0,40)
    if(typeof value.folded==='boolean')options.folded=value.folded
    save();render();return
  }
  if(name==='activate-tab'){
    const target=byId(value)
    if(!target)return
    action('select',tabs.indexOf(target))
    return focusRegion('page')
  }
  if(name==='focus-region')return focusRegion(value)
  if(name==='close-id'){
    const target=byId(value)
    if(target)action('close',tabs.indexOf(target))
    return
  }
  if(name==='install-app')return installApp(inspectableTab())
  if(name==='arrange')return arrange(byId(value?.source),byId(value?.target),value?.after)
  if(name==='more')return moreMenu(value)
  if(name==='sidebar-preview'){
    if(profile.vertical&&profile.sidebarPinned===false&&!fullscreen){sidebarPreview=value===true;layoutSidebar()}
    return
  }
  if(name==='split-resize'||name==='split-resize-end'){
    if(split&&!fullscreen&&Number.isFinite(value?.ratio)&&Number.isInteger(value.index)){
      const handle=panes.measure(split,workspace()).handles[value.index]
      if(!handle)return
      handle.node.ratio=Math.max(handle.low,Math.min(handle.high,value.ratio));layout()
      if(name==='split-resize-end'){save();render()}
    }
    return
  }
  if(name==='launch-app')return launchApp(profile.apps?.find(entry=>entry.id===value))
  if(name==='remove-app'){
    appWindows.get(value)?.destroy()
    profile.apps=(profile.apps||[]).filter(entry=>entry.id!==value);save();render();return
  }
  switch(name){
    case 'wallpaper':if(Number.isInteger(value)&&value>=0&&value<10)profile.wallpaper=value;break
    case 'vertical':profile.vertical=!profile.vertical;sidebarPreview=false;break
    case 'sidebar-pin':profile.sidebarPinned=profile.sidebarPinned===false;sidebarPreview=false;break
    case 'reopen':if(closedTabs.length)activate(create(closedTabs.pop(),false,tab.group));break
    case 'new':activate(create(value||'',false,tab.group));break
    case 'close':return closeTab(tabs[value??profile.index])
    case 'select':if(Number.isInteger(value)&&tabs[value])activate(tabs[value]);break
    case 'split':{
      const next=panes.divide(split??0,tab.group,value,workspace())
      if(!next)return render()
      const siblings=tabs.filter(other=>other.group===tab.group)
      const index=siblings.indexOf(tab)
      shown[tab.group]=siblings[index+1]||siblings[index-1]||create('',false,tab.group)
      split=next.tree
      tab.group=next.id
      activate(tab);break
    }
    case 'move-group':if(split&&groupOrder().includes(value)){tab.group=value;orderTabs();activate(tab);syncGroups()}break
    case 'merge-groups':orderTabs();activate(tab);mergeGroups();orderTabs();activate(tab);break
    case 'go':{
      const url=destination(value,profile.engine)
      if(!url)return
      if(tab.internal)activate(create(url,false,tab.group))
      else{tab.restoring=false;navigate(tab,url)}
      break
    }
    case 'back':if(nav.canGoBack())nav.goBack();break
    case 'next':if(nav.canGoForward())nav.goForward();break
    case 'reload':if(tab.url)page.reload();break
    case 'star':
      if(tab.url){
        if(profile.bookmarks.includes(tab.url)){
          profile.bookmarks=profile.bookmarks.filter(item=>item!==tab.url)
          delete profile.details?.[tab.url]?.label;delete profile.details?.[tab.url]?.folder
        }else profile.bookmarks.unshift(tab.url)
      }
      break
    case 'folder':{
      if(tab.internal!=='bookmarks'||typeof value?.name!=='string')return
      const folders=profile.folders??=[]
      const name=value.name.trim().slice(0,60),previous=value.previous
      if(previous&&!folders.includes(previous))return
      if(value.remove!==true&&(!name||folders.some(folder=>folder!==previous&&folder.toLowerCase()===name.toLowerCase())))return notice('Enter a unique folder name.')
      if(!previous){if(!value.remove)folders.push(name);break}
      folders.splice(folders.indexOf(previous),1,...(value.remove?[]:[name]))
      for(const url of profile.bookmarks){
        const detail=profile.details?.[url]
        if(detail?.folder!==previous)continue
        if(value.remove)delete detail.folder
        else detail.folder=name
      }
      break
    }
    case 'move-bookmark':{
      if(tab.internal!=='bookmarks'||!profile.bookmarks.includes(value?.url))return
      if(value.folder!==''&&!profile.folders?.includes(value.folder))return
      profile.details??={}
      const detail=profile.details[value.url]??={}
      if(value.folder)detail.folder=value.folder
      else delete detail.folder
      break
    }
    case 'rename':
      if(profile.bookmarks.includes(value.url)){
        profile.details??={};profile.details[value.url]={...profile.details[value.url],label:value.label.trim().slice(0,160)}
      }
      break
    case 'remove':{
      const key=value.key==='history'?'history':'bookmarks'
      profile[key]=profile[key].filter(url=>url!==value.url)
      if(key==='history'&&profile.details?.[value.url]){
        delete profile.details[value.url].visited;delete profile.details[value.url].visits
      }
      if(key==='bookmarks'){delete profile.details?.[value.url]?.label;delete profile.details?.[value.url]?.folder}
      break
    }
    case 'clear':
      if(tab.internal!=='history')return
      closedTabs.length=0
      profile.history=[]
      for(const entry of Object.values(profile.details||{})){delete entry.visited;delete entry.visits}
      break
    case 'lock':return lock()
  }
  save();render()
  if(name==='new'&&!current().url)focusRegion('search')
}
function focusRegion(region){
  if(!profile||fullscreen)return
  if(region==='page'&&current().url){current().view.webContents.focus();return}
  if(region==='tabs'&&guest)region='address'
  const target=region==='tabs'&&profile.vertical?sidebar.webContents:win.webContents
  target.focus();target.send('focus',region)
}
function inspectableTab(){
  if(!profile||guest)return
  const tab=current()
  if(tab?.url)return tab
}
function shortcut(event,input){
  if(profile&&input.type==='keyDown'&&!fullscreen){
    if(input.key==='F6'&&!input.alt&&!input.control&&!input.meta){
      event.preventDefault()
      if(this===win.webContents)win.webContents.send('focus',input.shift?'previous':'next')
      else if(this===sidebar.webContents)focusRegion(input.shift?'page':'address')
      else focusRegion(input.shift?'address':guest?'address':'tabs')
      return
    }
    if(input.alt&&!input.control&&!input.meta&&input.key.toLowerCase()==='d'){
      event.preventDefault();focusRegion('address');return
    }
    if(!guest&&!input.alt&&(input.control||input.meta)){
      if(input.shift&&input.key.toLowerCase()==='o'){
        event.preventDefault();if(!input.isAutoRepeat)toggleSaved();return
      }
      const cycle=input.control&&input.key==='Tab'
      const digit=!input.shift&&/^[1-9]$/.test(input.key)
      if(cycle||digit){
        event.preventDefault()
        const ordered=groupOrder().flatMap(group=>tabs.filter(tab=>tab.group===group))
        const offset=input.shift?-1:1
        const index=cycle?(ordered.indexOf(current())+offset+tabs.length)%tabs.length:input.key==='9'?tabs.length-1:Number(input.key)-1
        if(ordered[index])action('activate-tab',ordered[index].view.webContents.id)
        return
      }
    }
  }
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
  const name={l:'focus',t:input.shift?'reopen':'new',w:'close',r:'reload',d:'star',h:'history',j:'downloads',',':'settings'}[input.key.toLowerCase()]
  if(!name)return
  event.preventDefault()
  if(name==='focus')focusRegion('address');else action(name)
}
app.whenReady().then(()=>{
  configureNetwork(app,'system')
  file=path.join(app.getPath('userData'),'library.json')
  const sites=session.fromPartition('persist:sites')
  sites.setPermissionRequestHandler((page,permission,callback)=>callback(permission==='fullscreen'))
  sites.setPermissionCheckHandler((page,permission)=>permission==='fullscreen')
  Menu.setApplicationMenu(process.platform==='darwin'?Menu.buildFromTemplate([{role:'appMenu'},{role:'editMenu'}]):null)
  win=new BrowserWindow({width:1180,height:820,minWidth:740,minHeight:400,title:'Quietfin',icon:path.join(__dirname,'../assets/fin.png'),
    ...(process.platform==='darwin'?{titleBarStyle:'hiddenInset',trafficLightPosition:{x:14,y:14}}:{}),
    ...(windows?{titleBarStyle:'hidden',titleBarOverlay:caption()}:{}),
    webPreferences:{preload:path.join(__dirname,'preload.js'),sandbox:true,contextIsolation:true,devTools:false}})
  downloads=require('./downloads')(sites,win,()=>guest?null:profile,save,notice)
  ipcMain.handle('vault',async(event,request)=>{
    const owner=profile,blob=owner?.vault
    const valid=()=>owner&&owner===profile&&!guest&&event.senderFrame===win.webContents.mainFrame&&current()?.internal==='vault'&&owner.vault===blob
    if(!valid())return null
    try{
      let entries=await autofill.read(safeStorage,blob)
      if(!valid())return null
      if(request){
        try{entries=autofill.update(entries,request)}catch{return {error:'Check the HTTPS site, required fields and duplicate logins.'}}
        const encrypted=await safeStorage.encryptStringAsync(JSON.stringify(entries))
        if(!valid())return null
        owner.vault=encrypted.toString('base64')
        try{save()}catch{owner.vault=blob;return {error:'Could not save changes.'}}
      }
      return {entries:entries.map(({password,...summary})=>summary)}
    }catch{return {error:'Cannot unlock secure storage. Check your operating system keychain.'}}
  })
  ipcMain.on('menu-icons',(event,images)=>{
    if(event.senderFrame!==win.webContents.mainFrame)return
    for(const [name,url] of Object.entries(images)){
      const icon=nativeImage.createFromDataURL(url).resize({width:16,height:16})
      if(process.platform==='darwin')icon.setTemplateImage(true)
      icons[name]=icon
    }
  })
  win.webContents.on('will-navigate',event=>event.preventDefault())
  win.webContents.setWindowOpenHandler(()=>({action:'deny'}))
  win.webContents.on('before-input-event',shortcut)
  sidebar=new WebContentsView({webPreferences:{preload:path.join(__dirname,'preload.js'),sandbox:true,contextIsolation:true,nodeIntegration:false,devTools:false}})
  sidebar.setVisible(false)
  win.contentView.addChildView(sidebar)
  const rail=sidebar.webContents
  rail.on('will-navigate',event=>event.preventDefault())
  rail.setWindowOpenHandler(()=>({action:'deny'}))
  rail.on('before-input-event',shortcut)
  const railActions=new Set(['sidebar-preview','sidebar-pin','tabs','new','activate-tab','close-id','tab-menu','arrange','focus-region','group-options'])
  ipcMain.on('action',(event,name,value)=>{
    if(event.senderFrame===win.webContents.mainFrame)action(name,value)
    else if(event.senderFrame===rail.mainFrame&&profile?.vertical&&!guest&&railActions.has(name))action(name,value)
  })
  dropdown=new WebContentsView({webPreferences:{preload:path.join(__dirname,'suggestions-preload.js'),sandbox:true,contextIsolation:true,nodeIntegration:false,devTools:false}})
  dropdown.setVisible(false);win.contentView.addChildView(dropdown)
  dropdown.webContents.on('will-navigate',event=>event.preventDefault())
  dropdown.webContents.setWindowOpenHandler(()=>({action:'deny'}))
  ipcMain.on('choose-site',(event,url)=>{if(event.senderFrame===dropdown.webContents.mainFrame)chooseSite(url)})
  ipcMain.on('remove-site',(event,url)=>{
    if(event.senderFrame!==dropdown.webContents.mainFrame||!profile||guest||!dropdown.getVisible())return
    if(!results.some(entry=>entry.url===url)||!profile.history.includes(url))return
    action('remove',{key:'history',url})
    focusRegion('refresh-sites')
  })
  savedPanel=new WebContentsView({webPreferences:{preload:path.join(__dirname,'saved-preload.js'),sandbox:true,contextIsolation:true,nodeIntegration:false,devTools:false}})
  savedPanel.setVisible(false);win.contentView.addChildView(savedPanel)
  const saved=savedPanel.webContents
  saved.on('will-navigate',event=>event.preventDefault())
  saved.setWindowOpenHandler(()=>({action:'deny'}))
  saved.on('blur',hideSaved)
  ipcMain.on('saved-command',(event,command,url)=>{
    if(event.senderFrame!==saved.mainFrame||!savedPanel.getVisible()||!profile||guest)return
    hideSaved()
    if(command==='open'&&profile.bookmarks.includes(url)&&web(url)){action('go',url);focusRegion('page')}
    else if(command==='manage')action('bookmarks')
    else win.webContents.focus()
  })
  nativeTheme.on('updated',syncCaption)
  win.on('blur',()=>{hideSaved();dismissSites()})
  win.on('resize',()=>{hideSaved();dismissSites();layout()})
  win.on('minimize',lock)
  powerMonitor.on('lock-screen',lock)
  win.on('close',endSession)
  win.on('closed',()=>{nativeTheme.off('updated',syncCaption);if(!saved.isDestroyed())saved.close();if(!rail.isDestroyed())rail.close();dropdown.webContents?.close();app.quit()})
  const chromeFile=path.join(__dirname,'index.html')
  Promise.all([win.loadFile(chromeFile),rail.loadFile(chromeFile,{hash:'rail'}),dropdown.webContents.loadFile(path.join(__dirname,'suggestions.html')),saved.loadFile(path.join(__dirname,'saved.html'))]).then(start)
})
