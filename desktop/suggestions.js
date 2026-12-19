function visitedSites(history,details,input){
  const query=input.trim().toLowerCase().replace(/^https?:\/\//,'').replace(/^www\./,'')
  const matches=[]
  for(const url of history){
    if(!URL.canParse(url))continue
    const page=new URL(url)
    if(!['https:','http:'].includes(page.protocol)||page.username||page.password)continue
    const host=page.host.replace(/^www\./,'')
    const title=details?.[url]?.title||page.host
    const rank=host.startsWith(query)?0:host.includes(query)?1:title.toLowerCase().includes(query)?2:
      (host+page.pathname).toLowerCase().includes(query)?3:-1
    if(rank>=0)matches.push({url,title,host,rank,icon:details?.[url]?.icon})
  }
  const seen=new Set(),result=[]
  for(const match of matches.sort((first,second)=>first.rank-second.rank)){
    const key=query?match.url:match.host
    if(seen.has(key))continue
    seen.add(key);result.push(match)
    if(result.length===6)break
  }
  return result
}
module.exports=visitedSites
