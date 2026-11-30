import assert from "node:assert/strict";
import { test } from "node:test";
import { createCentralSync } from "./sync-client.mjs";

function server() {
  let revision = 1;
  let tasks = [
    { id: 1, title: "Mapa", notes: "Referência existente", progress: 35, status: "progress" },
    { id: 2, title: "Locais", progress: null, status: "pending" },
  ];
  const etag = () => `"r${revision}"`;
  return async (path, options) => {
    if (path === "/api/state") {
      if (options.headers["If-None-Match"] === etag()) return new Response(null, { status: 304 });
    } else {
      if (options.headers["If-Match"] !== etag()) return new Response(null, { status: 409 });
      assert.equal(path, "/api/import");
      assert.equal(options.method, "POST");
      assert.equal(options.headers["Content-Type"], "application/json");
      const records = new Map(tasks.map(task => [task.id, task]));
      for (const task of JSON.parse(options.body).tasks) {
        records.set(task.id, { ...records.get(task.id), ...task });
      }
      tasks = [...records.values()];
      revision++;
    }
    return Response.json({ revision, tasks }, { headers: { ETag: etag() } });
  };
}

function session(transport, drafts) {
  let observed;
  let connected = true;
  const adapter = createCentralSync({
    drafts,
    debounce: 60_000,
    onChange: value => { observed = value; },
    request: (path, options) => {
      if (!connected) throw new TypeError("Network unavailable");
      return transport(path, options);
    },
  });
  return { adapter, state: () => observed, connect: value => { connected = value; } };
}

test("edits made offline survive reload, and remote edits on other tasks are preserved", async () => {
  const transport = server();
  const drafts = new Map();
  const storage = {
    getItem: key => drafts.get(key),
    setItem: (key, value) => drafts.set(key, value),
    removeItem: key => drafts.delete(key),
  };
  const first = session(transport, storage);
  const other = session(transport);
  let reloaded;
  try {
    await Promise.all([first.adapter.start(), other.adapter.start()]);
    first.connect(false);
    first.adapter.save({ ...first.state().tasks[0], progress: 47 });
    await first.adapter.refresh();
    assert.equal(first.state().status, "offline");
    assert.equal(drafts.size, 1);
    first.adapter.stop();
    reloaded = session(transport, storage);

    other.adapter.save({ ...other.state().tasks[1], notes: "Local verificado" });
    await other.adapter.refresh();
    await reloaded.adapter.start();
    assert.equal(reloaded.state().status, "synced");
    assert.equal(reloaded.state().tasks[0].progress, 47);
    assert.equal(reloaded.state().tasks[0].notes, "Referência existente");
    assert.equal(reloaded.state().tasks[1].notes, "Local verificado");
    assert.equal(drafts.size, 0);
  } finally {
    [first, other, reloaded].forEach(client => client?.adapter.stop());
  }
});

test("concurrent edits to the same task wait for a choice", async () => {
  const transport = server();
  const first = session(transport);
  const other = session(transport);
  try {
    await Promise.all([first.adapter.start(), other.adapter.start()]);
    first.adapter.save({ ...first.state().tasks[0], progress: 47 });
    other.adapter.save({ ...other.state().tasks[0], progress: 55 });
    await Promise.all([first.adapter.refresh(), other.adapter.refresh()]);
    const conflicted = first.state().status === "conflict" ? first : other;
    const synced = conflicted === first ? other : first;
    assert.equal(conflicted.state().status, "conflict");
    assert.equal(conflicted.state().conflicts[0].remote.progress, synced.state().tasks[0].progress);
    await conflicted.adapter.resolve(1, "remote");
    assert.equal(conflicted.state().status, "synced");
    assert.equal(conflicted.state().tasks[0].progress, synced.state().tasks[0].progress);
  } finally {
    [first, other].forEach(client => client.adapter.stop());
  }
});
