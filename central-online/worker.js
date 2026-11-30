import { landing, script, style } from './portal.js';
import { catalog } from './catalog.js';
import { catalogClient, catalogControls } from './catalog-clients.js';

const sessionCookie = '__Host-pgs-session';
const centralOrigin = 'https://pgs-central.lucianotoscano.workers.dev';
const tokenPattern = /^[0-9a-f]{64}$/;
const maxBytes = 1_800_000;
const maxTasks = 5000;
const statuses = new Set(['pending', 'review', 'research', 'progress', 'partial', 'blocked', 'ready', 'done']);
const priorities = new Set(['P0', 'P0.5', 'P1', 'P2', 'P3', 'P4']);
const repositorySources = [
  'https://github.com/jpitty03/PGRazor', 'https://github.com/jpitty03/PGRazor/forks',
  'https://github.com/jpitty03/PGRazor/pulls', 'https://github.com/jpitty03/PGRazor/issues',
  'https://github.com/luisleineweber/PGRazor', 'https://github.com/DevPGSV/PGRazor',
  'https://github.com/7sarus/PGRazor', 'https://github.com/LucianoToscano/PGBR',
  'https://github.com/LucianoToscano/PGS',
];
const encoder = new TextEncoder();
const isoNow = () => new Date().toISOString();
const unixNow = () => Math.floor(Date.now() / 1000);
const token = () => hex(crypto.getRandomValues(new Uint8Array(32)));
const security = {
  'Cache-Control': 'no-store',
  'X-Content-Type-Options': 'nosniff',
  'Referrer-Policy': 'no-referrer',
  'X-Frame-Options': 'DENY',
  'Content-Security-Policy': "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data:; connect-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'",
};
const api = (status, data, headers) => reply(status, data === null ? null : JSON.stringify(data), 'application/json; charset=utf-8', headers);
const sqlState = 'SELECT revision, tasks, updated_at FROM central_state WHERE id = 1';

function reply(status, body, type, headers = {}) {
  return new Response(body, { status, headers: { ...security, 'Content-Type': type, ...headers } });
}

function fail(status, message) {
  throw Object.assign(new Error(message), { status });
}

function hex(bytes) {
  return Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('');
}

async function digest(text) {
  return hex(new Uint8Array(await crypto.subtle.digest('SHA-256', encoder.encode(text))));
}

async function readJson(request) {
  if (!request.headers.get('Content-Type')?.toLowerCase().startsWith('application/json')) fail(415, 'Envie JSON.');
  const reader = request.body?.getReader();
  if (!reader) fail(400, 'Corpo ausente.');
  const decoder = new TextDecoder('utf-8', { fatal: true });
  let size = 0;
  let text = '';
  try {
    for (;;) {
      const { value, done } = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > maxBytes) {
        await reader.cancel();
        fail(413, 'O limite do catálogo é 1,8 MB.');
      }
      text += decoder.decode(value, { stream: true });
    }
    text += decoder.decode();
    const data = JSON.parse(text);
    if (!data || Array.isArray(data) || typeof data !== 'object') fail(400, 'Envie um objeto JSON.');
    return data;
  } catch (err) {
    if (err.status) throw err;
    fail(400, 'JSON inválido.');
  } finally {
    reader.releaseLock();
  }
}

function cookie(value, seconds) {
  return `${sessionCookie}=${value}; Path=/; Max-Age=${seconds}; Secure; HttpOnly; SameSite=Strict`;
}

async function authenticate(request, db) {
  const bearer = request.headers.get('Authorization');
  if (bearer !== null) {
    const value = bearer.startsWith('Bearer ') ? bearer.slice(7) : '';
    if (!tokenPattern.test(value)) return null;
    const entry = await db.prepare('SELECT value FROM central_config WHERE key = ?')
      .bind('agent:' + await digest(value)).first();
    return Number(entry?.value) > unixNow() ? { role: 'agent' } : null;
  }
  const value = request.headers.get('Cookie')?.split(/;\s*/).find(entry => entry.startsWith(sessionCookie + '='))?.slice(sessionCookie.length + 1);
  if (!tokenPattern.test(value ?? '')) return null;
  const hash = await digest(value);
  const entry = await db.prepare('SELECT token_hash FROM central_sessions WHERE token_hash = ? AND expires_at > ?')
    .bind(hash, unixNow()).first();
  return entry ? { role: 'browser', hash } : null;
}

