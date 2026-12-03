const same = (a, b) => {
  if (Object.is(a, b)) return true;
  if (!a || !b || typeof a !== "object" || typeof b !== "object") return false;
  if (Array.isArray(a) !== Array.isArray(b)) return false;
  const keys = Object.keys(a);
  return keys.length === Object.keys(b).length && keys.every(key => Object.hasOwn(b, key) && same(a[key], b[key]));
};

export function createCentralSync({
  request = fetch,
  drafts = null,
  onChange = () => {},
  debounce = 400,
  interval = 15_000,
} = {}) {
  let snapshot = null;
  let timer;
  let wakeup;
  let running = null;
  let problem = "connecting";
  let pending = new Map();
  try {
    const stored = JSON.parse(drafts?.getItem("pgs-central-pending-v1") ?? "[]");
    pending = new Map(stored.filter(item => Number.isSafeInteger(item?.id) &&
      (item.next === null || item.next?.id === item.id)).map(item => [item.id, item]));
  } catch {
    // Storage may be unavailable in a private session.
  }

  function persist() {
    try {
      if (pending.size) drafts?.setItem("pgs-central-pending-v1", JSON.stringify([...pending.values()]));
      else drafts?.removeItem("pgs-central-pending-v1");
    } catch {
      // The draft is still available in this tab.
    }
  }

  function publish() {
    if (!snapshot) {
      onChange({ status: problem, tasks: null, conflicts: [], pending: pending.size });
      return;
    }
    const visible = new Map(snapshot.tasks.map(task => [task.id, task]));
    const conflicts = [];
    for (const item of pending.values()) {
      const remote = visible.get(item.id) ?? null;
      if (!same(item.base, remote) && !same(item.next, remote)) {
        conflicts.push(structuredClone({ ...item, remote }));
      }
      if (item.next) visible.set(item.id, item.next);
      else visible.delete(item.id);
    }
    onChange({
      status: problem ?? (conflicts.length ? "conflict" : pending.size ? "saving" : "synced"),
      revision: snapshot.revision,
      tasks: structuredClone([...visible.values()]),
      conflicts,
      pending: pending.size,
    });
  }

  async function exchange(path, options, conditional = false) {
    const result = await request(path, { cache: "no-store", credentials: "same-origin", ...options });
    if (conditional && result.status === 304) return;
    if (result.status === 409) return "stale";
    if (!result.ok) {
      problem = result.status === 401 ? "sign_in" : result.status === 503 ? "unavailable" : "save_rejected";
      return "failed";
    }
    const next = await result.json();
    const tag = result.headers.get("ETag");
    if (!Number.isSafeInteger(next.revision) || !Array.isArray(next.tasks) || !tag) throw new Error("Invalid Central snapshot");
    snapshot = { ...next, tag };
  }

  async function synchronize() {
    try {
      problem = null;
      for (let attempt = 0; attempt < 3; attempt++) {
        const headers = snapshot ? { "If-None-Match": snapshot.tag } : {};
        if (await exchange("/api/state", { headers }, true) === "failed") return;

        const current = new Map(snapshot.tasks.map(task => [task.id, task]));
        const ready = [];
        for (const item of pending.values()) {
          const remote = current.get(item.id) ?? null;
          if (same(remote, item.next)) pending.delete(item.id);
          else if (same(remote, item.base)) ready.push(item);
        }
        if (!ready.length) return;

        const updates = ready.filter(item => item.next);
        // Archive changes use ordinary task updates. Only explicit removal uses DELETE.
        const sent = updates.length ? updates : ready.slice(0, 1);
        const params = { headers: { "If-Match": snapshot.tag }, method: "DELETE" };
        let path = "/api/tasks/" + sent[0].id;
        if (updates.length) {
          path = "/api/import";
          params.method = "POST";
          params.headers["Content-Type"] = "application/json";
          params.body = JSON.stringify({ tasks: sent.map(item => item.next) });
        }
        const outcome = await exchange(path, params);
        if (outcome === "failed") return;
        if (outcome === "stale") continue;
        const saved = new Map(snapshot.tasks.map(task => [task.id, task]));
        for (const item of sent) {
          const latest = pending.get(item.id);
          if (latest === item) pending.delete(item.id);
          else if (latest) latest.base = saved.get(item.id) ?? null;
        }
        if (pending.size === 0) return;
      }
    } catch {
      problem = "offline";
    } finally {
      persist();
      publish();
    }
  }

  function poll() {
    if (!running) running = synchronize().finally(() => { running = null; });
    return running;
  }

  function enqueue(id, next) {
    if (!snapshot) throw new Error("Central V29 ainda indisponível.");
    if (!Number.isSafeInteger(id) || id < 1 || id > 999999) throw new Error("Registro inválido.");
    const base = pending.has(id) ? pending.get(id).base : snapshot.tasks.find(task => task.id === id) ?? null;
    if (same(base, next)) {
      // Keep a correction made during an in-flight save until that save finishes.
      if (running) pending.set(id, { id, base, next });
      else pending.delete(id);
    } else {
      pending.set(id, { id, base, next });
    }
    persist();
    publish();
    clearTimeout(timer);
    timer = setTimeout(async () => {
      if (running) await running;
      await poll();
    }, debounce);
  }

  return {
    start() {
      if (!wakeup) wakeup = setInterval(poll, interval);
      return poll();
    },
    stop() {
      clearInterval(wakeup);
      clearTimeout(timer);
      wakeup = null;
    },
    refresh: poll,
    save(task) {
      enqueue(task.id, structuredClone(task));
    },
    archive(task) {
      enqueue(task.id, { ...structuredClone(task), status: "done" });
    },
    remove(id) {
      enqueue(id, null);
    },
    resolve(id, choice) {
      const item = pending.get(id);
      if (!item || !snapshot) return;
      if (choice === "remote") pending.delete(id);
      else if (choice === "local") item.base = snapshot.tasks.find(task => task.id === id) ?? null;
      else return;
      persist();
      publish();
      return poll();
    },
  };
}
