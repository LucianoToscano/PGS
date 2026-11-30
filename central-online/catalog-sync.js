export function connectCatalog({ updateView, indicate, paused }) {
  let confirmed = [];
  let rendered = [];
  let revision;
  let wanted = new Map();
  let working;
  let retry;
  let versionChanged = false;

  async function api(path, options = {}) {
    const response = await fetch('/api/' + path, { cache: 'no-store', ...options });
    if (response.status === 401) {
      location.assign('/parear');
      throw new Error('A sessão expirou.');
    }
    if (response.status === 304) return null;
    const body = await response.json();
    if (!response.ok) throw Object.assign(new Error(body.error), { status: response.status });
    return body;
  }

  const same = (a, b) => JSON.stringify(a ?? null) === JSON.stringify(b ?? null);
  const clone = value => value == null ? null : structuredClone(value);
  const byId = rows => new Map(rows.map(row => [row.id, row]));

  function apply(state) {
    if (!state) return;
    confirmed = structuredClone(state.tasks);
    revision = state.revision;
  }

  function draw() {
    const rows = byId(confirmed);
    for (const [id, edit] of wanted) {
      if (edit.next) rows.set(id, edit.next);
      else rows.delete(id);
    }
    rendered = structuredClone([...rows.values()]);
    updateView(structuredClone(rendered));
    versionChanged = false;
  }

  async function load() {
    const state = await api('state', revision ? { headers: { 'If-None-Match': `"${revision}"` } } : {});
    apply(state);
    versionChanged ||= Boolean(state);
  }

  async function save() {
    clearTimeout(retry);
    retry = undefined;
    if (wanted.size) indicate('Salvando…');
    try {
      await load();
      for (const [id, edit] of wanted) {
        if (edit.conflict) continue;
        const current = confirmed.find(task => task.id === id);
        if (!same(current, edit.before)) {
          if (same(current, edit.next)) wanted.delete(id);
          else edit.conflict = true;
          continue;
        }
        const headers = { 'If-Match': `"${revision}"`, 'Content-Type': 'application/json' };
        const method = edit.next ? 'PUT' : 'DELETE';
        const body = edit.next ? JSON.stringify({ task: edit.next }) : undefined;
        const sent = edit.next;
        edit.sending = true;
        try {
          const updated = await api('tasks/' + id, { method, headers, body });
          apply(updated);
          versionChanged = true;
          const latest = wanted.get(id);
          if (latest === edit || same(latest?.next, sent)) wanted.delete(id);
          else if (latest) latest.before = clone(confirmed.find(task => task.id === id));
        } catch (error) {
          if (error.status === 409) {
            const previous = revision;
            await load();
            if (previous === revision) {
              const latest = wanted.get(id);
              if (latest) latest.conflict = true;
            } else {
              retry = setTimeout(refresh, 300);
              break;
            }
          } else if ([400, 404, 413, 422].includes(error.status)) {
            const latest = wanted.get(id);
            if (latest) Object.assign(latest, { conflict: true, error: error.message });
          } else throw error;
        } finally {
          edit.sending = false;
        }
      }
      if (versionChanged && !paused()) draw();
      const conflicts = [...wanted.values()].filter(edit => edit.conflict);
      if (conflicts.length) indicate(`Conflito em ${conflicts.length} tarefa(s). Compare as versões em Sincronização.`);
      else if (wanted.size) indicate('Alterações pendentes…');
      else indicate('Sincronizado');
    } catch (error) {
      indicate(error instanceof TypeError ? 'Sem conexão. Tentando novamente…' : error.message);
      if (wanted.size) retry = setTimeout(refresh, 8000);
    }
  }

  function refresh() {
    if (!working) working = save().finally(() => {
      working = undefined;
      if (!retry && [...wanted.values()].some(edit => !edit.conflict)) retry = setTimeout(refresh, 350);
    });
    return working;
  }

  function change(rows) {
    const current = byId(rendered);
    const next = byId(rows);
    for (const id of new Set([...current.keys(), ...next.keys(), ...wanted.keys()])) {
      const previous = wanted.get(id);
      const local = next.get(id);
      if (same(current.get(id), local)) continue;
      const before = previous ? previous.before : current.get(id);
      if (same(before, local) && !previous?.sending) wanted.delete(id);
      else wanted.set(id, { before: clone(before), next: clone(local), conflict: Boolean(previous?.conflict) });
    }
    rendered = structuredClone(rows);
    if (wanted.size) {
      indicate('Alterações pendentes…');
      clearTimeout(retry);
      retry = setTimeout(refresh, 350);
    }
    return true;
  }

  async function mutate(path, data) {
    await refresh();
    if (wanted.size) throw new Error('Resolva as alterações pendentes primeiro.');
    apply(await api(path, {
      method: 'POST', headers: { 'Content-Type': 'application/json', 'If-Match': `"${revision}"` },
      body: JSON.stringify(data),
    }));
    draw();
    indicate('Sincronizado');
  }

  function resolve(id, keepLocal) {
    const edit = wanted.get(id);
    if (!edit?.conflict) return;
    if (keepLocal) {
      edit.before = clone(confirmed.find(task => task.id === id));
      edit.conflict = false;
    } else wanted.delete(id);
    draw();
    refresh();
  }

  function start() {
    addEventListener('online', refresh);
    addEventListener('beforeunload', event => {
      if (wanted.size) {
        event.preventDefault();
        event.returnValue = '';
      }
    });
    document.addEventListener('visibilitychange', () => {
      if (!document.hidden && !paused()) refresh();
    });
    setInterval(() => {
      if (!document.hidden && !paused() && !retry) refresh();
    }, 12000);
  }

  return {
    api, change, mutate, refresh, start, resolve,
    async open() {
      for (;;) {
        try {
          const [original, state] = await Promise.all([api('history/1'), api('state')]);
          indicate('Sincronizado');
          return { original, state };
        } catch (error) {
          indicate(error instanceof TypeError ? 'Sem conexão. Tentando novamente…' : error.message);
          await new Promise(done => setTimeout(done, 4000));
        }
      }
    },
    setInitial: state => { apply(state); rendered = structuredClone(state.tasks); },
    conflicts: () => [...wanted].filter(([, change]) => change.conflict).map(([id, change]) => ({
      id, local: change.next, server: confirmed.find(task => task.id === id) ?? null, error: change.error,
    })),
    pending: () => wanted.size,
  };
}
