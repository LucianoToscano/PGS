let syncTimer;
let syncing = false;
let conflicted = false;
const inEditor = () => $('editor').open || $('statusDialog').open || Boolean(gesture);

function rebaseDraft(local, previous, latest) {
  const edits = differences(strictRows(previous), local);
  const rows = new Map(latest.map(row => [row.id, row]));
  const added = edits.filter(edit => !edit.before && edit.after).map(edit => edit.after);
  const remap = v31Remap(added, [], highId);
  for (const { id, before, after } of edits) {
    const current = rows.get(id);
    if (!before && after) {
      const next = renameV31Row(after, remap, false);
      if (rows.has(next.id)) throw Error('ID em conflito com a Central.');
      rows.set(next.id, next);
    } else if (!after) {
      if (!current) continue;
      if (!same(current, before)) throw Error('Exclusão em conflito com a Central.');
      rows.delete(id);
    } else {
      if (!current) throw Error('A tarefa do rascunho saiu do catálogo.');
      const updated = { ...current };
      const proposed = renameV31Row(after, remap, false);
      for (const key of new Set([...Object.keys(before), ...Object.keys(after)])) {
        if (same(before[key], after[key])) continue;
        if (key === 'status' && current.previousStatus === 'done' && after.status === 'done') continue;
        if (!same(current[key], before[key]) && !same(current[key], proposed[key])) throw Error('A edição do rascunho está em conflito.');
        if (Object.hasOwn(proposed, key)) updated[key] = proposed[key];
        else delete updated[key];
      }
      rows.set(id, enforceCompletion(updated));
    }
  }
  return strictRows([...rows.values()]);
}

function remapOfflineBackup(input, revision, canonicalIds, high) {
  if (![32, 33, 34].includes(revision) || !Array.isArray(input)) return input;
  const remap = new Map(revision === 34 && !canonicalIds ? [[472,481],[473,482]] : revision === 33 && canonicalIds && !input.some(row => row?.id === 381) ? [[472,381]] : []);
  let next = Math.max(highId, Number.isSafeInteger(high) ? high : 0, ...input.map(row => Number.isSafeInteger(row?.id) ? row.id : 0)) + 1;
  for (const occupied of new Set(remap.values())) {
    if (!remap.has(occupied) && input.some(row => row?.id === occupied)) {
      if (next > 999999) throw Error('Limite de IDs atingido na importação.');
      remap.set(occupied, next++);
    }
  }
  return input.map(row => renameV31Row(row, remap, false));
}

async function remoteJson(path, opts = {}) {
  const response = await fetch(path, { ...opts, cache: 'no-store', headers: {
    'Content-Type': 'application/json', ...opts.headers,
  } });
  if (response.status === 204 || response.status === 304) return null;
  const data = await response.json();
  if (!response.ok) throw Object.assign(new Error(data.error), { status: response.status, ids: data.ids });
  return data;
}

function scheduleSync() {
  if (conflicted || storageBlocked) return;
  clearTimeout(syncTimer);
  syncTimer = setTimeout(syncNow, 350);
}

function acceptRemote(state, pending = null) {
  baseRemote = strictRows(state.tasks);
  tasks = pending ?? clone(baseRemote);
  remoteRevision = state.revision;
  highId = Math.max(state.highId ?? 0, highId, ...tasks.map(row => row.id));
  lastSnapshot = clone(tasks);
  if (canEdit) persist({ record: false, sync: false });
  conflicted = false;
  $('resolveSync').hidden = true;
  markStorage(pending ? 'Sincronização pendente' : canEdit ? 'Sincronizado' : 'Consulta livre');
  render();
}

async function syncNow() {
  if (syncing || conflicted || storageBlocked || inEditor()) return;
  syncing = true;
  try {
    const changes = differences(baseRemote, tasks);
    if (!canEdit || !changes.length) {
      const state = await remoteJson('/api/state', { headers: { 'If-None-Match': `"${remoteRevision}"` } });
      if (state && !inEditor() && !differences(baseRemote, tasks).length) acceptRemote(state);
      else if (!differences(baseRemote, tasks).length) markStorage(canEdit ? 'Sincronizado' : 'Consulta livre');
      return;
    }
    markStorage('Sincronizando…');
    const sent = clone(tasks);
    const state = await remoteJson('/api/state', {
      method: 'PATCH', body: JSON.stringify({ revision: remoteRevision, changes }),
    });
    const remaining = differences(sent, tasks);
    if (!remaining.length) {
      acceptRemote(state);
      return;
    }
    const overlay = new Map(state.tasks.map(task => [task.id, task]));
    if (remaining.some(edit => !same(overlay.get(edit.id) ?? null, edit.before))) {
      conflicted = true;
      $('resolveSync').hidden = false;
      markStorage('Conflito · cópia local preservada');
      return;
    }
    for (const edit of remaining) {
      if (edit.after) overlay.set(edit.id, edit.after);
      else overlay.delete(edit.id);
    }
    acceptRemote(state, strictRows([...overlay.values()]));
    scheduleSync();
  } catch (error) {
    if (error.status === 409 && error.ids?.length) {
      conflicted = true;
      $('resolveSync').hidden = false;
      markStorage('Conflito · cópia local preservada');
      show('Outra sessão alterou as tarefas #' + error.ids.join(', #') + '. Exporte sua cópia antes de carregar a versão online.');
    } else if (error.status === 409) {
      scheduleSync();
    } else {
      markStorage(error.status === 401 ? 'Edição indisponível · alterações locais preservadas' :
        error.status && error.status < 500 ? error.message : 'Offline · alterações locais preservadas');
    }
  } finally {
    syncing = false;
  }
}

