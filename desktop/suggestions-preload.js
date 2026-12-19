const {ipcRenderer}=require('electron')
ipcRenderer.on('matches',(_,rows,selected,dark)=>{
  const list=document.querySelector('[role=listbox]')
  document.body.classList.toggle('dark',!!dark)
  list.replaceChildren()
  rows.forEach(({title,url,host,icon},index)=>{
    const row=document.createElement('div')
    row.role='option';row.setAttribute('aria-selected',String(selected===index))
    const image=document.createElement(icon?.startsWith('data:image/png;base64,')?'img':'span')
    if(image.tagName==='IMG'){image.alt='';image.src=icon}else image.textContent=host[0].toUpperCase()
    const heading=document.createElement('strong'),address=document.createElement('small')
    heading.textContent=title;address.textContent=url
    const remove=document.createElement('button')
    remove.textContent='×';remove.title='Remove from history'
    remove.setAttribute('aria-label',`Remove from history: ${title}`)
    remove.onmousedown=event=>{event.stopPropagation();event.preventDefault()}
    remove.onclick=()=>ipcRenderer.send('remove-site',url)
    row.append(image,heading,address,remove)
    row.onmousedown=event=>{if(event.button===0){event.preventDefault();ipcRenderer.send('choose-site',url)}}
    list.append(row)
  })
})
