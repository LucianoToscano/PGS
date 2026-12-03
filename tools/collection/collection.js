'use strict';
// PGS standalone collection helper: no network, game access or persistence.
function createCollectionTools() {
  'use strict';
  const MAX_BYTES=8*1024*1024, MAX_ROWS=20000, BATCH=250;
  const fail=m=>{throw Error(m);};
  const object=v=>v!==null&&typeof v==='object'&&!Array.isArray(v);
  function integer(v,min,max,label){if(v==null||v===-1)return null;if(!Number.isSafeInteger(v)||v<min||v>max)fail(label);return v;}
  function string(v,label,max=256){if(v==null)return '';if(typeof v!=='string'||v.length>max)fail(label);return v;}
  function flag(v,label){if(v==null)return null;if(typeof v!=='boolean')fail(label);return v;}
  function row(r){
    if(!object(r))fail('Invalid collection row');
    const dex=integer(r.dex,1,1025,'Invalid dex');if(dex===null)fail('Missing dex');
    let half=integer(r.levelHalf,2,200,'Invalid levelHalf');
    if(r.level!=null&&r.level!==-1){
      if(typeof r.level!=='number'||!Number.isFinite(r.level)||!Number.isInteger(r.level*2)||r.level<1||r.level>100)fail('Invalid level');
      if(half!==null&&half!==r.level*2)fail('Conflicting level');half=r.level*2;
    }
    const size=r.size??null;if(![null,'normal','xxl','xxs'].includes(size))fail('Invalid size');
    const charged=r.charged??[];if(!Array.isArray(charged)||charged.length>2)fail('Invalid charged moves');
    return Object.freeze({dex,name:string(r.name,'Invalid name'),speciesId:string(r.speciesId,'Invalid speciesId',80),
      cp:integer(r.cp,0,1000000,'Invalid CP'),levelHalf:half,
      atk:integer(r.atk,0,15,'Invalid attack IV'),def:integer(r.def,0,15,'Invalid defense IV'),hp:integer(r.hp,0,15,'Invalid stamina IV'),
      shadow:flag(r.shadow,'Invalid shadow'),shiny:flag(r.shiny,'Invalid shiny'),size,
      background:flag(r.background,'Invalid background'),specialMove:flag(r.specialMove,'Invalid special move'),
      fast:string(r.fast,'Invalid fast move',80),charged:Object.freeze([string(charged[0],'Invalid charged move',80),string(charged[1],'Invalid charged move',80)])});
  }
  function utf8Bytes(s){let n=0;for(const c of s){const cp=c.codePointAt(0);n+=cp<128?1:cp<2048?2:cp<65536?3:4;if(n>MAX_BYTES)break;}return n;}
  function parseSnapshot(text){
    if(typeof text!=='string'||text.length>MAX_BYTES||utf8Bytes(text)>MAX_BYTES)fail('Snapshot exceeds 8 MiB');
    const raw=JSON.parse(text),records=Array.isArray(raw)?raw:object(raw)&&raw.schema===1?raw.records:null;
    if(!Array.isArray(records)||records.length>MAX_ROWS)fail('Invalid snapshot or too many records');return records;
  }
  const defaultYield=()=>new Promise(resolve=>setTimeout(resolve,0));
  async function inBatches(rows,visit,options={}){
    if(!Array.isArray(rows)||rows.length>MAX_ROWS)fail('Invalid batch input');
    const {cancelled=()=>false,yieldNow=defaultYield,progress=()=>{}}=options;
    for(let start=0;start<rows.length;start+=BATCH){if(cancelled())return false;const end=Math.min(start+BATCH,rows.length);
      for(let i=start;i<end;i++)visit(rows[i],i);progress(end,rows.length);await yieldNow();}
    return !cancelled();
  }
  async function importSnapshot(text,options={}){
    const input=parseSnapshot(text),output=[];
    const complete=await inBatches(input,(r,i)=>{try{output.push(row(r));}catch(e){fail('Row '+(i+1)+': '+e.message);}},options);
    return complete?Object.freeze(output):null;
  }
  function fold(s){
    let out='',latin=false;for(const c of String(s).normalize('NFD').toLowerCase()){
      if(/\p{M}/u.test(c)){if(!latin)out+=c;continue;}latin=/\p{Script=Latin}/u.test(c);out+=c;
    }return out.normalize('NFC').replace(/[\p{White_Space}\u200b]+/gu,' ').trim();
  }
  function filters(f={}){
    if(!object(f))fail('Invalid filters');const iv=f.iv??'any',size=f.size??'any',query=f.query??'';
    if(!['any','hundo','nundo','pvp','three'].includes(iv)||!['any','xxl','xxs'].includes(size)||typeof query!=='string'||query.length>256)fail('Invalid filters');
    for(const k of ['shiny','shadow','background','specialMove'])if(Object.prototype.hasOwnProperty.call(f,k)&&typeof f[k]!=='boolean')fail('Invalid filter flag');
    return {iv,size,query,shiny:f.shiny===true,shadow:f.shadow===true,background:f.background===true,specialMove:f.specialMove===true};
  }
  function buildGameSearch(f={},dexText=''){
    const q=filters(f),terms=[],presets={any:'',hundo:'4*',nundo:'0attack&0defense&0hp',pvp:'0attack&4defense&4hp',three:'3*'};
    if(presets[q.iv])terms.push(presets[q.iv]);if(q.shiny)terms.push('shiny');if(q.shadow)terms.push('shadow');if(q.size!=='any')terms.push(q.size);if(q.background)terms.push('background');if(q.specialMove)terms.push('@special');
    const dex=string(dexText,'Invalid dex search',16).normalize('NFKC').trim();
    if(dex){if(!/^[0-9]{1,4}$/.test(dex)||Number(dex)<1||Number(dex)>1025)fail('Invalid dex search');terms.push(String(Number(dex)));}
    return terms.join('&');
  }
  function matches(r,q){
    if(q.size!=='any'&&r.size!==q.size)return false;
    for(const k of ['shiny','shadow','background','specialMove'])if(q[k]&&r[k]!==true)return false;
    if(q.iv!=='any'){
      if([r.atk,r.def,r.hp].some(x=>x===null))return false;const sum=r.atk+r.def+r.hp;
      if(q.iv==='hundo'&&sum!==45||q.iv==='nundo'&&sum!==0||q.iv==='pvp'&&!(r.atk===0&&r.def===15&&r.hp===15)||q.iv==='three'&&!(sum>=37&&sum<=44))return false;
    }
    const hay=fold([r.name,r.dex,r.speciesId,r.fast,...r.charged].join(' '));return fold(q.query).split(' ').every(term=>hay.includes(term));
  }
  async function preview(rows,f,options={}){
    const q=filters(f),sample=[];let matched=0;const limit=options.limit??100;
    if(!Number.isInteger(limit)||limit<1||limit>200)fail('Invalid preview limit');
    const complete=await inBatches(rows,r=>{if(matches(r,q)){matched++;if(sample.length<limit)sample.push(r);}},options);
    return complete?{matched,sample,truncated:matched>sample.length}:null;
  }
  function csvCell(v){
    if(v==null)return '';let s=String(v);
    if(typeof v==='string'&&(/^[\s\u0000-\u001f]*[=+\-@]/u.test(s)||/^[\t\r\n]/.test(s)))s="'"+s;
    return /[",\r\n]/.test(s)?'"'+s.replace(/"/g,'""')+'"':s;
  }
  const COLUMNS=['dex','name','speciesId','cp','level','atk','def','hp','shadow','shiny','size','background','specialMove','fast','charged1','charged2'];
  function csvRow(r){return [r.dex,r.name,r.speciesId,r.cp,r.levelHalf===null?null:r.levelHalf/2,r.atk,r.def,r.hp,r.shadow,r.shiny,r.size,r.background,r.specialMove,r.fast,...r.charged].map(csvCell).join(',');}
  function moveId(raw){
    if(/^[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)*$/.test(raw)&&raw!=='MOVE_UNSET')return raw;
    const m=/^V[0-9]+Move([A-Za-z][A-Za-z0-9]*)$/.exec(raw);
    return m?m[1].replace(/([A-Z])([A-Z][a-z])/g,'$1_$2').replace(/([a-z0-9])([A-Z])/g,'$1_$2').toUpperCase():'';
  }
  function pvpokeRow(r){
    if(!/^[a-z][a-z0-9_]*(?:-[a-z0-9_]+)*$/.test(r.speciesId)||r.shadow===null||r.levelHalf===null||r.levelHalf>102||[r.atk,r.def,r.hp].some(v=>v===null))return null;
    let species=r.speciesId;if(species.endsWith('-shadow')&&!r.shadow)return null;if(r.shadow&&!species.endsWith('-shadow'))species+='-shadow';
    const fast=moveId(r.fast),charge=moveId(r.charged[0]),second=r.charged[1]?moveId(r.charged[1]):'none';
    return !fast||!charge||!second?null:[species,fast,charge,second,r.levelHalf/2,r.atk,r.def,r.hp].join(',');
  }
  async function exportRows(rows,format,options={}){
    if(!['csv','json','pvpoke'].includes(format))fail('Invalid export format');let skipped=0,count=0;
    const parts=format==='csv'?[COLUMNS.join(',')+'\r\n']:format==='json'?['{"schema":1,"records":[']:[];
    const f=options.filters===undefined?null:filters(options.filters);
    const complete=await inBatches(rows,r=>{if(f&&!matches(r,f))return;
      if(format==='pvpoke'){const line=pvpokeRow(r);if(line===null){skipped++;return;}parts.push(line+'\n');}
      else if(format==='csv')parts.push(csvRow(r)+'\r\n');else parts.push((count?',':'')+JSON.stringify(r));count++;},options);
    if(!complete)return null;if(format==='json')parts.push(']}\n');return {parts,count,skipped,format};
  }
  return Object.freeze({MAX_BYTES,MAX_ROWS,BATCH,parseSnapshot,row,importSnapshot,fold,filters,buildGameSearch,matches,preview,csvCell,moveId,pvpokeRow,exportRows});
}
const PgsCollection = createCollectionTools();
if (typeof module === 'object' && module.exports) module.exports = PgsCollection;
