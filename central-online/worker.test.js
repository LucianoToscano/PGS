import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { createHash, randomBytes } from 'node:crypto';
import { test } from 'node:test';
import worker from './worker.js';

const origin = 'https://pgs-central.lucianotoscano.workers.dev';
const hash = value => createHash('sha256').update(value).digest('hex');
const random = () => randomBytes(32).toString('hex');
const future = () => String(Math.floor(Date.now() / 1000) + 600);
const schema = `
  CREATE TABLE central_config (key TEXT PRIMARY KEY, value TEXT NOT NULL);
  CREATE TABLE central_history (revision INTEGER PRIMARY KEY, tasks TEXT NOT NULL, updated_at TEXT NOT NULL);
  CREATE TABLE central_sessions (token_hash TEXT PRIMARY KEY, expires_at INTEGER NOT NULL);
  CREATE TABLE central_state (id INTEGER PRIMARY KEY CHECK(id=1), revision INTEGER NOT NULL, tasks TEXT NOT NULL, updated_at TEXT NOT NULL);
  CREATE TRIGGER central_audit AFTER UPDATE ON central_state
    BEGIN INSERT INTO central_history VALUES (NEW.revision,NEW.tasks,NEW.updated_at); END;
  CREATE TRIGGER central_audit_insert AFTER INSERT ON central_state
    BEGIN INSERT INTO central_history VALUES (NEW.revision,NEW.tasks,NEW.updated_at); END;
`;

function sqliteD1() {
  const database = new DatabaseSync(':memory:');
  database.exec(schema);
  return {
    prepare(sql) {
      return this.statement(sql, []);
    },
    statement(sql, params) {
      const query = database.prepare(sql);
      return {
        bind: (...values) => this.statement(sql, values),
        first: async () => query.get(...params) ?? null,
        all: async () => ({ results: query.all(...params) }),
        run: async () => ({ meta: { changes: query.run(...params).changes } }),
        returnsRows: /RETURNING/.test(sql),
      };
    },
    async batch(statements) {
      database.exec('BEGIN IMMEDIATE');
      try {
        const results = [];
        for (const statement of statements) results.push(await (statement.returnsRows ? statement.all() : statement.run()));
        database.exec('COMMIT');
        return results;
      } catch (error) {
        database.exec('ROLLBACK');
        throw error;
      }
    },
  };
}

async function client(db, role) {
  const value = random();
  await db.prepare('INSERT INTO central_config VALUES (?, ?)').bind(role + ':' + hash(value), future()).run();
  return value;
}

function connect(db) {
  return (path, { method = 'GET', token, cookie, body, revision, seed = false, noOrigin = false } = {}) => {
    const headers = new Headers();
    if (cookie) headers.set('Cookie', cookie);
    if (token) headers.set('Authorization', 'Bearer ' + token);
    if (!noOrigin) headers.set('Origin', origin);
    if (body !== undefined) headers.set('Content-Type', 'application/json');
    if (revision !== undefined) headers.set('If-Match', `"${revision}"`);
    if (seed) headers.set('If-None-Match', '*');
    return worker.fetch(new Request(origin + path, {
      method, headers, body: body === undefined ? undefined : JSON.stringify(body),
    }), { DB: db });
  };
}

async function expect(response, status) {
  const raw = await response.text();
  assert.equal(response.status, status, raw);
  return raw ? JSON.parse(raw) : null;
}

const tasks = Array.from({ length: 380 }, (_, index) => ({
  id: index + 1,
  title: `Registro ${index + 1}`,
  category: 'Engenharia e QA',
  origin: 'PGS / manual',
  kind: 'Melhoria',
  status: index < 1 ? 'pending' : index < 3 ? 'progress' : 'done',
  progress: index === 1 ? 23 : null,
  priority: ['P0', 'P0.5', 'P1', 'P2'][index % 4],
  source: '',
  notes: 'Referência e anotações com acentuação.',
  foreignProperty: { sourceNote: true },
}));