async function showTaskHistory(id) {
  const box = $('taskHistory');
  if (!box) return;
  box.hidden = false;
  const load = async before => {
    const data = await remoteJson('/api/tasks/' + id + '/history' + (before ? '?before=' + before : ''));
    if (!before) box.replaceChildren();
    for (const entry of data.changes) {
      const row = document.createElement('div');
      const date = document.createElement('small');
      const detail = document.createElement('span');
      date.textContent = 'Revisão ' + entry.revision + ' · ' + new Date(entry.updatedAt).toLocaleString('pt-BR');
      detail.textContent = entry.task ? rawStatus[entry.task.status] + ' · ' + entry.task.title : 'Excluída';
      row.append(date, detail);
      if (entry.task && !same(entry.task, lookup(id))) {
        const b = document.createElement('button');
        b.type = 'button';
        b.textContent = 'Recuperar';
        b.onclick = () => {
          if (!allowEdit() || !confirm('Recuperar esta versão da tarefa?')) return;
          autoBackup();
          const previous = enforceCompletion({ ...clone(entry.task), updated: new Date().toISOString() });
          tasks = tasks.map(task => task.id === id ? previous : task);
          persist();
          render();
          closeEditor();
          show('Versão recuperada.');
        };
        row.append(b);
      }
      box.append(row);
    }
    if (data.before) {
      const more = document.createElement('button');
      more.type = 'button';
      more.textContent = 'Versões anteriores';
      more.onclick = () => { more.remove(); load(data.before).catch(e => show(e.message)); };
      box.append(more);
    }
    if (!box.children.length) box.textContent = 'Sem histórico registrado.';
  };
  try { await load(); }
  catch { box.textContent = 'Histórico indisponível. Tente novamente quando estiver online.'; }
}

$('resolveSync').onclick = async () => {
  if (!confirm('Exportar sua cópia local e carregar a versão do servidor?')) return;
  autoBackup();
  try {
    acceptRemote(await remoteJson('/api/state'));
    show('Cópia local exportada. Versão online carregada.');
  } catch (error) { show(error.message); }
};
$('syncNow').hidden = false;
$('syncNow').onclick = () => syncNow();
$('editorAccess').hidden = canEdit;
for (const id of ['newTask', 'importBtn', 'reset', 'backup']) $(id).hidden = !canEdit;
$('logout').hidden = !canEdit;
$('logout').onclick = async () => {
  if (differences(baseRemote, tasks).length && !confirm('Sair com alterações locais pendentes?')) return;
  try {
    await remoteJson('/api/logout', { method: 'POST' });
    location.replace('/');
  } catch (error) { show(error.message); }
};
$('inviteDevice').hidden = !canEdit;
$('inviteDevice').onclick = async () => {
  try {
    const { code } = await remoteJson('/api/invites', { method: 'POST' });
    const link = location.origin + '/parear#' + code;
    try { await navigator.clipboard.writeText(link); show('Convite copiado. Válido por 10 minutos.'); }
    catch { prompt('Convite de uso único, válido por 10 minutos.', link); }
  } catch (error) { show(error.message); }
};
window.addEventListener('online', syncNow);
window.addEventListener('focus', syncNow);
window.addEventListener('beforeunload', event => {
  if (differences(baseRemote, tasks).length) {
    event.preventDefault();
    event.returnValue = '';
  }
});
setInterval(() => { if (!document.hidden) syncNow(); }, 10000);
setTimeout(syncNow, 0);
if ('serviceWorker' in navigator) navigator.serviceWorker.register('/sw.js').catch(() => {});

async function syncAppVersion() {
  try {
    const { version } = await remoteJson('/api/app-version');
    $('pgsAppVersion').textContent = version;
    document.title = 'Central PGS · ' + version;
  } catch {}
}
syncAppVersion();
window.addEventListener('focus', syncAppVersion);
setInterval(() => { if (!document.hidden) syncAppVersion(); }, 300000);
