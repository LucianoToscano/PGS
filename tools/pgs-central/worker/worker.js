import { landing, script, style } from './portal.js';
import { catalog } from './catalog.js';
import { chatMcp, isChatMcpRoute } from './chat-mcp.js';

const sessionCookie = '__Host-pgs-session';
const centralOrigin = 'https://pgs-central.lucianotoscano.workers.dev';
const tokenPattern = /^[0-9a-f]{64}$/;
const maxBytes = 1_800_000;
const maxTasks = 5000;
const statuses = new Set(['pending', 'review', 'research', 'progress', 'partial', 'blocked', 'ready', 'done']);
const priorities = new Set(['P0', 'P0.5', 'P1', 'P2', 'P3', 'P4']);
const categories = new Set(['Batalhas e Max', 'Captura e VGP+', 'Desempenho e bateria', 'Engenharia e QA',
  'Estatísticas e diagnóstico', 'Eventos e pesquisas', 'Exportação, API e dados', 'Interface e privacidade',
  'Inventário, IV e TM', 'Joystick, mapa e rotas', 'Pesquisa e projetos offline', 'Presentes, Buddy e ovos', 'Scanners, Radar e Feeds']);
const origins = new Set(['PGS / manual', 'PGRazor / comunidade', 'PGBR']);
const kinds = new Set(['Correção', 'Funcionalidade', 'Melhoria', 'Pesquisa']);
const stages = { pending: 'todo', review: 'todo', research: 'todo', progress: 'doing', partial: 'doing', blocked: 'doing', ready: 'ready', done: 'done' };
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
  'X-Robots-Tag': 'noindex, nofollow',
  'Content-Security-Policy': "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data:; connect-src 'self'; worker-src 'self'; manifest-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'",
};
const api = (status, data, headers) => reply(status, data === null ? null : JSON.stringify(data), 'application/json; charset=utf-8', headers);
const sqlState = "SELECT revision, tasks, updated_at, CAST((SELECT value FROM central_config WHERE key = 'high_id') AS INTEGER) AS high_id FROM central_state WHERE id = 1";
const pwaScript = `self.addEventListener('install', event => event.waitUntil(self.skipWaiting()));
self.addEventListener('activate', event => event.waitUntil(self.clients.claim()));
self.addEventListener('fetch', event => {
  if (event.request.mode !== 'navigate' || new URL(event.request.url).origin !== self.location.origin) return;
  event.respondWith(fetch(event.request).catch(() => new Response('Central PGS · Sem conexão. Reconecte para abrir o catálogo.', {
    status: 503, headers: { 'Content-Type': 'text/plain; charset=utf-8', 'Cache-Control': 'no-store' },
  })));
});`;

function reply(status, body, type, headers = {}) {
  return new Response(body, { status, headers: { ...security, 'Content-Type': type, ...headers } });
}

function fail(status, message, details) {
  throw Object.assign(new Error(message), { status, details });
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
  if (!categories.has(task.category) || !origins.has(task.origin) || !kinds.has(task.kind)) fail(422, `Categoria, origem ou tipo inválido no item ${task.id}.`);
  if (task.progress != null && (!Number.isInteger(task.progress) || task.progress < 0 || task.progress > 99)) fail(422, `Progresso inválido no item ${task.id}.`);
  for (const [key, limit] of Object.entries({ maturity: 2000, source: 4096, evidence: 4096, validation: 12000, notes: 50000, owner: 250, updated: 80, reviewed: 80, verifiedAt: 80, verifiedBy: 250, auditKey: 300, auditSources: 12000, auditDecision: 12000, auditTests: 12000, auditConfirmed: 3, previousStatus: 30, previousMaturity: 2000 })) {
    if (task[key] !== undefined && (typeof task[key] !== 'string' || task[key].length > limit)) fail(422, `Campo ${key} inválido no item ${task.id}.`);
  }
  for (const key of ['source', 'evidence']) {
    if (!task[key]) continue;
    let url;
    try { url = new URL(task[key]); } catch { fail(422, `Endereço inválido no item ${task.id}.`); }
    if (url.protocol !== 'https:' || url.username || url.password) fail(422, `Endereço inválido no item ${task.id}.`);
  }
  if (task.related != null && (!Array.isArray(task.related) || task.related.some(id => !Number.isSafeInteger(id) || id < 1))) fail(422, `Relacionamento inválido no item ${task.id}.`);
  if (task.stageMemory != null && (Array.isArray(task.stageMemory) || typeof task.stageMemory !== 'object' ||
    Object.entries(task.stageMemory).some(([stage, status]) => !statuses.has(status) || stages[status] !== stage))) fail(422, `Estado técnico inválido no item ${task.id}.`);
  return task;
}

