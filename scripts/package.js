async function build(){
  const {packager}=await import('@electron/packager')
  const [platform=process.platform,arch=process.arch]=process.argv.slice(2)
  await packager({dir:'.',out:'out',name:'Quietfin',platform,arch,overwrite:true,asar:true,
    icon:platform==='win32'&&process.platform!=='win32'?undefined:'assets/fin',
    appBundleId:'app.quietfin.browser',ignore:/^\/(?!desktop|shared|assets|package.json)/})
}
build().catch(error=>{console.error(error);process.exitCode=1})
