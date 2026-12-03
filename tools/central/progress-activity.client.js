const trigger = document.getElementById('overallProgress');
const dialog = document.getElementById('progressActivityDialog');
if (trigger && dialog) {
  const list = dialog.querySelector('ol');
  const status = dialog.querySelector('[role=status]');
  const previous = dialog.querySelector('[data-older]');
  const period = new Intl.DateTimeFormat('pt-BR', {
    timeZone: 'America/Fortaleza', dateStyle: 'short', timeStyle: 'short'
  });
  let cursor = null;
  let request;
  const add = (parent, tag, value) => {
    const node = document.createElement(tag);
    node.textContent = value;
    parent.append(node);
    return node;
  };
  async function load(append) {
    request?.abort();
    const pending = new AbortController();
    request = pending;
    previous.hidden = true;
    status.textContent = 'Carregando histórico…';
    try {
      const query = append && cursor ? '?before=' + encodeURIComponent(cursor) : '';
      const response = await fetch('/api/progress-activity' + query, {
        credentials: 'same-origin', signal: pending.signal
      });
      if (!response.ok) throw new Error('Histórico indisponível');
      const { groups, next } = await response.json();
      if (request !== pending || !dialog.open) return;
      if (!append) list.replaceChildren();
      for (const group of groups) {
        const entry = add(list, 'li', '');
        const date = new Date(group.at);
        const time = add(entry, 'time', Number.isFinite(date.getTime()) ? period.format(date) : 'Horário indisponível');
        if (Number.isFinite(date.getTime())) time.dateTime = date.toISOString();
        const items = add(entry, 'ul', '');
        for (const event of group.events) {
          const item = add(items, 'li', '');
          add(item, 'strong', '#' + event.id + ' · ' + event.title);
          const movement = event.from && event.from !== event.to ? event.from + ' → ' + event.to : event.to;
          add(item, 'span', movement + (event.progress == null ? '' : ' · ' + event.progress + '%'));
          add(item, 'small', event.reason);
        }
        if (group.omitted) add(entry, 'p', 'Outras tarefas no mesmo registro: ' + group.omitted + '.');
      }
      cursor = next;
      status.textContent = list.children.length ? '' : 'Nenhuma mudança de etapa ou percentual neste trecho do histórico.';
      previous.hidden = !cursor;
      previous.textContent = 'Ver alterações anteriores';
    } catch (error) {
      if (request !== pending || error.name === 'AbortError') return;
      status.textContent = 'O histórico não carregou.';
      previous.hidden = false;
      previous.textContent = 'Tentar novamente';
    }
  }
  trigger.addEventListener('click', () => {
    if (dialog.open) return;
    cursor = null;
    list.replaceChildren();
    dialog.showModal();
    load(false);
  });
  previous.addEventListener('click', () => load(Boolean(cursor)));
  dialog.addEventListener('close', () => request?.abort());
}
