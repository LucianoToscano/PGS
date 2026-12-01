const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname, '../diagnostics/quest-ui-probe.js'), 'utf8');

function createHarness(opts = {}) {
    const events = [];
    let freed = 0;
    let detachCount = 0;
    let invokeCount = 0;

    class U64 {
        constructor(n) { this.n = BigInt(n); }
        compare(other) {
            const b = BigInt(other);
            return this.n < b ? -1 : this.n > b ? 1 : 0;
        }
        toNumber() { return Number(this.n); }
        toString(radix) { return this.n.toString(radix || 10); }
    }

    class Ptr {
        constructor(val) { this.val = val; }
        isNull() { return this.val === null || this.val === 0; }
        compare(other) {
            const a = typeof this.val === 'number' ? this.val : 0;
            const b = typeof other.val === 'number' ? other.val : 0;
            return a < b ? -1 : a > b ? 1 : 0;
        }
        sub(other) { return new Ptr(this.val - other.val); }
        toString(radix) { return typeof this.val === 'number' ? this.val.toString(radix || 10) : String(this.val); }
        add(offset) {
            if (typeof this.val === 'number') return new Ptr(this.val + offset);
            if (this.val === 'assemblies') {
                return { readPointer: () => new Ptr('asm:' + (offset / 8)) };
            }
            const str = String(this.val);
            return { readU8: () => (offset < str.length ? str.charCodeAt(offset) : 0) };
        }
        readCString(len) { return String(this.val).slice(0, len); }
        writeU64(v) { this.u64 = v; }
        readU64() { return new U64(this.u64); }
        writePointer(p) { this.ptr = p; }
        readPointer() { return this.ptr || new Ptr(0); }
        readByteArray() {
            const bytes = new Uint8Array(20);
            bytes.set([0x7f, 0x45, 0x4c, 0x46, 2, 1]);
            bytes[18] = opts.wrongArch ? 62 : 183;
            return bytes.buffer;
        }
    }

    const classes = [
        {
            ns: 'Niantic.Holoholo.Quests',
            name: 'QuestListAdapter',
            parent: 'MonoBehaviour',
            fields: [{ name: 'rewardIconImage', type: 'UnityEngine.UI.Image' }],
            methods: [{
                name: 'CreateView',
                returns: 'Niantic.Holoholo.Quests.QuestEntryView',
                params: ['System.Int32', 'Holoholo.Rpc.QuestProto'],
                fnAddr: 0x10045abc
            }]
        },
        {
            ns: 'Niantic.Holoholo.Quests',
            name: 'QuestService',
            parent: 'Object',
            fields: [],
            methods: [{
                name: 'StartQuestEncounter',
                returns: 'Niantic.Platform.Ditto.Async.IPromise',
                params: ['Holoholo.Rpc.QuestPokemonEncounterProto'],
                fnAddr: 0x10089def
            }]
        },
        {
            ns: 'Niantic.Holoholo.Map',
            name: 'WildMapPokemon',
            parent: 'MonoBehaviour',
            fields: [{ name: 'ignored', type: 'System.Int32' }],
            methods: []
        }
    ];

    const exportsMap = {
        il2cpp_domain_get: () => new Ptr('domain'),
        il2cpp_domain_get_assemblies: (_dom, outCount) => {
            outCount.writeU64(1);
            return new Ptr('assemblies');
        },
        il2cpp_assembly_get_image: () => new Ptr('img:Assembly-CSharp.dll'),
        il2cpp_image_get_name: (img) => new Ptr(String(img.val).slice(4)),
        il2cpp_image_get_class_count: () => new U64(classes.length),
        il2cpp_image_get_class: (_img, idx) => {
            const i = typeof idx === 'number' ? idx : Number(idx);
            return new Ptr({ kind: 'class', data: classes[i] });
        },
        il2cpp_class_get_namespace: (k) => new Ptr(k.val.data.ns),
        il2cpp_class_get_name: (k) => new Ptr(typeof k.val === 'string' ? k.val : k.val.data.name),
        il2cpp_class_get_parent: (k) => new Ptr(k.val.data.parent),
        il2cpp_class_get_fields: (k, iter) => {
            const idx = iter.idx || 0;
            iter.idx = idx + 1;
            const f = k.val.data.fields[idx];
            return f ? new Ptr({ kind: 'field', data: f }) : new Ptr(0);
        },
        il2cpp_field_get_name: (f) => new Ptr(f.val.data.name),
        il2cpp_field_get_type: (f) => new Ptr({ kind: 'type', name: f.val.data.type }),
        il2cpp_class_get_methods: (k, iter) => {
            const idx = iter.idx || 0;
            iter.idx = idx + 1;
            const m = k.val.data.methods[idx];
            if (!m) return new Ptr(0);
            const mp = new Ptr({ kind: 'method', data: m });
            mp.writePointer(new Ptr(m.fnAddr));
            return mp;
        },
        il2cpp_method_get_name: (m) => new Ptr(m.val.data.name),
        il2cpp_method_get_param_count: (m) => m.val.data.params.length,
        il2cpp_method_get_param: (m, i) => new Ptr({ kind: 'type', name: m.val.data.params[i] }),
        il2cpp_method_get_return_type: (m) => new Ptr({ kind: 'type', name: m.val.data.returns }),
        il2cpp_type_get_name: (t) => new Ptr(t.val.name),
        il2cpp_mem_free: () => { freed++; },
        il2cpp_thread_current: () => new Ptr(opts.unattached ? 0 : 'unity-thread'),
        il2cpp_thread_attach: () => new Ptr('attached-thread'),
        il2cpp_thread_detach: () => { detachCount++; }
    };

    const sandbox = {
        console: { log: () => {} },
        Date: { now: () => 1000, prototype: Date.prototype },
        Promise,
        Uint8Array,
        Object,
        Error,
        String,
        Math,
        setTimeout: (fn) => { fn(); return 1; },
        clearTimeout: () => {},
        ptr: (v) => new Ptr(v),
        Memory: {
            alloc: () => new Ptr(0)
        },
        Process: {
            arch: opts.arch || 'arm64',
            pointerSize: 8,
            findModuleByName: (name) => {
                assert.equal(name, 'libil2cpp.so');
                return {
                    base: new Ptr(0x10000000),
                    size: 0x01000000,
                    findExportByName: (expName) => {
                        if (expName === 'il2cpp_runtime_invoke') invokeCount++;
                        return exportsMap[expName] ? new Ptr(expName) : new Ptr(0);
                    }
                };
            }
        },
        NativeFunction: function (addr) {
            return exportsMap[addr.val];
        }
    };
    sandbox.Date = class extends Date {};
    sandbox.globalThis = sandbox;
    const api = vm.runInNewContext(source, sandbox);
    return { api, events, getFreed: () => freed, getDetachCount: () => detachCount, getInvokeCount: () => invokeCount };
}

