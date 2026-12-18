const {contextBridge,ipcRenderer}=require('electron')
contextBridge.exposeInMainWorld('browserUI',{
  send:(name,value)=>ipcRenderer.send('action',name,value),
  listen:handler=>ipcRenderer.on('state',(_,state)=>handler(state)),
  focus:handler=>ipcRenderer.on('focus',handler)
})
