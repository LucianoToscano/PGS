import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { test } from 'node:test';
import worker from './worker.js';

const origin = 'https://pgs-central.lucianotoscano.workers.dev';
const client = 'https://chatgpt.com/oauth/client.json';
const callback = 'https://chatgpt.com/connector_platform_oauth_redirect';
const verifier = 'a'.repeat(64);
const secret = 'b'.repeat(64);
const epoch = () => Math.floor(Date.now() / 1000);
const sha = async value => Buffer.from(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value)));

function fixture() {
  const sql = new DatabaseSync(':memory:');
  sql.exec('CREATE TABLE central_config(key TEXT PRIMARY KEY,value TEXT); CREATE TABLE central_sessions(token_hash TEXT PRIMARY KEY,expires_at INTEGER);');
  const db = {
    prepare(query, args = []) {
      return {
        bind: (...values) => db.prepare(query, values),
        first: async () => sql.prepare(query).get(...args) ?? null,
        run: async () => sql.prepare(query).run(...args),
      };
    },
    batch: statements => Promise.all(statements.map(statement => statement.run())),
  };
  const cookie = { Cookie: '__Host-pgs-session=' + secret };
  const call = (path, options) => worker.fetch(new Request(origin + path, options), { DB: db });
  return { sql, cookie, call };
}

test('ChatGPT OAuth rotates tokens independently of the Central browser session until revoked', async () => {
  const { sql, cookie, call } = fixture();
  const clientFields = { client_id: client, redirect_uri: callback, resource: origin + '/mcp' };
  const sessionHash = (await sha(secret)).toString('hex');
  sql.prepare('INSERT INTO central_sessions VALUES (?,?)').run(sessionHash, epoch() + 120);
  async function authorize() {
    return call('/oauth/authorize', {
      method: 'POST', headers: { ...cookie, Origin: origin },
      body: new URLSearchParams({
        ...clientFields, response_type: 'code', code_challenge_method: 'S256',
        code_challenge: (await sha(verifier)).toString('base64url'), state: 'state',
      }),
    });
  }
  const auth = await authorize();
  assert.equal(auth.status, 303);
  const code = new URL(auth.headers.get('Location')).searchParams.get('code');
  const exchange = fields => call('/oauth/token', {
    method: 'POST', body: new URLSearchParams({ client_id: client, resource: origin + '/mcp', ...fields }),
  });
  const answer = await exchange({ grant_type: 'authorization_code', code, code_verifier: verifier, redirect_uri: callback });
  assert.equal(answer.status, 200);
  const first = await answer.json();
  assert.equal(first.expires_in, 3600);
  const refresh = token => exchange({ grant_type: 'refresh_token', refresh_token: token });
  const stored = JSON.parse(sql.prepare("SELECT value FROM central_config WHERE key GLOB 'mcp:refresh:*'").get().value);
  assert.equal(stored.expires, undefined);
  sql.prepare('DELETE FROM central_sessions').run();
  const updated = await refresh(first.refresh_token);
  assert.equal(updated.status, 200);
  assert.equal((await refresh(first.refresh_token)).status, 400);
  const second = await updated.json();
  const mcp = token => call('/mcp', {
    method: 'POST', headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
    body: JSON.stringify({ jsonrpc: '2.0', id: 1, method: 'tools/list' }),
  });
  const listed = await mcp(second.access_token);
  assert.equal(listed.status, 200);
  assert.deepEqual((await listed.json()).result.tools.map(tool => tool.name),
    ['buscar_tarefas_pgs', 'ler_tarefa_pgs', 'editar_tarefa_pgs', 'status_feed_hundo', 'atualizar_feed_hundo']);
  const revoke = headers => call('/api/chat/revoke', { method: 'POST', headers: { ...headers, Origin: origin } });
  assert.equal((await revoke({})).status, 401);
  sql.prepare('INSERT INTO central_sessions VALUES (?,?)').run(sessionHash, epoch() + 120);
  assert.equal((await revoke(cookie)).status, 204);
  assert.equal((await mcp(second.access_token)).status, 401);
  assert.equal((await refresh(second.refresh_token)).status, 400);
});

test('Central version follows a stable GitHub release', async t => {
  t.mock.method(globalThis, 'fetch', async (url) => {
    assert.equal(url, 'https://api.github.com/repos/LucianoToscano/PGS/releases/latest');
    return Response.json({ tag_name: 'v0.0.7', prerelease: false, draft: false });
  });
  const { call } = fixture();
  assert.deepEqual(await (await call('/api/version')).json(), { version: '0.0.7' });
});
