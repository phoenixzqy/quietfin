const find=selector=>document.querySelector(selector)
const send=browserUI.send,address=find('#address')
function button(parent,text,click){
  const node=document.createElement('button');node.textContent=text;node.onclick=click;parent.append(node);return node
}
for(const node of document.querySelectorAll('[data-action]'))node.onclick=()=>send(node.dataset.action)
find('#location').onsubmit=event=>{event.preventDefault();address.blur();send('go',address.value)}
browserUI.focus(()=>address.select())
function element(parent,tag,text,kind){
  const node=document.createElement(tag);node.textContent=text;node.className=kind||'';parent.append(node);return node
}
function favicon(parent,url,detail){
  const icon=element(parent,'span',url?new URL(url).hostname[0].toUpperCase():'Q','favicon')
  if(detail?.icon?.startsWith('data:image/png;base64,')){
    icon.textContent='';element(icon,'img','').src=detail.icon
  }
}
let previousPanel,query=''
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
      button(row,'×',()=>isTabs?send('close',index):send('remove',{key,url})).title=isTabs?'Close tab':'Remove'
    })
    if(!rows.childElementCount)element(rows,'p',query?'No matches':history?'No visits yet.':'Use ☆ in the address bar to save a page.')
  }
  search.oninput=()=>{query=search.value;draw()};draw()
}
browserUI.listen(state=>{
  if(clearDialog.open&&state.panel!=='history')clearDialog.close()
  const filtering=document.activeElement?.type==='search'
  const items=find('#items'),tabs=find('#tabs')
  document.body.classList.toggle('guest',!!state.guest)
  document.body.classList.toggle('gate',!!state.locked)
  find('header').hidden=!!state.locked
  find('h1').textContent=state.guest?'Guest browsing':({bookmarks:'Bookmarks',history:'History',tabs:'Open tabs',export:'Export bookmarks'})[state.panel]||'Quietfin'
  find('p').textContent=state.message||''
  items.replaceChildren();tabs.replaceChildren()
  if(state.locked){query='';previousPanel=null;address.value='';find('#lock').onclick=null}
  else{
    if(document.activeElement!==address)address.value=state.url
    state.titles.forEach((title,index)=>{
      const item=element(tabs,'div','','tab')
      const select=button(item,'',()=>send('select',index));select.title=title
      favicon(select,state.urls[index],state.details?.[state.urls[index]]);element(select,'span',title,'caption')
      button(item,'×',()=>send('close',index)).title='Close tab'
      if(index===state.index){item.classList.add('selected');item.scrollIntoView({inline:'nearest'})}
    })
    find('[data-action=star]').textContent=state.bookmarks.includes(state.url)?'★':'☆'
    find('#lock').textContent=state.guest?'Exit guest':'Lock'
    find('#lock').onclick=()=>send('lock')
  }
  if(state.locked){
    const setup=state.gate!=='pin'
    find('p').textContent=state.message||(setup?'Set your 6–12 digit PIN. There is no recovery.':'Enter your PIN to open your profile.')
    const form=element(items,'form','')
    function input(label,numeric=true){
      const field=element(form,'input','');field.type='password';field.required=true;field.placeholder=label;field.autocomplete='off'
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
  if(state.guest){find('p').textContent='One temporary tab. No bookmarks, history or downloads.';if(!state.url)address.focus();return}
  if(state.panel==='export'){
    button(items,'← Bookmarks',()=>send('bookmarks'))
    const output=element(items,'textarea','');output.readOnly=true
    output.value=JSON.stringify(state.bookmarks.map(url=>({title:state.details?.[url]?.label||state.details?.[url]?.title||new URL(url).hostname,url})),null,2)
    button(items,'Copy JSON',async event=>{const control=event.currentTarget;output.select();try{await navigator.clipboard.writeText(output.value);control.textContent='Copied'}catch{control.textContent='Press Ctrl/Cmd+C'}});return
  }
  if(state.panel)button(items,'← Return to tab',()=>send('return'))
  if(!state.url||state.panel)library(state,items)
  if(filtering&&items.querySelector('input'))items.querySelector('input').focus()
  else if(!state.panel&&!state.url)address.focus()
})
