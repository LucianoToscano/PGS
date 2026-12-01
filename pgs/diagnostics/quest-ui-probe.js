// Opt-in read-only IL2CPP metadata reflection probe for 0.439.0 Quest Card UI & Limbo UI opener discovery.
// Performs zero hooks, zero managed invocations, and reads zero player/account/quest instance data.
// Explicitly call PGSQuestUiProbe.start({ enabled: true }) on an authorized test session.
(function (root) {
    'use strict';
    const LIMITS = Object.freeze({
        attempts: 15, retryMs: 1000, durationMs: 20000,
        assemblies: 128, maxClassesPerImage: 40000, matchedClasses: 64,
        fieldsPerClass: 48, methodsPerClass: 64, totalMembers: 1200,
        scanMs: 6000, nameBytes: 256
    });
    const UI_TERMS = Object.freeze([
        'Gui', 'View', 'Cell', 'Card', 'Adapter', 'List', 'Entry', 'Reward', 'Encounter', 'Service', 'Controller'
    ]);
    const SIGNATURES = {
        domain_get: ['pointer', []],
        domain_get_assemblies: ['pointer', ['pointer', 'pointer']],
        assembly_get_image: ['pointer', ['pointer']],
        image_get_name: ['pointer', ['pointer']],
        image_get_class_count: ['uint64', ['pointer']],
        image_get_class: ['pointer', ['pointer', 'uint64']],
        class_get_namespace: ['pointer', ['pointer']],
        class_get_name: ['pointer', ['pointer']],
        class_get_parent: ['pointer', ['pointer']],
        class_get_fields: ['pointer', ['pointer', 'pointer']],
        field_get_name: ['pointer', ['pointer']],
        field_get_type: ['pointer', ['pointer']],
        class_get_methods: ['pointer', ['pointer', 'pointer']],
        method_get_name: ['pointer', ['pointer']],
        method_get_param_count: ['uint32', ['pointer']],
        method_get_param: ['pointer', ['pointer', 'uint32']],
        method_get_return_type: ['pointer', ['pointer']],
        type_get_name: ['pointer', ['pointer']],
        mem_free: ['void', ['pointer']],
        thread_current: ['pointer', []],
        thread_attach: ['pointer', ['pointer']],
        thread_detach: ['void', ['pointer']]
    };
    let running = null;

    function emit(kind, fields, sink) {
        const event = Object.assign({ time: new Date().toISOString(), kind: kind }, fields || {});
        console.log('[pgs-quest-ui-probe] ' + JSON.stringify(event));
        const callback = sink || (running && running.onEvent);
        if (typeof callback === 'function') {
            try { callback(event); } catch (_) { /* Diagnostics must never abort the probe. */ }
        }
    }

    function readBoundedCString(pointer) {
        if (!pointer || pointer.isNull()) return '';
        let length = 0;
        while (length < LIMITS.nameBytes && pointer.add(length).readU8() !== 0) length++;
        if (length === 0) return '';
        return pointer.readCString(length) + (length === LIMITS.nameBytes ? '[truncated]' : '');
    }

    function readTypeName(api, typePtr) {
        if (!typePtr || typePtr.isNull()) return '<null>';
        const raw = api.type_get_name(typePtr);
        if (!raw || raw.isNull()) return '<unknown>';
        try {
            return readBoundedCString(raw);
        } finally {
            api.mem_free(raw);
        }
    }

    function matchesQuestSurface(ns, clsName) {
        if (!clsName) return false;
        if (ns === 'Niantic.Holoholo.Quests' || ns.indexOf('Niantic.Holoholo.Quests.') === 0) return true;
        if (clsName.indexOf('Quest') === -1 && clsName.indexOf('Research') === -1) return false;
        for (let i = 0; i < UI_TERMS.length; i++) {
            if (clsName.indexOf(UI_TERMS[i]) !== -1) return true;
        }
        return false;
    }

    function methodRva(module, methodPtr) {
        try {
            const fnPtr = methodPtr.readPointer();
            if (!fnPtr || fnPtr.isNull()) return null;
            if (fnPtr.compare(module.base) < 0 || fnPtr.compare(module.base.add(module.size)) >= 0) return null;
            return '0x' + fnPtr.sub(module.base).toString(16);
        } catch (_) {
            return null;
        }
    }

    function bind(module) {
        const api = {};
        for (const key of Object.keys(SIGNATURES)) {
            const address = module.findExportByName('il2cpp_' + key);
            if (!address || address.isNull()) throw new Error('Missing export il2cpp_' + key);
            api[key] = new NativeFunction(address, SIGNATURES[key][0], SIGNATURES[key][1]);
        }
        return api;
    }

    function nativeArm64(module) {
        const bytes = new Uint8Array(module.base.readByteArray(20));
        return bytes[0] === 0x7f && bytes[1] === 0x45 && bytes[2] === 0x4c &&
            bytes[3] === 0x46 && bytes[4] === 2 && bytes[5] === 1 &&
            bytes[18] === 183 && bytes[19] === 0;
    }

    function relevantImage(imageName) {
        const lower = String(imageName || '').toLowerCase();
        return lower.indexOf('holo-game') === 0 ||
            lower.indexOf('assembly-csharp') === 0 ||
            lower.indexOf('holoholo') === 0 ||
            lower.indexOf('niantic') === 0;
    }

    function survey(module, api, domain, startIndex) {
        let attached = null;
        try {
            if (api.thread_current().isNull()) {
                attached = api.thread_attach(domain);
                if (attached.isNull()) throw new Error('IL2CPP thread attachment returned null');
            }
            const countPointer = Memory.alloc(Process.pointerSize);
            countPointer.writeU64(0);
            const assemblies = api.domain_get_assemblies(domain, countPointer);
            const count64 = countPointer.readU64();
            if (count64.compare(0) === 0) return { retry: 'assemblies-not-ready' };
            if (assemblies.isNull()) throw new Error('Assembly list is null with nonzero count');
            const assemblyCount = count64.compare(LIMITS.assemblies) > 0 ? LIMITS.assemblies : count64.toNumber();
            const summary = {
                status: 'complete',
                assembliesScanned: 0,
                classesInspected: 0,
                matchedClasses: 0,
                membersEmitted: 0,
                truncated: count64.compare(assemblyCount) > 0
            };
            const deadline = Date.now() + LIMITS.scanMs;
            outer: for (let i = 0; i < assemblyCount; i++) {
                if (Date.now() >= deadline) { summary.truncated = true; break; }
                const assembly = assemblies.add(i * Process.pointerSize).readPointer();
                if (assembly.isNull()) continue;
                const image = api.assembly_get_image(assembly);
                if (image.isNull()) continue;
                const imageName = readBoundedCString(api.image_get_name(image));
                if (!relevantImage(imageName)) continue;
                summary.assembliesScanned++;
                const rawClassCount = api.image_get_class_count(image);
                const totalInImage = typeof rawClassCount === 'number'
                    ? rawClassCount
                    : rawClassCount.toNumber();
                const beginIndex = Math.max(0, Number(startIndex) || 0);
                const endIndex = Math.min(totalInImage, beginIndex + LIMITS.maxClassesPerImage);
                if (endIndex < totalInImage) summary.nextIndex = endIndex;
                for (let c = beginIndex; c < endIndex; c++) {
                    if (Date.now() >= deadline || summary.matchedClasses >= LIMITS.matchedClasses ||
                        summary.membersEmitted >= LIMITS.totalMembers) {
                        summary.truncated = true;
                        summary.nextIndex = c;
                        break outer;
                    }
                    const klass = api.image_get_class(image, c);
                    if (klass.isNull()) continue;
                    summary.classesInspected++;
                    const ns = readBoundedCString(api.class_get_namespace(klass));
                    const clsName = readBoundedCString(api.class_get_name(klass));
                    if (!matchesQuestSurface(ns, clsName)) continue;
                    summary.matchedClasses++;
                    const parentPtr = api.class_get_parent(klass);
                    const parentName = parentPtr && !parentPtr.isNull()
                        ? readBoundedCString(api.class_get_name(parentPtr))
                        : '';
                    const fullName = ns ? (ns + '.' + clsName) : clsName;
                    const fields = [];
                    const fieldIter = Memory.alloc(Process.pointerSize);
                    fieldIter.writePointer(ptr(0));
                    for (let f = 0; f < LIMITS.fieldsPerClass && summary.membersEmitted < LIMITS.totalMembers; f++) {
                        const field = api.class_get_fields(klass, fieldIter);
                        if (field.isNull()) break;
                        fields.push({
                            name: readBoundedCString(api.field_get_name(field)),
                            type: readTypeName(api, api.field_get_type(field))
                        });
                        summary.membersEmitted++;
                    }
                    const methods = [];
                    const methodIter = Memory.alloc(Process.pointerSize);
                    methodIter.writePointer(ptr(0));
                    for (let m = 0; m < LIMITS.methodsPerClass && summary.membersEmitted < LIMITS.totalMembers; m++) {
                        const method = api.class_get_methods(klass, methodIter);
                        if (method.isNull()) break;
                        const pCount = api.method_get_param_count(method);
                        const params = [];
                        for (let p = 0; p < Math.min(pCount, 8); p++) {
                            params.push(readTypeName(api, api.method_get_param(method, p)));
                        }
                        methods.push({
                            name: readBoundedCString(api.method_get_name(method)),
                            returns: readTypeName(api, api.method_get_return_type(method)),
                            params: params,
                            rva: methodRva(module, method)
                        });
                        summary.membersEmitted++;
                    }
                    emit('quest-class', {
                        assembly: imageName,
                        className: fullName,
                        parent: parentName,
                        fields: fields,
                        methods: methods
                    });
                }
            }
            return summary;
        } finally {
            if (attached !== null && !attached.isNull()) api.thread_detach(attached);
        }
    }

    function start(options) {
        if (!options || options.enabled !== true) return Promise.resolve({ status: 'disabled' });
        if (running !== null) return Promise.resolve({ status: 'already-running' });
        if (Process.arch !== 'arm64' || Process.pointerSize !== 8) {
            const result = { status: 'skipped', reason: 'native-arm64-required', arch: Process.arch };
            emit('finished', result, options.onEvent);
            return Promise.resolve(result);
        }
        return new Promise(resolve => {
            const state = {
                attempts: 0, timer: null, deadline: Date.now() + LIMITS.durationMs,
                finish: null, onEvent: options.onEvent
            };
            running = state;
            state.finish = result => {
                if (running !== state) return;
                if (state.timer !== null) clearTimeout(state.timer);
                running = null;
                emit('finished', result, state.onEvent);
                resolve(result);
            };
            function attempt() {
                if (running !== state) return;
                state.timer = null;
                state.attempts++;
                try {
                    const module = Process.findModuleByName('libil2cpp.so');
                    let result;
                    if (!module) result = { retry: 'library-not-loaded' };
                    else if (!nativeArm64(module)) {
                        state.finish({ status: 'skipped', reason: 'library-architecture-mismatch' });
                        return;
                    } else {
                        const api = bind(module);
                        const domain = api.domain_get();
                        result = domain.isNull()
                            ? { retry: 'domain-not-ready' }
                            : survey(module, api, domain, options.startIndex);
                    }
                    if (!result.retry) { state.finish(result); return; }
                    if (state.attempts >= LIMITS.attempts || Date.now() + LIMITS.retryMs > state.deadline) {
                        state.finish({ status: 'skipped', reason: result.retry, attempts: state.attempts });
                        return;
                    }
                    state.timer = setTimeout(attempt, LIMITS.retryMs);
                } catch (error) {
                    state.finish({ status: 'error', message: String(error), attempts: state.attempts });
                }
            }
            attempt();
        });
    }

    function stop() {
        if (running !== null) running.finish({ status: 'cancelled' });
    }

    root.PGSQuestUiProbe = Object.freeze({ start: start, stop: stop, limits: LIMITS });
})(globalThis);
globalThis.PGSQuestUiProbe;
