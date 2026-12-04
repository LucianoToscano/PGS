// Offline contract prototype: no network, no production integration, no authentication.
// Authorization flags are trusted configuration, not a substitute for signature verification.
// RocketMap public contract: https://rocketmap.readthedocs.io/en/develop/extras/webhooks.html
// Never route these observations to a production feed based on this prototype alone.
export function normalizeWebhookBatch(raw, source, nowMs) {
  const fail = (message) => { throw new Error(message); };
  const obj = (v) => v !== null && typeof v === "object" && !Array.isArray(v);
  const integer = (v, min, max, field) => {
    if (!Number.isSafeInteger(v) || v < min || v > max) fail(`invalid ${field}`);
    return v;
  };
  const str = (v, field) => {
    if (typeof v !== "string" || v.length < 1 || v.length > 256 || !/^[\w+/=.:~-]+$/.test(v)) fail(`invalid ${field}`);
    return v;
  };
  const coord = (v, min, max, field) => {
    if (typeof v !== "number" || !Number.isFinite(v) || v < min || v > max) fail(`invalid ${field}`);
    return v;
  };
  const nullableIv = (v, field) => v === null || v === undefined || v === "" ? null : integer(v, 0, 15, field);
  if (!obj(source) || source.enabled !== true || source.authorized !== true || source.format !== "rocketmap-v1" || !Array.isArray(source.allowedTypes)) fail("source not enabled and authorized");
  const sourceId = str(source.id, "source.id");
  integer(nowMs, 1, 8_640_000_000_000_000, "nowMs");
  if (typeof raw !== "string" || raw.length > 65_536) fail("invalid body size");
  let batch;
  try { batch = JSON.parse(raw); } catch { fail("invalid JSON"); }
  if (!Array.isArray(batch) || batch.length > 100) fail("invalid batch");
  const events = [];
  const duplicates = new Set();
  for (const entry of batch) {
    if (!obj(entry) || !obj(entry.message)) fail("invalid event");
    const type = entry.type;
    if (!["pokemon", "raid"].includes(type) || !source.allowedTypes.includes(type)) fail("unsupported event type");
    const m = entry.message;
    const location = { latitude: coord(m.latitude, -90, 90, "latitude"), longitude: coord(m.longitude, -180, 180, "longitude"), accuracy: "unknown" };
    let entityId, observedAt, expiresAt, observationClock, data;
    if (type === "pokemon") {
      entityId = str(m.encounter_id, "encounter_id");
      observedAt = integer(m.last_modified_time, 1, nowMs + 60_000, "last_modified_time");
      expiresAt = integer(m.disappear_time, 1, 8_640_000_000_000, "disappear_time") * 1000;
      observationClock = "provider";
      data = {
        pokemonId: integer(m.pokemon_id, 1, 100_000, "pokemon_id"),
        iv: {
          attack: nullableIv(m.individual_attack, "individual_attack"),
          defense: nullableIv(m.individual_defense, "individual_defense"),
          stamina: nullableIv(m.individual_stamina, "individual_stamina")
        },
        tthVerified: m.verified === true
      };
    } else {
      const gymId = str(m.gym_id, "gym_id");
      const startAt = integer(m.start, 1, 8_640_000_000_000, "start") * 1000;
      expiresAt = integer(m.end, 1, 8_640_000_000_000, "end") * 1000;
      if (startAt >= expiresAt) fail("invalid raid interval");
      entityId = `${gymId}:${startAt}`;
      observedAt = nowMs;
      observationClock = "received";
      data = { gymId, startAt, level: integer(m.level, 1, 100, "level"), pokemonId: m.pokemon_id === null || m.pokemon_id === "" || m.pokemon_id === undefined ? null : integer(m.pokemon_id, 1, 100_000, "pokemon_id") };
    }
    if (expiresAt <= nowMs || expiresAt <= observedAt) fail("expired or invalid expiry");
    const event = { schemaVersion: 1, sourceId, type, entityId, observedAt, observationClock, expiresAt, location, data };
    const key = JSON.stringify(event);
    if (!duplicates.has(key)) { duplicates.add(key); events.push(event); }
  }
  return events;
}
