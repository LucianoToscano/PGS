const clientId = 'https://chatgpt.com/oauth/client.json';
const redirectUri = 'https://chatgpt.com/connector_platform_oauth_redirect';
const scope = 'pgs:manage';
const noncePattern = /^[0-9a-f]{64}$/;
const protocols = ['2025-11-25', '2025-06-18', '2025-03-26'];
const jsonHeaders = { 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' };
const json = (body, status = 200, headers) => Response.json(body, { status, headers: { ...jsonHeaders, ...headers } });
const now = () => Math.floor(Date.now() / 1000);
const randomToken = () => Array.from(crypto.getRandomValues(new Uint8Array(32)), x => x.toString(16).padStart(2, '0')).join('');
const hash = async value => new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value)));
const hex = async value => Array.from(await hash(value), x => x.toString(16).padStart(2, '0')).join('');
const base64url = value => btoa(String.fromCharCode(...value)).replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '');
const escape = value => String(value).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);

const routes = new Set(['/mcp', '/.well-known/oauth-protected-resource', '/.well-known/oauth-protected-resource/mcp',
  '/.well-known/oauth-authorization-server', '/oauth/authorize', '/oauth/token', '/oauth/revoke', '/oauth/connections']);
export const isChatMcpRoute = path => routes.has(path);

function html(body, status = 200) {
  return new Response(`<!doctype html><html lang="pt-BR"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Conectar PGS ao ChatGPT</title><link rel="stylesheet" href="/portal.css"><body><main><h1>Conectar PGS ao ChatGPT</h1>${body}</main></body></html>`, {
    status, headers: { ...jsonHeaders, 'Content-Type': 'text/html; charset=utf-8', 'Referrer-Policy': 'same-origin',
      'Content-Security-Policy': `default-src 'none'; style-src 'self'; form-action 'self' ${redirectUri}; frame-ancestors 'none'; base-uri 'none'` },
  });
}

function redirect(values, state, issuer) {
  const url = new URL(redirectUri);
  for (const [key, value] of Object.entries({ ...values, state, iss: issuer })) {
    if (value !== null && value !== undefined) url.searchParams.set(key, value);
  }
  return new Response(null, { status: 303, headers: { ...jsonHeaders, Location: url.href, 'Referrer-Policy': 'no-referrer' } });
}

async function grant(db, kind, value) {
  if (typeof value !== 'string' || !noncePattern.test(value)) return null;
  const key = `mcp:${kind}:${await hex(value)}`;
  const row = await db.prepare('SELECT value FROM central_config WHERE key = ?').bind(key).first();
  if (!row) return null;
  const data = JSON.parse(row.value);
  if (data.expires !== undefined && data.expires <= now()) return null;
  if (data.connection) {
    const connection = await db.prepare('SELECT key FROM central_config WHERE key = ?').bind('mcp:connection:' + data.connection).first();
    return connection ? { key, raw: row.value, data } : null;
  }
  const session = await db.prepare('SELECT token_hash FROM central_sessions WHERE token_hash = ? AND expires_at > ?')
    .bind(data.session, now()).first();
  return session ? { key, raw: row.value, data } : null;
}

