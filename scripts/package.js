async function build(){
  const {packager}=await import('@electron/packager')
  const [platform=process.platform,arch=process.arch]=process.argv.slice(2)
  const identity=process.env.QUIETFIN_MAC_IDENTITY
  const keychainProfile=process.env.QUIETFIN_NOTARY_PROFILE
  const signMac=platform==='darwin' && (identity || keychainProfile)
  if(signMac && (process.platform!=='darwin' || !identity || !keychainProfile)){
    throw new Error('Use a Mac with both Developer ID and a notarytool keychain profile.')
  }
  await packager({dir:'.',out:'out',name:'Quietfin',platform,arch,overwrite:true,asar:true,
    ...(signMac?{osxSign:{identity,hardenedRuntime:true},osxNotarize:{keychainProfile}}:{}),
    icon:platform==='win32'&&process.platform!=='win32'?undefined:'assets/fin',
    appBundleId:'app.quietfin.browser',ignore:/^\/(?!desktop|shared|assets|package.json)/})
}
build().catch(error=>{console.error(error);process.exitCode=1})
