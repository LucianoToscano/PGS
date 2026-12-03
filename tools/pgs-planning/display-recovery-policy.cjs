"use strict";
// PGS #137/#138: capability and recovery preview only, no OS commands, hooks, or display changes.
// All capability flags must come from authorized, device-specific verification; absent flags fail closed.
function assess(capabilities,preferences){
  if(!preferences||preferences.enabled!==true)return "disabled";
  if(!capabilities||capabilities.platformScreenControl!==true||capabilities.userAuthorized!==true)return "unsupported";
  if(capabilities.normalWakeVerified!==true)return "no-recovery";
  if(preferences.volumeWake===true&&capabilities.accessibleVolumeWakeVerified!==true)return "volume-wake-unverified";
  if(capabilities.activeCall!==false||capabilities.accessibilityConflict!==false)return "keep-screen";
  return "manual-preview-available";
}
function restorePlan(state){
  if(!state||state.changedByPgs!==true||state.currentValue!==state.appliedValue||typeof state.originalValue!=="boolean"||typeof state.appliedValue!=="boolean")return {restore:false};
  return {restore:true,value:state.originalValue};
}
function selfTest(){
  const c={platformScreenControl:true,userAuthorized:true,normalWakeVerified:true,accessibleVolumeWakeVerified:true,activeCall:false,accessibilityConflict:false};
  const p={enabled:true,volumeWake:true};
  const cases=[[c,p,"manual-preview-available"],[c,{enabled:false},"disabled"],[{...c,userAuthorized:false},p,"unsupported"],[{...c,normalWakeVerified:false},p,"no-recovery"],[{...c,accessibleVolumeWakeVerified:false},p,"volume-wake-unverified"],[{...c,activeCall:true},p,"keep-screen"],[{...c,accessibilityConflict:undefined},p,"keep-screen"]];
  for(const [a,b,w] of cases)if(assess(a,b)!==w)throw Error(w);
  if(restorePlan({changedByPgs:true,currentValue:false,appliedValue:false,originalValue:true}).value!==true)throw Error("restore");
  if(restorePlan({changedByPgs:true,currentValue:true,appliedValue:false,originalValue:true}).restore)throw Error("external ownership");
  if(restorePlan({changedByPgs:false,currentValue:false,appliedValue:false,originalValue:true}).restore)throw Error("not owned");
  return cases.length+3;
}
module.exports={assess,restorePlan};
if(require.main===module) console.log(selfTest()+" synthetic checks passed");
