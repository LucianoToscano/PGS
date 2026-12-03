"use strict";
// PGS #59/#60: manual local preview; never transfers or writes inventory.
// IV is exact 0..45 sum. Tag identity must be provided by the user/importer.
function preview(item,policy){
  if(!item||!policy||item.protected!==false||!Number.isSafeInteger(item.species)||item.species<=0||!Number.isInteger(item.ivSum)||item.ivSum<0||item.ivSum>45||!Array.isArray(item.tags)||item.tags.some(t=>typeof t!=="string"||!t))return "keep-unknown";
  if(!policy.thresholds||typeof policy.thresholds!=="object"||!Array.isArray(policy.protectedTags)||!Array.isArray(policy.selectedTags)||[...policy.protectedTags,...policy.selectedTags].some(t=>typeof t!=="string"||!t))return "keep-unknown";
  if(item.tags.some(t=>policy.protectedTags.includes(t)))return "keep-protected-tag";
  if(policy.selectedTags.length&&!item.tags.some(t=>policy.selectedTags.includes(t)))return "keep-outside-selection";
  const threshold=Object.prototype.hasOwnProperty.call(policy.thresholds,String(item.species))?policy.thresholds[String(item.species)]:policy.defaultPercent;
  if(!Number.isInteger(threshold)||threshold<0||threshold>100)return "keep-unknown";
  return item.ivSum*100>=threshold*45?"keep-threshold":"review-candidate";
}
function selfTest(){
  const a={species:25,ivSum:44,tags:["review"],protected:false};
  const p={thresholds:{"25":100},defaultPercent:90,protectedTags:["favorite"],selectedTags:["review"]};
  const cases=[[a,p,"review-candidate"],[{...a,ivSum:45},p,"keep-threshold"],[{...a,species:26},p,"keep-threshold"],[{...a,tags:["review","favorite"]},p,"keep-protected-tag"],[{...a,tags:[]},p,"keep-outside-selection"],[{...a,protected:true},p,"keep-unknown"],[{...a,ivSum:null},p,"keep-unknown"],[a,{...p,thresholds:{"25":101}},"keep-unknown"],[{...a,tags:null},p,"keep-unknown"]];
  for(const [i,r,want] of cases)if(preview(i,r)!==want)throw Error("fixture failed: "+want);
  return cases.length;
}
module.exports={preview};
if(require.main===module) console.log(selfTest()+" synthetic checks passed");
