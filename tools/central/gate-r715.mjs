export const createGate=()=>{
 const owned=['gate512Scope','gate512Version','gate512DeliveryHash','gate512Receipt','gate512Proof','gate512Acceptance','gate512Undo'];
 const scopeKeys=['id','title','description','category','origin','kind','source','evidence','evidenceLinks','validation','auditKey','related'];
 const canonical=v=>Array.isArray(v)?'['+v.map(canonical).join(',')+']':v&&typeof v==='object'?'{'+Object.keys(v).sort().filter(k=>v[k]!==undefined).map(k=>JSON.stringify(k)+':'+canonical(v[k])).join(',')+'}':JSON.stringify(v);
 const same=(a,b)=>canonical(a)===canonical(b);
 const sha=async v=>Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',new TextEncoder().encode(canonical(v)))),b=>b.toString(16).padStart(2,'0')).join('');
 const stage=t=>!t?'absent':t.status==='done'?'done':t.status==='review'&&String(t.maturity||'').trim().normalize('NFD').replace(/[\u0300-\u036f]/g,'').toUpperCase().startsWith('HOMOLOGACAO')?'homolog':t.status;
 const protectedStage=s=>s==='homolog'||s==='done';
 const scope=t=>Object.fromEntries(scopeKeys.filter(k=>t?.[k]!==undefined).map(k=>[k,t[k]]));
 const text=v=>typeof v==='string'&&!!v.trim()&&v.length<=12000;
 const date=v=>typeof v==='string'&&Number.isFinite(Date.parse(v));
 const err=(id,message,status=422)=>Object.assign(new Error(`Gate #512 — tarefa #${id}: ${message}`),{status,details:{gate512:true,taskId:id}});
 const safeUrl=v=>{try{const u=new URL(v);return typeof v==='string'&&!/\s/.test(v)&&u.protocol==='https:'&&!u.username&&!u.password?u:null}catch{return null}};
 const archiveOrigins=new Set([
  'https://pgs-central.appwrite.network',
  'https://pgs-central.lucianotoscano.workers.dev',
 ]);
 const record=v=>{
  const u=safeUrl(v);
  if(!u)return false;
  if(archiveOrigins.has(u.origin)){
   return u.pathname==='/api/arquivos'&&!!u.searchParams.get('caminho')&&/^[a-f0-9-]{36}$/i.test(u.searchParams.get('versao')||'');
  }
  return u.origin==='https://github.com'&&/^\/LucianoToscano\/PGS\/blob\/[a-f0-9]{40}\/[^?#]+$/i.test(u.pathname);
 };
 const proof=v=>record(v)||!!safeUrl(v)&&/^https:\/\/github\.com\/LucianoToscano\/PGS\/actions\/runs\/\d+\/job\/\d+\/?$/i.test(v);
 const verifyDelivery=d=>{
  if(!d||!['android','web','infra','administrative','documentation','research'].includes(d.scope)||!text(d.requirement)||!text(d.version)||d.version.length>120||!record(d.evidence)||!date(d.verifiedAt)||!text(d.criteria)||d.test?.result!=='pass'||!proof(d.test?.evidence))return false;
  if(d.scope==='android'){const a=d.artifact,c=d.ci;return /^[a-f0-9]{40}$/i.test(d.builtCommit||'')&&record(d.featureProof)&&c?.sha===d.builtCommit&&c?.result==='success'&&/^https:\/\/github\.com\/LucianoToscano\/PGS\/actions\/runs\/\d+$/i.test(c?.url||'')&&a?.tag===d.version&&/^v\d+\.\d+\.\d+(?:[-.][\w.-]+)?$/.test(a.tag)&&a.releaseUrl===`https://github.com/LucianoToscano/PGS/releases/tag/${d.version}`&&Number.isSafeInteger(a.versionCode)&&a.versionCode>0&&/^[a-z][\w]*(?:\.[a-z][\w]*)+$/i.test(a.packageName||'')&&/^[a-f0-9]{64}$/i.test(a.apkSha256||'')&&/^[a-f0-9]{64}$/i.test(a.signerSha256||'')&&a.signed===true&&a.published===true&&a.viaUpdater===true&&date(a.publishedAt)&&proof(a.signatureProof)&&proof(a.updaterProof)}
  if(d.scope==='web')return text(d.deployment?.id)&&!!safeUrl(d.deployment?.url)&&d.deployment?.active===true&&proof(d.deployment?.evidence);
  return d.executed===true;
 };
 const readGrant=async(db,id,target)=>{const r=await db.prepare('SELECT value FROM central_config WHERE key = ?').bind(`gate512:grant:${id}:${target}`).first();try{return r?.value?JSON.parse(r.value):null}catch{return null}};
 const validGrant=async(db,before,revision)=>{
  if(!before)return null;const g=await readGrant(db,before.id,'homolog');
  if(!g||g.schema!==1||g.taskId!==before.id||(!Number.isSafeInteger(g.revision)||g.revision<1||g.revision>revision)||g.target!=='homolog'||g.from!==stage(before)||g.taskHash!==await sha(before)||!verifyDelivery(g.delivery)||!text(g.reviewedBy)||!date(g.reviewedAt)||!record(g.reviewRecord))return null;
  if(Date.parse(g.reviewedAt)<Date.parse(g.delivery.verifiedAt)||Date.parse(g.reviewedAt)>Date.now()+60000)return null;
  return g;
 };
 const validReceipt=async t=>{const p=t?.gate512Proof;return p&&verifyDelivery(p.delivery)&&p.taskId===t.id&&p.scopeHash===await sha(scope(t))&&t.gate512Scope===p.delivery.scope&&t.gate512Version===p.delivery.version&&t.gate512DeliveryHash===await sha(p.delivery)&&typeof t.gate512Receipt==='string'?p:null};
 const attach=async(next,g,revision,now)=>{
  const d=g.delivery;next.gate512Scope=d.scope;next.gate512Version=d.version;next.gate512DeliveryHash=await sha(d);
  next.gate512Receipt=`gate512:${next.id}:${revision+1}`;
  next.gate512Proof={taskId:next.id,scopeHash:await sha(scope(next)),delivery:d,reviewedBy:g.reviewedBy,reviewedAt:g.reviewedAt,reviewRecord:g.reviewRecord,grantRevision:revision,at:now};
 };
 const recertify=async(db,row,before)=>{
  if(!before||stage(before)!=='homolog')throw err(before?.id||0,'Somente tarefas em Validar podem receber comprovante de entrega.');
  if(await validReceipt(before))return {...before};
  const grant=await validGrant(db,before,row.revision);
  if(!grant)throw err(before.id,'Nenhuma concessão técnica válida para a tarefa atual.');
  const next={...before};
  await attach(next,grant,row.revision,new Date().toISOString());
  return next;
 };
 const compareUndo=t=>Object.fromEntries(Object.entries(t||{}).filter(([k])=>k!=='updated'&&k!=='manualStage'&&!owned.includes(k)));
 const apply=async(db,row,next,before,actor,allowManual=false)=>{
  const from=stage(before),to=stage(next),now=new Date().toISOString(),marker=next.manualStage,changed=from!==to;
  // Restore only the exact preceding server history on a recent authenticated Undo.
  if(changed&&allowManual&&actor?.role==='browser'&&marker?.action==='undo'&&before?.gate512Undo){
   const u=before.gate512Undo,age=Date.now()-Date.parse(u.at);
   if(age>=0&&age<=20000&&u.from===to&&u.to===from&&Number.isSafeInteger(u.revision)&&u.revision<row.revision){
    const h=await db.prepare('SELECT tasks FROM central_history WHERE revision = ?').bind(u.revision).first();
    const prior=h?JSON.parse(h.tasks).find(x=>x.id===next.id):null;
    if(prior&&same(compareUndo(prior),compareUndo(next))&&await sha(prior)===u.beforeHash){
     for(const k of Object.keys(next))delete next[k];Object.assign(next,prior);
     // Restore the original acceptance/receipt, not a fresh one.
     next.updated=now;return {undo:true};
    }
   }
   throw err(next.id,'Desfazer expirou ou a tarefa foi alterada; confira o histórico.');
  }
  if(owned.some(k=>!same(next[k],before?.[k])))throw err(next.id,'campos de comprovante são exclusivos do servidor.');
  const scopedChanged=!!before&&!same(scope(before),scope(next));
  if(from==='done'&&changed&&actor?.role!=='browser'&&(!text(next.auditDecision)||next.auditDecision===before.auditDecision))throw err(next.id,'Reabertura de conclusão exige decisão técnica nova e documentada, ou ação do responsável.',403);
  if(from==='done'&&!changed&&(next.maturity!==before.maturity||!same(next.manualStage,before.manualStage)))throw err(next.id,'O histórico de aceite não pode ser reescrito. Reabra a tarefa antes de alterar o escopo.',403);
  if(!changed){
   if(protectedStage(to)&&before&&(before.gate512Proof||before.verifiedBy==='GPT'||to==='done')&&scopedChanged)throw err(next.id,'reabra a tarefa antes de mudar requisito, evidência ou critério.');
   // Ordinary audit metadata may be updated in a legacy stage; never create an acceptance.
   return {undo:false};
  }
  if(protectedStage(to)){
   if(!before||scopedChanged)throw err(next.id,'grave os requisitos e evidências antes de mudar a etapa.');
   if(to==='homolog'){
    const g=await validGrant(db,before,row.revision);
    if(!g)throw err(next.id,'falta comprovação individual de entrega revisada e vinculada à revisão atual.');
    await attach(next,g,row.revision,now);delete next.gate512Acceptance;
   }else{
    if(from!=='homolog'||actor?.role!=='browser'||!allowManual||marker?.action!=='swipe'||marker.stage!=='done'||marker.status!=='done'||!date(marker.at)||Math.abs(Date.now()-Date.parse(marker.at))>120000)throw err(next.id,'aceite reservado ao responsável autenticado, por ação explícita em Validar.',403);
    const prior=await validReceipt(before);
    if(!prior){const g=await validGrant(db,before,row.revision);if(!g)throw err(next.id,'entrega histórica precisa ser reconciliada antes do aceite.');await attach(next,g,row.revision,now)}
    const d=next.gate512Proof.delivery;
    next.gate512Acceptance={taskId:next.id,by:'responsavel autenticado',at:now,result:'approved',scope:d.scope,version:d.version,requirement:d.requirement,deliveryHash:next.gate512DeliveryHash,method:'explicit-browser-action',physicalAttestation:d.scope==='android'?'declared-by-owner':'not-applicable'};
   }
  }else if(protectedStage(from)){
   for(const k of owned)delete next[k];delete next.verifiedBy;delete next.verifiedAt;
   next.previousStatus=before.status;next.previousMaturity=before.maturity||'';
  }
  if(before&&allowManual&&actor?.role==='browser'&&marker?.action==='swipe'){
   next.gate512Undo={revision:row.revision,at:now,from,to,beforeHash:await sha(before)};
  }else delete next.gate512Undo;
  return {undo:false};
 };
 const availability=async(db,row,t)=>{const s=stage(t),p=await validReceipt(t),g=await validGrant(db,t,row.revision);return {stage:s,deliveryVerified:!!(p||g),scope:(p?.delivery||g?.delivery)?.scope??null,version:(p?.delivery||g?.delivery)?.version??null,canEnterValidation:!protectedStage(s)&&!!g,canConclude:s==='homolog'&&!!(p||g),legacy:protectedStage(s)&&!p,reason:p||g?'Entrega documentada, aceite do responsável separado.':'Entrega individual ainda precisa ser reconciliada.'}};
 return {apply,availability,recertify,sha,scope,stage,verifyDelivery};
};