async function pair(request, db) {
  const { code } = await readJson(request);
  if (typeof code !== 'string' || !tokenPattern.test(code)) fail(401, 'Convite inválido, expirado ou já utilizado.');
  const key = 'pair:' + await digest(code);
  const value = token();
  const now = unixNow();
  const duration = 60 * 24 * 60 * 60;
  const [used] = await db.batch([
    db.prepare('INSERT INTO central_sessions (token_hash, expires_at) SELECT ?, ? FROM central_config WHERE key = ? AND CAST(value AS INTEGER) > ?')
      .bind(await digest(value), now + duration, key, now),
    db.prepare('DELETE FROM central_config WHERE key = ? AND CAST(value AS INTEGER) > ?').bind(key, now),
  ]);
  if (used.meta.changes !== 1) fail(401, 'Convite inválido, expirado ou já utilizado.');
  return api(200, { paired: true }, { 'Set-Cookie': cookie(value, duration) });
}

async function createInvite(db) {
  const value = token();
  const now = unixNow();
  await db.batch([
    db.prepare("DELETE FROM central_config WHERE (key GLOB 'pair:*' OR key GLOB 'agent:*') AND CAST(value AS INTEGER) <= ?").bind(now),
    db.prepare('DELETE FROM central_sessions WHERE expires_at <= ?').bind(now),
    db.prepare('INSERT INTO central_config (key, value) VALUES (?, ?)').bind('pair:' + await digest(value), String(now + 600)),
  ]);
  return api(201, { code: value, expiresIn: 600 });
}

function validateTask(task) {
  if (!task || Array.isArray(task) || typeof task !== 'object') fail(422, 'Registro inválido.');
  if (!Number.isSafeInteger(task.id) || task.id < 1 || task.id > 999999) fail(422, 'ID inválido.');
  if (typeof task.title !== 'string' || !task.title.trim() || task.title.length > 200) fail(422, 'Título inválido.');
  if (!statuses.has(task.status) || !priorities.has(task.priority)) fail(422, `Situação ou prioridade inválida no item ${task.id}.`);
  if (task.progress != null && (!Number.isFinite(task.progress) || task.progress < 0 || task.progress > 100)) fail(422, `Progresso inválido no item ${task.id}.`);
  for (const [key, limit] of Object.entries({ category: 250, origin: 250, kind: 250, maturity: 2000, source: 4096, notes: 50000, owner: 250, updated: 80, auditKey: 300 })) {
    if (task[key] !== undefined && (typeof task[key] !== 'string' || task[key].length > limit)) fail(422, `Campo ${key} inválido no item ${task.id}.`);
  }
  return task;
}

function serialize(tasks) {
  if (!Array.isArray(tasks) || tasks.length > maxTasks) fail(422, 'Lista de tarefas inválida.');
  const ids = new Set();
  const auditKeys = new Set();
  for (const task of tasks) {
    validateTask(task);
    if (ids.has(task.id)) fail(422, `ID repetido: ${task.id}.`);
    ids.add(task.id);
    if (!task.auditKey) continue;
    const key = task.auditKey.trim().toLowerCase();
    if (auditKeys.has(key)) fail(409, `Referência de auditoria repetida: ${task.auditKey}.`);
    auditKeys.add(key);
  }
  const json = JSON.stringify(tasks);
  if (encoder.encode(json).byteLength > maxBytes) fail(413, 'O limite do catálogo é 1,8 MB.');
  return json;
}

function requireEvidence(actor, next, before) {
  if (actor.role !== 'agent' || next.status !== 'done' || before?.status === 'done') return;
  const evidence = next.evidence;
  let url;
  try {
    url = new URL(evidence?.implementation);
  } catch {
    fail(422, 'Informe a implementação no PGS e a validação.');
  }
  if (url.origin !== 'https://github.com' || !/^\/LucianoToscano\/PGS\/(commit|pull)\/[\w-]+$/i.test(url.pathname) ||
      typeof evidence.validation !== 'string' || !evidence.validation.trim()) {
    fail(422, 'Informe a implementação no PGS e a validação.');
  }
}

function etag(revision) {
  return `"${revision}"`;
}

function requireRevision(request, revision) {
  if (!request.headers.has('If-Match')) fail(428, 'Informe a revisão usada para editar.');
  if (request.headers.get('If-Match') !== etag(revision)) fail(409, 'Outra sessão alterou o catálogo. Carregue a versão mais recente.');
}

function stateResponse(row) {
  return { revision: row.revision, updatedAt: row.updated_at, tasks: JSON.parse(row.tasks) };
}

async function save(db, old, tasks) {
  const json = serialize(tasks);
  if (json === old.tasks) return old;
  const row = await db.prepare('UPDATE central_state SET revision = revision + 1, tasks = ?, updated_at = ? WHERE id = 1 AND revision = ? RETURNING revision, tasks, updated_at')
    .bind(json, isoNow(), old.revision).first();
  if (!row) fail(409, 'Outra sessão alterou o catálogo. Carregue a versão mais recente.');
  return row;
}

