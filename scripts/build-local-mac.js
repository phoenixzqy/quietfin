const {execFileSync} = require('node:child_process')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')

const root = path.join(__dirname,'..')
const downloads = path.join(os.homedir(),'Downloads')
const destination = path.join(downloads,'Quietfin.app')
const env = {...process.env}
delete env.QUIETFIN_MAC_IDENTITY
delete env.QUIETFIN_NOTARY_PROFILE
const run = (command,args) => execFileSync(command,args,{cwd:root,env,stdio:'inherit'})

function existingApp(){
  const entry = fs.lstatSync(destination,{throwIfNoEntry:false})
  if(!entry) return false
  if(!entry.isDirectory()) throw new Error(`Not a Quietfin bundle: ${destination}`)
  const plist = path.join(destination,'Contents','Info.plist')
  const id = execFileSync('/usr/libexec/PlistBuddy',['-c','Print :CFBundleIdentifier',plist],{encoding:'utf8'}).trim()
  if(id!=='app.quietfin.browser') throw new Error(`Not a Quietfin bundle: ${destination}`)
  return true
}

function build(){
  const {platform,arch} = process
  if(platform!=='darwin'||!['arm64','x64'].includes(arch)) throw new Error('Use Node 24 on an Apple silicon or Intel Mac.')
  existingApp()
  run('npm',['ci','--prefer-offline'])
  run('npm',['run','check'])
  run('npm',['run','pack','--','darwin',arch])
  const bundle = path.join(root,'out',`Quietfin-darwin-${arch}`,'Quietfin.app')
  const stage = fs.mkdtempSync(path.join(downloads,'.quietfin-build-'))
  const next = path.join(stage,'Quietfin.app')
  const previous = path.join(stage,'previous.app')
  let keepStage = false
  try{
    run('ditto',[bundle,next])
    run('codesign',['--force','--deep','--sign','-','--preserve-metadata=entitlements,flags,runtime',next])
    run('codesign',['--verify','--deep','--strict',next])
    const replacing = existingApp()
    if(replacing) fs.renameSync(destination,previous)
    try{
      fs.renameSync(next,destination)
    }catch(error){
      if(replacing){
        try{fs.renameSync(previous,destination)}catch{
          keepStage = true
          console.error(`Could not restore the previous app. It is still at ${previous}`)
        }
      }
      throw error
    }
  }finally{
    if(!keepStage) fs.rmSync(stage,{recursive:true})
  }
  console.log(`Local test build: ${destination}`)
}

try{build()}catch(error){console.error(error.message);process.exitCode=1}
