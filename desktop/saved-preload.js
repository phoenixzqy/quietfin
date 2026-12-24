const {ipcRenderer}=require('electron')
window.addEventListener('DOMContentLoaded',()=>{
  const search=document.querySelector('input'),list=document.querySelector('main')
  const filter=document.querySelector('select')
  const send=(command,url)=>ipcRenderer.send('saved-command',command,url)
  let entries=[]
  function draw(){
    list.replaceChildren();list.scrollTop=0
    const query=search.value.trim().toLowerCase()
    for(const {title,url,folder} of entries){
      if(filter.selectedIndex>0&&filter.value!==folder)continue
      if(!`${title} ${url} ${folder}`.toLowerCase().includes(query))continue
      const row=document.createElement('button'),name=document.createElement('span'),address=document.createElement('small')
      name.textContent=title;address.textContent=folder?`${folder} · ${url}`:url;row.title=url
      row.append(name,address);row.onclick=()=>send('open',url);list.append(row)
    }
    if(!list.childElementCount){
      const empty=document.createElement('p')
      empty.textContent=query?'No matching saved pages':filter.selectedIndex>0?'No pages in this folder':'Use the address bar star to save a page.'
      list.append(empty)
    }
  }
  document.querySelector('#manage').onclick=()=>send('manage')
  document.querySelector('#close').onclick=()=>send('close')
  search.oninput=draw
  filter.onchange=draw
  document.onkeydown=event=>{
    if(event.isComposing)return
    if(event.key==='Escape'||(event.ctrlKey||event.metaKey)&&event.shiftKey&&event.key.toLowerCase()==='o'){
      event.preventDefault();send('close');return
    }
    if(event.target===search&&event.key==='Enter')list.querySelector('button')?.click()
    if(event.target===filter)return
    if(event.key==='ArrowDown'||event.key==='ArrowUp'){
      event.preventDefault()
      const next=event.key==='ArrowDown'?(event.target===search?list.firstElementChild:event.target.nextElementSibling):event.target.previousElementSibling
      if(next?.matches('button')&&list.contains(next))next.focus()
      else if(event.key==='ArrowUp')search.focus()
    }
  }
  ipcRenderer.on('saved-list',(_,rows,dark,folders=[])=>{
    entries=rows||[];search.value='';list.replaceChildren()
    filter.replaceChildren();filter.hidden=!folders.length
    if(!rows)return
    filter.add(new Option('All saved',''));filter.add(new Option('Unfiled',''))
    for(const folder of folders)filter.add(new Option(`Folder: ${folder}`,folder))
    document.body.classList.toggle('dark',dark);draw();search.focus()
  })
})
