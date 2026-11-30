export function mountCatalogControls(sync, show) {
  const button = document.getElementById('storageState');
  const menu = document.getElementById('menu');
  const dialog = document.createElement('dialog');
  dialog.setAttribute('aria-label', 'Sincronização da Central');
  document.body.append(dialog);

  const node = (tag, text) => {
    const element = document.createElement(tag);
    if (text) element.textContent = text;
    return element;
  };

  function action(label, work) {
    const element = node('button', label);
    element.type = 'button';
    element.onclick = async () => {
      element.disabled = true;
      try { await work(); }
      catch (error) { show(error.message); }
      finally { element.disabled = false; }
    };
    return element;
  }

  const title = node('h2', 'Sincronização');
  const actions = node('div');
  actions.className = 'central-sync-actions';
  const details = node('div');
  const content = node('div');
  content.className = 'central-sync-content';
  content.append(title, actions, details);
  dialog.append(content);

  function compare() {
    details.replaceChildren();
    for (const { id, local, server, error } of sync.conflicts()) {
      const item = node('section');
      const localBox = node('details');
      localBox.append(node('summary', 'Sua edição'), node('pre', JSON.stringify(local, null, 2)));
      const remoteBox = node('details');
      remoteBox.append(node('summary', 'Versão sincronizada'), node('pre', JSON.stringify(server, null, 2)));
      item.append(node('h3', `Tarefa #${id}`), localBox, remoteBox);
      if (error) item.append(node('p', error));
      item.append(
        action('Usar minha edição', () => { sync.resolve(id, true); compare(); }),
        action('Usar a versão sincronizada', () => { sync.resolve(id, false); compare(); }),
      );
      details.append(item);
    }
  }

  async function history(before) {
    const { revisions } = await sync.api('history' + (before ? '?before=' + before : ''));
    details.replaceChildren(node('h3', 'Histórico'));
    for (const row of revisions) {
      const line = node('div');
      const link = node('a', `Revisão ${row.revision} · ${new Date(row.updated_at).toLocaleString('pt-BR')}`);
      link.href = '/api/history/' + row.revision;
      link.download = `PGS-Central-r${row.revision}.json`;
      line.append(link, action('Recuperar', async () => {
        if (confirm(`Recuperar os registros da revisão ${row.revision}? Uma nova revisão será criada.`)) {
          await sync.mutate('restore', { revision: row.revision });
          dialog.close();
          show('Revisão recuperada.');
        }
      }));
      details.append(line);
    }
    if (revisions.length === 50) details.append(action('Revisões anteriores', () => history(revisions.at(-1).revision)));
  }

  async function invite() {
    const { code, expiresIn } = await sync.api('invites', { method: 'POST' });
    const field = node('input');
    field.type = 'url';
    field.readOnly = true;
    field.value = location.origin + '/parear#' + code;
    field.setAttribute('aria-label', 'Link de convite');
    details.replaceChildren(node('p', 'Convite de uso único · válido por 10 minutos'), field,
      action('Copiar link', async () => { await navigator.clipboard.writeText(field.value); show('Convite copiado.'); }));
    field.select();
    setTimeout(() => { if (field.isConnected) details.replaceChildren(node('p', 'Convite expirado.')); }, expiresIn * 1000);
  }

  actions.append(action('Histórico', () => history()), action('Conectar outro dispositivo', invite),
    action('Sair', async () => {
      if (sync.pending()) throw new Error('Resolva as alterações pendentes antes de sair.');
      const response = await fetch('/api/logout', { method: 'POST' });
      if (!response.ok) throw new Error('Falha ao encerrar a sessão.');
      location.replace('/');
    }),
    action('Fechar', () => dialog.close()));

  button.onclick = () => {
    menu.open = false;
    compare();
    dialog.showModal();
  };
  document.getElementById('reset').textContent = 'Histórico e recuperação';
  document.getElementById('reset').onclick = () => {
    button.click();
    history().catch(error => show(error.message));
  };
  document.getElementById('backup').onclick = () => {
    location.assign('/api/export');
    menu.open = false;
  };
  const input = document.getElementById('importFile');
  document.getElementById('importBtn').onclick = () => input.click();
  input.onchange = async () => {
    try {
      const file = input.files[0];
      if (!file) return;
      if (file.size > 3_000_000) throw new Error('Arquivo muito grande.');
      const backup = JSON.parse(await file.text());
      if (backup.schema !== 1 || !Array.isArray(backup.tasks)) throw new Error('Formato de backup inválido.');
      if (confirm(`Importar ${backup.tasks.length} tarefas na Central? Os registros serão atualizados pelo ID.`)) {
        await sync.mutate('import', { tasks: backup.tasks });
        show('Backup importado.');
      }
    } catch (error) {
      show(error.message);
    } finally {
      input.value = '';
      menu.open = false;
    }
  };
}
