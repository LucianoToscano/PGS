// Explicitly selected research build only; loading this script performs no calls.
// Candidate discovery, not a hook. No game objects, game methods, credentials or account data.
(function(root) {
    'use strict';
    const DEBUG_BYTES=[0xe8,0x17,0x05,0x90,0x08,0x65,0x40,0xf9,0x48,0x01,0x00,0xb4,0xe9,0x17,0x05,0x90,0x29,0x69,0x40,0xf9,0xe9,0x00,0x00,0xb4,0x0a,0x04,0x40,0xf9,0x1f,0x01,0x0a,0xeb,0xe8,0x03,0x1f,0x2a,0x28,0x01,0x00,0x54,0x3f,0x01,0x0a,0xeb,0xe3,0x00,0x00,0x54,0xa1,0x00,0x00,0xb4,0x08,0x04,0x40,0xf9,0x3f,0x08,0x00,0xb9,0x3f,0x08,0x00,0xf9,0x28,0x00,0x00,0xf9,0x28,0x00,0x80,0x52,0xe0,0x03,0x08,0x2a,0xc0,0x03,0x5f,0xd6];
    const LIMITS=Object.freeze({assemblies:128,classPage:2048,classes:32,fields:64,methods:96,params:12,events:768,ms:4000,nameBytes:256});
    const SPEC={
        domain_get:['pointer',[]],domain_get_assemblies:['pointer',['pointer','pointer']],
        assembly_get_image:['pointer',['pointer']],image_get_name:['pointer',['pointer']],
        image_get_class_count:['ulong',['pointer']],image_get_class:['pointer',['pointer','ulong']],
        class_get_name:['pointer',['pointer']],class_get_namespace:['pointer',['pointer']],
        class_get_fields:['pointer',['pointer','pointer']],field_get_name:['pointer',['pointer']],
        field_get_type:['pointer',['pointer']],field_get_flags:['int',['pointer']],field_get_parent:['pointer',['pointer']],
        class_get_methods:['pointer',['pointer','pointer']],method_get_name:['pointer',['pointer']],
        method_get_class:['pointer',['pointer']],method_get_flags:['uint32',['pointer','pointer']],
        method_get_param_count:['uint32',['pointer']],method_get_param:['pointer',['pointer','uint32']],
        method_get_return_type:['pointer',['pointer']],method_is_generic:['bool',['pointer']],method_is_inflated:['bool',['pointer']],
        type_get_name:['pointer',['pointer']],free:['void',['pointer']],
        thread_current:['pointer',[]],thread_attach:['pointer',['pointer']],thread_detach:['void',['pointer']]
    };
    function candidate(ns,name) {
        return /quest|research/i.test(ns+'.'+name) &&
            /card|reward|view|adapter|widget|cell|item|panel|entry|list|display|bush/i.test(name);
    }
    function name(p) {
        if(!p || p.isNull())throw Error('Missing metadata name');
        let n=0;while(n<LIMITS.nameBytes&&p.add(n).readU8()!==0)n++;
        if(n===LIMITS.nameBytes)throw Error('Metadata name exceeds bound');
        return n?p.readUtf8String(n):'';
    }
    function typeName(api,p) {
        if(p.isNull())throw Error('Missing metadata type');
        const s=api.type_get_name(p);if(s.isNull())throw Error('Missing type name');
        try{return name(s);}finally{api.free(s);}
    }
    function executable(module,p,n) {
        if(!p||p.isNull()||p.compare(module.base)<0||p.add(n).compare(module.base.add(module.size))>0||!p.and(3).isNull())return false;
        const r=Process.findRangeByAddress(p);
        return !!r&&r.protection.includes('r')&&r.protection.includes('x')&&p.add(n).compare(r.base.add(r.size))<=0;
    }
    function run(options) {
        if(!options||options.enabled!==true)return {status:'disabled'};
        const start=options.startIndex===undefined?0:options.startIndex;
        if(!Number.isSafeInteger(start)||start<0)return {status:'invalid-start'};
        if(Process.arch!=='arm64'||Process.pointerSize!==8)return {status:'unsupported-architecture'};
        const module=Process.findModuleByName('libil2cpp.so');
        if(!module)return {status:'library-not-ready'};
        const elf=new Uint8Array(module.base.readByteArray(20));
        if(elf[0]!==0x7f||elf[1]!==69||elf[2]!==76||elf[3]!==70||elf[4]!==2||elf[5]!==1||elf[18]!==183||elf[19]!==0)return {status:'unsupported-elf'};
        const api={};
        for(const [k,spec] of Object.entries(SPEC)){
            const address=module.findExportByName('il2cpp_'+k);
            if(!address||address.isNull())return {status:'missing-export',export:k};
            api[k]=new NativeFunction(address,...spec);
        }
        const debug=module.findExportByName('il2cpp_debug_get_method_info');
        if(!executable(module,debug,DEBUG_BYTES.length)||DEBUG_BYTES.some((b,i)=>debug.add(i).readU8()!==b))
            return {status:'profile-fingerprint-mismatch'};
        const debugInfo=new NativeFunction(debug,'bool',['pointer','pointer']);
        const domain=api.domain_get();if(domain.isNull())return {status:'domain-not-ready'};
        const events=[];let attached=null;
        const deadline=Date.now()+LIMITS.ms;
        const result={status:'partial',profile:'0.439.0-debug-abi',startIndex:start,nextIndex:start,classes:0,totalClasses:0,truncated:false,events};
        const canRead=()=>Date.now()<deadline&&events.length<LIMITS.events;
        const emit=e=>{if(events.length>=LIMITS.events)throw Error('event limit');events.push(e);};
        try {
            if(api.thread_current().isNull()){
                attached=api.thread_attach(domain);if(attached.isNull())throw Error('Thread attachment failed');
            }
            const count=Memory.alloc(8);count.writeU64(0);
            const assemblies=api.domain_get_assemblies(domain,count),total=count.readU64();
            if(total.compare(0)===0||assemblies.isNull())return {status:'assemblies-not-ready'};
            let image=null;
            const ac=total.compare(LIMITS.assemblies)>0?LIMITS.assemblies:total.toNumber();
            for(let i=0;i<ac;i++){
                const assembly=assemblies.add(i*8).readPointer();if(assembly.isNull())continue;
                const x=api.assembly_get_image(assembly);
                if(!x.isNull()&&name(api.image_get_name(x))==='holo-game.dll'){
                    if(image!==null)throw Error('Ambiguous assembly');
                    image=x;
                }
            }
            if(total.compare(LIMITS.assemblies)>0)return {status:'assembly-limit'};
            if(image===null)return {status:'holo-game-not-found'};
            const size=Number(api.image_get_class_count(image).toString());
            if(!Number.isSafeInteger(size)||size<=0||size>200000)return {status:'invalid-class-count'};
            result.totalClasses=size;
            if(start>size)return {status:'invalid-start'};
            const end=Math.min(size,start+LIMITS.classPage);
            for(let i=start;i<end;i++){
                if(!canRead()||result.classes>=LIMITS.classes){result.truncated=true;break;}
                const klass=api.image_get_class(image,i);
                if(klass.isNull()){result.nextIndex=i+1;continue;}
                const ns=name(api.class_get_namespace(klass)),n=name(api.class_get_name(klass));
                if(!candidate(ns,n)){result.nextIndex=i+1;continue;}
                const owner=ns?ns+'.'+n:n;
                const local=[];
                const fields=Memory.alloc(8);fields.writePointer(ptr(0));
                let complete=true;
                for(let f=0;f<=LIMITS.fields;f++){
                    if(!canRead()){complete=false;break;}
                    const item=api.class_get_fields(klass,fields);
                    if(item.isNull())break;
                    if(f===LIMITS.fields){complete=false;break;}
                    if(!api.field_get_parent(item).equals(klass))throw Error('Field owner mismatch');
                    local.push({kind:'field',owner,name:name(api.field_get_name(item)),type:typeName(api,api.field_get_type(item)),flags:api.field_get_flags(item)});
                }
                const methods=Memory.alloc(8);methods.writePointer(ptr(0));
                for(let m=0;m<=LIMITS.methods;m++){
                    if(!canRead()){complete=false;break;}
                    const item=api.class_get_methods(klass,methods);
                    if(item.isNull())break;
                    if(m===LIMITS.methods){complete=false;break;}
                    if(!api.method_get_class(item).equals(klass))throw Error('Method owner mismatch');
                    const impl=Memory.alloc(4);impl.writeU32(0);
                    const flags=api.method_get_flags(item,impl),pc=api.method_get_param_count(item);
                    const row={kind:'method',owner,name:name(api.method_get_name(item)),flags,implFlags:impl.readU32(),parameterCount:pc,parameters:[],returns:typeName(api,api.method_get_return_type(item)),generic:api.method_is_generic(item),inflated:api.method_is_inflated(item)};
                    if(pc>LIMITS.params){row.parametersTruncated=true;complete=false;}
                    else for(let p=0;p<pc;p++)row.parameters.push(typeName(api,api.method_get_param(item,p)));
                    if(!row.generic&&!row.inflated&&!row.parametersTruncated&&!(flags&0x400)&&/create|bind|setup|init|update|refresh|render|set|show|reward|data/i.test(row.name)){
                        const out=Memory.alloc(24);out.writeByteArray(new Uint8Array(24));
                        if(debugInfo(item,out)){
                            const address=out.readPointer();
                            if(executable(module,address,24)){
                                row.rva=address.sub(module.base).toString();
                                row.prologue=Array.from(new Uint8Array(address.readByteArray(24)),b=>b.toString(16).padStart(2,'0')).join('');
                            }
                        }
                    }
                    local.push(row);
                }
                if(events.length+local.length+1>LIMITS.events){result.truncated=true;break;}
                emit({kind:'class',owner,index:i,membersComplete:complete});
                for(const row of local)emit(row);
                result.classes++;result.nextIndex=i+1;
                if(!complete)result.truncated=true;
            }
            result.status=result.nextIndex===size?'complete':'partial';
            if(result.nextIndex<size)result.truncated=true;
            // Duplicate code locations are candidate evidence only, never an approved hook.
            const owners=new Map();
            for(const row of events)if(row.rva)owners.set(row.rva,(owners.get(row.rva)||0)+1);
            for(const row of events)if(row.rva)row.sharedCode=owners.get(row.rva)>1;
            return result;
        }catch(e){return {status:'error',message:String(e).slice(0,200),nextIndex:result.nextIndex,events};}
        finally{if(attached!==null&&!attached.isNull())api.thread_detach(attached);}
    }
    root.PGSQuestCardSurvey=Object.freeze({run,limits:LIMITS,candidate});
})(globalThis);
globalThis.PGSQuestCardSurvey;
