// Central #561 — read-only heuristic for the currently visible DOM, not an accessibility certification.
// Run the synthetic test with Node, or import in an authorized browser session and call inspectDocument(document).
export function inspectSnapshot(snapshot){
 const counts=new Map(), issues=[];
 for(const id of snapshot.ids){if(id)counts.set(id,(counts.get(id)||0)+1)}
 for(const n of counts.values())if(n>1)issues.push({kind:"duplicate-id",count:n});
 snapshot.controls.forEach((c,index)=>{
  if(c.hiddenFromAT&&c.visuallyAvailable&&!c.nativeDisabled&&(c.tabIndex>=0||c.implicitEditableStop===true))
   issues.push({kind:"aria-hidden-tab-stop",index});
  if(c.hidden||c.disabled)return;
  if(c.refs.some(id=>!counts.has(id)))issues.push({kind:"broken-label-reference",index});
  // A present ID does not guarantee a meaningful label. Older synthetic callers
  // may omit refName; retain their previous heuristic in that case.
  const referencedName=typeof c.refName==='string'?c.refName.trim():c.refs.some(id=>counts.has(id));
  if(c.nameRelevant!==false&&!c.name.trim()&&!referencedName)issues.push({kind:"possible-missing-name",index});
  if(c.tabIndex>0)issues.push({kind:"positive-tabindex",index});
 });
 return {controls:snapshot.controls.length,issues};
}
export function inspectDocument(doc){
 const ids=Array.from(doc.querySelectorAll('[id]'),e=>e.id);
 const controlSelector='button,input:not([type="hidden"]),select,textarea,a[href],[role="button"],[role="checkbox"],[role="switch"],[role="tab"]';
 // Custom tab stops can also expose hidden content. Avoid treating generic
 // focusable layout containers as controls that necessarily require a name.
 const implicitEditableStop=e=>e.matches('[contenteditable]')&&e.isContentEditable&&!e.parentElement?.isContentEditable&&!e.hasAttribute('tabindex');
 const controls=Array.from(doc.querySelectorAll(controlSelector+',[tabindex],summary,iframe,audio[controls],video[controls],[contenteditable]')).filter(e=>e.matches(controlSelector)||e.tabIndex>=0||implicitEditableStop(e)).map(e=>{
  const style=doc.defaultView.getComputedStyle(e);
  const hiddenFromAT=!!e.closest('[aria-hidden="true"]');
  const visuallyAvailable=!e.closest('[hidden],[inert]')&&e.getClientRects().length>0&&style.visibility!=='hidden'&&style.visibility!=='collapse';
  const hidden=hiddenFromAT||!visuallyAvailable;
  const nativeDisabled=e.matches(':disabled');
  const refs=(e.getAttribute('aria-labelledby')||'').trim().split(/\s+/).filter(Boolean);
  const labels=Array.from(e.labels||[],l=>l.textContent||'').join(' ');
  const imgAlt=Array.from(e.querySelectorAll('img[alt]'),i=>i.alt).join(' ');
  const text=e.matches('button,a,[role]')?e.textContent:'';
  const buttonValue=e.matches('input[type="button"],input[type="submit"],input[type="reset"]')?e.value:'';
  const imageInputAlt=e.matches('input[type="image"]')?e.getAttribute('alt'):'';
  const name=[e.getAttribute('aria-label'),labels,text,imgAlt,buttonValue,imageInputAlt,e.getAttribute('title')].filter(Boolean).join(' ');
  const refName=refs.map(id=>{
   const target=doc.getElementById(id);
   return target?[target.getAttribute('aria-label'),target.textContent,...Array.from(target.querySelectorAll('img[alt]'),i=>i.alt)].filter(Boolean).join(' '):'';
  }).join(' ');
  return {hidden,hiddenFromAT,visuallyAvailable,nativeDisabled,disabled:nativeDisabled||e.matches('[aria-disabled="true"]'),refs,name,refName,nameRelevant:e.matches(controlSelector),implicitEditableStop:implicitEditableStop(e),tabIndex:e.tabIndex};
 });
 // Only issue categories and numeric positions leave the function; never DOM content or IDs.
 return inspectSnapshot({ids,controls});
}
export function selfTest(){
 const fixture={"ids":["a","a","b"],"controls":[{"hidden":false,"disabled":false,"name":"","refs":["missing"],"tabIndex":2},{"hidden":false,"disabled":false,"name":"Save","refs":[],"tabIndex":0},{"hidden":true,"disabled":false,"name":"","refs":[],"tabIndex":0}]};
 const result=inspectSnapshot(fixture);
 if(result.controls!==3||result.issues.length!==4)throw Error('synthetic accessibility fixture failed');
 const base={hidden:false,disabled:false,name:'',refs:['private-label'],tabIndex:0};
 const labels=inspectSnapshot({ids:['private-label'],controls:[{...base,refName:'  '},{...base,refName:'Private content'},{...base,refName:'',disabled:true},{...base,refName:'',hidden:true},{...base,refName:'',name:'Fallback'}]});
 if(JSON.stringify(labels)!==JSON.stringify({controls:5,issues:[{kind:'possible-missing-name',index:0}]}))throw Error('label content fixture failed');
 const hiddenBase={...base,hidden:true,hiddenFromAT:true,visuallyAvailable:true,nativeDisabled:false};
 const stops=inspectSnapshot({ids:[],controls:[hiddenBase,{...hiddenBase,tabIndex:-1},{...hiddenBase,nativeDisabled:true},{...hiddenBase,visuallyAvailable:false},{...hiddenBase,disabled:true}]});
 if(JSON.stringify(stops)!==JSON.stringify({controls:5,issues:[{kind:'aria-hidden-tab-stop',index:0},{kind:'aria-hidden-tab-stop',index:4}]}))throw Error('hidden keyboard stop fixture failed');
 const generic=inspectSnapshot({ids:[],controls:[{...base,refs:[],nameRelevant:false},{...base,refs:[],nameRelevant:false,tabIndex:2},{...hiddenBase,refs:[],nameRelevant:false}]});
 if(JSON.stringify(generic)!==JSON.stringify({controls:3,issues:[{kind:'positive-tabindex',index:1},{kind:'aria-hidden-tab-stop',index:2}]}))throw Error('custom keyboard stop fixture failed');
 const editable=inspectSnapshot({ids:[],controls:[{...hiddenBase,refs:[],nameRelevant:false,tabIndex:-1,implicitEditableStop:true},{...hiddenBase,refs:[],nameRelevant:false,tabIndex:-1,implicitEditableStop:false},{...hiddenBase,refs:[],nameRelevant:false,tabIndex:-1,implicitEditableStop:true,visuallyAvailable:false}]});
 if(JSON.stringify(editable)!==JSON.stringify({controls:3,issues:[{kind:'aria-hidden-tab-stop',index:0}]}))throw Error('implicit editable keyboard stop fixture failed');
 return result;
}