function normalizeEvidence(task) {
  if (task?.evidence && typeof task.evidence === 'object') {
    return { ...task, evidence: task.evidence.implementation, validation: task.validation ?? task.evidence.validation };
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

function requireEvidence(next, before) {
  if (next.status !== 'done' || JSON.stringify(next) === JSON.stringify(before)) return;
  let url;
  try {
    url = new URL(next.evidence);
  } catch {
    fail(422, 'Informe a comprovação da integração no PGS.');
  }
  if (url.origin !== 'https://github.com' || !/^\/LucianoToscano\/PGS\/(?:commit\/[\da-f]+|pull\/\d+|releases\/tag\/[^/]+)\/?$/i.test(url.pathname)) {
    fail(422, 'Informe o link HTTPS de um PR, commit ou release do PGS.');
  }
  if (!/https:\/\/[^\s]+/i.test(next.auditSources ?? '') || !next.auditDecision?.trim() || !next.auditTests?.trim() || next.auditConfirmed !== 'yes') {
    fail(422, 'Para concluir, registre as fontes comparadas, a decisão técnica, os testes e a confirmação da auditoria.');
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
  const tasks = JSON.parse(row.tasks);
  return { revision: row.revision, updatedAt: row.updated_at, highId: row.high_id ?? highestId(tasks), tasks };
}

const highestId = tasks => tasks.reduce((max, task) => Math.max(max, task.id), 0);

async function save(db, old, tasks) {
  const json = serialize(tasks);
  if (json === old.tasks) return old;
  const at = isoNow();
  const highId = Math.max(old.high_id ?? highestId(JSON.parse(old.tasks)), highestId(tasks));
  const [changed] = await db.batch([
    db.prepare('UPDATE central_state SET revision = revision + 1, tasks = ?, updated_at = ? WHERE id = 1 AND revision = ? RETURNING revision').bind(json, at, old.revision),
    db.prepare("INSERT INTO central_config(key,value) SELECT 'high_id', ? WHERE changes() = 1 ON CONFLICT(key) DO UPDATE SET value = excluded.value").bind(String(highId)),
  ]);
  const row = changed.results[0];
  if (!row) fail(409, 'Outra sessão alterou o catálogo. Carregue a versão mais recente.');
  return { revision: row.revision, tasks: json, updated_at: at, high_id: highId };
}

async function seed(request, db, actor) {
  if (actor.role !== 'agent') fail(403, 'A carga inicial exige autorização de administração.');
  if (request.headers.get('If-None-Match') !== '*') fail(428, 'Informe If-None-Match: * para a primeira carga.');
  const data = await readJson(request);
  const counts = { 'PGS_Central_V31.html': 380, 'PGS_Central_V33.html': 471 };
  if (!Object.hasOwn(counts, data.source) || !Array.isArray(data.tasks) || data.tasks.length !== counts[data.source] ||
    typeof data.sourceSha256 !== 'string' || !tokenPattern.test(data.sourceSha256)) fail(422, 'A carga inicial exige todos os registros e a identificação da edição oficial.');
  const json = serialize(data.tasks);
  const [insert] = await db.batch([
    db.prepare('INSERT OR IGNORE INTO central_state (id, revision, tasks, updated_at) VALUES (1, 1, ?, ?) RETURNING id').bind(json, isoNow()),
    db.prepare("INSERT OR IGNORE INTO central_config (key,value) SELECT 'official_source_sha256', ? WHERE changes() = 1").bind(data.sourceSha256),
  ]);
  if (insert.results[0]?.id !== 1) fail(409, 'O catálogo já possui uma carga inicial.');
  return api(201, { revision: 1, total: data.tasks.length, sha256: await digest(json) }, { ETag: etag(1) });
}

async function protectDeletion(db, ids) {
  if (!ids.length) return;
  const original = await getBaseline(db);
  const reserved = new Set(ids);
  if (JSON.parse(original.tasks).some(task => reserved.has(task.id))) fail(422, 'Use Concluídas para arquivar um registro original.');
}

const getBaseline = db => db.prepare("SELECT revision, tasks, updated_at FROM central_history WHERE revision = COALESCE((SELECT CAST(value AS INTEGER) FROM central_config WHERE key = 'catalog_baseline_revision'), 1)").first();

async function patchState(request, db, row) {
  const { revision, changes } = await readJson(request);
  if (!Number.isSafeInteger(revision) || revision < 1 || revision > row.revision || !Array.isArray(changes) || changes.length > maxTasks) fail(422, 'Alterações inválidas.');
  const ids = new Set();
  for (const change of changes) {
    if (!change || !Number.isSafeInteger(change.id) || change.id < 1 || change.id > 999999 || ids.has(change.id) ||
      (change.before !== null && change.before?.id !== change.id) || (change.after !== null && change.after?.id !== change.id)) fail(422, 'Alteração de tarefa inválida.');
    ids.add(change.id);
  }
  await protectDeletion(db, changes.filter(change => change.after === null).map(change => change.id));
  const tasks = new Map(JSON.parse(row.tasks).map(task => [task.id, task]));
  const conflicts = [];
  for (const { id, before, after: rawAfter } of changes) {
    const after = normalizeEvidence(rawAfter);
    const existing = tasks.get(id) ?? null;
    if (JSON.stringify(existing) === JSON.stringify(after)) continue;
    if (JSON.stringify(existing) !== JSON.stringify(before)) {
      conflicts.push(id);
      continue;
    }
    if (after === null) tasks.delete(id);
    else {
      validateTask(after);
      requireEvidence(after, existing);
      tasks.set(id, after);
    }
  }
  if (conflicts.length) fail(409, 'Outra sessão alterou as mesmas tarefas.', { ids: conflicts });
  return save(db, row, [...tasks.values()]);
}

async function catalogue(request, db, actor, path) {
  const method = request.method;
  if (path === '/api/sources' && method === 'GET') return api(200, { repositories: repositorySources });
  if (path === '/api/seed' && method === 'POST') return seed(request, db, actor);
  if (path === '/api/baseline' && method === 'GET') {
    const baseline = await getBaseline(db);
    if (!baseline) fail(503, 'Aguardando a carga inicial do catálogo.');
    return api(200, { schema: 1, catalogRevision: catalog?.edition ?? 31, ...stateResponse(baseline) });
  }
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
    const baseline = await getBaseline(db);
    const catalogRevision = historical.revision < baseline.revision ? 31 : catalog?.edition ?? 31;
    return api(200, { schema: 1, catalogRevision, canonicalIds: true, ...stateResponse(historical) });
  }
  const overview = method === 'GET' && path === '/api/state';
  if (overview && request.headers.has('If-None-Match')) {
    const head = await db.prepare('SELECT revision FROM central_state WHERE id = 1').first();
    if (head && request.headers.get('If-None-Match') === etag(head.revision)) return api(304, null, { ETag: etag(head.revision) });
  }
  const row = await db.prepare(sqlState).first();
  if (!row) fail(503, 'Aguardando a importação da Central PGS.');
  if (method === 'PATCH' && path === '/api/state') {
    const updated = await patchState(request, db, row);
    return api(200, stateResponse(updated), { ETag: etag(updated.revision) });
  }
  if (method === 'GET' && (overview || path === '/api/export')) {
    const headers = overview ? { ETag: etag(row.revision) } : {
      'Content-Disposition': `attachment; filename="PGS-Central-r${row.revision}.json"`,
    };
    return api(200, { schema: 1, catalogRevision: catalog?.edition ?? 31, canonicalIds: true, ...stateResponse(row) }, headers);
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
      await protectDeletion(db, [id]);
      tasks.splice(index, 1);
    } else {
      const { task } = await readJson(request);
      if (task?.id !== id) fail(422, 'ID incompatível com o endereço.');
      const before = tasks[index];
      const next = validateTask(normalizeEvidence({ ...before, ...task }));
      requireEvidence(next, before);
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
    if (Array.isArray(incoming)) incoming = incoming.map(normalizeEvidence);
    serialize(incoming);
    for (const task of incoming) {
      const before = tasks.get(task.id);
      const next = path === '/api/restore' ? task : { ...before, ...task };
      requireEvidence(next, before);
      tasks.set(task.id, next);
    }
    const updated = await save(db, row, [...tasks.values()]);
    return api(200, stateResponse(updated), { ETag: etag(updated.revision) });
  }
  fail(404, 'Endereço inexistente.');
}

let lastAppRelease;
let releaseCheckedAt = 0;
async function appRelease() {
  if (Date.now() - releaseCheckedAt < 300_000) return lastAppRelease ?? { version: '0.0.6' };
  releaseCheckedAt = Date.now();
  try {
    const response = await fetch('https://api.github.com/repos/LucianoToscano/PGS/releases/latest', {
      headers: { Accept: 'application/vnd.github+json', 'User-Agent': 'Central-PGS' },
      cf: { cacheEverything: true, cacheTtl: 300, cacheTtlByStatus: { '400-599': 0 } },
      signal: AbortSignal.timeout(4000),
    });
    if (response.ok) {
      const result = await response.json();
      const version = /^v?(\d+\.\d+\.\d+)$/.exec(result.tag_name)?.[1];
      if (version && !result.prerelease && !result.draft) lastAppRelease = { version };
    }
  } catch {}
  return lastAppRelease ?? { version: '0.0.6' };
}

export default {
  async fetch(request, env) {
    try {
      const url = new URL(request.url);
      const { pathname: path, origin } = url;
      if (origin !== (env.ORIGIN ?? centralOrigin)) return api(404, { error: 'Endereço inexistente.' });
      if (request.method === 'GET' && path === '/api/version') return api(200, await appRelease());
      if (isChatMcpRoute(path)) return await chatMcp(request, url, env, authenticate, catalogue, readJson);
      if (request.method === 'GET' && catalog?.icons) {
        if (path === '/sw.js') return reply(200, pwaScript, 'text/javascript; charset=utf-8');
        if (path === '/manifest.webmanifest') return reply(200, JSON.stringify({
          id: '/', name: 'Central PGS', short_name: 'Central PGS', lang: 'pt-BR',
          start_url: '/', scope: '/', display: 'standalone', background_color: '#f1f4f1', theme_color: '#eef2ee',
          icons: [192, 512].map(size => ({ src: `/icon-${size}.png`, sizes: `${size}x${size}`, type: 'image/png', purpose: 'any' })),
        }), 'application/manifest+json; charset=utf-8');
        const icon = /^\/icon-(192|512)\.png$/.exec(path);
        if (icon) return reply(200, Uint8Array.from(atob(catalog.icons[icon[1]]), x => x.charCodeAt(0)), 'image/png');
      }
      if (request.method === 'GET' && path === '/portal.js') return reply(200, script, 'text/javascript; charset=utf-8');
      if (request.method === 'GET' && path === '/portal.css') return reply(200, style, 'text/css; charset=utf-8');
      if (request.method === 'GET' && path === '/health') return api(200, { service: 'pgs-central' });
      if (request.method === 'GET' && (path === '/' || path === '/parear')) {
        const actor = await authenticate(request, env.DB);
        if (path === '/' && catalog) {
          const head = await env.DB.prepare('SELECT revision FROM central_state WHERE id = 1').first();
          if (head) return reply(200, catalog.html, 'text/html; charset=utf-8');
        }
        return reply(200, landing(Boolean(actor) && path !== '/parear'), 'text/html; charset=utf-8');
      }
      if (request.method === 'GET' && path.startsWith('/central/')) {
        if (!catalog) fail(404, 'Endereço inexistente.');
        if (path === '/central/catalog.css') return reply(200, catalog.css, 'text/css; charset=utf-8');
        if (path === '/central/catalog.js') return reply(200, catalog.js, 'text/javascript; charset=utf-8');
        fail(404, 'Endereço inexistente.');
      }
      const browserWrite = request.method !== 'GET' && (!request.headers.has('Authorization') || path === '/api/pair');
      if (browserWrite && request.headers.get('Origin') !== origin) fail(403, 'Origem não autorizada.');
      if (request.method === 'POST' && path === '/api/pair') return await pair(request, env.DB);
      if (!path.startsWith('/api/')) fail(404, 'Endereço inexistente.');
      const actor = await authenticate(request, env.DB);
      if (!actor && catalog && !request.headers.has('Authorization')) {
        if (request.method === 'GET' && path === '/api/session') return api(200, { role: 'viewer' });
        if (request.method === 'GET' && path === '/api/state') return await catalogue(request, env.DB, { role: 'viewer' }, path);
      }
      if (!actor) fail(401, 'Sessão necessária.');
      if (path === '/api/session' && request.method === 'GET') return api(200, { role: actor.role });
      if (path === '/api/invites' && request.method === 'POST') {
        if (actor.role !== 'browser') fail(403, 'Use uma sessão do navegador.');
        return await createInvite(env.DB);
      }
      if (path === '/api/chat/revoke' && request.method === 'POST') {
        if (actor.role !== 'browser') fail(403, 'Use uma sessão do navegador.');
        await env.DB.prepare("INSERT INTO central_config (key,value) VALUES ('chat_grant_generation','1') ON CONFLICT(key) DO UPDATE SET value = CAST(CAST(value AS INTEGER) + 1 AS TEXT)").run();
        return api(204, null);
      }
      if (path === '/api/logout' && request.method === 'POST') {
        if (actor.role !== 'browser') fail(403, 'Use uma sessão do navegador.');
        await env.DB.prepare('DELETE FROM central_sessions WHERE token_hash = ?').bind(actor.hash).run();
        return api(204, null, { 'Set-Cookie': cookie('', 0) });
      }
      return await catalogue(request, env.DB, actor, path);
    } catch (err) {
      return err.status ? api(err.status, { error: err.message, ...err.details }) : api(500, { error: 'Central temporariamente indisponível.' });
    }
  },
};
