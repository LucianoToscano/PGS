#!/usr/bin/env python3
"""Read-only asset provider metadata receipt for the verified original game 0.439.0.
No game invocation, extraction of artwork or hook generation. Fails closed on other builds.
"""
import argparse
import hashlib
import json
import mmap
import struct
from pathlib import Path

MD_HASH = '7463b16e774d8e3f8316b8e5b0142d5a5839cbd5688427766bbc67ce6f105986'
ELF_HASH = '5d1c398ae58becffe204cd470b51fb4277f439acac897f7aeb80c0b481f33ed5'

TARGETS = {
    'Niantic.Holoholo.Inventory.EggListAdapter': ['CreateView'],
    'Niantic.Holoholo.Items.IItemSpriteLookup': ['GetSprite', 'GetCachedSprite', 'GetAltSprite', 'GetSpriteReference', 'GetTypeIconSprite', 'GetCurrencySprite'],
    'Niantic.Holoholo.Items.ItemSpriteLookup': ['GetSprite', 'GetCachedSprite', 'GetTypeIconSprite', 'GetSpriteReference'],
    'Niantic.Holoholo.Inventory.ItemInventoryItemWidget': ['get_Item', 'get_Icon', 'get_IconImage', 'AssignRequestedSpriteToIcon'],
    'Niantic.Holoholo.Eggs.IEggAssetLookup': ['GetEggSprite', 'GetEggInIncubatorSprite', 'GetEggAsset', 'EggsFullSprite'],
    'Niantic.Holoholo.Buddy.IBuddyAssetManager': ['RequestBuddyEmotion', 'RequestBestBuddySprite', 'RequestBuddySouvenirSprite', 'RequestFoodMesh', 'RequestBuddyGiftWrapModel', 'RequestBuddyGiftWrapFx'],
    'Niantic.Holoholo.Buddy.IBuddyEmotionConfig': ['GetEmotionSpriteReference'],
    'Niantic.Holoholo.AssetBundles.IPokemonAssetManager': ['RequestSprite', 'RequestModel', 'PokemonIconAssetName'],
    'Niantic.Holoholo.Badges.IBadgeService': ['RequestBadgeSprite', 'RequestDefaultBadgeSprite'],
    'Niantic.Holoholo.IBadgeAssetManager': ['RequestBadgeSprite', 'RequestDefaultBadgeSprite'],
    'Niantic.Holoholo.GymBadges.IGymBadgeService': ['SpriteForBadgeRank'],
    'Niantic.Holoholo.NpcAssets.IQuestDialogueAssetManager': ['RequestQuestIconSprite'],
    'Niantic.Holoholo.AdventureEffect.IAdventureEffectService': ['GetBannerAsset', 'get_WarningSprite'],
    'Niantic.Holoholo.AssetRequests.IAssetRequest`1': ['get_AssetKey', 'get_Released', 'Release'],
    'Niantic.Holoholo.Pgp.PgpMapMarkerGuiController': ['Configure', 'MarkPokestop', 'MarkPokemon', 'ClearTarget', 'baft', 'bafu', 'UpdateTime'],
    'UnityEngine.UI.AddressablesImage': ['get_SpriteReference'],
    'UnityEngine.Sprite': ['get_texture', 'get_textureRect', 'get_packed', 'get_packingRotation', 'get_packingMode', 'get_rect'],
    'UnityEngine.Texture2D': ['get_isReadable', 'GetPixels', 'GetPixels32'],
    'UnityEngine.Texture': ['get_width', 'get_height', 'get_isReadable'],
}

def u32(data, offset):
    return struct.unpack_from('<I', data, offset)[0]

def u16(data, offset):
    return struct.unpack_from('<H', data, offset)[0]

def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()

