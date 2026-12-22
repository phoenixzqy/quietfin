const gap=8,limit=4
const modes=['side-by-side','stacked']
const groups=node=>Number.isInteger(node)?[node]:[...groups(node.first),...groups(node.second)]

function restore(saved){
  if(!saved)return null
  const tree=saved.tree??{mode:saved.mode,ratio:saved.ratio??.5,first:0,second:1}
  const seen=new Set()
  function valid(node,depth){
    if(Number.isInteger(node)){
      if(node<0||node>=limit||seen.has(node))return false
      seen.add(node);return true
    }
    return depth<limit-1&&modes.includes(node?.mode)&&Number.isFinite(node.ratio)&&
      valid(node.first,depth+1)&&valid(node.second,depth+1)
  }
  return valid(tree,0)&&seen.size>1?tree:null
}
function replace(node,target,replacement){
  if(Number.isInteger(node))return node===target?replacement:node
  const first=replace(node.first,target,replacement),second=replace(node.second,target,replacement)
  if(first===null||second===null)return first??second
  return {...node,first,second}
}
function minimum(node){
  if(Number.isInteger(node))return {width:200,height:140}
  const first=minimum(node.first),second=minimum(node.second)
  return node.mode==='stacked'?
    {width:Math.max(first.width,second.width),height:first.height+gap+second.height}:
    {width:first.width+gap+second.width,height:Math.max(first.height,second.height)}
}
function divide(tree,target,mode,space){
  const ids=groups(tree)
  if(ids.length>=limit||!ids.includes(target)||!modes.includes(mode))return null
  const id=[0,1,2,3].find(value=>!ids.includes(value))
  const next=replace(tree,target,{mode,first:target,second:id,ratio:.5})
  const required=minimum(next)
  return required.width<=space.width&&required.height<=space.height?{tree:next,id}:null
}
function measure(tree,space){
  const boxes={},handles=[]
  function visit(node,box){
    if(Number.isInteger(node)){boxes[node]=box;return}
    const stacked=node.mode==='stacked',axis=stacked?'y':'x',size=stacked?'height':'width'
    const length=box[size]-gap,first=minimum(node.first)[size],second=minimum(node.second)[size]
    const low=length<first+second?first/(first+second):first/length
    const high=length<first+second?low:1-second/length
    const ratio=Math.max(low,Math.min(high,node.ratio)),offset=Math.round(length*ratio)
    handles.push({node,stacked,origin:box[axis],length,ratio,low,high,
      box:{...box,[axis]:box[axis]+offset,[size]:gap}})
    visit(node.first,{...box,[size]:offset})
    visit(node.second,{...box,[axis]:box[axis]+offset+gap,[size]:length-offset})
  }
  visit(tree,{x:0,y:0,...space})
  return {boxes,handles}
}
module.exports={groups,restore,replace,divide,measure,limit}