async function authorize(request, url, env, auth) {
  const params = request.method === 'GET' ? url.searchParams : await request.formData();
  if (params.get('client_id') !== clientId || params.get('redirect_uri') !== redirectUri) {
    return html('<p>O endereço de retorno do ChatGPT é inválido.</p>', 400);
  }
  const resource = url.origin + '/mcp';
  const state = params.get('state');
  const challenge = params.get('code_challenge');
  const requestedScope = params.get('scope');
  if (params.get('response_type') !== 'code' || params.get('code_challenge_method') !== 'S256' ||
    typeof challenge !== 'string' || !/^[A-Za-z0-9_-]{43}$/.test(challenge) || typeof state !== 'string' || state.length > 512 ||
    (requestedScope && requestedScope !== scope) || (params.get('resource') && params.get('resource') !== resource)) {
    return redirect({ error: 'invalid_request' }, state, url.origin);
  }
  const keys = ['client_id', 'redirect_uri', 'state', 'response_type', 'code_challenge_method', 'code_challenge', 'scope', 'resource'];
  const inputs = keys.map(key => `<input type="hidden" name="${key}" value="${escape(params.get(key) ?? '')}">`).join('');
  const continuation = new URLSearchParams();
  for (const key of keys) if (params.get(key)) continuation.set(key, params.get(key));
  const login = '/parear?' + new URLSearchParams({ continuar: '/oauth/authorize?' + continuation });
  if (request.method === 'GET') {
    return html(`<p>Autorize o ChatGPT a consultar e editar tarefas da Central e a consultar ou solicitar a coleta do feed Hundo. A conexão fica ativa até você revogá-la.</p><form method="post" action="/oauth/authorize">${inputs}<button type="submit">Autorizar ChatGPT</button></form><a href="${escape(login)}">Entrar na Central</a>`);
  }
  if (request.headers.get('Origin') !== url.origin) return html('<p>Origem não autorizada.</p>', 403);
  const actor = await auth(request, env.DB);
  if (actor?.role !== 'browser') {
    return html(`<p>Entre na Central para autorizar o ChatGPT.</p><a href="${escape(login)}">Entrar e voltar à autorização</a>`, 401);
  }
  const code = randomToken();
  const stored = { session: actor.hash, resource, challenge, expires: now() + 180 };
  await env.DB.prepare('INSERT INTO central_config (key,value) VALUES (?,?)')
    .bind('mcp:code:' + await hex(code), JSON.stringify(stored)).run();
  return redirect({ code }, state, url.origin);
}

async function tokenExchange(request, url, db) {
  const params = await request.formData();
  const resource = url.origin + '/mcp';
  if (params.get('client_id') !== clientId) return json({ error: 'invalid_client' }, 400);
  if (params.get('resource') && params.get('resource') !== resource) return json({ error: 'invalid_target' }, 400);
  const mode = params.get('grant_type');
  let entry;
  if (mode === 'authorization_code') {
    const verifier = params.get('code_verifier');
    if (params.get('redirect_uri') !== redirectUri || typeof verifier !== 'string' || !/^[A-Za-z0-9._~-]{43,128}$/.test(verifier)) return json({ error: 'invalid_grant' }, 400);
    entry = await grant(db, 'code', params.get('code'));
    if (!entry || entry.data.challenge !== base64url(await hash(verifier))) return json({ error: 'invalid_grant' }, 400);
  } else if (mode === 'refresh_token') {
    entry = await grant(db, 'refresh', params.get('refresh_token'));
    if (!entry) return json({ error: 'invalid_grant' }, 400);
  } else return json({ error: 'unsupported_grant_type' }, 400);
  if (entry.data.resource !== resource) return json({ error: 'invalid_grant' }, 400);
  const accessToken = randomToken();
  const refreshToken = randomToken();
  const connection = entry.data.connection ?? randomToken();
  const claims = { connection, resource, scope };
  const issue = (key, data) => db.prepare(`INSERT INTO central_config (key,value)
    SELECT ?,? WHERE EXISTS (SELECT 1 FROM central_config WHERE key = ? AND value = ?)`)
    .bind(key, JSON.stringify(data), entry.key, entry.raw);
  const statements = [
    issue('mcp:access:' + await hex(accessToken), { ...claims, expires: now() + 3600 }),
    issue('mcp:refresh:' + await hex(refreshToken), claims),
  ];
  if (!entry.data.connection) {
    statements.push(issue('mcp:connection:' + connection, { created: now() }));
  }
  statements.push(
    db.prepare('DELETE FROM central_config WHERE key = ? AND value = ?').bind(entry.key, entry.raw),
    db.prepare("DELETE FROM central_config WHERE key GLOB 'mcp:*' AND json_extract(value,'$.expires') <= ?").bind(now()),
  );
  const [issued] = await db.batch(statements);
  if (issued.meta?.changes !== 1) return json({ error: 'invalid_grant' }, 400);
  return json({ access_token: accessToken, refresh_token: refreshToken, token_type: 'Bearer', expires_in: 3600, scope });
}