(async () => {
    // Loading performs zero native work and disabled start returns immediately.
    const disabled = createHarness();
    const res0 = await disabled.api.start({ enabled: false });
    assert.equal(res0.status, 'disabled');

    // Full reflection survey matches Quest UI & service classes, ignores unrelated map spawns, frees type strings, and never binds runtime_invoke.
    const h = createHarness({ unattached: true });
    const captured = [];
    const res1 = await h.api.start({ enabled: true, onEvent: (e) => captured.push(e) });
    assert.equal(res1.status, 'complete');
    assert.equal(res1.matchedClasses, 2);
    assert.equal(h.getInvokeCount(), 0);
    assert.equal(h.getDetachCount(), 1);
    assert.ok(h.getFreed() >= 5);

    const questClasses = captured.filter((e) => e.kind === 'quest-class');
    assert.equal(questClasses.length, 2);
    assert.equal(questClasses[0].className, 'Niantic.Holoholo.Quests.QuestListAdapter');
    assert.equal(questClasses[0].methods[0].rva, '0x45abc');
    assert.deepEqual(Array.from(questClasses[0].methods[0].params), ['System.Int32', 'Holoholo.Rpc.QuestProto']);
    assert.equal(questClasses[1].className, 'Niantic.Holoholo.Quests.QuestService');
    assert.equal(questClasses[1].methods[0].name, 'StartQuestEncounter');

    // Non-ARM64 host skips cleanly without touching libil2cpp.so.
    const x64 = createHarness({ arch: 'x64' });
    const res2 = await x64.api.start({ enabled: true });
    assert.equal(res2.status, 'skipped');
    assert.equal(res2.reason, 'native-arm64-required');
})();