test('pareamento, proteção de origem, sessão independente e logout', async () => {
  const db = sqliteD1();
  const call = connect(db);
  const code = await client(db, 'pair');
  await expect(await call('/api/state'), 401);
  await expect(await call('/api/pair', { method: 'POST', body: { code }, noOrigin: true }), 403);
  const first = await call('/api/pair', { method: 'POST', body: { code } });
  await expect(first, 200);
  const firstCookie = first.headers.get('Set-Cookie');
  assert.match(firstCookie, /; Secure; HttpOnly; SameSite=Strict$/);
  const a = firstCookie.split(';')[0];
  await expect(await call('/api/pair', { method: 'POST', body: { code } }), 401);
  const invite = await expect(await call('/api/invites', { method: 'POST', cookie: a }), 201);
  const second = await call('/api/pair', { method: 'POST', body: { code: invite.code } });
  await expect(second, 200);
  const b = second.headers.get('Set-Cookie').split(';')[0];
  await expect(await call('/api/session', { cookie: b }), 200);
  await expect(await call('/api/logout', { method: 'POST', cookie: a }), 204);
  await expect(await call('/api/session', { cookie: a }), 401);
  await expect(await call('/api/session', { cookie: b }), 200);
});

test('380 registros, versões, conflito, progresso, histórico, exportação e recuperação', async () => {
  const db = sqliteD1();
  const call = connect(db);
  const agent = await client(db, 'agent');
  const browserInvite = await client(db, 'pair');
  const signIn = await call('/api/pair', { method: 'POST', body: { code: browserInvite } });
  const cookie = signIn.headers.get('Set-Cookie').split(';')[0];
  const seed = { source: 'PGS_Central_V31.html', sourceSha256: hash('fixture'), tasks };
  const seeded = await expect(await call('/api/seed', { method: 'POST', token: agent, seed: true, body: seed }), 201);
  assert.equal(seeded.total, 380);
  assert.equal((await db.prepare("SELECT value FROM central_config WHERE key = 'official_source_sha256'").first()).value, hash('fixture'));
  const repeated = { ...seed, sourceSha256: hash('another') };
  await expect(await call('/api/seed', { method: 'POST', token: agent, seed: true, body: repeated }), 409);
  const baseline = await expect(await call('/api/state', { cookie }), 200);
  assert.deepEqual(baseline.tasks, tasks);
  const changes = { method: 'PUT', revision: 1, body: { task: { id: 2, progress: 58 } } };
  const edits = await Promise.all([call('/api/tasks/2', { ...changes, cookie }), call('/api/tasks/2', { ...changes, token: agent })]);
  assert.deepEqual(edits.map(x => x.status).sort(), [200, 409]);
  const saved = await expect(await call('/api/tasks/2', { cookie }), 200);
  assert.equal(saved.revision, 2);
  assert.equal(saved.task.progress, 58);
  assert.deepEqual(saved.task.foreignProperty, { sourceNote: true });
  const done = { task: { id: 2, status: 'done' } };
  const edit = { method: 'PUT', revision: 2, token: agent };
  await expect(await call('/api/tasks/2', { ...edit, body: done }), 422);
  done.task.evidence = 'https://github.com/LucianoToscano/PGS/pull/42';
  await expect(await call('/api/tasks/2', { method: 'PUT', revision: 2, cookie, body: done }), 422);
  Object.assign(done.task, { auditSources: 'https://github.com/jpitty03/PGRazor/pull/1', auditDecision: 'Fixture de decisão', auditTests: 'Fixture de testes', auditConfirmed: 'yes' });
  await expect(await call('/api/tasks/2', { ...edit, body: done }), 200);
  await expect(await call('/api/tasks/2', { method: 'DELETE', cookie, revision: 3 }), 422);
  const history = await expect(await call('/api/tasks/2/history', { token: agent }), 200);
  assert.deepEqual(history.changes.map(x => x.revision), [3, 2, 1]);
  const backup = await expect(await call('/api/export', { cookie }), 200);
  assert.equal(backup.tasks[1].status, 'done');
  const restored = await expect(await call('/api/restore', { method: 'POST', cookie, revision: 3, body: { revision: 1 } }), 200);
  assert.equal(restored.revision, 4);
  assert.deepEqual(restored.tasks, tasks);
  const imported = await expect(await call('/api/import', { method: 'POST', cookie, revision: 4, body: { tasks: [{ ...tasks[0], notes: 'Nova nota' }] } }), 200);
  assert.equal(imported.tasks.length, 380);
  assert.equal(imported.tasks[0].notes, 'Nova nota');
  const versions = await expect(await call('/api/history', { token: agent }), 200);
  assert.deepEqual(versions.revisions.map(x => x.revision), [5, 4, 3, 2, 1]);
  const same = await worker.fetch(new Request(origin + '/api/state', { headers: { Cookie: cookie, 'If-None-Match': '"5"' } }), { DB: db });
  assert.equal(same.status, 304);
});