async function revokeToken(request, db) {
  const params = await request.formData();
  if (params.get('client_id') !== clientId) return json({ error: 'invalid_client' }, 400);
  const value = params.get('token');
  if (typeof value === 'string' && noncePattern.test(value)) {
    const tokenHash = await hex(value);
    const accessKey = 'mcp:access:' + tokenHash;
    const refreshKey = 'mcp:refresh:' + tokenHash;
    const row = await db.prepare('SELECT value FROM central_config WHERE key IN (?,?)').bind(accessKey, refreshKey).first();
    if (row) {
      const connection = JSON.parse(row.value).connection;
      if (connection) {
        await db.batch([
          db.prepare('DELETE FROM central_config WHERE key = ?').bind('mcp:connection:' + connection),
          db.prepare("DELETE FROM central_config WHERE key GLOB 'mcp:*' AND json_extract(value,'$.connection') = ?").bind(connection),
        ]);
      } else await db.prepare('DELETE FROM central_config WHERE key IN (?,?)').bind(accessKey, refreshKey).run();
    }
  }
  return new Response(null, { status: 200, headers: jsonHeaders });
}

async function manageConnections(request, url, db, auth) {
  const actor = await auth(request, db);
  if (actor?.role !== 'browser') return html('<p>Entre na Central para gerenciar suas conexões.</p><a href="/parear">Entrar na Central</a>', 401);
  if (request.method === 'POST') {
    if (request.headers.get('Origin') !== url.origin) return html('<p>Origem não autorizada.</p>', 403);
    await db.prepare("DELETE FROM central_config WHERE key GLOB 'mcp:*'").run();
    return html('<p>As conexões do ChatGPT foram revogadas.</p><a href="/">Voltar à Central</a>');
  }
  return html('<p>Você pode encerrar o acesso do ChatGPT à Central e ao Hundo.</p><form method="post" action="/oauth/connections"><button type="submit">Revogar conexões do ChatGPT</button></form><a href="/">Voltar à Central</a>');
}

const text = { type: 'string' };
const id = { type: 'integer', minimum: 1, maximum: 999999 };
const updateFields = {
  title: { ...text, minLength: 1, maxLength: 200 }, notes: { ...text, maxLength: 12000 }, owner: { ...text, maxLength: 120 },
  status: { ...text, enum: ['pending','progress','partial','blocked','research','review','ready','done'] },
  priority: { ...text, enum: ['P0','P0.5','P1','P2','P3','P4'] },
  progress: { type: ['integer','null'], minimum: 0, maximum: 99 },
  evidence: { ...text, maxLength: 1200 }, auditSources: { ...text, maxLength: 12000 }, auditDecision: { ...text, maxLength: 12000 },
  auditTests: { ...text, maxLength: 12000 }, auditConfirmed: { ...text, enum: ['yes'] },
};
function tool(name, description, properties, required, readOnlyHint) {
  const securitySchemes = [{ type: 'oauth2', scopes: [scope] }];
  return { name, title: name.replaceAll('_', ' '), description,
    inputSchema: { type: 'object', properties, required, additionalProperties: false },
    annotations: { readOnlyHint, destructiveHint: false, idempotentHint: true, openWorldHint: false },
    securitySchemes, _meta: { securitySchemes },
  };
}
const tools = [
  tool('buscar_tarefas_pgs', 'Busca tarefas da Central PGS pelo título ou ID e retorna a revisão do catálogo.', { consulta: { ...text, maxLength: 160 } }, ['consulta'], true),
  tool('ler_tarefa_pgs', 'Lê uma tarefa da Central PGS e a revisão necessária para editar.', { id }, ['id'], true),
  tool('editar_tarefa_pgs', 'Edita uma tarefa já existente. Use a revisão lida recentemente. Concluir exige auditoria documentada e evidência no PGS.', {
    id, revisao: { type:'integer', minimum:1 }, alteracoes: { type:'object', properties:updateFields, minProperties:1, additionalProperties:false },
  }, ['id','revisao','alteracoes'], false),
  tool('status_feed_hundo', 'Consulta o estado e a última coleta de cada fonte configurada do feed Hundo.', {}, [], true),
  tool('atualizar_feed_hundo', 'Solicita ao publicador do feed Hundo uma coleta normal, respeitando a cadência e as tentativas já agendadas.', {}, [], false),
];