async function seed(request, db, actor) {
  if (actor.role !== 'agent') fail(403, 'A carga inicial exige autorização de administração.');
  if (request.headers.get('If-None-Match') !== '*') fail(428, 'Informe If-None-Match: * para a primeira carga.');
  const data = await readJson(request);
  if (data.source !== 'PGS_Central_V29.html' || !Array.isArray(data.tasks) || data.tasks.length !== 380 ||
    typeof data.sourceSha256 !== 'string' || !tokenPattern.test(data.sourceSha256)) fail(422, 'A carga inicial exige os 380 registros e a identificação da V29.');
  const json = serialize(data.tasks);
  const [insert] = await db.batch([
    db.prepare('INSERT OR IGNORE INTO central_state (id, revision, tasks, updated_at) VALUES (1, 1, ?, ?)').bind(json, isoNow()),
    db.prepare("INSERT OR IGNORE INTO central_config (key,value) SELECT 'official_source_sha256', ? WHERE changes() = 1").bind(data.sourceSha256),
  ]);
  if (insert.meta.changes !== 1) fail(409, 'O catálogo já possui uma carga inicial.');
  return api(201, { revision: 1, total: data.tasks.length, sha256: await digest(json) }, { ETag: etag(1) });
}

async function catalogue(request, db, actor, path) {
  const method = request.method;
  if (path === '/api/sources' && method === 'GET') return api(200, { repositories: repositorySources });
  if (path === '/api/seed' && method === 'POST') return seed(request, db, actor);
  if (path === '/api/history' && method === 'GET') {
    const before = Number(new URL(request.url).searchParams.get('before') ?? Number.MAX_SAFE_INTEGER);
    if (!Number.isSafeInteger(before) || before < 1) fail(400, 'Revisão inválida.');
    const history = await db.prepare('SELECT revision, updated_at FROM central_history WHERE revision < ? ORDER BY revision DESC LIMIT 50').bind(before).all();
    return api(200, { revisions: history.results });
  }
  const taskHistory = /^\/api\/tasks\/([1-9][0-9]{0,5})\/history$/.exec(path);
  if (taskHistory && method === 'GET') {
    const id = Number(taskHistory[1]);
    const before = Number(new URL(request.url).searchParams.get('before') ?? Number.MAX_SAFE_INTEGER);
    if (!Number.isSafeInteger(before) || before < 1) fail(400, 'Revisão inválida.');
    const revisions = await db.prepare('SELECT revision, tasks, updated_at FROM central_history WHERE revision < ? ORDER BY revision DESC LIMIT 16').bind(before).all();
    const states = revisions.results.map(row => {
      const task = JSON.parse(row.tasks).find(item => item.id === id) ?? null;
      return { revision: row.revision, updatedAt: row.updated_at, task };
    });
    const changes = states.slice(0, 15).filter((value, index) =>
      JSON.stringify(value.task) !== JSON.stringify(states[index + 1]?.task ?? null));
    return api(200, { changes, before: states[14]?.revision ?? null });
  }
  const taskMatch = /^\/api\/tasks\/([1-9][0-9]{0,5})$/.exec(path);
  const historyMatch = /^\/api\/history\/([1-9][0-9]{0,14})$/.exec(path);
  if (historyMatch && method === 'GET') {
    const historical = await db.prepare('SELECT revision, tasks, updated_at FROM central_history WHERE revision = ?').bind(Number(historyMatch[1])).first();
    if (!historical) fail(404, 'Revisão não encontrada.');
    return api(200, { schema: 1, ...stateResponse(historical) });
  }
  const overview = method === 'GET' && path === '/api/state';
  if (overview && request.headers.has('If-None-Match')) {
    const head = await db.prepare('SELECT revision FROM central_state WHERE id = 1').first();
    if (head && request.headers.get('If-None-Match') === etag(head.revision)) return api(304, null, { ETag: etag(head.revision) });
  }
  const row = await db.prepare(sqlState).first();
  if (!row) fail(503, 'Aguardando a importação da Central PGS V29.');
  if (method === 'GET' && (overview || path === '/api/export')) {
    const headers = overview ? { ETag: etag(row.revision) } : {
      'Content-Disposition': `attachment; filename="PGS-Central-r${row.revision}.json"`,
    };
    return api(200, { schema: 1, ...stateResponse(row) }, headers);
  }
  if (taskMatch && ['GET', 'PUT', 'DELETE'].includes(method)) {
    const id = Number(taskMatch[1]);
    const tasks = JSON.parse(row.tasks);
    const index = tasks.findIndex(item => item.id === id);
    if (method === 'GET') {
      if (index < 0) fail(404, 'Tarefa não encontrada.');
      return api(200, { revision: row.revision, task: tasks[index] }, { ETag: etag(row.revision) });
    }
    requireRevision(request, row.revision);
    if (method === 'DELETE') {
      if (index < 0) fail(404, 'Tarefa não encontrada.');
      const base = await db.prepare('SELECT tasks FROM central_history WHERE revision = 1').first();
      if (JSON.parse(base.tasks).some(task => task.id === id)) fail(422, 'Use Concluídas para arquivar uma tarefa da V29.');
      tasks.splice(index, 1);
    } else {
      const { task } = await readJson(request);
      if (task?.id !== id) fail(422, 'ID incompatível com o endereço.');
      const before = tasks[index];
      const next = validateTask({ ...before, ...task });
      requireEvidence(actor, next, before);
      if (index < 0) tasks.push(next);
      else tasks[index] = next;
    }
    const updated = await save(db, row, tasks);
    return api(200, stateResponse(updated), { ETag: etag(updated.revision) });
  }
  if (method === 'POST' && (path === '/api/import' || path === '/api/restore')) {
    requireRevision(request, row.revision);
    const body = await readJson(request);
    const current = JSON.parse(row.tasks);
    const tasks = new Map(current.map(task => [task.id, task]));
    let incoming = body.tasks;
    if (path === '/api/restore') {
      if (!Number.isSafeInteger(body.revision) || body.revision < 1) fail(422, 'Revisão inválida.');
      const historical = await db.prepare('SELECT tasks FROM central_history WHERE revision = ?').bind(body.revision).first();
      if (!historical) fail(404, 'Revisão não encontrada.');
      incoming = JSON.parse(historical.tasks);
    }
    serialize(incoming);
    for (const task of incoming) {
      const before = tasks.get(task.id);
      const next = path === '/api/restore' ? task : { ...before, ...task };
      requireEvidence(actor, next, before);
      tasks.set(task.id, next);
    }
    const updated = await save(db, row, [...tasks.values()]);
    return api(200, stateResponse(updated), { ETag: etag(updated.revision) });
  }
  fail(404, 'Endereço inexistente.');
}