test('aceita edições independentes da V31 e preserva conflito, histórico e IDs', async () => {
  const db = sqliteD1();
  const call = connect(db);
  const agent = await client(db, 'agent');
  const signIn = await call('/api/pair', { method: 'POST', body: { code: await client(db, 'pair') } });
  const cookie = signIn.headers.get('Set-Cookie').split(';')[0];
  await expect(await call('/api/seed', { method: 'POST', token: agent, seed: true, body: {
    source: 'PGS_Central_V31.html', sourceSha256: hash('fixture'), tasks,
  } }), 201);
  const patch = (revision, changes) => call('/api/state', { method: 'PATCH', cookie, body: { revision, changes } });
  const first = { id: 1, before: tasks[0], after: { ...tasks[0], notes: 'Primeira sessão' } };
  const independent = { id: 2, before: tasks[1], after: { ...tasks[1], progress: 37 } };
  await expect(await patch(1, [first]), 200);
  const second = await expect(await patch(1, [independent]), 200);
  assert.equal(second.revision, 3);
  assert.equal(second.tasks[0].notes, first.after.notes);
  assert.equal(second.tasks[1].progress, 37);
  const collision = await expect(await patch(1, [{ ...first, after: { ...first.after, notes: 'Conflito' } }]), 409);
  assert.deepEqual(collision.ids, [1]);
  const retry = await expect(await patch(1, [independent]), 200);
  assert.equal(retry.revision, 3);
  const test = { ...tasks[0], title: 'Tarefa criada', id: 381 };
  await expect(await patch(3, [{ id: 381, before: null, after: test }]), 200);
  await expect(await patch(4, [{ id: 1, before: first.after, after: null }]), 422);
  const deleted = await expect(await patch(4, [{ id: 381, before: test, after: null }]), 200);
  assert.equal(deleted.highId, 381);
  assert.equal((await expect(await call('/api/state', { cookie }), 200)).highId, 381);
});

