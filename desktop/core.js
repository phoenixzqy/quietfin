const crypto = require('node:crypto')
function web(url) {
  try { return /^https?:$/.test(new URL(url).protocol) } catch { return false }
}
const engines={DuckDuckGo:'https://duckduckgo.com/?q=',Google:'https://www.google.com/search?q=',Bing:'https://www.bing.com/search?q=',Brave:'https://search.brave.com/search?q='}
function destination(input,engine) {
  const value = input.trim()
  if (!value) return ''
  if (web(value)) return new URL(value).href
  if (/^[^\s/?#]+(?:\.[^\s/?#]+|:\d+)(?:[/?#]|$)/.test(value) && web('https://' + value)) return new URL('https://' + value).href
  return (Object.hasOwn(engines,engine)?engines[engine]:engines.DuckDuckGo)+encodeURIComponent(value)
}
function derive(password, salt = crypto.randomBytes(16).toString('hex')) {
  return {salt, key:crypto.scryptSync(password,salt,32,{N:65536,maxmem:128*1024*1024})}
}
function seal(data, secret) {
  if(!secret) return JSON.stringify({data})
  const iv = crypto.randomBytes(12)
  const cipher = crypto.createCipheriv('aes-256-gcm',secret.key,iv)
  const body = Buffer.concat([cipher.update(JSON.stringify(data)),cipher.final()])
  return JSON.stringify({salt:secret.salt,iv:iv.toString('hex'),body:body.toString('base64'),tag:cipher.getAuthTag().toString('hex')})
}
function open(record,secret) {
  if(!record.salt) return record.data
  const cipher = crypto.createDecipheriv('aes-256-gcm',secret.key,Buffer.from(record.iv,'hex'))
  cipher.setAuthTag(Buffer.from(record.tag,'hex'))
  return JSON.parse(Buffer.concat([cipher.update(Buffer.from(record.body,'base64')),cipher.final()]).toString())
}
module.exports = {web,destination,engines,derive,seal,open}
