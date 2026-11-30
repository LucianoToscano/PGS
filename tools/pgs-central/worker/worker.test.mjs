import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import worker from "./worker.js";


const ORIGIN = "https://pgs-central.lucianotoscano.workers.dev";
const fix = [
  { id: 1, title: "Tarefa de teste", notes: "Original", progress: 27, status: "progress", priority: "P0.5" },
  { id: 2, title: "Outra tarefa de teste", status: "done", priority: "P2" },
];

function fixture(seed = true) {
  const raw = new DatabaseSync(":memory:");
  raw.exec(`
    CREATE TABLE central_config (key TEXT PRIMARY KEY, value TEXT NOT NULL);
    CREATE TABLE central_history (revision INTEGER PRIMARY KEY, tasks TEXT NOT NULL, updated_at TEXT NOT NULL);
    CREATE TABLE central_sessions (token_hash TEXT PRIMARY KEY, expires_at INTEGER NOT NULL);
    CREATE TABLE central_state (id INTEGER PRIMARY KEY CHECK(id=1), revision INTEGER NOT NULL, tasks TEXT NOT NULL, updated_at TEXT NOT NULL);
    CREATE TRIGGER central_audit AFTER UPDATE ON central_state BEGIN
      INSERT INTO central_history(revision,tasks,updated_at) VALUES(NEW.revision,NEW.tasks,NEW.updated_at);
    END;
    CREATE TRIGGER central_audit_insert AFTER INSERT ON central_state BEGIN
      INSERT INTO central_history(revision,tasks,updated_at) VALUES(NEW.revision,NEW.tasks,NEW.updated_at);
    END;
  `);
  if (seed) raw.prepare("INSERT INTO central_state VALUES (1, 1, ?, '2026-11-30')").run(JSON.stringify(fix));

  const db = {
    prepare(sql, args = []) {
      return {
        bind: (...bindings) => db.prepare(sql, bindings),
        first: async () => raw.prepare(sql).get(...args) ?? null,
        all: async () => ({ results: raw.prepare(sql).all(...args) }),
        run: async () => ({ meta: { changes: raw.prepare(sql).run(...args).changes } }),
      };
    },
    async batch(statements) {
      raw.exec("BEGIN");
      try {
        const results = [];
        for (const statement of statements) results.push(await statement.run());
        raw.exec("COMMIT");
        return results;
      } catch (error) {
        raw.exec("ROLLBACK");
        throw error;
      }
    },
  };

  return {
    raw,
    request(path, { method = "GET", body, cookie, origin = ORIGIN, headers = {} } = {}) {
      if (cookie) headers = { ...headers, Cookie: cookie };
      if (body !== undefined) headers = { ...headers, "Content-Type": "application/json", Origin: origin };
      return worker.fetch(
        new Request(ORIGIN + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) }),
        { DB: db },
      );
    },
  };
}

const epoch = () => Math.floor(Date.now() / 1000);
const secret = () => Buffer.from(crypto.getRandomValues(new Uint8Array(32))).toString("hex");
const fingerprint = async proof => Buffer.from(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(proof))).toString("hex");

async function grant(app, type) {
  const proof = secret();
  app.raw.prepare("INSERT INTO central_config VALUES (?, ?)").run(type + ":" + await fingerprint(proof), String(epoch() + 60));
  return proof;
}

async function browser(app) {
  const code = await grant(app, "pair");
  const login = await app.request("/api/pair", { method: "POST", body: { code } });
  assert.equal(login.status, 200);
  assert.match(login.headers.get("Set-Cookie"), /__Host-pgs-session=[a-f0-9]{64}; Path=\/;.*Secure; HttpOnly; SameSite=Strict/);
  return login.headers.get("Set-Cookie").split(";")[0];
}

test("deployed API imports 380 records once and protects edits, versions, export and restoring data", async () => {
  const app = fixture(false);
  const agent = "Bearer " + await grant(app, "agent");
  const tasks = Array.from({ length: 380 }, (_, i) => ({
    id: i + 1,
    title: "Registro de teste " + (i + 1),
    status: "progress",
    priority: "P1",
    progress: 26,
    source: "https://github.com/LucianoToscano/PGS",
    notes: "Observação de teste",
  }));
  const seed = (entries) => app.request("/api/seed", {
    method: "POST",
    headers: { Authorization: agent, "If-None-Match": "*" },
    body: { source: "PGS_Central_V29.html", sourceSha256: "a".repeat(64), tasks: entries },
  });
  assert.equal((await seed(tasks.slice(0, -1))).status, 422);
  assert.equal((await seed(tasks)).status, 201);
  assert.equal((await seed(tasks)).status, 409);

  const one = await browser(app);
  const two = await browser(app);
  const state = await app.request("/api/state", { cookie: one });
  const tag = state.headers.get("ETag");
  assert.deepEqual((await state.json()).tasks, tasks);
  assert.equal((await app.request("/api/state", { cookie: two, headers: { "If-None-Match": tag } })).status, 304);
  const badEvidence = await app.request("/api/tasks/1", {
    method: "PUT",
    headers: { Authorization: agent, "If-Match": tag },
    body: { task: { id: 1, status: "done" } },
  });
  assert.equal(badEvidence.status, 422);

  const edit = (cookie, progress) => app.request("/api/tasks/1", {
    method: "PUT", cookie, headers: { "If-Match": tag }, body: { task: { id: 1, progress } },
  });
  const edits = await Promise.all([edit(one, 42), edit(two, 54)]);
  assert.deepEqual(edits.map(response => response.status).sort(), [200, 409]);
  const updated = await app.request("/api/state", { cookie: two });
  const saved = await updated.json();
  assert.equal(saved.revision, 2);
  assert.ok([42, 54].includes(saved.tasks[0].progress));
  assert.equal(saved.tasks[0].notes, tasks[0].notes);
  assert.equal((await (await app.request("/api/history?before=3", { cookie: two })).json()).revisions.length, 2);
  assert.deepEqual((await (await app.request("/api/export", { cookie: two })).json()).tasks, saved.tasks);

  const restored = await app.request("/api/restore", {
    method: "POST", cookie: two,
    headers: { "If-Match": updated.headers.get("ETag") }, body: { revision: 1 },
  });
  assert.equal(restored.status, 200);
  assert.deepEqual((await restored.json()).tasks, tasks);
});
