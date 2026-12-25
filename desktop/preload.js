const {contextBridge,ipcRenderer}=require('electron')
contextBridge.exposeInMainWorld('browserUI',{
  mac:process.platform==='darwin',
  windows:process.platform==='win32',
  vault:request=>ipcRenderer.invoke('vault',request),
  savedState:handler=>ipcRenderer.on('saved-state',(_,open)=>handler(open)),
  send:(name,value)=>ipcRenderer.send('action',name,value),
  listen:handler=>ipcRenderer.on('state',(_,state)=>handler(state)),
  paneLayout:handler=>ipcRenderer.on('pane-layout',(_,geometry)=>handler(geometry)),
  focus:handler=>ipcRenderer.on('focus',(_,region)=>handler(region)),
  notice:handler=>ipcRenderer.on('notice',(_,message)=>handler(message)),
  siteSelection:handler=>ipcRenderer.on('site-selection',(_,open,url,input,step)=>handler(open,url,input,step)),
  downloads:handler=>ipcRenderer.on('downloads',(_,entries)=>handler(entries))
})
window.addEventListener('DOMContentLoaded',()=>{
  if(location.hash==='#rail')return
  const paths={
    settings:'M3 6h5m4 0h9M3 12h10m4 0h4M3 18h3m4 0h11M8 4h4v4H8zM13 10h4v4h-4zM6 16h4v4H6z',
    guest:'M4 20v-2q0-5 8-5t8 5v2M16 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0',
    add:'M12 4v16M4 12h16', close:'M6 6l12 12M18 6L6 18',
    tabs:'M3 4h14v12H3zM7 20h14V8', copy:'M8 8h12v13H8zM4 16V3h12',
    vertical:'M2 4h20v16H2zM9 4v16', stacked:'M2 4h20v16H2zM2 12h20',
    move:'M3 12h17m-6-6 6 6-6 6', back:'M21 12H4m6-6-6 6 6 6',
    merge:'M3 5h3l7 7-7 7H3m10-7h8m-4-4 4 4-4 4',
    reload:'M4 10a8 8 0 1 1 1 7M4 4v6h6',history:'M4 10a8 8 0 1 1 1 7M4 4v6h5m3-3v6l3 2',
    saved:'M6 3h12v18l-6-4-6 4z',pip:'M2 4h20v16H2zM12 12h7v5h-7z',
    apps:'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
    install:'M12 3v12m-5-5 5 5 5-5M4 15v5h16v-5',
    pin:'M14 3l7 7-3 1-5 5-1 4-8-8 4-1 5-5zM8 16l-5 5',
    mute:'M3 9h4l5-5v16l-5-5H3zM16 9l6 6m0-6-6 6',sound:'M3 9h4l5-5v16l-5-5H3zM16 8q4 4 0 8m3-11q6 7 0 14',
    print:'M6 8V3h12v5M6 17H3V8h18v9h-3M6 14h12v7H6z',
    inspect:'M3 16V3h17v8M9 9l12 5-5 2-2 5z',link:'M10 14l4-4m-6 1-3 3a4 4 0 0 0 6 6l3-3m-4-10 3-3a4 4 0 0 1 6 6l-3 3',
    image:'M3 4h18v16H3zM3 17l6-6 5 5 3-3 4 4M16 8h1',
    paste:'M8 5H4v16h16V5h-4M8 3h8v5H8zM8 13h8m-8 4h5',
    cut:'M9 6a3 3 0 1 1-6 0 3 3 0 0 1 6 0M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0M8 8l13 12M8 16 21 4',
    select:'M3 8V3h5m8 0h5v5m0 8v5h-5M8 21H3v-5M7 8h10v8H7z',
    save:'M4 3h13l4 4v14H4zM8 3v6h8V3M8 21v-8h9v8',
    undo:'M4 5v7h7M4 12q14-12 17 6', screenshot:'M3 8V3h5m8 0h5v5m0 8v5h-5M8 21H3v-5M16 12a4 4 0 1 1-8 0 4 4 0 0 1 8 0'
  }
  const canvas=document.createElement('canvas');canvas.width=canvas.height=32
  const pen=canvas.getContext('2d');pen.scale(32/24,32/24)
  pen.lineWidth=1.8;pen.lineCap=pen.lineJoin='round'
  pen.strokeStyle=process.platform==='darwin'?'black':'#71848a'
  const icons={}
  for(const [name,path] of Object.entries(paths)){
    pen.clearRect(0,0,24,24);pen.stroke(new Path2D(path));icons[name]=canvas.toDataURL()
  }
  ipcRenderer.send('menu-icons',icons)
})
