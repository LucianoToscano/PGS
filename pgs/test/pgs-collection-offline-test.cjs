'use strict';
const c = require('../../tools/collection/collection.js');
async function runCollectionTests(c,log=()=>{}){
  const opts={yieldNow:async()=>{}},assert=(ok,m='assertion')=>{if(!ok)throw Error(m);},same=(a,b)=>assert(JSON.stringify(a)===JSON.stringify(b),JSON.stringify(a)+' != '+JSON.stringify(b));
  const rejects=async fn=>{let failed=false;try{await fn();}catch(e){failed=true;}assert(failed,'expected rejection');};
  const example={dex:25,name:'Pikachu',speciesId:'pikachu',cp:500,levelHalf:41,atk:0,def:15,hp:15,shadow:false,shiny:false,size:'xxl',fast:'THUNDER_SHOCK',charged:['WILD_CHARGE','']},r=c.row(example);
  const suite=[
    ['schema and privacy allowlist',()=>{const x=c.row({...example,nickname:'private',token:'secret'});assert(!('nickname'in x)&&!('token'in x));same(x.levelHalf,41);assert(Object.isFrozen(x)&&Object.isFrozen(x.charged));}],
    ['unknown stays unknown',()=>{const x=c.row({dex:1,levelHalf:-1,atk:-1});same([x.name,x.cp,x.atk,x.shadow,x.levelHalf],['',null,null,null,null]);}],
    ['invalid numeric types',async()=>{for(const bad of [{dex:true},{dex:0},{atk:16},{atk:'15'},{level:12.25},{level:21},{cp:Infinity},{shadow:0},{charged:['A','B','C']},{size:'xxl&xxs'}])await rejects(()=>c.row({...example,...bad}));}],
    ['bounded input and schema',async()=>{await rejects(()=>c.parseSnapshot(' '.repeat(c.MAX_BYTES+1)));await rejects(()=>c.parseSnapshot('é'.repeat(c.MAX_BYTES/2+1)));await rejects(()=>c.parseSnapshot('{"schema":2,"records":[]}'));await rejects(()=>c.parseSnapshot(JSON.stringify(Array.from({length:c.MAX_ROWS+1},()=>({dex:1})))));}],
    ['JSON input formats',async()=>{same((await c.importSnapshot(JSON.stringify([example]),opts))[0],r);same((await c.importSnapshot(JSON.stringify({schema:1,records:[example]}),opts))[0],r);}],
    ['invalid row aborts import',async()=>{await rejects(()=>c.importSnapshot(JSON.stringify([example,{dex:0}]),opts));}],
    ['exclusive size and dex generation',()=>{same(c.buildGameSearch({iv:'hundo',size:'xxs',shiny:true},'\u00a0０２５\u2003'),'4*&shiny&xxs&25');same(c.buildGameSearch({size:'xxl'}),'xxl');}],
    ['search injection rejected',async()=>{for(const d of ['25&shiny','0','1026','25,26'])await rejects(()=>c.buildGameSearch({},d));await rejects(()=>c.buildGameSearch({size:'both'}));}],
    ['Unicode search preserves other scripts',()=>{same(c.fold('  Flabébé\u00a0ÉTÉ  '),'flabebe ete');assert(c.fold('й')!==c.fold('и'));assert(c.fold('が')!==c.fold('か'));}],
    ['local filters and exact IV',()=>{assert(c.matches(r,c.filters({iv:'pvp',size:'xxl',query:'PIKA 25'})));assert(!c.matches(r,c.filters({size:'xxs'})));assert(!c.matches(c.row({dex:1}),c.filters({iv:'nundo'})));}],
    ['three star boundaries',()=>{for(const [ivs,want] of [[[12,12,12],false],[[13,12,12],true],[[15,15,14],true],[[15,15,15],false]])same(c.matches(c.row({dex:1,atk:ivs[0],def:ivs[1],hp:ivs[2]}),c.filters({iv:'three'})),want);}],
    ['preview limits and count',async()=>{const x=await c.preview(Array(610).fill(r),{},{...opts,limit:17});same([x.matched,x.sample.length,x.truncated],[610,17,true]);}],
    ['preview cancellation and yields',async()=>{let turns=0;const x=await c.preview(Array(610).fill(r),{},{yieldNow:async()=>{turns++;},cancelled:()=>turns>=1});same([x,turns],[null,1]);}],
    ['CSV quoting and formula safety',()=>{same(c.csvCell('a,"b"\n'),'"a,""b""\n"');same(c.csvCell(' \u0001=1+1'),"' \u0001=1+1");same(c.csvCell(0),'0');same(c.csvCell(null),'');}],
    ['CSV columns and filtered rows',async()=>{const x=await c.exportRows([r,c.row({dex:1})],'csv',{...opts,filters:{size:'xxl'}});same(x.count,1);assert(x.parts[0].startsWith('dex,name,speciesId,cp,level'));assert(x.parts.join('').includes('25,Pikachu,pikachu,500,20.5,0,15,15'));}],
    ['JSON Unicode and control chars round trip',async()=>{const raw=c.row({...example,name:'Flabébé "a"\n\u0001'});const x=await c.exportRows([raw],'json',opts);same((await c.importSnapshot(x.parts.join(''),opts))[0],raw);}],
    ['PvPoke row exact format',()=>{same(c.pvpokeRow(r),'pikachu,THUNDER_SHOCK,WILD_CHARGE,none,20.5,0,15,15');same(c.pvpokeRow(c.row({...example,shadow:true})).split(',')[0],'pikachu-shadow');same(c.moveId('V0224MovePoisonJabFast'),'POISON_JAB_FAST');same(c.moveId('V0100MoveXScissor'),'X_SCISSOR');}],
    ['PvPoke unknown and malformed skipped',async()=>{const x=await c.exportRows([r,c.row({...example,speciesId:''}),c.row({...example,levelHalf:-1}),c.row({...example,fast:'123'}),c.row({...example,shadow:null})],'pvpoke',opts);same([x.count,x.skipped],[1,4]);}],
    ['export chunking and cancellation',async()=>{let turns=0;let done=await c.exportRows(Array(1001).fill(r),'json',{yieldNow:async()=>{turns++;}});same([done.count,turns],[1001,5]);same(JSON.parse(done.parts.join('')).records.length,1001);turns=0;done=await c.exportRows(Array(1001).fill(r),'csv',{yieldNow:async()=>{turns++;},cancelled:()=>turns>=2});same([done,turns],[null,2]);}],
    ['empty snapshot and export',async()=>{same(await c.importSnapshot('[]',opts),[]);const x=await c.exportRows([],'json',opts);same(JSON.parse(x.parts.join('')),{schema:1,records:[]});}]
  ];
  for(const [name,fn] of suite){await fn();log(name);}return suite.length;
}
runCollectionTests(c, name => console.log('PASS: '+name)).then(n=>console.log(n+' collection tests passed')).catch(e=>{console.error(e);process.exitCode=1;});
