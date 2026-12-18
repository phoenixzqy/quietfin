const find=selector=>document.querySelector(selector)
const send=browserUI.send,address=find('#address')
function button(parent,text,click){
  const node=document.createElement('button');node.textContent=text;node.onclick=click;parent.append(node);return node
}
for(const node of document.querySelectorAll('[data-action]'))node.onclick=()=>send(node.dataset.action)
find('#location').onsubmit=event=>{event.preventDefault();address.blur();send('go',address.value)}
browserUI.focus(()=>address.select())
browserUI.listen(state=>{
  const items=find('#items'),tabs=find('#tabs'),password=state.locked||state.panel==='password'
  find('header').hidden=!!state.locked
  find('p').textContent=state.message||''
  items.replaceChildren();tabs.replaceChildren()
  if(state.locked){address.value='';find('#lock').onclick=null}
  else{
    if(document.activeElement!==address)address.value=state.url
    state.titles.forEach((title,index)=>{
      const item=button(tabs,title,()=>send('select',index))
      if(index===state.index){item.className='selected';button(tabs,'×',()=>send('close'));item.scrollIntoView({inline:'nearest'})}
    })
    find('[data-action=star]').textContent=state.bookmarks.includes(state.url)?'★':'☆'
    find('#lock').textContent=state.protected?'Lock':'Protect'
    find('#lock').onclick=()=>send(state.protected?'lock':'password')
  }
  if(password){
    if(!state.locked)find('p').textContent='Protect tabs, history and bookmarks only. Site data and downloads are separate.'
    const form=document.createElement('form'),field=document.createElement('input')
    field.type='password';field.required=true;field.minLength=8;field.placeholder=state.locked?'Password':'New password · 8+ characters · no recovery'
    form.append(field);items.append(form);button(form,state.locked?'Unlock':'Encrypt library and lock')
    form.onsubmit=event=>{event.preventDefault();send(state.locked?'unlock':'protect',field.value);field.value=''};field.focus();return
  }
  if(state.panel)button(items,'← Return to tab',()=>send('return'))
  if(state.panel==='history')button(items,'Clear history',()=>send('clear'))
  const list=state.panel==='history'?state.history:state.bookmarks
  if(!list.length)find('p').textContent=state.message||(state.panel?'Nothing here yet.':'Your bookmarks will appear here.')
  for(const url of list)button(items,url,()=>send('go',url))
  if(!state.panel&&!state.url)address.focus()
})
