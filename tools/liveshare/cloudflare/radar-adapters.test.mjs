import {test} from 'node:test';
import assert from 'node:assert/strict';
import {fromPokeListPayload, fromRdmGolbatPayload, toUnixSeconds, toVerifiedHundoRows} from './radar-adapters.mjs';
import {rows as validateHundoFeed} from '../../hundo-feed/cloudflare/worker.mjs';

const now = 1800000000;
const approvedSources = new Set(['pokelist-authorized', 'rdm-homolog']);

test('timestamp conversion handles Unix seconds and milliseconds and rejects invalid units', () => {
  assert.equal(toUnixSeconds(now), now);
  assert.equal(toUnixSeconds(String(now * 1000)), now);
  for (const bad of [0, -100, 12345, 'abc', null, undefined, Infinity]) {
    assert.equal(toUnixSeconds(bad), null);
  }
});

test('PokeList adapter distinguishes empty valid responses, strips shiny flags, and normalizes categories', () => {
  assert.equal(fromPokeListPayload(null, {source: 'pokelist-authorized', now, approvedSources}).ok, false);
  const empty = fromPokeListPayload({type: 'rocket', pokemons: []}, {source: 'pokelist-authorized', now, approvedSources});
  assert.deepEqual(empty, {ok: true, empty: true, items: [], discarded: 0});

  const spawns = fromPokeListPayload({
    type: 'pokemon',
    pokemons: [
      {
        id: '987654321012345',
        number: 443,
        form: 0,
        shiny: 1,
        latitude: -23.55052,
        longitude: -46.633308,
        startTime: (now - 60) * 1000,
        endTime: (now + 900) * 1000,
        cp: 954,
        level: 30,
        attack: 15,
        defense: 15,
        hp: 15
      },
      {
        id: 'provider_spot_1',
        number: 25,
        latitude: 35.6895,
        longitude: 139.6917,
        startTime: now - 30,
        endTime: now + 600,
        attack: -1,
        defense: -1,
        hp: -1
      }
    ]
  }, {source: 'pokelist-authorized', now, approvedSources});
  assert.equal(spawns.ok, true);
  assert.equal(spawns.items.length, 2);
  const gible = spawns.items.find(i => i.dex === 443);
  assert.equal(gible.precision, 'encounter');
  assert.deepEqual(gible.iv, [15, 15, 15]);
  assert.equal('shiny' in gible, false);
  const pikachu = spawns.items.find(i => i.dex === 25);
  assert.equal(pikachu.precision, 'spot');
  assert.equal(pikachu.iv, null);

  const leaders = fromPokeListPayload({
    type: 'rocket_leader',
    pokemons: [{
      id: 'stop_leader_41',
      number: 66,
      rocket_type: '41',
      latitude: 40.7128,
      longitude: -74.006,
      startTime: now - 120,
      endTime: now + 1800
    }]
  }, {source: 'pokelist-authorized', now, approvedSources});
  assert.equal(leaders.items.length, 1);
  assert.equal(leaders.items[0].category, 'leader');
  assert.equal(leaders.items[0].characterId, 'cliff');
});

test('RDM / Golbat adapter normalizes spawns, raids, rocket invasions, quests and power spots', () => {
  const res = fromRdmGolbatPayload({
    pokemons: [{
      encounter_id: '1234567890123456789',
      pokemon_id: 246,
      form: 0,
      lat: 35.689487,
      lon: 139.691706,
      atk_iv: 15,
      def_iv: 15,
      sta_iv: 15,
      cp: 891,
      level: 30,
      updated: now - 15,
      expire_timestamp: now + 720,
      expire_timestamp_verified: true
    }],
    gyms: [{
      id: 'gym_tokyo_1',
      lat: 35.69,
      lon: 139.70,
      updated: now - 10,
      raid_level: 5,
      raid_battle_timestamp: now - 300,
      raid_end_timestamp: now + 1500,
      raid_pokemon_id: 384
    }],
    pokestops: [{
      id: 'stop_tokyo_1',
      lat: 35.68,
      lon: 139.69,
      updated: now - 20,
      invasions: [{incident_expire_timestamp: now + 900, grunt_type: 44}],
      quests: [{quest_expire_timestamp: now + 7200, quest_item_id: 1301, quest_reward_amount: 3}]
    }],
    stations: [{
      id: 'station_tokyo_1',
      lat: 35.685,
      lon: 139.695,
      updated: now - 25,
      battle_level: 6,
      battle_start: now - 600,
      battle_end: now + 36000,
      battle_pokemon_id: 94,
      is_gigantamax: true
    }]
  }, {source: 'rdm-homolog', now, approvedSources});

  assert.equal(res.ok, true);
  assert.equal(res.items.length, 5);
  assert.deepEqual(res.items.map(i => i.kind).sort(), ['power_spot', 'quest', 'raid', 'rocket', 'spawn']);
});

