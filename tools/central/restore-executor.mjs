export async function executeSafeRestore({actor,row,historical,planHash,makePlan,verifyStage,writeBackup,readBackup,persist,highId}){
 const fail=(status,message)=>{throw Object.assign(new Error(message),{status})};
 if(actor?.role!=='browser')fail(403,'Recuperação seletiva disponível ao responsável autenticado.');
 const plan=await makePlan(row,historical);
 if(typeof planHash!=='string'||planHash!==plan.hash)fail(409,'A prévia mudou. Compare as revisões novamente.');
 const current=JSON.parse(row.tasks),previous=new Map(current.map(t=>[t.id,t])),nextById=new Map(plan.tasks.map(t=>[t.id,t]));
 for(const r of plan.rows.filter(x=>['restore','recover'].includes(x.disposition))){
  const next=nextById.get(r.id);
  if(!next)fail(422,'Registro elegível ausente no plano.');
  await verifyStage(next,previous.get(r.id));
 }
 if(plan.counts.restore+plan.counts.recover===0)return {row,restore:plan.counts};
 // The backup must be readable and match the exact pre-write state even when newly written.
 const backup=await writeBackup(row),snapshot=await readBackup(row.revision);
 if(!snapshot||snapshot.revision!==row.revision||JSON.stringify(snapshot.tasks)!==row.tasks||snapshot.highId!==highId)fail(409,'Backup anterior não confirmado ou divergente. Nenhum registro recuperado.');
 // The production dependency commits via compare-and-swap and preserves the monotonic highId.
 const updated=await persist(row,plan.tasks);
 return {row:updated,restore:plan.counts,backup};
};
