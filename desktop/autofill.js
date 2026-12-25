const {randomUUID}=require('node:crypto')

function originOf(value){
  try{
    const url=new URL(value)
    if(url.protocol==='https:'&&!url.username&&!url.password)return url.origin
  }catch{}
  return ''
}

const fields=['name','email','tel','street-address','address-level2','address-level1','postal-code','country-name']
function update(entries,request){
  const {id,kind,remove}=request
  const previous=entries.find(entry=>entry.id===id)
  if(id&&!previous)throw new Error('Missing entry')
  const remaining=entries.filter(entry=>entry!==previous)
  if(remove&&previous)return remaining
  const entry={id:id||randomUUID(),kind}
  if(kind==='login'){
    entry.origin=originOf(request.origin)
    entry.username=request.username.trim()
    entry.password=request.password||previous?.password
    if(!entry.origin||!entry.username||!entry.password||entry.username.length>320||entry.password.length>4096||
      previous&&entry.origin!==previous.origin||remaining.some(row=>row.origin===entry.origin&&row.username===entry.username))throw new Error('Invalid login')
  }else if(kind==='contact'){
    for(const field of fields)entry[field]=(request[field]||'').trim().slice(0,400)
    if(!entry.name)throw new Error('Missing name')
  }else throw new Error('Invalid type')
  return [entry,...remaining]
}

async function read(storage,blob){
  if(!await storage.isAsyncEncryptionAvailable()||process.platform==='linux'&&
    ['unknown','basic_text'].includes(storage.getSelectedStorageBackend()))throw new Error('Secure storage unavailable')
  if(!blob)return []
  const {result}=await storage.decryptStringAsync(Buffer.from(blob,'base64'))
  return JSON.parse(result)
}

function fillForm(origin,entry){
  if(window!==window.top||window.origin!==origin||location.origin!==origin||location.protocol!=='https:'||document.visibilityState!=='visible')return false
  const focused=document.activeElement
  const usable=field=>field instanceof HTMLInputElement||field instanceof HTMLTextAreaElement
  const visible=field=>usable(field)&&!field.readOnly&&!field.matches(':disabled')&&field.checkVisibility({opacityProperty:true,visibilityProperty:true})
  if(!visible(focused))return false
  const form=focused.form
  if(form&&new URL(form.getAttribute('action')||location.href,document.baseURI).origin!==origin)return false
  const inputs=form?Array.from(form.elements).filter(visible):[focused]
  const token=field=>field.autocomplete.split(' ').at(-1)
  const changes=[]
  if(entry.kind==='login'){
    if(origin!==entry.origin)return false
    const passwords=inputs.filter(field=>field.type==='password')
    if(passwords.length!==1||['new-password','one-time-code'].includes(token(passwords[0])))return false
    const candidates=inputs.filter(field=>['text','email','tel'].includes(field.type)&&['','on','off','username','email'].includes(token(field)))
    const username=candidates.find(field=>token(field)==='username')||(candidates.length===1?candidates[0]:null)
    if(focused!==username&&focused!==passwords[0])return false
    if(username)changes.push([username,entry.username])
    changes.push([passwords[0],entry.password])
  }else{
    if(!form||!Object.hasOwn(entry,token(focused))||['id','kind'].includes(token(focused)))return false
    for(const field of inputs){
      const key=token(field)
      if(!['text','email','tel','textarea'].includes(field.type)||!['name','email','tel','street-address','address-level2','address-level1','postal-code','country-name'].includes(key))continue
      if(entry[key]&&!field.value)changes.push([field,entry[key]])
    }
  }
  for(const [field,value] of changes)field.value=value
  for(const [field] of changes){
    field.dispatchEvent(new Event('input',{bubbles:true}))
    field.dispatchEvent(new Event('change',{bubbles:true}))
  }
  return changes.length>0
}

module.exports={read,update,originOf,fillForm}
