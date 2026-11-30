let syncTimer;
let syncing = false;
let conflicted = false;
const inEditor = () => $('editor').open || $('statusDialog').open || Boolean(gesture);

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
  persist({ record: false, sync: false });
  conflicted = false;
  $('resolveSync').hidden = true;
  markStorage(pending ? 'Sincronização pendente' : 'Sincronizado');
  render();
}

async function syncNow() {
  if (syncing || conflicted || storageBlocked || inEditor()) return;
  syncing = true;
  try {
    const changes = differences(baseRemote, tasks);
    if (!changes.length) {
      const state = await remoteJson('/api/state', { headers: { 'If-None-Match': `"${remoteRevision}"` } });
      if (state && !inEditor() && !differences(baseRemote, tasks).length) acceptRemote(state);
      else if (!differences(baseRemote, tasks).length) markStorage('Sincronizado');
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
      markStorage(error.status === 401 ? 'Sessão expirada · alterações locais preservadas' :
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
          const previous = { ...clone(entry.task), updated: new Date().toISOString() };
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
$('logout').hidden = false;
$('logout').onclick = async () => {
  const pending = differences(baseRemote, tasks).length;
  if (pending && !confirm('Exportar as alterações locais pendentes e sair?')) return;
  if (pending) autoBackup();
  try {
    await remoteJson('/api/logout', { method: 'POST' });
    localStorage.removeItem(KEY2);
    location.replace('/');
  } catch (error) { show(error.message); }
};
$('inviteDevice').onclick = async () => {
  try {
    const { code } = await remoteJson('/api/invites', { method: 'POST' });
    const link = location.origin + '/parear#' + code;
    try {
      await navigator.clipboard.writeText(link);
      show('Convite copiado. Válido por 10 minutos.');
    } catch {
      prompt('Convite de uso único, válido por 10 minutos.', link);
    }
    $('menu').open = false;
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
