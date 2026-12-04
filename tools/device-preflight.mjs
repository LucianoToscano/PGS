// Central #170: explicit device preflight, no install, root, app launch or account reads.
import {execFileSync} from 'node:child_process';
import assert from 'node:assert/strict';
function parseDevices(raw){
 return raw.split(/\r?\n/).map(x=>x.trim().split(/\s+/)).filter(x=>x.length>=2&&["device","offline","unauthorized"].includes(x[1])).map(([serial,state])=>({serial,state}));
}
function chooseDevice(rows,explicit){
 const selected=rows.filter(x=>x.serial===explicit);
 if(!explicit||selected.length!==1||selected[0].state!=="device")throw Error("Select exactly one explicitly authorized online device.");
 return selected[0].serial;
}
function classify(qemu,bootQemu,serial){
 if(serial.startsWith("emulator-")||qemu==="1"||bootQemu==="1")return "emulator";
 return qemu==="0"||bootQemu==="0"?"physical-candidate":"unknown";
}
if(process.argv[2]==='--self-test'){
 const rows=parseDevices('List of devices attached\r\nABC device product:test\r\nDEF unauthorized\r\nemulator-5554 offline\r\n');
 assert.equal(rows.length,3);assert.equal(chooseDevice(rows,'ABC'),'ABC');assert.throws(()=>chooseDevice(rows,'DEF'));assert.throws(()=>chooseDevice(rows,''));
 assert.equal(classify('1','','ABC'),'emulator');assert.equal(classify('0','','ABC'),'physical-candidate');assert.equal(classify('','','ABC'),'unknown');assert.equal(classify('0','0','emulator-5554'),'emulator');
 console.log('synthetic device selection passed');
}else{
 if(process.argv.length!==4||process.argv[2]!=='--serial'||!process.argv[3]){console.error('Usage: node tools/device-preflight.mjs --serial <authorized-device>');process.exitCode=2;}else{
  try{
   const adb=process.env.ADB||'adb';
   const call=(args)=>execFileSync(adb,args,{encoding:'utf8',timeout:8000,stdio:['ignore','pipe','pipe'],maxBuffer:65536}).trim();
   const serial=chooseDevice(parseDevices(call(['devices','-l'])),process.argv[3]);
   const prop=(key)=>call(['-s',serial,'shell','getprop',key]);
   const kind=classify(prop('ro.kernel.qemu'),prop('ro.boot.qemu'),serial);
   const sdk=prop('ro.build.version.sdk');
   const report={online:true,kind,sdk:/^\\d{1,3}$/.test(sdk)?Number(sdk):null,physicalConfirmed:false,appTested:false};
   console.log(JSON.stringify(report,null,2));if(kind!=='physical-candidate'||report.sdk===null)process.exitCode=3;
  }catch{console.error('Preflight failed: ADB unavailable, device not authorized, or read timed out.');process.exitCode=2;}
 }
}
