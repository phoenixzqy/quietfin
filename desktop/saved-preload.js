const {ipcRenderer}=require('electron')
window.addEventListener('DOMContentLoaded',()=>{
  const search=document.querySelector('input'),list=document.querySelector('main')
  const send=(command,url)=>ipcRenderer.send('saved-command',command,url)
  let entries=[]
  function draw(){
    list.replaceChildren();list.scrollTop=0
    const query=search.value.trim().toLowerCase()
    for(const {title,url} of entries){
      if(!`${title} ${url}`.toLowerCase().includes(query))continue
      const row=document.createElement('button'),name=document.createElement('span'),address=document.createElement('small')
      name.textContent=title;address.textContent=url;row.title=url
      row.append(name,address);row.onclick=()=>send('open',url);list.append(row)
    }
    if(!list.childElementCount){
      const empty=document.createElement('p')
      empty.textContent=query?'No matching saved pages':'Use the address bar star to save a page.'
      list.append(empty)
    }
  }
  document.querySelector('#manage').onclick=()=>send('manage')
  document.querySelector('#close').onclick=()=>send('close')
  search.oninput=draw
  document.onkeydown=event=>{
    if(event.isComposing)return
    if(event.key==='Escape'||(event.ctrlKey||event.metaKey)&&event.shiftKey&&event.key.toLowerCase()==='o'){
      event.preventDefault();send('close');return
    }
    if(event.target===search&&event.key==='Enter')list.querySelector('button')?.click()
    if(event.key==='ArrowDown'||event.key==='ArrowUp'){
      event.preventDefault()
      const next=event.key==='ArrowDown'?(event.target===search?list.firstElementChild:event.target.nextElementSibling):event.target.previousElementSibling
      if(next?.matches('button')&&list.contains(next))next.focus()
      else if(event.key==='ArrowUp')search.focus()
    }
  }
  ipcRenderer.on('saved-list',(_,rows,dark)=>{
    entries=rows||[];search.value='';list.replaceChildren()
    if(!rows)return
    document.body.classList.toggle('dark',dark);draw();search.focus()
  })
})
