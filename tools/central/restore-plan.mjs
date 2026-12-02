export const planRestore=(current,history,validate=x=>x)=>{
 const same=(a,b)=>JSON.stringify(a)===JSON.stringify(b);
 const norm=s=>String(s??'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').trim().toUpperCase();
 const protectedRecord=t=>!!t&&(t.status==='done'||t.status==='review'&&norm(t.maturity).startsWith('HOMOLOGACAO')||t.previousStatus==='done'||!!t.manualStage||!!t.verifiedBy||t.auditConfirmed==='yes'||Object.keys(t).some(k=>k.startsWith('gate512')));
 const originals=new Map(current.map(t=>[t.id,t])),old=new Map(history.map(t=>[t.id,t]));
 if(originals.size!==current.length||old.size!==history.length)throw Error('IDs duplicados no histórico.');
 const next=new Map(originals),rows=new Map(),key=t=>typeof t?.auditKey==='string'?t.auditKey.trim().toLowerCase():'';
 const keys=new Map(current.filter(t=>key(t)).map(t=>[key(t),t.id]));
 for(const id of [...old.keys()].sort((a,b)=>a-b)){
   const prev=old.get(id),cur=originals.get(id);
   if(cur&&same(cur,prev))continue;
   const row={id,disposition:'skipped',reason:'Registro protegido; preserve o histórico e revise separadamente.'};
   if(!protectedRecord(cur)&&!protectedRecord(prev)){
     try{
       const candidate=validate(JSON.parse(JSON.stringify(prev)));
       if(!candidate||candidate.id!==id)throw Error('Registro inválido.');
       const k=key(candidate),owner=keys.get(k);
       if(k&&owner!==undefined&&owner!==id)throw Error('Referência de auditoria já utilizada.');
       if(key(cur)&&keys.get(key(cur))===id)keys.delete(key(cur));
       if(k)keys.set(k,id);
       next.set(id,candidate);row.disposition=cur?'restore':'recover';row.reason=cur?'Recuperação de registro não protegido.':'Recuperação de registro ausente e não protegido.';
     }catch(e){row.reason='Registro incompatível com as regras atuais: '+String(e.message||e).slice(0,180)}
   }
   rows.set(id,row);
 }
 // Recover only records whose references exist in the resulting catalog.
 // A rejected historical-only record can invalidate another candidate; repeat to a fixed point.
 let changed=true;
 while(changed){
   changed=false;
   for(const [id,row]of rows){
     if(!['restore','recover'].includes(row.disposition))continue;
     const t=next.get(id);
     if((t.related||[]).some(r=>!next.has(r))){
       if(originals.has(id))next.set(id,originals.get(id));else next.delete(id);
       row.disposition='skipped';row.reason='O registro histórico contém vínculo ausente no resultado.';changed=true;
     }
   }
 }
 // Recheck uniqueness after reverting linked candidates; preserve current owners.
 changed=true;
 while(changed){
   changed=false;const seen=new Map();
   for(const [id,t]of next){
     const k=key(t);if(!k)continue;
     if(!seen.has(k)){seen.set(k,id);continue}
     const other=seen.get(k),candidates=[id,other].filter(n=>['restore','recover'].includes(rows.get(n)?.disposition));
     if(!candidates.length)throw Error('Referência duplicada no catálogo atual.');
     for(const n of candidates){if(originals.has(n))next.set(n,originals.get(n));else next.delete(n);const r=rows.get(n);r.disposition='skipped';r.reason='Conflito de referência de auditoria após recuperação.';changed=true}
   }
   for(const[id,row]of rows){if(['restore','recover'].includes(row.disposition)&&(next.get(id).related||[]).some(r=>!next.has(r))){if(originals.has(id))next.set(id,originals.get(id));else next.delete(id);row.disposition='skipped';row.reason='Vínculo ausente após recuperação.';changed=true}}
 }
 for(const id of originals.keys())if(!old.has(id))rows.set(id,{id,disposition:'preserve',reason:'Registro criado depois da revisão; será preservado.'});
 const resultRows=[...rows.values()].sort((a,b)=>a.id-b.id);
 return {tasks:[...next.values()],rows:resultRows,counts:{restore:resultRows.filter(r=>r.disposition==='restore').length,recover:resultRows.filter(r=>r.disposition==='recover').length,skipped:resultRows.filter(r=>r.disposition==='skipped').length,preserve:resultRows.filter(r=>r.disposition==='preserve').length,unchanged:current.filter(t=>!rows.has(t.id)).length}};
};
