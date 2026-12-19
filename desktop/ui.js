const find=selector=>document.querySelector(selector)
const send=browserUI.send,address=find('#address')
function button(parent,text,click){
  const node=document.createElement('button');node.textContent=text;node.onclick=click;parent.append(node);return node
}
for(const node of document.querySelectorAll('[data-action]'))node.onclick=()=>send(node.dataset.action)
const more=find('[data-action=more]')
document.body.classList.toggle('mac',browserUI.mac)
const rail=find('.tab-strip'),pinSidebar=find('[data-action=sidebar-pin]')
const isRail=location.hash==='#rail'
document.body.classList.toggle('rail-view',isRail)
let previewTimer
function previewRail(open,delay=0){
  clearTimeout(previewTimer)
  if(!isRail||!document.body.classList.contains('unpinned')||document.body.classList.contains('preview')===open)return
  if(delay){previewTimer=setTimeout(()=>previewRail(open),delay);return}
  if(!open&&(sourceId!==null||document.hasFocus()&&rail.matches(':has(:focus-visible)')))return
  document.body.classList.toggle('preview',open)
  send('sidebar-preview',open)
}
if(isRail){
  rail.addEventListener('keydown',event=>{
    if(event.key!=='Tab'||event.ctrlKey||event.metaKey||event.altKey)return
    const boundary=event.shiftKey?'tabs':'new'
    if(event.target.dataset.action===boundary){event.preventDefault();send('focus-region',event.shiftKey?'page':'address')}
  })
  rail.onpointerenter=()=>previewRail(true,180)
  rail.onpointerleave=()=>previewRail(false,180)
  rail.onfocusin=event=>{if(event.target.matches(':focus-visible'))previewRail(true)}
  rail.onfocusout=event=>{if(!rail.contains(event.relatedTarget)&&!rail.matches(':hover'))previewRail(false,180)}
  window.onblur=()=>{if(!rail.matches(':hover'))previewRail(false,180)}
}
let sourceId=null,pendingState=null
function clearMarkers(){
  for(const node of document.querySelectorAll('[data-drop]'))delete node.dataset.drop
}
function bindTab(item,id,vertical){
  item.draggable=true
  item.onmousedown=event=>{if(event.button===1)event.preventDefault()}
  item.onauxclick=event=>{
    if(event.button!==1)return
    event.preventDefault();send('close-id',id)
  }
  item.oncontextmenu=event=>{event.preventDefault();send('tab-menu',id)}
  item.onkeydown=event=>{
    if(event.key==='ContextMenu'||event.shiftKey&&event.key==='F10')item.oncontextmenu(event)
    if(event.altKey||event.ctrlKey||event.metaKey||event.shiftKey||event.target.role!=='tab')return
    if(event.key==='Enter'||event.key===' '){event.preventDefault();send('activate-tab',id);return}
    if(event.key==='Delete'){event.preventDefault();send('close-id',id);return}
    const choices=Array.from(find('#tabs').querySelectorAll('[role=tab]'))
    const index=choices.indexOf(event.target)
    const keys={Home:0,End:choices.length-1,[vertical?'ArrowUp':'ArrowLeft']:(index+choices.length-1)%choices.length,
      [vertical?'ArrowDown':'ArrowRight']:(index+1)%choices.length}
    if(!Object.hasOwn(keys,event.key))return
    event.preventDefault();choices[keys[event.key]].focus()
  }
  item.ondragstart=event=>{
    sourceId=id;event.dataTransfer.effectAllowed='move'
    event.dataTransfer.setData('application/x-quietfin-tab',String(id))
  }
  item.ondragover=event=>{
    if(sourceId===null||sourceId===id)return
    event.preventDefault();clearMarkers()
    const rect=item.getBoundingClientRect()
    const after=vertical?event.clientY>rect.top+rect.height/2:event.clientX>rect.left+rect.width/2
    item.dataset.drop=after?'after':'before'
  }
  item.ondrop=event=>{
    if(sourceId===null||!item.dataset.drop)return
    event.preventDefault()
    send('arrange',{source:sourceId,target:id,after:item.dataset.drop==='after'})
  }
  item.ondragend=()=>{
    clearMarkers();sourceId=null
    if(!rail.matches(':hover'))previewRail(false,180)
    if(pendingState){const state=pendingState;pendingState=null;drawState(state)}
  }
}
more.onclick=()=>send('more',more.getBoundingClientRect().left)
find('#location').onsubmit=event=>{
  event.preventDefault();send(document.body.classList.contains('guest')?'go':'submit-address',address.value);address.blur()
}
let typed='',suggesting=false
function suggest(step=0){
  if(isRail||document.body.matches('.guest,.gate')||document.activeElement!==address)return
  const box=find('#location').getBoundingClientRect()
  send('suggest',{input:typed,left:Math.round(box.left),top:Math.ceil(box.bottom)+4,width:Math.floor(box.width),dark:document.body.classList.contains('dark'),step})
}
address.setAttribute('aria-autocomplete','list')
address.setAttribute('aria-haspopup','listbox')
browserUI.siteSelection((open,url,input,step)=>{
  suggesting=open
  if(open&&step&&input===typed&&document.activeElement===address)address.value=url||typed||(!editing?currentAddress:'')
})
let currentAddress='',editing=false,firstClick=false
function selectAddress(){address.focus();address.select();typed='';suggest()}
address.onfocus=()=>{address.select();typed='';suggest()}
address.onmousedown=event=>{firstClick=event.button===0&&document.activeElement!==address}
address.onclick=()=>{
  if(firstClick&&address.selectionStart===address.selectionEnd)address.select()
  firstClick=false
}
address.oninput=event=>{editing=true;typed=address.value;if(!event.isComposing)suggest()}
address.onblur=()=>{
  editing=false
  if(suggesting)address.value=currentAddress
  setTimeout(()=>{if(document.activeElement!==address)send('dismiss-sites')},120)
}
address.onkeydown=event=>{
  if(event.isComposing)return
  if(event.key==='Enter'){event.preventDefault();find('#location').requestSubmit();return}
  if(event.key==='ArrowDown'||event.key==='ArrowUp'){
    if(document.body.classList.contains('guest'))return
    event.preventDefault();suggest(event.key==='ArrowDown'?1:-1)
  }
  if(event.key==='Escape'){
    event.preventDefault();send('dismiss-sites');editing=false;typed='';address.value=currentAddress;address.select()
  }
}
browserUI.focus(region=>{
  if(find('dialog[open]')||document.body.classList.contains('gate'))return
  if(region==='refresh-sites'){
    const query=typed
    address.focus();typed=query;editing=true;address.value=query
    suggest();return
  }
  if(region==='address')return selectAddress()
  if(region==='tabs'){
    if(isRail)previewRail(true)
    return find('[role=tab][aria-selected=true]')?.focus()
  }
  if(region==='page'){const main=find('main');main.tabIndex=-1;main.focus();return}
  const regions=document.body.classList.contains('guest')?['address','page']:['tabs','address','page']
  const active=document.activeElement.closest('section')?'tabs':document.activeElement.closest('nav')?'address':'page'
  send('focus-region',regions[(regions.indexOf(active)+(region==='next'?1:-1)+regions.length)%regions.length])
})
const panes=find('#panes'), splitter=find('#splitter'), notice=find('#notice')
const downloadButton=find('[data-action=downloads]'),downloadProgress=downloadButton.querySelector('progress')
let transfers=[]
function bytes(amount){
  const units=['B','KB','MB','GB','TB']
  let unit=0
  while(amount>=1024&&unit<units.length-1){amount/=1024;unit++}
  return `${amount.toFixed(unit?1:0)} ${units[unit]}`
}
function drawDownloads(container){
  const control=(operation,id)=>send('download-control',{operation,id})
  const statuses={completed:'Completed',progressing:'Downloading',interrupted:'Interrupted',paused:'Paused',cancelled:'Cancelled'}
  if(!transfers.length){container.replaceChildren();element(container,'p','No downloads yet.');return}
  const existing=new Map(Array.from(container.querySelectorAll('.transfer'),row=>[row.dataset.key,row]))
  if(!existing.size)container.replaceChildren()
  let previous=null
  for(const entry of transfers){
    const key=entry.id+entry.state+entry.active+entry.resumable
    let row=existing.get(key)
    if(!row){
      row=element(container,'article','','transfer');row.dataset.key=key
      const info=element(row,'div')
      element(info,'strong',entry.name);element(info,'small')
      const controls=element(row,'div','','transfer-controls')
      const command=(title,operation)=>button(controls,title,()=>control(operation,entry.id))
      if(entry.active){
        element(info,'progress').setAttribute('aria-label',entry.name)
        if(entry.state==='progressing')command('Pause','pause')
        else if(entry.state==='paused'||entry.resumable)command('Resume','resume')
        command('Cancel','cancel')
      }else{
        if(entry.state==='completed')command(browserUI.mac?'Show in Finder':'Show in folder','show')
        command('Remove','remove')
      }
    }
    existing.delete(key)
    const next=previous?previous.nextElementSibling:container.firstElementChild
    if(next!==row)container.insertBefore(row,next)
    previous=row
    const bar=row.querySelector('progress')
    if(bar&&entry.total){bar.max=entry.total;bar.value=entry.received}
    const amount=entry.active&&entry.total?`${bytes(entry.received)} of ${bytes(entry.total)} · ${Math.floor(entry.received/entry.total*100)}%`:bytes(entry.received)
    row.querySelector('small').textContent=`${statuses[entry.state]} · ${amount} · ${new Date(entry.started).toLocaleString()}`
  }
  for(const row of existing.values())row.remove()
  let clear=container.querySelector('.clear-downloads')
  if(!clear){clear=button(container,'Clear download history',()=>control('clear'));clear.className='clear-downloads'}
  clear.hidden=!transfers.some(entry=>!entry.active)
}
if(!isRail)browserUI.downloads(({entries,progress,count})=>{
  transfers=entries
  downloadProgress.hidden=!count
  if(progress>1)downloadProgress.removeAttribute('value');else downloadProgress.value=Math.max(0,progress)
  downloadButton.title=count?`Downloads · ${count} active${progress<=1?' · '+Math.floor(progress*100)+'%':''}`:'Downloads'
  downloadButton.setAttribute('aria-label',downloadButton.title)
  const list=find('.download-list')
  if(list)drawDownloads(list)
})
let noticeTimer, ratio=.5, dragging=null
browserUI.notice(message=>{
  notice.textContent=message;notice.hidden=false
  clearTimeout(noticeTimer);noticeTimer=setTimeout(()=>{notice.hidden=true},4500)
})
function setRatio(value){
  ratio=Math.max(.2,Math.min(.8,value))
  panes.style.setProperty('--ratio',ratio)
  panes.style.setProperty('--first',`${ratio*100}fr`)
  panes.style.setProperty('--second',`${(1-ratio)*100}fr`)
  splitter.setAttribute('aria-valuenow',Math.round(ratio*100))
}
splitter.onpointerdown=event=>{
  if(event.button!==0||dragging!==null)return
  dragging=event.pointerId;splitter.setPointerCapture(dragging)
}
splitter.onpointermove=event=>{
  if(event.pointerId!==dragging)return
  const box=panes.getBoundingClientRect(), stacked=panes.classList.contains('stacked')
  setRatio(stacked?(event.clientY-box.top-4)/(box.height-8):(event.clientX-box.left-4)/(box.width-8))
  send('split-resize',ratio)
}
splitter.onlostpointercapture=()=>{
  if(dragging===null)return
  dragging=null;send('split-resize-end',ratio)
}
splitter.onkeydown=event=>{
  const stacked=panes.classList.contains('stacked')
  const delta=event.key===(stacked?'ArrowUp':'ArrowLeft')?-.05:event.key===(stacked?'ArrowDown':'ArrowRight')?.05:0
  if(!delta&&event.key!=='Home'&&event.key!=='End')return
  event.preventDefault()
  setRatio(event.key==='Home'?.2:event.key==='End'?.8:ratio+delta)
  send('split-resize-end',ratio)
}
function element(parent,tag,text,kind){
  const node=document.createElement(tag);node.textContent=text;node.className=kind||'';parent.append(node);return node
}
function favicon(parent,url,detail){
  const icon=element(parent,'span','','favicon')
  if(url&&!detail?.icon?.startsWith('data:image/png;base64,')){
    icon.textContent=new URL(url).hostname[0].toUpperCase()
    return
  }
  const image=element(icon,'img')
  image.alt=''
  image.src=url?detail.icon:'../assets/fin.png'
}
let previousPanel,previousTab,query='',theme='System'
const systemTheme=matchMedia('(prefers-color-scheme: dark)')
function applyTheme(){
  document.body.classList.toggle('dark',theme==='Dark'||theme==='System'&&systemTheme.matches)
}
systemTheme.onchange=applyTheme
const protection=find('#protection'),pinForm=protection.querySelector('form')
pinForm.querySelector('[type=button]').onclick=()=>protection.close()
protection.onclose=()=>pinForm.reset()
function changeProtection(enable){
  find('#protection-title').textContent=enable?'Turn on PIN protection':'Turn off PIN protection?'
  protection.querySelector('p').textContent=enable?'Choose 6–12 digits. A forgotten PIN cannot be recovered.':'Enter your current PIN. Your tabs, saved pages, history and settings will be stored unencrypted on this device.'
  const {pin,repeat}=pinForm.elements
  pin.placeholder=enable?'New PIN':'Current PIN';pin.setAttribute('aria-label',pin.placeholder)
  repeat.hidden=repeat.disabled=!enable;repeat.required=enable
  pinForm.querySelector('[type=submit]').textContent=enable?'Turn on':'Turn off'
  pinForm.onsubmit=event=>{
    event.preventDefault()
    send('protection',{enable,pin:pin.value,confirm:repeat.value});protection.close()
  }
  protection.showModal();pin.focus()
}
function settings(state,items){
  function preference(label,choices,selected,change){
    const row=element(items,'label','','preference')
    element(row,'span',label)
    const select=element(row,'select')
    for(const choice of choices)select.add(new Option(choice,choice,false,choice===selected))
    select.onchange=()=>change(select.value)
  }
  element(items,'h2','Search')
  preference('Address bar search engine',state.engines,state.engine||'DuckDuckGo',choice=>send('preference',{key:'engine',choice}))
  element(items,'h2','Appearance')
  preference('Browser theme',['System','Light','Dark'],theme,choice=>send('preference',{key:'theme',choice}))
  preference('Tab layout',['Horizontal','Vertical'],state.vertical?'Vertical':'Horizontal',()=>send('vertical'))
  element(items,'h2','Privacy and security')
  preference('Secure DNS',['System','Cloudflare (encrypted)'],state.secureDns==='cloudflare'?'Cloudflare (encrypted)':'System',
    choice=>send('preference',{key:'secureDns',choice:choice==='System'?'system':'cloudflare'}))
  element(items,'p','Cloudflare receives DNS queries when selected. Encrypted DNS enables encrypted TLS hostnames (ECH) on supported sites. If Cloudflare is unreachable, name resolution fails instead of falling back to unencrypted DNS.')
  const row=element(items,'div','','preference')
  const description=element(row,'div')
  element(description,'strong',`PIN protection · ${state.protected?'On':'Off'}`)
  element(description,'p',state.protected?'Your library is encrypted. Quietfin locks when minimized or when the screen locks.':'Quietfin opens without a PIN. Your local library is not encrypted.')
  button(row,state.protected?'Turn off…':'Turn on…',()=>changeProtection(!state.protected))
}
const clearDialog=find('#clear-history')
find('#cancel-clear').onclick=()=>clearDialog.close()
find('#confirm-clear').onclick=()=>{
  if(!clearDialog.open)return
  clearDialog.close();query='';send('clear')
}
function library(state,items){
  const key=state.panel||'bookmarks',isTabs=key==='tabs',history=key==='history'
  const urls=isTabs?state.urls:state[key]
  if(previousPanel!==state.panel)query=''
  previousPanel=state.panel
  const tools=element(items,'div','','tools')
  const search=element(tools,'input','');search.type='search';search.placeholder='Filter by title or address';search.value=query
  search.setAttribute('aria-label',search.placeholder)
  if(key==='bookmarks')button(tools,'Export JSON',()=>send('export'))
  if(history&&urls.length)button(tools,'Clear history',()=>clearDialog.showModal())
  if(isTabs)button(tools,'＋ New tab',()=>send('new'))
  const rows=element(items,'div','','rows')
  function draw(){
    rows.replaceChildren();let day=''
    urls.forEach((url,index)=>{
      const detail=state.details?.[url]||{},host=url?new URL(url).hostname:'Quietfin'
      const title=isTabs?state.titles[index]:(!history&&detail.label)||detail.title||host
      if(!`${title} ${url}`.toLowerCase().includes(query.toLowerCase()))return
      const date=history&&detail.visited?new Date(detail.visited):null
      const group=date?date.toLocaleDateString(undefined,{dateStyle:'full'}):'Earlier · date unknown'
      if(history&&group!==day){element(rows,'h3',group);day=group}
      const row=element(rows,'article','','entry');favicon(row,url,detail)
      const open=button(row,'',()=>isTabs?send('select',index):send('go',url));open.className='open';open.title=url
      element(open,'strong',title);element(open,'small',host+(url?new URL(url).pathname:''))
      if(date)element(row,'time',date.toLocaleTimeString(undefined,{hour:'2-digit',minute:'2-digit'}))
      if(isTabs&&index===state.index)element(row,'small','Active')
      if(!history&&!isTabs)button(row,'Edit',()=>{
        const field=element(row,'input','');field.value=title;field.maxLength=160;open.replaceWith(field)
        while(field.nextSibling)field.nextSibling.remove()
        const save=()=>send('rename',{url,label:field.value})
        button(row,'Save',save);button(row,'Cancel',draw);field.select()
        field.onkeydown=event=>{if(event.key==='Enter')save();if(event.key==='Escape')draw()}
      })
      const remove=button(row,'×',()=>isTabs?send('close',index):send('remove',{key,url}))
      remove.title=isTabs?'Close tab':'Remove';remove.setAttribute('aria-label',`${remove.title}: ${title}`)
    })
    if(!rows.childElementCount)element(rows,'p',query?'No matches':history?'No visits yet.':'Use ☆ in the address bar to save a page.')
  }
  search.oninput=()=>{query=search.value;draw()};draw()
}
function drawTabs(state){
  const tabs=find('#tabs'),previous=tabs.querySelector('.selected')?.dataset.id
  const focused=document.activeElement.closest('.tab')?.dataset.id
  tabs.setAttribute('aria-orientation',state.vertical?'vertical':'horizontal')
  const scroll=tabs.scrollTop
  const fragment=document.createDocumentFragment()
  for(const group of state.split?[0,1]:[0]){
    if(state.split)element(fragment,'span',`Group ${group+1}`,'tab-group')
    state.titles.forEach((title,index)=>{
      if(state.split&&state.split.groups[index]!==group)return
      const item=element(fragment,'div','','tab')
      item.role='presentation'
      item.dataset.id=state.ids[index]
      bindTab(item,state.ids[index],state.vertical)
      const options=state.tabOptions?.[index]
      item.classList.toggle('pinned',!!options?.pinned)
      const select=button(item,'',()=>send('activate-tab',state.ids[index]));select.title=title
      select.role='tab';select.tabIndex=index===state.index?0:-1
      select.setAttribute('aria-selected',String(index===state.index))
      select.setAttribute('aria-haspopup','menu')
      select.setAttribute('aria-label',[title,state.split&&`Group ${group+1}`,options?.pinned&&'Pinned',options?.muted&&'Muted'].filter(Boolean).join(', '))
      favicon(select,state.urls[index],isRail?{icon:state.tabIcons[index]}:state.details?.[state.urls[index]])
      element(select,'span',title,'caption')
      if(options?.muted)element(select,'span','Muted','muted')
      const close=button(item,'×',()=>send('close-id',state.ids[index]));close.title='Close tab';close.tabIndex=-1;close.setAttribute('aria-label',`Close tab: ${title}`)
      if(index===state.index){item.classList.add('selected');select.setAttribute('aria-current','true')}
      if(state.split?.selected.includes(index))item.classList.add('visible')
    })
  }
  tabs.replaceChildren(fragment)
  if(focused)(tabs.querySelector(`[data-id="${focused}"] [role=tab]`)||tabs.querySelector('[aria-selected=true]'))?.focus()
  if(isRail&&previous===String(state.ids[state.index]))tabs.scrollTop=scroll
  else tabs.querySelector('.selected')?.scrollIntoView({inline:'nearest',block:'nearest'})
}
let railSnapshot
browserUI.listen(drawState)
function drawState(state){
  if(state.panel!=='settings'&&protection.open)protection.close()
  theme=state.theme||'System';applyTheme()
  address.placeholder=`Search ${state.engine||'DuckDuckGo'} or enter address`
  if(state.locked){sourceId=null;pendingState=null}
  if(sourceId!==null){pendingState=state;return}
  document.body.classList.toggle('vertical',!!state.vertical)
  const unpinned=state.vertical&&state.sidebarPinned===false
  document.body.classList.toggle('unpinned',!!unpinned)
  if(!unpinned){clearTimeout(previewTimer);document.body.classList.remove('preview')}
  pinSidebar.title=unpinned?'Pin sidebar':'Unpin sidebar'
  pinSidebar.setAttribute('aria-label',pinSidebar.title)
  pinSidebar.setAttribute('aria-pressed',String(!unpinned))
  if(isRail){
    find('header').hidden=!!state.locked
    if(state.locked){railSnapshot=null;find('#tabs').replaceChildren()}
    else{
      const next=JSON.stringify([state.ids,state.index,state.titles,state.urls,state.tabIcons,state.tabOptions,state.split?.groups,state.split?.selected])
      if(next!==railSnapshot){drawTabs(state);railSnapshot=next}
    }
    return
  }
  const toggle=find('[data-action=vertical]')
  toggle.title=state.vertical?'Use horizontal tabs':'Use vertical tabs'
  toggle.setAttribute('aria-label',toggle.title)
  if(clearDialog.open&&state.panel!=='history')clearDialog.close()
  const filtering=document.activeElement?.type==='search'
  const items=find('#items'),tabs=find('#tabs')
  const content=find('#pane-content'), split=state.split
  panes.hidden=!split
  panes.classList.toggle('stacked',split?.mode==='stacked')
  splitter.setAttribute('aria-orientation',split?.mode==='stacked'?'horizontal':'vertical')
  if(dragging===null)setRatio(split?.ratio??.5)
  const main=find('main')
  content.replaceChildren()
  main.hidden=!!split&&!state.panel||!!state.url
  main.classList.toggle('internal',!!state.panel)
  main.classList.toggle('settings',state.panel==='settings')
  if(main.parentNode!==document.body)document.body.append(main)
  document.body.classList.toggle('guest',!!state.guest)
  document.body.classList.toggle('gate',!!state.locked)
  find('header').hidden=!!state.locked
  find('h1').textContent=state.guest?'Guest browsing':state.panel?state.titles[state.index]:'Quietfin'
  find('main>p').textContent=state.message||''
  items.replaceChildren()
  if(state.locked||state.vertical)tabs.replaceChildren()
  if(state.locked){query='';previousPanel=null;previousTab=null;notice.hidden=true;address.value='';find('#lock').onclick=null}
  else{
    const nextAddress=state.panel?`quietfin://${state.panel}`:state.url
    if(previousTab!==state.ids[state.index]||state.panel&&nextAddress!==currentAddress)editing=false
    currentAddress=nextAddress
    if(!editing&&!suggesting&&address.value!==currentAddress){
      address.value=currentAddress
      if(document.activeElement===address)address.select()
    }
    previousTab=state.ids[state.index]
    if(!state.vertical)drawTabs(state)
    if(split){
      for(const group of [0,1]){
        const index=split.selected[group], pane=element(content,'div','','pane')
        const title=button(pane,`Group ${group+1} · ${state.titles[index]}`,()=>send('select',index))
        title.classList.toggle('active',index===state.index)
        if(state.panel&&index===state.index)pane.append(main)
        else if(!state.urls[index])element(pane,'span',state.tabOptions[index].internal?'Select this group to view the page.':'Select this group and enter an address.')
      }
    }
    find('[data-action=star]').textContent=state.bookmarks.includes(state.url)?'★':'☆'
    find('[data-action=star]').setAttribute('aria-pressed',String(state.bookmarks.includes(state.url)))
    const install=find('#install-app')
    install.hidden=!state.canInstall
    install.classList.toggle('open',!!state.installedName)
    install.title=state.installedName?`Open ${state.installedName}`:'Install web app'
    install.setAttribute('aria-label',install.title)
    for(const name of ['back','next','reload','star'])find(`[data-action=${name}]`).disabled=!!state.panel
    find('#lock').hidden=!state.guest&&!state.protected
    find('#lock').title=state.guest?'Exit guest':'Lock'
    find('#lock').setAttribute('aria-label',find('#lock').title)
    find('#lock').onclick=()=>send('lock')
  }
  if(state.locked){
    const setup=state.gate!=='pin'
    find('main>p').textContent=state.message||(setup?'Set your 6–12 digit PIN. There is no recovery.':'Enter your PIN to open your profile.')
    const form=element(items,'form','')
    function input(label,numeric=true){
      const field=element(form,'input','');field.type='password';field.required=true;field.placeholder=label;field.autocomplete='off';field.setAttribute('aria-label',label)
      if(numeric){field.inputMode='numeric';if(setup){field.pattern='[0-9]{6,12}';field.maxLength=12}}
      return field
    }
    const previous=state.gate==='migrate'?input('Previous library password',false):null
    const pin=input(setup?'New PIN':'PIN'),repeat=setup?input('Confirm PIN'):null
    const label=element(form,'label','','hint-option')
    const consent=element(label,'input','');consent.type='checkbox';consent.checked=!!state.hint
    element(label,'span','Let anyone at this screen see the first and last digits after I unlock.')
    button(form,setup?'Set PIN and open':'Unlock')
    form.onsubmit=event=>{event.preventDefault();send('unlock',{pin:pin.value,confirm:repeat?.value,previous:previous?.value,allowHint:consent.checked});form.reset()}
    if(state.hint){
      const toggle=button(items,'Forgot PIN?',()=>{
        const visible=toggle.textContent==='Forgot PIN?'
        toggle.textContent=visible?'Hide hint':'Forgot PIN?'
        hint.textContent=visible?`First: ${state.hint[0]} · Last: ${state.hint[1]}`:''
      })
      const hint=element(items,'div','','pin-hint');hint.setAttribute('aria-live','polite')
    }
    button(items,'Browse as guest →',()=>send('guest'));(previous||pin).focus();return
  }
  if(state.guest){find('main>p').textContent='One temporary tab. No bookmarks, history or downloads.';if(!state.url)address.focus();return}
  if(state.panel==='settings')return settings(state,items)
  if(state.panel==='downloads')return drawDownloads(element(items,'div','','download-list'))
  if(state.panel==='export'){
    button(items,'← Bookmarks',()=>send('bookmarks'))
    const output=element(items,'textarea','');output.readOnly=true
    output.value=JSON.stringify(state.bookmarks.map(url=>({title:state.details?.[url]?.label||state.details?.[url]?.title||new URL(url).hostname,url})),null,2)
    button(items,'Copy JSON',async event=>{const control=event.currentTarget;output.select();try{await navigator.clipboard.writeText(output.value);control.textContent='Copied'}catch{control.textContent='Press Ctrl/Cmd+C'}});return
  }
  if(state.panel==='apps'){
    for(const entry of state.apps||[]){
      const row=element(items,'div','','entry')
      const open=button(row,'',()=>send('launch-app',entry.id));open.className='open'
      element(open,'strong',entry.name);element(open,'small',new URL(entry.start).origin)
      button(row,'Remove',()=>send('remove-app',entry.id))
    }
    if(!state.apps?.length)element(items,'p','Visit an HTTPS site, right-click its tab, and choose Install web app.')
    return
  }
  if(state.panel)library(state,items)
  else if(!split&&!state.url){
    const links=element(items,'div','','quick-links')
    for(const [name,title] of Object.entries({bookmarks:'Saved',history:'History',apps:'Web apps',settings:'Settings'}))button(links,title,()=>send(name))
  }
  if(filtering&&items.querySelector('input'))items.querySelector('input').focus()
  else if(!state.panel&&!state.url&&document.activeElement===document.body)address.focus()
}