async function callTool(name, args, request, env, catalog) {
  if (name === 'status_feed_hundo') {
    if (!env.HUNDO) throw Error('O feed Hundo não está vinculado.');
    const response = await env.HUNDO.fetch('https://pgs-hundo-feed.lucianotoscano.workers.dev/status.json');
    if (!response.ok) throw Error('Não foi possível ler o feed Hundo.');
    const { time, summary, connections } = await response.json();
    return { time, summary, connections };
  }
  if (name === 'atualizar_feed_hundo') {
    if (!env.HUNDO_PUBLISHER) throw Error('O publicador Hundo não está vinculado.');
    const stub = env.HUNDO_PUBLISHER.get(env.HUNDO_PUBLISHER.idFromName('production'));
    const response = await stub.fetch('https://internal/refresh', { method: 'POST' });
    if (!response.ok) throw Error('O feed Hundo rejeitou a coleta.');
    return { solicitado: true, detalhe: 'O publicador aplica a cadência normal e as tentativas agendadas. Consulte o status para verificar o resultado.' };
  }
  const actor = { role: 'agent' };
  const origin = new URL(request.url).origin;
  if (name === 'buscar_tarefas_pgs') {
    if (typeof args.consulta !== 'string' || args.consulta.length > 160) throw Error('Informe uma busca de até 160 caracteres.');
    const response = await catalog(new Request(origin + '/api/state'), env.DB, actor, '/api/state');
    const { revision, tasks } = await response.json();
    const search = args.consulta.trim().toLocaleLowerCase('pt-BR');
    const results = tasks.filter(task => task.title.toLocaleLowerCase('pt-BR').includes(search) || String(task.id) === search.replace(/^#0*/, ''));
    return { revisao: revision, total: results.length, tarefas: results.slice(0, 30).map(({id,title,status,priority,category}) => ({id,title,status,priority,category})) };
  }
  if (!Number.isSafeInteger(args.id) || args.id < 1 || args.id > 999999) throw Error('Informe um ID válido.');
  const path = '/api/tasks/' + args.id;
  const read = await catalog(new Request(origin + path), env.DB, actor, path);
  const prior = await read.json();
  if (name === 'ler_tarefa_pgs') return { revisao: prior.revision, tarefa: prior.task };
  if (name !== 'editar_tarefa_pgs') throw Error('Ferramenta desconhecida.');
  const changes = args.alteracoes;
  if (!Number.isSafeInteger(args.revisao) || args.revisao !== prior.revision) throw Error('A revisão mudou. Leia a tarefa novamente antes de editar.');
  if (!changes || typeof changes !== 'object' || Array.isArray(changes) || !Object.keys(changes).length ||
    Object.keys(changes).some(key => !Object.hasOwn(updateFields, key))) throw Error('Selecione campos de edição válidos.');
  const updated = await catalog(new Request(origin + path, {
    method: 'PUT', headers: { 'Content-Type':'application/json', 'If-Match': `"${args.revisao}"` },
    body: JSON.stringify({ task: { ...changes, id: args.id, updated: new Date().toISOString() } }),
  }), env.DB, actor, path);
  const data = await updated.json();
  return { revisao: data.revision, tarefa: data.tasks.find(task => task.id === args.id) };
}

async function mcp(request, url, env, catalog, readJson) {
  const resource = url.origin + '/mcp';
  const authorization = request.headers.get('Authorization') ?? '';
  const challenge = `Bearer resource_metadata="${url.origin}/.well-known/oauth-protected-resource/mcp", scope="${scope}", error="invalid_token", error_description="Sign in to PGS Central to use this tool"`;
  const authenticateTool = async () => {
    const entry = authorization.startsWith('Bearer ') ? await grant(env.DB, 'access', authorization.slice(7)) : null;
    return entry?.data.resource === resource && entry.data.scope === scope;
  };
  if (request.method !== 'POST' || !request.headers.get('Content-Type')?.toLowerCase().startsWith('application/json')) {
    if (!await authenticateTool()) return json({ error: 'invalid_token' }, 401, { 'WWW-Authenticate': challenge });
    return new Response(null, { status: request.method === 'POST' ? 415 : 405, headers: { ...jsonHeaders, Allow: 'POST' } });
  }
  const rpc = await readJson(request);
  const packet = { jsonrpc: '2.0', id: rpc.id ?? null };
  if (rpc.jsonrpc !== '2.0' || typeof rpc.method !== 'string') return json({ ...packet, error: { code: -32600, message: 'Pedido inválido.' } });
  if (rpc.id === undefined) return new Response(null, { status: 202, headers: jsonHeaders });
  let result;
  switch (rpc.method) {
    case 'initialize': {
      const requested = rpc.params?.protocolVersion;
      result = { protocolVersion: protocols.includes(requested) ? requested : protocols[0], serverInfo: { name: 'pgs-central', version: '1.0.1' }, capabilities: { tools: {} } };
      break;
    }
    case 'ping': result = {}; break;
    case 'tools/list': result = { tools }; break;
    case 'tools/call':
      if (!await authenticateTool()) {
        result = { isError: true, content: [{ type: 'text', text: 'Conecte sua sessão de edição da Central PGS.' }], _meta: { 'mcp/www_authenticate': [challenge] } };
        break;
      }
      try {
        if (!tools.some(t => t.name === rpc.params?.name)) throw Error('Ferramenta desconhecida.');
        const value = await callTool(rpc.params.name, rpc.params.arguments ?? {}, request, env, catalog);
        result = { content: [{ type:'text', text: JSON.stringify(value) }], structuredContent: value };
      } catch (error) {
        const reason = error?.status ? error.message : error.message?.length < 250 ? error.message : 'A operação falhou.';
        result = { isError: true, content: [{ type:'text', text: reason ?? 'A operação falhou.' }] };
      }
      break;
    default: return json({ ...packet, error: { code: -32601, message: 'Método não encontrado.' } });
  }
  return json({ ...packet, result });
}

export async function chatMcp(request, url, env, auth, catalog, readJson) {
  const path = url.pathname;
  const origin = url.origin;
  if (path === '/mcp') return mcp(request, url, env, catalog, readJson);
  if (path.startsWith('/.well-known/oauth-protected-resource') && request.method === 'GET') return json({
    resource: origin + '/mcp', authorization_servers: [origin], scopes_supported: [scope], bearer_methods_supported: ['header'],
  });
  if (path === '/.well-known/oauth-authorization-server' && request.method === 'GET') return json({
    issuer: origin, authorization_endpoint: origin + '/oauth/authorize', token_endpoint: origin + '/oauth/token',
    revocation_endpoint: origin + '/oauth/revoke', revocation_endpoint_auth_methods_supported: ['none'],
    authorization_response_iss_parameter_supported: true, client_id_metadata_document_supported: true,
    token_endpoint_auth_methods_supported: ['none'], code_challenge_methods_supported: ['S256'],
    grant_types_supported: ['authorization_code', 'refresh_token'], response_types_supported: ['code'], scopes_supported: [scope],
  });
  if (path === '/oauth/authorize' && ['GET','POST'].includes(request.method)) return authorize(request, url, env, auth);
  if (path === '/oauth/token' && request.method === 'POST') return tokenExchange(request, url, env.DB);
  if (path === '/oauth/revoke' && request.method === 'POST') return revokeToken(request, env.DB);
  if (path === '/oauth/connections' && ['GET','POST'].includes(request.method)) return manageConnections(request, url, env.DB, auth);
  return json({ error: 'method_not_allowed' }, 405);
}
