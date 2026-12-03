'use strict';
(() => {
  const c=PgsCollection, el=id=>document.getElementById(id);
  let rows=null, generation=0, url=null;
  const display=v=>v==null||v===''?'—':String(v);
  function clearDownload(){if(url)URL.revokeObjectURL(url);url=null;el('download').hidden=true;el('download').removeAttribute('href');}
  function status(text,error=false){el('status').textContent=text;el('status').dataset.error=String(error);}
  function current(){return {iv:el('iv').value,size:el('size').value,query:el('query').value,
    shiny:el('shiny').checked,shadow:el('shadow').checked,background:el('background').checked,specialMove:el('specialMove').checked};}
  function begin(){
    const id=++generation;clearDownload();el('cancel').disabled=false;el('progress').value=0;el('progress').max=1;
    return {id,cancelled:()=>id!==generation,progress:(done,total)=>{if(id===generation){el('progress').max=Math.max(total,1);el('progress').value=done;}}};
  }
  function end(op){if(!op.cancelled())el('cancel').disabled=true;}
  function render(result){
    const body=el('rows');body.replaceChildren();
    el('count').textContent=result?result.matched+' registro(s) correspondente(s)'+(result.truncated?' · mostrando os primeiros '+result.sample.length:'')+'.':'Nenhum resultado.';
    if(!result)return;
    const fragment=document.createDocumentFragment();
    for(const r of result.sample){
      const tr=document.createElement('tr');
      for(const value of [r.dex,r.name||r.speciesId||'#'+r.dex,r.cp,r.levelHalf===null?null:r.levelHalf/2,
        [r.atk,r.def,r.hp].map(display).join('/'),r.size,[r.fast,...r.charged].filter(Boolean).join(' · ')]){
        const td=document.createElement('td');td.textContent=display(value);tr.appendChild(td);
      }
      fragment.appendChild(tr);
    }
    body.appendChild(fragment);
  }
  async function load(read){
    const op=begin();status('Lendo arquivo local…');
    try{
      const text=await read();if(op.cancelled())return;
      const next=await c.importSnapshot(text,op);if(!next||op.cancelled())return;
      const view=await c.preview(next,current(),op);if(!view||op.cancelled())return;
      rows=next;render(view);status(rows.length+' registro(s) carregado(s). Campos ausentes permanecem desconhecidos.');
    }catch(e){if(!op.cancelled())status('Arquivo recusado. Coleção anterior preservada. '+e.message,true);}
    finally{end(op);}
  }
  el('source').addEventListener('change',()=>{
    const file=el('source').files[0];if(!file)return;
    if(file.size>c.MAX_BYTES){status('Arquivo acima de 8 MiB. Coleção anterior preservada.',true);el('source').value='';return;}
    void load(()=>file.text());el('source').value='';
  });
  el('demo').addEventListener('click',()=>void load(async()=>JSON.stringify([
    {dex:25,name:'Pikachu (exemplo)',speciesId:'pikachu',cp:500,level:20.5,atk:0,def:15,hp:15,shadow:false,shiny:true,size:'xxl',fast:'THUNDER_SHOCK',charged:['WILD_CHARGE']},
    {dex:669,name:'Flabébé (exemplo)',cp:200,size:'xxs',shadow:false,shiny:false},
    {dex:1,name:'Bulbasaur (exemplo)',speciesId:'bulbasaur',cp:300,level:15,atk:15,def:15,hp:15,shadow:false,shiny:false,fast:'VINE_WHIP',charged:['SEED_BOMB']}
  ])));
  el('cancel').addEventListener('click',()=>{generation++;clearDownload();el('cancel').disabled=true;el('progress').value=0;status('Operação cancelada. Nenhum resultado parcial salvo.');});
  el('clear').addEventListener('click',()=>{generation++;clearDownload();rows=null;render(null);el('cancel').disabled=true;el('progress').value=0;status('Coleção removida da memória desta página.');});
  el('preview').addEventListener('click',async()=>{
    if(rows===null){status('Carregue uma coleção primeiro.',true);return;}
    const op=begin();status('Filtrando coleção…');
    try{const result=await c.preview(rows,current(),op);if(result&&!op.cancelled()){render(result);status('Prévia pronta.');}}
    catch(e){if(!op.cancelled())status(e.message,true);}finally{end(op);}
  });
  el('generate').addEventListener('click',()=>{
    try{el('expression').value=c.buildGameSearch(current(),el('dex').value);}
    catch(e){el('expression').value='';status('Busca inválida: '+e.message,true);}
  });
  el('reset').addEventListener('click',()=>{
    generation++;el('cancel').disabled=true;el('progress').value=0;
    for(const k of ['query','dex','expression'])el(k).value='';
    for(const k of ['iv','size'])el(k).value='any';
    for(const k of ['shiny','shadow','background','specialMove'])el(k).checked=false;
    clearDownload();status('Filtros limpos. Clique em Filtrar coleção para atualizar a prévia.');
  });
  for(const k of ['query','dex','iv','size','shiny','shadow','background','specialMove','scope','format'])el(k).addEventListener('input',()=>{generation++;clearDownload();el('cancel').disabled=true;el('progress').value=0;el('expression').value='';status('Seleção alterada. Atualize a prévia ou gere a busca novamente.');});
  el('export').addEventListener('click',async()=>{
    if(rows===null){status('Carregue uma coleção primeiro.',true);return;}
    const op=begin(),format=el('format').value;status('Preparando arquivo em lotes…');
    try{
      const result=await c.exportRows(rows,format,{...op,filters:el('scope').value==='filtered'?current():undefined});
      if(!result||op.cancelled())return;
      if(result.count===0&&result.skipped>0){status('Nenhum registro compatível; '+result.skipped+' incompleto(s). Nada será baixado.',true);return;}
      const mime=format==='json'?'application/json;charset=utf-8':'text/csv;charset=utf-8';
      url=URL.createObjectURL(new Blob(result.parts,{type:mime}));
      const a=el('download');a.href=url;a.download='pgs-'+(format==='pvpoke'?'pvpoke.csv':format==='csv'?'colecao.csv':'colecao.json');a.hidden=false;
      a.textContent='Baixar '+result.count+' registro(s)'+(result.skipped?' (excluídos '+result.skipped+' incompletos)':'');
      status('Arquivo preparado: '+result.count+' registro(s); '+result.skipped+' incompatível(is). Revise e clique em Baixar para salvar.');
    }catch(e){if(!op.cancelled())status(e.message,true);}finally{end(op);}
  });
  window.addEventListener('pagehide',clearDownload);
})();
