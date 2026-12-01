// Read-only and rejected synthetic HTTP operations against the closed homologation service.
// No credentials, no player data, no deployment. A non-closed service fails this gate.
import assert from "node:assert/strict";
const origin = "https://pgs-liveshare.lucianotoscano.workers.dev";
async function check(path, status, expected, options = {}) {
  const response = await fetch(origin + path, { ...options, redirect: "manual", signal: AbortSignal.timeout(15000) });
  assert.equal(response.status, status, path);
  assert.match(response.headers.get("content-type") || "", /^application\/json\b/i, path);
  assert.match(response.headers.get("cache-control") || "", /\bno-store\b/i, path);
  const data = await response.json();
  for (const [key, value] of Object.entries(expected)) assert.deepEqual(data[key], value, path + " " + key);
  console.log("PASS " + path + " " + status);
}
await check("/healthz", 200, {ok:true, protocol:1});
await check("/v1/register", 503, {error:"sharing_disabled"}, {
  method:"POST", headers:{"Content-Type":"application/json"}, body:"{}"
});
await check("/v1/admin/invites", 503, {error:"sharing_disabled"}, {method:"POST"});
await check("/v1/admin/map", 401, {error:"unauthorized"});
await check("/v1/me", 401, {error:"unknown_installation"}, {headers:{Authorization:"Bearer " + "0".repeat(64)}});
await check("/v1/events", 401, {error:"unknown_installation"}, {method:"POST"});
await check("/v1/me/position", 401, {error:"unknown_installation"}, {method:"DELETE"});
await check("/v1/me/catches", 401, {error:"unknown_installation"}, {method:"DELETE"});
await check("/v1/public/map", 404, {error:"not_found"});
