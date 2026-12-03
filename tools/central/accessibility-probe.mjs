// Central #561 — read-only heuristic for the currently visible DOM, not an accessibility certification.
// Run the synthetic test with Node, or import in an authorized browser session and call inspectDocument(document).
export function inspectSnapshot(snapshot){
 const counts=new Map(), issues=[];
 for(const id of snapshot.ids){if(id)counts.set(id,(counts.get(id)||0)+1)}
 for(const n of counts.values())if(n>1)issues.push({kind:"duplicate-id",count:n});
 snapshot.controls.forEach((c,index)=>{
  if(c.hidden||c.disabled)return;
  if(c.refs.some(id=>!counts.has(id)))issues.push({kind:"broken-label-reference",index});
  if(!c.name.trim()&&!c.refs.some(id=>counts.has(id)))issues.push({kind:"possible-missing-name",index});
  if(c.tabIndex>0)issues.push({kind:"positive-tabindex",index});
 });
 return {controls:snapshot.controls.length,issues};
}
export function inspectDocument(doc){
 const ids=Array.from(doc.querySelectorAll('[id]'),e=>e.id);
 const controls=Array.from(doc.querySelectorAll('button,input:not([type="hidden"]),select,textarea,a[href],[role="button"],[role="checkbox"],[role="switch"],[role="tab"]'),e=>{
  const style=doc.defaultView.getComputedStyle(e);
  const hidden=!!e.closest('[hidden],[aria-hidden="true"],[inert]')||!e.getClientRects().length||style.visibility==='hidden';
  const refs=(e.getAttribute('aria-labelledby')||'').trim().split(/\s+/).filter(Boolean);
  const labels=Array.from(e.labels||[],l=>l.textContent||'').join(' ');
  const imgAlt=Array.from(e.querySelectorAll('img[alt]'),i=>i.alt).join(' ');
  const text=e.matches('button,a,[role]')?e.textContent:'';
  const buttonValue=e.matches('input[type="button"],input[type="submit"],input[type="reset"]')?e.value:'';
  const name=[e.getAttribute('aria-label'),labels,text,imgAlt,buttonValue,e.getAttribute('title')].filter(Boolean).join(' ');
  return {hidden,disabled:e.matches(':disabled,[aria-disabled="true"]'),refs,name,tabIndex:e.tabIndex};
 });
 // Only issue categories and numeric positions leave the function; never DOM content or IDs.
 return inspectSnapshot({ids,controls});
}
export function selfTest(){
 const fixture={"ids":["a","a","b"],"controls":[{"hidden":false,"disabled":false,"name":"","refs":["missing"],"tabIndex":2},{"hidden":false,"disabled":false,"name":"Save","refs":[],"tabIndex":0},{"hidden":true,"disabled":false,"name":"","refs":[],"tabIndex":0}]};
 const result=inspectSnapshot(fixture);
 if(result.controls!==3||result.issues.length!==4)throw Error('synthetic accessibility fixture failed');
 return result;
}
