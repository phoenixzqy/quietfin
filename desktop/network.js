function configureNetwork(app,provider){
  app.configureHostResolver({
    enableBuiltInResolver:true,
    enableAdditionalDnsQueryTypes:true,
    secureDnsMode:provider==='cloudflare'?'secure':'automatic',
    secureDnsServers:provider==='cloudflare'?['https://cloudflare-dns.com/dns-query']:[]
  })
}
module.exports=configureNetwork
