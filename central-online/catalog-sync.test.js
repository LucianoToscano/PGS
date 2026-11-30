import assert from 'node:assert/strict';
import { test } from 'node:test';
import { connectCatalog } from './catalog-sync.js';

test('sincroniza uma edição local e preserva uma edição remota em outra tarefa', async t => {
  const original = [
    { id: 1, notes: 'Antes', progress: null },
    { id: 2, notes: 'Original' },
  ];
  const remote = { revision: 2, tasks: [original[0], { id: 2, notes: 'Editada em outra sessão' }] };
  const sent = [];
  let shown;
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path === '/api/state') return Response.json(remote);
    assert.equal(path, '/api/tasks/1');
    assert.equal(options.headers['If-Match'], '"2"');
    const task = JSON.parse(options.body).task;
    sent.push(task);
    return Response.json({ revision: 3, tasks: [task, remote.tasks[1]] });
  });
  const sync = connectCatalog({
    updateView: rows => { shown = rows; },
    indicate() {},
    paused: () => false,
  });
  const local = structuredClone(original);
  sync.setInitial({ revision: 1, tasks: local });
  local[0].progress = 37;
  sync.change(local);
  await sync.refresh();
  assert.deepEqual(sent, [{ ...original[0], progress: 37 }]);
  assert.deepEqual(shown, [{ ...original[0], progress: 37 }, remote.tasks[1]]);
  assert.equal(sync.pending(), 0);
});
