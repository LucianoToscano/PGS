// Local offline preview harness for PGS LiveShare Worker and private /admin panel.
// Uses an ephemeral in-memory SQLite database; never connects to external services or real player data.
import {createServer} from "node:http";
import {DatabaseSync} from "node:sqlite";
import {readFileSync} from "node:fs";
import {randomBytes} from "node:crypto";
import worker from "./worker.mjs";

export function createMemoryEnv({liveEnabled = "true", adminSecret, enrollmentSecret} = {}) {
  const raw = new DatabaseSync(":memory:");
  raw.exec("PRAGMA foreign_keys=ON");
  raw.exec(readFileSync(new URL("./migrations/0001.sql", import.meta.url), "utf8"));
  raw.exec(readFileSync(new URL("./migrations/0003.sql", import.meta.url), "utf8"));
  raw.exec(readFileSync(new URL("./migrations/0004.sql", import.meta.url), "utf8"));
  const DB = {
    prepare(sql) {
      return {
        bind(...args) {
          return {
            async first() { return raw.prepare(sql).get(...args) || null; },
            async all() { return {results: raw.prepare(sql).all(...args)}; },
            async run() { return {meta: {changes: Number(raw.prepare(sql).run(...args).changes)}}; }
          };
        }
      };
    },
    async batch(stmts) {
      raw.exec("BEGIN");
      try {
        const results = [];
        for (const s of stmts) results.push(await s.run());
        raw.exec("COMMIT");
        return results;
      } catch (e) {
        raw.exec("ROLLBACK");
        throw e;
      }
    }
  };
  const ok = {limit: async () => ({success: true})};
  return {
    raw,
    env: {
      DB,
      LIVE_ENABLED: liveEnabled,
      ADMIN_SECRET: adminSecret || randomBytes(24).toString("hex"),
      ENROLLMENT_SECRET: enrollmentSecret || randomBytes(24).toString("hex"),
      REGISTER_LIMIT: ok,
      EVENT_LIMIT: ok
    }
  };
}

export async function seedSyntheticDemo(env) {
  const call = (path, method, body, headers = {}) => worker.fetch(
    new Request("https://preview.local" + path, {
      method,
      headers: {"content-type": "application/json", ...headers},
      ...(body ? {body: JSON.stringify(body)} : {})
    }),
    env
  );
  const now = Math.floor(Date.now() / 1000);
  const a = await (await call("/v1/register", "POST",
    {app_version: "0.0.10", build: "nonroot", consent: {version: 1, position: true, catches: true, encounters: true}},
    {"x-pgs-enrollment": env.ENROLLMENT_SECRET})).json();
  await call("/v1/me", "PATCH", {name: "Demo-Sniper"}, {authorization: "Bearer " + a.secret});
  await call("/v1/events", "POST", {
    v: 1, sent_at: now, app_version: "0.0.10",
    events: [
      {eid: "1000000000000001", type: "pos", ts: now - 8, lat: -23.587416, lon: -46.657634, activity: "snipe"},
      {eid: "1000000000000004", type: "encounter", ts: now - 30, lat: -23.587416, lon: -46.657634, dex: 443, form: 0, costume: 0, kind: "wild", expires_at: now + 1500},
      {eid: "1000000000000002", type: "catch", ts: now - 45, lat: -23.587416, lon: -46.657634, dex: 443, form: 0, costume: 0, shiny: true, iv: [15, 15, 15], cp: 954, level: 30, kind: "wild"},
      {eid: "1000000000000003", type: "catch", ts: now - 180, lat: 35.689487, lon: 139.691706, dex: 386, form: 0, costume: 0, shiny: false, iv: [15, 14, 15], cp: 1802, level: 20, kind: "raid"}
    ]
  }, {authorization: "Bearer " + a.secret});

  const b = await (await call("/v1/register", "POST",
    {app_version: "0.0.10", build: "root", consent: {version: 1, position: false, catches: true}},
    {"x-pgs-enrollment": env.ENROLLMENT_SECRET})).json();
  await call("/v1/me", "PATCH", {name: "Demo-Tour"}, {authorization: "Bearer " + b.secret});
  await call("/v1/events", "POST", {
    v: 1, sent_at: now, app_version: "0.0.10",
    events: [
      {eid: "2000000000000001", type: "catch", ts: now - 90, dex: 25, form: 0, costume: 0, shiny: true, iv: [12, 15, 14], cp: 612, level: 23.5, kind: "lure"}
    ]
  }, {authorization: "Bearer " + b.secret});
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const port = Number(process.env.PORT || 8788);
  const host = process.env.HOST || "127.0.0.1";
  const {env} = createMemoryEnv({
    liveEnabled: process.env.LIVE_ENABLED || "true",
    adminSecret: process.env.PGS_PREVIEW_ADMIN_SECRET
  });
  if (process.argv.includes("--seed-synthetic")) await seedSyntheticDemo(env);

  const server = createServer(async (req, res) => {
    try {
      if (req.url === "/" && req.method === "GET") {
        res.writeHead(302, {Location: "/admin", "Cache-Control": "no-store"});
        res.end();
        return;
      }
      const chunks = [];
      for await (const chunk of req) chunks.push(chunk);
      const body = chunks.length ? Buffer.concat(chunks) : undefined;
      const headers = new Headers();
      for (const [k, v] of Object.entries(req.headers)) {
        if (Array.isArray(v)) headers.set(k, v.join(", "));
        else if (typeof v === "string") headers.set(k, v);
      }
      const out = await worker.fetch(new Request(`http://preview.local${req.url || "/"}`, {
        method: req.method,
        headers,
        ...(body && req.method !== "GET" && req.method !== "HEAD" ? {body} : {})
      }), env);
      const resHeaders = {};
      out.headers.forEach((v, k) => { resHeaders[k] = v; });
      res.writeHead(out.status, resHeaders);
      res.end(Buffer.from(await out.arrayBuffer()));
    } catch {
      res.writeHead(500, {"Content-Type": "application/json", "Cache-Control": "no-store"});
      res.end(JSON.stringify({error: "preview_failure"}));
    }
  });

  server.listen(port, host, () => {
    console.log(`PGS LiveShare preview listening on http://${host}:${port}/admin`);
  });
}