test('Hundo Sniper conversion boundary admits only verified 15/15/15 spawns and passes Hundo Worker validation', async () => {
  const normalized = fromPokeListPayload({
    type: 'pokemon',
    pokemons: [
      {id: '1234567890123456', number: 443, form: 0, latitude: -23.55, longitude: -46.63, startTime: now - 20, endTime: now + 600, cp: 954, level: 30, attack: 15, defense: 15, hp: 15},
      {id: 'spot_abc', number: 371, form: 0, latitude: 35.68, longitude: 139.69, startTime: now - 20, endTime: now + 600, cp: 820, level: 25, attack: 15, defense: 15, hp: 15},
      {id: 'not_hundo', number: 25, form: 0, latitude: 35.68, longitude: 139.69, startTime: now - 20, endTime: now + 600, cp: 500, level: 20, attack: 15, defense: 14, hp: 15},
      {id: 'unknown_iv', number: 25, form: 0, latitude: 35.68, longitude: 139.69, startTime: now - 20, endTime: now + 600}
    ]
  }, {source: 'pokelist-authorized', now, approvedSources});

  const feedDoc = await toVerifiedHundoRows([
    ...normalized.items,
    {kind: 'raid', id: 'r1', source: 'pokelist-authorized', observedAt: now - 5, expiresAt: now + 600, lat: 10, lon: 20, gymId: 'g1', phase: 'boss', startsAt: now - 60, tier: 5, bossDex: 150}
  ], {nowMs: now * 1000, approvedSources});

  assert.equal(feedDoc.hundos.length, 1);
  assert.equal(feedDoc.spots.length, 1);
  const validated = validateHundoFeed(feedDoc, now * 1000);
  assert.equal(validated.hundos.length, 1);
  assert.equal(validated.spots.length, 1);
  assert.equal(validated.hundos[0][0], '1234567890123456');
  assert.match(validated.spots[0][0], /^s[0-9a-f]{16}$/);
});

test('Hundo export rechecks authorized sources, coordinates, CP, level and expiry', async () => {
  const good = {kind:'spawn', id:'1234567890123456', source:'pokelist-authorized', observedAt:now-20,
    expiresAt:now+600, lat:10, lon:20, dex:25, form:0, iv:[15,15,15], cp:500, level:20, precision:'encounter'};
  await assert.rejects(toVerifiedHundoRows([good], {nowMs:now*1000}), /invalid_hundo_conversion_input/);
  const bad=[{source:'unapproved'}, {cp:0}, {cp:undefined}, {level:36}, {level:undefined},
    {lat:0,lon:0}, {lat:91}, {expiresAt:now+10}, {iv:[15,15,14]}, {shiny:true}];
  for (const x of bad) {
    const result=await toVerifiedHundoRows([{...good,...x}],{nowMs:now*1000,approvedSources});
    assert.equal(result.hundos.length+result.spots.length,0,JSON.stringify(x));
  }
  const result=await toVerifiedHundoRows([good],{nowMs:now*1000,approvedSources});
  assert.equal(result.hundos.length,1);
});
test('raid without a verified time window or tier is not fabricated', () => {
  const result=fromPokeListPayload({type:'raid',pokemons:[{id:'gym',number:150,latitude:10,longitude:20,endTime:now+600}]},
    {source:'pokelist-authorized',now,approvedSources});
  assert.equal(result.items.length,0);
});