def inspect(metadata, library):
    if sha(metadata) != MD_HASH or sha(library) != ELF_HASH:
        raise ValueError('Unsupported binary identity; do not reuse metadata layout')
    md = metadata.read_bytes()
    if struct.unpack_from('<II', md) != (0xFAB11BAF, 39):
        raise ValueError('Unsupported metadata version')
    header = struct.unpack_from('<93I', md, 8)
    def table(index, width):
        start, size, count = header[index:index+3]
        if start < 380 or start + size > len(md) or size != count * width:
            raise ValueError('Malformed metadata table')
        return start, count
    ss, sc = header[6:8]
    strings = md[ss:ss+sc]
    def string(index):
        if not 0 <= index < len(strings):
            raise ValueError('Invalid metadata string')
        end = strings.find(b'\0', index)
        if end < 0:
            raise ValueError('Unterminated metadata string')
        return strings[index:end].decode('utf-8')
    ts, tc = table(57, 82)
    ms, mc = table(15, 32)
    ps, pc = table(30, 12)
    fs, fc = table(33, 12)
    def definition(index):
        if not 0 <= index < tc:
            raise ValueError('Invalid type definition')
        return ts + index * 82
    def class_name(index):
        offset = definition(index)
        name, ns = string(u32(md, offset)), string(u32(md, offset+4))
        return (ns + '.' if ns else '') + name
    with library.open('rb') as stream, mmap.mmap(stream.fileno(), 0, access=mmap.ACCESS_READ) as elf:
        if elf[:6] != b'\x7fELF\x02\x01' or u16(elf, 18) != 183:
            raise ValueError('Expected native AArch64 ELF')
        segments = []
        phoff = struct.unpack_from('<Q', elf, 32)[0]
        phents, phnum = struct.unpack_from('<HH', elf, 54)
        if phents != 56 or phnum > 128:
            raise ValueError('Malformed program headers')
        for i in range(phnum):
            typ, _, off, va, _, size, _, _ = struct.unpack_from('<II6Q', elf, phoff+i*phents)
            if typ == 1:
                segments.append((va, va+size, off))
        def file_offset(va, width=8):
            for lo, hi, off in segments:
                if lo <= va and va + width <= hi:
                    return off + va - lo
            raise ValueError('Pointer outside file-backed segment')
        # This registration was located by the two exact type-definition counts,
        # then verified through the table and the positive-control signatures.
        reg = 0xE7B15A0
        reg_off = file_offset(reg, 128)
        if struct.unpack_from('<Q', elf, reg_off+80)[0] != tc or struct.unpack_from('<Q', elf, reg_off+96)[0] != tc:
            raise ValueError('Registration type count mismatch')
        reloc = {r:a for r,t,a in struct.iter_unpack('<QQq', memoryview(elf)[0x31428:0x31428+0x1CABB48]) if t == 1027}
        def ptr(va):
            if va in reloc:
                return reloc[va]
            return struct.unpack_from('<Q', elf, file_offset(va))[0]
        type_count = struct.unpack_from('<Q', elf, reg_off+48)[0]
        if type_count != 154432:
            raise ValueError('Registration type table count mismatch')
        type_base = ptr(reg+56)
        def type_at(address, depth=0):
            if depth > 6:
                raise ValueError('Type nesting too deep')
            data = ptr(address)
            bits = u32(elf, file_offset(address, 16)+8)
            kind = (bits >> 16) & 255
            if kind == 0x15:  # generic instance
                generic, inst = ptr(data), ptr(data+8)
                n = u32(elf, file_offset(inst, 16))
                if not 1 <= n <= 16:
                    raise ValueError('Invalid generic instance')
                args = ptr(inst+8)
                return type_at(generic, depth+1) + '<' + ','.join(type_at(ptr(args+8*i), depth+1) for i in range(n)) + '>'
            if kind in (1,2,3,4,5,6,7,8,9,10,11,12,13,14,17,18,24,25,28):
                return class_name(data)
            if kind == 0x1D:  # SZARRAY
                return type_at(data, depth+1) + '[]'
            return 'unresolved-kind-' + hex(kind)
        def type_name(index):
            if not 0 <= index < type_count:
                raise ValueError('Invalid type index')
            return type_at(ptr(type_base+8*index))
        result = {}
        marker_fields = []
        for i in range(tc):
            name = class_name(i)
            if name not in TARGETS:
                continue
            offset = definition(i)
            if name == 'Niantic.Holoholo.Pgp.PgpMapMarkerGuiController':
                field_start, field_count = u32(md, offset+26), u16(md, offset+62)
                if not field_count or field_start+field_count > fc:
                    raise ValueError('Invalid marker field range')
                for j in range(field_start, field_start+field_count):
                    fo = fs+j*12
                    marker_fields.append({'name': string(u32(md, fo)), 'type': type_name(u32(md, fo+4)), 'token': hex(u32(md, fo+8))})
            start, count = u32(md, offset+30), u16(md, offset+58)
            if not count or start + count > mc:
                raise ValueError('Invalid class method range')
            methods = []
            for j in range(start, start+count):
                mo = ms + j*32
                method = string(u32(md, mo))
                if method not in TARGETS[name]:
                    continue
                if u16(md, mo+4) != i:
                    raise ValueError('Method declaring class mismatch')
                pstart, n = u32(md, mo+14), u16(md, mo+30)
                if n and (n > 32 or pstart+n > pc):
                    raise ValueError('Invalid parameter range')
                parameters = []
                for k in range(pstart, pstart+n):
                    po = ps+k*12
                    tid = u32(md, po+8)
                    parameters.append({'name':string(u32(md, po)), 'type':type_name(tid), 'type_index':tid})
                rid = u32(md, mo+6)
                methods.append({'method':method, 'token':hex(u32(md, mo+20)), 'method_index':j,
                                'return':type_name(rid), 'return_index':rid,
                                'static':bool(u16(md, mo+24)&16), 'parameters':parameters})
            if name in result:
                raise ValueError('Ambiguous target class')
            result[name] = methods
        ctrl = result['Niantic.Holoholo.Inventory.EggListAdapter']
        if len(ctrl) != 1 or ctrl[0]['token'] != '0x6002fff' or ctrl[0]['return'] != 'Niantic.Holoholo.Inventory.EggListItemView' or [p['type'] for p in ctrl[0]['parameters']] != ['System.Int32','Holoholo.Rpc.PokemonProto']:
            raise ValueError('Positive control failed')
        item = result['Niantic.Holoholo.Items.IItemSpriteLookup']
        pokemon = result['Niantic.Holoholo.AssetBundles.IPokemonAssetManager']
        request = 'Niantic.Holoholo.AssetRequests.IAssetRequest`1<UnityEngine.Sprite>'
        if not any(x['method']=='GetSprite' and x['return']==request and [p['type'] for p in x['parameters']]==['Holoholo.Rpc.Item'] for x in item) or not any(x['method']=='RequestSprite' and x['return']==request for x in pokemon):
            raise ValueError('Sprite request type control failed')
        marker = result.get('Niantic.Holoholo.Pgp.PgpMapMarkerGuiController', [])
        expected_fields = {'softSfidaCenterGraphic': 'UnityEngine.GameObject', 'sfidaCenterGraphic': 'UnityEngine.GameObject',
                           'backdrop': 'UnityEngine.UI.AddressablesImage', 'timeLeftRadial': 'UnityEngine.UI.AddressablesImage',
                           'indicator': 'UnityEngine.RectTransform', 'timerRoot': 'UnityEngine.GameObject', 'rotator': 'UnityEngine.RectTransform'}
        if any(not any(f['name']==n and f['type']==t for f in marker_fields) for n,t in expected_fields.items()):
            raise ValueError('Marker visual fields mismatch')
        if not all(any(m['method']==n and m['token']==tok and m['return']=='System.Void' and [p['type'] for p in m['parameters']]==params for m in marker) for n,tok,params in [
            ('Configure','0x6001561',['MarkerContext']),('MarkPokestop','0x6001566',['Niantic.Holoholo.Map.IMapPlace']),
            ('MarkPokemon','0x6001567',['Niantic.Holoholo.Map.IMapPokemon']),('UpdateTime','0x600156b',['System.Single','System.Single'])]):
            raise ValueError('Marker method control failed')
        return {'game_version':'0.439.0','metadata_sha256':MD_HASH,'elf_sha256':ELF_HASH,
                'metadata_version':39,'type_definitions':tc,'registered_types':type_count,
                'runtime_validated':False,'classes':result,'marker_fields':marker_fields,
                'missing_targets':sorted(set(TARGETS)-set(result))}

if __name__ == '__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('metadata',type=Path)
    parser.add_argument('library',type=Path)
    args=parser.parse_args()
    print(json.dumps(inspect(args.metadata,args.library),indent=2,ensure_ascii=True))