test('conector ChatGPT usa PKCE, exige sessão, edita com revisão e opera o feed autorizado', async () => {
  const db = sqliteD1();
  const call = connect(db);
  const agent = await client(db, 'agent');
  await expect(await call('/api/seed', { method:'POST', token:agent, seed:true, body:{
    source:'PGS_Central_V31.html', sourceSha256:hash('fixture'), tasks,
  } }), 201);
  const paired = await call('/api/pair', { method:'POST', body:{ code:await client(db, 'pair') } });
  const cookie = paired.headers.get('Set-Cookie').split(';')[0];
  let invoked = false;
  const env = {
    DB: db,
    HUNDO: { async fetch(url) {
      assert.match(url, /\/status\.json$/);
      return Response.json({ time:25, summary:{ online:1 }, connections:[] });
    } },
    HUNDO_PUBLISHER: { idFromName: name => name, get(name) {
      assert.equal(name,'production');
      return { async fetch(url,{method}) { assert.equal(url,'https://internal/refresh'); assert.equal(method,'POST'); invoked = true; return new Response(null,{status:204}); } };
    } },
  };
  const send = (path, init) => worker.fetch(new Request(origin + path, init), env);
  const unauth = await send('/mcp', { method:'POST' });
  assert.equal(unauth.status,401);
  assert.match(unauth.headers.get('WWW-Authenticate'), /protected-resource\/mcp/);
  const preview = await expect(await send('/mcp', { method:'POST', headers:{'Content-Type':'application/json'},
    body:JSON.stringify({jsonrpc:'2.0',id:1,method:'tools/list'}) }),200);
  assert.equal(preview.result.tools.length,5);
  for (const tool of preview.result.tools) {
    assert.deepEqual(tool.securitySchemes, [{type:'oauth2',scopes:['pgs:manage']}]);
    assert.deepEqual(tool._meta.securitySchemes, tool.securitySchemes);
  }
  const discovery = await expect(await send('/.well-known/oauth-authorization-server'), 200);
  assert.equal(discovery.issuer,origin);
  assert.equal(discovery.client_id_metadata_document_supported,true);
  const verifier = 'v'.repeat(50);
  const clientId = 'https://chatgpt.com/oauth/client.json';
  const callback = 'https://chatgpt.com/connector_platform_oauth_redirect';
  const flow = new URLSearchParams({
    client_id:clientId, redirect_uri:callback, response_type:'code', state:'flow', scope:'pgs:manage',
    code_challenge_method:'S256', code_challenge:createHash('sha256').update(verifier).digest('base64url'), resource:origin+'/mcp',
  });
  const get = await send('/oauth/authorize?' + flow);
  assert.equal(get.headers.get('Referrer-Policy'),'same-origin');
  assert.match(await get.text(), /Autorizar ChatGPT/);
  assert.equal((await send('/oauth/authorize',{ method:'POST', headers:{Cookie:cookie},body:flow })).status,403);
  const approval = await send('/oauth/authorize',{ method:'POST', headers:{ Cookie:cookie, Origin:origin },body:flow });
  assert.equal(approval.status,303);
  const returned = new URL(approval.headers.get('Location'));
  assert.equal(returned.origin + returned.pathname, callback);
  assert.equal(returned.searchParams.get('iss'),origin);
  assert.match(get.headers.get('Content-Security-Policy'), /form-action 'self' https:\/\/chatgpt\.com\/connector_platform_oauth_redirect;/);
  const exchange = (values) => send('/oauth/token',{ method:'POST',body:new URLSearchParams({client_id:clientId,resource:origin+'/mcp', ...values}) });
  const authCode = { grant_type:'authorization_code', code:returned.searchParams.get('code'), redirect_uri:callback };
  await expect(await exchange({ ...authCode, code_verifier:'x'.repeat(50) }), 400);
  const credentials = await expect(await exchange({ ...authCode, code_verifier:verifier }), 200);
  await expect(await exchange({ ...authCode, code_verifier:verifier }), 400);

  const rpc = (method,params,token=credentials.access_token) => send('/mcp',{ method:'POST',
    headers:{ Authorization:'Bearer '+token, 'Content-Type':'application/json' },
    body:JSON.stringify({ jsonrpc:'2.0',id:1,method,params }) });
  const available = await expect(await rpc('tools/list',{}),200);
  assert.equal(available.result.tools.length,5);
  const use = async (name,args,token) => (await expect(await rpc('tools/call',{name,arguments:args},token),200)).result;
  const original = (await use('ler_tarefa_pgs',{id:1})).structuredContent;
  const noEvidence = await use('editar_tarefa_pgs',{ id:1,revisao:original.revisao,alteracoes:{status:'done'} });
  assert.equal(noEvidence.isError,true);
  const updated = await use('editar_tarefa_pgs',{ id:1,revisao:original.revisao,alteracoes:{notes:'Alterada pelo conector'} });
  assert.equal(updated.structuredContent.tarefa.notes,'Alterada pelo conector');
  assert.equal((await use('editar_tarefa_pgs',{ id:1,revisao:original.revisao,alteracoes:{notes:'Revisão antiga'} })).isError,true);
  assert.equal((await use('status_feed_hundo',{})).structuredContent.time,25);
  assert.equal((await use('atualizar_feed_hundo',{})).structuredContent.solicitado,true);
  assert.equal(invoked,true);
  const refreshed = await expect(await exchange({ grant_type:'refresh_token',refresh_token:credentials.refresh_token }),200);
  await expect(await exchange({ grant_type:'refresh_token',refresh_token:credentials.refresh_token }),400);
  await expect(await rpc('tools/list',{},refreshed.access_token),200);
  const refreshRow = await db.prepare('SELECT value FROM central_config WHERE key = ?')
    .bind('mcp:refresh:' + hash(refreshed.refresh_token)).first();
  assert.equal(JSON.parse(refreshRow.value).expires, undefined);
  assert.equal((await send('/oauth/connections',{ method:'POST', headers:{ Cookie:cookie } })).status,403);
  await expect(await call('/api/logout',{ method:'POST',cookie }),204);
  assert.equal((await use('ler_tarefa_pgs',{id:1},refreshed.access_token)).structuredContent.tarefa.id,1);
  const renewed = await expect(await exchange({ grant_type:'refresh_token',refresh_token:refreshed.refresh_token }),200);
  assert.equal((await send('/oauth/revoke',{ method:'POST',body:new URLSearchParams({client_id:clientId,token:renewed.refresh_token}) })).status,200);
  await expect(await exchange({ grant_type:'refresh_token',refresh_token:renewed.refresh_token }),400);
  const revoked = await use('ler_tarefa_pgs',{id:1},renewed.access_token);
  assert.equal(revoked.isError,true);
  assert.match(revoked._meta['mcp/www_authenticate'][0], /error_description=/);
  assert.equal(revoked.structuredContent, undefined);
  assert.equal((await use('ler_tarefa_pgs',{id:1},refreshed.access_token)).isError,true);
});