export default {
  async fetch(request, env) {
    try {
      const { pathname: path, origin } = new URL(request.url);
      if (origin !== (env.ORIGIN ?? centralOrigin)) return api(404, { error: 'Endereço inexistente.' });
      if (request.method === 'GET' && path === '/portal.js') return reply(200, script, 'text/javascript; charset=utf-8');
      if (request.method === 'GET' && path === '/portal.css') return reply(200, style, 'text/css; charset=utf-8');
      if (request.method === 'GET' && path === '/health') return api(200, { service: 'pgs-central' });
      if (request.method === 'GET' && (path === '/' || path === '/parear')) {
        const actor = await authenticate(request, env.DB);
        if (actor && path === '/' && catalog) {
          const head = await env.DB.prepare('SELECT revision FROM central_state WHERE id = 1').first();
          if (head) return reply(200, catalog.html, 'text/html; charset=utf-8');
        }
        return reply(200, landing(Boolean(actor) && path !== '/parear'), 'text/html; charset=utf-8');
      }
      if (request.method === 'GET' && path.startsWith('/central/')) {
        if (!catalog || !await authenticate(request, env.DB)) fail(404, 'Endereço inexistente.');
        if (path === '/central/catalog.css') return reply(200, catalog.css, 'text/css; charset=utf-8');
        const files = { '/central/catalog.js': catalog.js, '/central/sync.js': catalogClient, '/central/controls.js': catalogControls };
        if (Object.hasOwn(files, path)) return reply(200, files[path], 'text/javascript; charset=utf-8');
        fail(404, 'Endereço inexistente.');
      }
      const browserWrite = request.method !== 'GET' && (!request.headers.has('Authorization') || path === '/api/pair');
      if (browserWrite && request.headers.get('Origin') !== origin) fail(403, 'Origem não autorizada.');
      if (request.method === 'POST' && path === '/api/pair') return await pair(request, env.DB);
      if (!path.startsWith('/api/')) fail(404, 'Endereço inexistente.');
      const actor = await authenticate(request, env.DB);
      if (!actor) fail(401, 'Sessão necessária.');
      if (path === '/api/session' && request.method === 'GET') return api(200, { role: actor.role });
      if (path === '/api/invites' && request.method === 'POST') {
        if (actor.role !== 'browser') fail(403, 'Use uma sessão do navegador.');
        return await createInvite(env.DB);
      }
      if (path === '/api/logout' && request.method === 'POST') {
        if (actor.role !== 'browser') fail(403, 'Use uma sessão do navegador.');
        await env.DB.prepare('DELETE FROM central_sessions WHERE token_hash = ?').bind(actor.hash).run();
        return api(204, null, { 'Set-Cookie': cookie('', 0) });
      }
      return await catalogue(request, env.DB, actor, path);
    } catch (err) {
      return err.status ? api(err.status, { error: err.message }) : api(500, { error: 'Central temporariamente indisponível.' });
    }
  },
};
