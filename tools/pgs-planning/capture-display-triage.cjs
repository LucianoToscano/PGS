"use strict";
// PGS #379: offline QA triage of manually observed capture screen symptoms, no game hooks.
// Compare special and normal backgrounds, capture and cancel, then recovery; no causal inference.
function triage(observation){
  if(!observation||!["special","normal","unknown"].includes(observation.background)||!["blue","gray","normal","unknown"].includes(observation.display)||!["capture","cancel","unknown"].includes(observation.action)||!["recovered","not-recovered","unknown"].includes(observation.recovery))return {state:"incomplete"};
  const {background,display,action,recovery}=observation;
  const abnormal=display==="blue"||display==="gray";
  if(background==="unknown"||display==="unknown"||action==="unknown"||recovery==="unknown")return {state:"incomplete"};
  if(!abnormal)return {state:"no-symptom-observed",background,action,recovery};
  return {state:background==="special"?"reported-special-background-symptom":"reported-normal-background-symptom",background,display,action,recovery};
}
function selfTest(){
 const o={background:"special",display:"blue",action:"capture",recovery:"not-recovered",privateNote:"do not retain"};
 const r=triage(o);
 if(r.state!=="reported-special-background-symptom"||"privateNote"in r)throw Error("classification/privacy");
 if(triage({...o,display:"gray",action:"cancel",recovery:"recovered"}).recovery!=="recovered")throw Error("cancel");
 if(triage({...o,background:"normal"}).state!=="reported-normal-background-symptom")throw Error("control");
 if(triage({...o,display:"normal"}).state!=="no-symptom-observed")throw Error("normal");
 if(triage({...o,recovery:"unknown"}).state!=="incomplete")throw Error("unknown");
 if(triage({...o,display:"invalid"}).state!=="incomplete")throw Error("invalid");
 return 6;
}
module.exports={triage};
if(require.main===module) console.log(selfTest()+" synthetic checks passed");
