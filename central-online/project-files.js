const prefix = 'pgs-central/workspace/';
const fileKey = 'files:';
const maxFileBytes = 512 * 1024 * 1024;
const maxBrowserBytes = 90 * 1024 * 1024;
const partBytes = 8 * 1024 * 1024;
const maxInlineBytes = 64 * 1024;
const previewBytes = 16 * 1024;
const versionPattern = /^[a-f0-9-]{36}$/;
const textFiles = /\.(txt|md|csv|json|html?|css|js|mjs|ts|xml|svg|ya?ml|toml|ini|log|sql|py|sh|java|kt)$/i;
const attachmentHosts = /^(?:files\.oaiusercontent\.com|[a-z\d-]+\.oaiusercontent\.com|[a-z\d-]+\.blob\.core\.windows\.net)$/i;
const encoder = new TextEncoder();

function error(status, message) {
  throw Object.assign(new Error(message), { status });
}

function pathOf(path, allowEmpty = false) {
  if (allowEmpty && (path === '' || path === undefined)) return '';
  if (typeof path !== 'string' || path.length > 240 ||
      !path.split('/').every(part => part.length <= 120 && /^[\p{L}\p{N}_-][\p{L}\p{N} ._()+@-]*$/u.test(part) && part.trim() === part)) {
    error(422, 'Use um caminho de arquivo relativo, com nomes sem caracteres especiais.');
  }
  return path;
}

function getBucket(env) {
  if (!env.FILES) error(503, 'O armazenamento de arquivos está indisponível.');
  return env.FILES;
}

function fileLink(origin, path, version) {
  const url = new URL('/api/arquivos', origin);
  url.searchParams.set('caminho', path);
  if (version) url.searchParams.set('versao', version);
  return url.href;
}

const objectKey = (path, version) => prefix + version + '/' + path;
const snapshotKey = revision => prefix + 'backups/central-r' + revision + '.json';

async function currentRecord(db, path) {
  return db.prepare('SELECT value FROM central_config WHERE key = ?').bind(fileKey + path).first();
}

async function storedFile(env, path, version) {
  if (!version) return currentRecord(env.DB, path);
  if (!versionPattern.test(version)) error(422, 'Versão do arquivo inválida.');
  const entry = await env.DB.prepare('SELECT value FROM central_config WHERE key = ?').bind('file-version:' + version).first();
  return entry && JSON.parse(entry.value).caminho === path ? entry : null;
}

async function loadFile(env, path, version) {
  const entry = await storedFile(env, path, version);
  const data = entry && JSON.parse(entry.value);
  if (!data || data.excluido) error(404, 'Arquivo não encontrado.');
  return data;
}

function fileStatus(env, path, prior, data) {
  const content = JSON.stringify(data);
  const key = fileKey + path;
  const update = prior ? env.DB.prepare('UPDATE central_config SET value = ? WHERE key = ? AND value = ? RETURNING key').bind(content, key, prior.value) :
    env.DB.prepare('INSERT OR IGNORE INTO central_config (key,value) VALUES (?,?) RETURNING key').bind(key, content);
  return env.DB.batch([
    update,
    env.DB.prepare('INSERT INTO central_config (key,value) SELECT ?,? WHERE changes() = 1')
      .bind('file-version:' + data.versao, content),
  ]);
}

async function writeFile(env, path, bytes, expected, origin) {
  const bucket = getBucket(env);
  const prior = await expectedRecord(env.DB, path, expected);
  const version = crypto.randomUUID();
  const data = { caminho: path, versao: version, bytes: bytes.length, atualizado: new Date().toISOString() };
  const key = objectKey(path, version);
  const object = await bucket.put(key, bytes.body, { onlyIf: { etagDoesNotMatch: '*' } });
  if (!object) error(409, 'Não foi possível gravar uma nova versão do arquivo.');
  if (object.size !== bytes.length) {
    await bucket.delete(key);
    error(422, 'O tamanho recebido diverge do tamanho esperado.');
  }
  return publishFile(env, prior, data, origin);
}

async function expectedRecord(db, path, expected) {
  const record = await currentRecord(db, path);
  if (record && JSON.parse(record.value).versao !== expected) error(409, 'O caminho já existe ou mudou. Consulte a versão atual.');
  if (!record && expected) error(404, 'Arquivo não encontrado.');
  return record;
}

async function publishFile(env, prior, data, origin) {
  const [changed] = await fileStatus(env, data.caminho, prior, data);
  if (!changed.results[0]) {
    await getBucket(env).delete(objectKey(data.caminho, data.versao));
    error(409, 'Outra sessão alterou o arquivo.');
  }
  return { ...data, download: fileLink(origin, data.caminho, data.versao) };
}

async function inlineEdit(env, args, origin) {
  const path = pathOf(args.caminho);
  if (!textFiles.test(path) || typeof args.conteudo !== 'string') error(422, 'Envie conteúdo de texto e use uma extensão de texto.');
  const body = encoder.encode(args.conteudo);
  if (body.length > maxInlineBytes) error(413, 'Use um anexo para conteúdo acima de 64 KiB.');
  return writeFile(env, path, { body, length: body.length }, args.versao, origin);
}

function downloadSource(value) {
  let url;
  try { url = new URL(value); } catch { error(422, 'O ChatGPT não entregou um link de download para o anexo.'); }
  if (url.protocol !== 'https:' || url.username || url.password || url.port ||
      !attachmentHosts.test(url.hostname) ||
      (url.hostname.endsWith('.blob.core.windows.net') && !/^(?:oaisdmntpr|oaisdsorpr)/.test(url.hostname))) {
    error(422, 'O link recebido não é de um armazenamento de anexos autorizado.');
  }
  return url;
}

async function sourceBytes(file, fetchFile) {
  if (!file || typeof file !== 'object' || typeof file.file_id !== 'string' || !file.file_id || file.file_id.length > 260) {
    error(422, 'O ChatGPT não entregou uma referência completa do anexo.');
  }
  let url = downloadSource(file.download_url);
  const signal = AbortSignal.timeout(240_000);
  for (let attempt = 0; attempt < 3; attempt++) {
    const response = await fetchFile(url.href, { redirect: 'manual', headers:{ 'Accept-Encoding':'identity' }, signal });
    if (response.status >= 300 && response.status < 400 && response.headers.has('Location')) {
      await response.body?.cancel();
      url = downloadSource(new URL(response.headers.get('Location'), url).href);
      continue;
    }
    if (!response.ok || !response.body) {
      await response.body?.cancel();
      error(422, 'Não foi possível ler o anexo. Selecione-o novamente.');
    }
    const header = response.headers.get('Content-Encoding') ? null : response.headers.get('Content-Length');
    const size = header === null ? NaN : Number(header);
    if (!Number.isSafeInteger(size) || size < 0 || size > maxFileBytes) {
      await response.body.cancel();
      error(413, 'O anexo precisa ter um tamanho conhecido de até 512 MiB.');
    }
    if (!size) {
      await response.body.cancel();
      return { length: 0, body: new Uint8Array(0) };
    }
    return { length: size, body: response.body };
  }
  error(422, 'O redirecionamento do anexo não pôde ser concluído.');
}

async function upload(env, args, origin, fetchFile) {
  const path = pathOf(args.caminho ?? args.arquivo?.file_name);
  getBucket(env);
  const bytes = await sourceBytes(args.arquivo, fetchFile);
  try {
    return await writeFile(env, path, bytes, args.versao, origin);
  } catch (err) {
    if (bytes.body instanceof ReadableStream && !bytes.body.locked) await bytes.body.cancel().catch(() => {});
    throw err;
  }
}

async function listFiles(env, args, origin) {
  const folder = pathOf(args.pasta, true);
  const after = pathOf(args.apos, true);
  const start = fileKey + (folder ? folder + '/' : '');
  const rows = await env.DB.prepare(`SELECT key,value FROM central_config WHERE key >= ? AND key > ? AND substr(key,1,?) = ?
    AND coalesce(json_extract(value,'$.excluido'),0) = 0 ORDER BY key LIMIT 51`)
    .bind(start, fileKey + after, [...start].length, start).all();
  const items = rows.results.slice(0, 50).map(({ value }) => JSON.parse(value));
  return {
    arquivos: items.map(file => ({ ...file, download: fileLink(origin, file.caminho, file.versao) })),
    proximo: rows.results.length > 50 ? items.at(-1).caminho : null,
  };
}

async function readFile(env, args, origin) {
  const data = await loadFile(env, pathOf(args.caminho), args.versao);
  const result = { ...data, download: fileLink(origin, data.caminho, data.versao) };
  if (textFiles.test(data.caminho) && data.bytes <= previewBytes) {
    const object = await getBucket(env).get(objectKey(data.caminho, data.versao));
    if (!object) error(404, 'O conteúdo do arquivo não está disponível.');
    try { result.conteudo = new TextDecoder('utf-8', { fatal: true }).decode(await object.arrayBuffer()); }
    catch { result.detalhe = 'Baixe o arquivo para ler seu conteúdo.'; }
  }
  return result;
}

async function archiveFile(env, args, origin) {
  const path = pathOf(args.caminho);
  const prior = await currentRecord(env.DB, path);
  if (!prior) error(404, 'Arquivo não encontrado.');
  const existing = JSON.parse(prior.value);
  if (existing.versao !== args.versao || existing.excluido) error(409, 'O arquivo mudou ou já foi arquivado.');
  const data = {
    caminho: path, versao: crypto.randomUUID(), excluido: true, versaoAnterior: existing.versao,
    atualizado: new Date().toISOString(),
  };
  const [changed] = await fileStatus(env, path, prior, data);
  if (!changed.results[0]) error(409, 'Outra sessão alterou o arquivo.');
  return { ...data, downloadAnterior: fileLink(origin, path, existing.versao) };
}

async function history(env, args) {
  const path = pathOf(args.caminho);
  const rows = await env.DB.prepare(`SELECT value FROM central_config WHERE key GLOB 'file-version:*'
    AND json_extract(value,'$.caminho') = ? ORDER BY json_extract(value,'$.atualizado') DESC LIMIT 50`).bind(path).all();
  return { versoes: rows.results.map(({ value }) => JSON.parse(value)) };
}

async function restoreFile(env, args, origin) {
  if (!args.versao || !args.versao_atual) error(422, 'Informe a versão a recuperar e a versão atual.');
  const data = await loadFile(env, pathOf(args.caminho), args.versao);
  const object = await getBucket(env).get(objectKey(data.caminho, data.versao));
  if (!object) error(404, 'O conteúdo dessa versão não está disponível.');
  return writeFile(env, data.caminho, { body: object.body, length: object.size }, args.versao_atual, origin);
}

const fileActions = {
  listar_arquivos_pgs: listFiles,
  ler_arquivo_pgs: readFile,
  editar_arquivo_pgs: inlineEdit,
  enviar_arquivo_pgs: upload,
  excluir_arquivo_pgs: archiveFile,
  historico_arquivo_pgs: history,
  restaurar_arquivo_pgs: restoreFile,
  abrir_envio_arquivo_pgs: (_env, args, origin) => ({
    pagina: origin + '/arquivos/enviar' + (args.caminho ? '?' + new URLSearchParams({ caminho:pathOf(args.caminho) }) : ''),
    limite_bytes: maxFileBytes,
  }),
};
export const fileActionNames = Object.keys(fileActions);
export const callFileAction = (name, env, args, origin) => fileActions[name](env, args, origin, env.fetchAttachment ?? fetch);

function download(object, name) {
  if (!object) error(404, 'Conteúdo não encontrado.');
  return new Response(object.body, { headers: {
    'Content-Type': 'application/octet-stream',
    'Content-Length': String(object.size),
    'Content-Disposition': `attachment; filename*=UTF-8''${encodeURIComponent(name).replaceAll("'", '%27')}`,
    'Cache-Control': 'no-store',
    'X-Content-Type-Options': 'nosniff',
    'Content-Security-Policy': "sandbox; default-src 'none'",
  } });
}

export async function fetchWorkspaceFile(url, env) {
  const path = pathOf(url.searchParams.get('caminho'));
  const file = await loadFile(env, path, url.searchParams.get('versao'));
  return download(await getBucket(env).get(objectKey(path, file.versao)), path.split('/').at(-1));
}

export async function uploadWorkspaceFile(request, url, env) {
  const path = pathOf(url.searchParams.get('caminho'));
  const header = request.headers.get('Content-Length');
  const size = header === null ? NaN : Number(header);
  if (!Number.isSafeInteger(size) || size < 0 || size > maxBrowserBytes) error(413, 'Envie um arquivo de até 90 MiB.');
  if (size > 0 && !request.body) error(400, 'Arquivo ausente.');
  return writeFile(env, path, { body: size ? request.body : new Uint8Array(0), length: size }, url.searchParams.get('versao'), url.origin);
}

export async function browserMultipart(request, url, env, actor, readJson) {
  if (actor.role !== 'browser') error(403, 'Use a sessão do navegador para enviar arquivos grandes.');
  const bucket = getBucket(env);
  const method = request.method;
  const id = url.searchParams.get('id');
  const part = url.searchParams.get('parte');
  const uploadKey = 'file-upload:';
  if (method === 'POST' && !id) {
    const body = await readJson(request);
    const path = pathOf(body.caminho);
    const size = body.bytes;
    if (!Number.isSafeInteger(size) || size < 1 || size > maxFileBytes) error(413, 'Use um arquivo de até 512 MiB.');
    const prior = await expectedRecord(env.DB, path, body.versao);
    const version = crypto.randomUUID();
    const upload = await bucket.createMultipartUpload(objectKey(path, version));
    try {
      await env.DB.batch([
        env.DB.prepare("DELETE FROM central_config WHERE key GLOB 'file-upload:*' AND json_extract(value,'$.expires') < ?").bind(Date.now()),
        env.DB.prepare('INSERT INTO central_config (key,value) VALUES (?,?)').bind(uploadKey + version, JSON.stringify({
          path, size, prior: prior?.value ?? null, uploadId: upload.uploadId, session: actor.hash,
          expires: Date.now() + 24 * 60 * 60 * 1000,
        })),
      ]);
    } catch (error) {
      await upload.abort().catch(() => {});
      throw error;
    }
    return { id:version, tamanho_parte:partBytes };
  }
  if (!id || !versionPattern.test(id)) error(422, 'Envio inválido.');
  const key = uploadKey + id;
  const record = await env.DB.prepare('SELECT value FROM central_config WHERE key = ?').bind(key).first();
  const data = record && JSON.parse(record.value);
  if (!data || data.session !== actor.hash || data.expires < Date.now()) error(404, 'Envio indisponível. Reinicie a transferência.');
  const storedKey = objectKey(data.path, id);
  const upload = bucket.resumeMultipartUpload(storedKey, data.uploadId);
  const partCount = Math.ceil(data.size / partBytes);
  if (method === 'PUT') {
    const partNumber = Number(part);
    if (!Number.isInteger(partNumber) || partNumber < 1 || partNumber > partCount) error(422, 'Parte inválida.');
    const expectedLength = Math.min(partBytes, data.size - (partNumber - 1) * partBytes);
    if (Number(request.headers.get('Content-Length')) !== expectedLength || !request.body) error(422, 'O tamanho da parte é inválido.');
    return upload.uploadPart(partNumber, request.body);
  }
  if (method === 'DELETE') {
    await upload.abort();
    await env.DB.prepare('DELETE FROM central_config WHERE key = ?').bind(key).run();
    return { cancelado:true };
  }
  if (method !== 'POST') error(405, 'Método indisponível.');
  const { partes } = await readJson(request);
  if (!Array.isArray(partes) || partes.length !== partCount ||
    partes.some((p, index) => p?.partNumber !== index + 1 || typeof p.etag !== 'string' || p.etag.length > 128)) {
    error(422, 'Informe todas as partes recebidas na ordem de envio.');
  }
  const current = await currentRecord(env.DB, data.path);
  if ((current?.value ?? null) !== data.prior) error(409, 'Outra sessão alterou o arquivo.');
  const object = await upload.complete(partes);
  if (object.size !== data.size) {
    await bucket.delete(storedKey);
    error(422, 'O tamanho final difere do tamanho esperado.');
  }
  const result = await publishFile(env, current, {
    caminho:data.path, versao:id, bytes:object.size, atualizado:new Date().toISOString(),
  }, url.origin);
  await env.DB.prepare('DELETE FROM central_config WHERE key = ?').bind(key).run();
  return result;
}

export function uploadPage(signedIn) {
  return `<!doctype html><html lang="pt-BR"><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>Enviar arquivo · Controle Geral PGS</title><link rel="stylesheet" href="/portal.css"><body><main>
<h1>Enviar arquivo ao PGS</h1><p>Até 512 MiB por arquivo.</p>
${signedIn ? `<form id="upload"><label for="file">Arquivo</label><input required id="file" type="file">
<label for="path">Caminho no PGS</label><input required id="path" maxlength="240" placeholder="Ex. imagens/icone.png">
<label for="version">Versão atual para substituir um arquivo</label><input id="version" maxlength="36" placeholder="Deixe vazio para criar">
<button type="submit">Enviar</button></form><p id="feedback" role="status"></p><script src="/arquivos/envio.js" defer></script>` :
  '<p>Abra uma sessão de edição da Central antes de enviar um arquivo.</p><a href="/parear">Entrar na Central</a>'}
<p><a href="/">Voltar à Central</a></p></main></body></html>`;
}

export const uploadPageScript = `
const form = document.getElementById('upload');
const input = document.getElementById('file');
const path = document.getElementById('path');
const version = document.getElementById('version');
const feedback = document.getElementById('feedback');
async function send(url, method, body, contentType) {
  const response = await fetch(url, { method, body, headers:{ 'Content-Type':contentType } });
  const data = await response.json();
  if (!response.ok) throw Error(data.error ?? 'Não foi possível enviar o arquivo.');
  return data;
}
async function sendInParts(file) {
  const route = '/api/arquivos/partes';
  const session = await send(route, 'POST', JSON.stringify({
    caminho:path.value, versao:version.value || undefined, bytes:file.size,
  }), 'application/json');
  const target = route + '?id=' + encodeURIComponent(session.id);
  const parts = [];
  try {
    for (let offset = 0; offset < file.size; offset += session.tamanho_parte) {
      const part = file.slice(offset, offset + session.tamanho_parte);
      parts.push(await send(target + '&parte=' + (parts.length + 1), 'PUT', part, 'application/octet-stream'));
      feedback.textContent = 'Enviando… ' + Math.round(100 * (offset + part.size) / file.size) + '%';
    }
    return await send(target, 'POST', JSON.stringify({ partes:parts }), 'application/json');
  } catch (error) {
    await fetch(target, { method:'DELETE' }).catch(() => {});
    throw error;
  }
}
path.value = new URLSearchParams(location.search).get('caminho') ?? '';
input.addEventListener('change', () => { if (!path.value && input.files[0]) path.value = input.files[0].name; });
form.addEventListener('submit', async event => {
  event.preventDefault();
  const file = input.files[0];
  const button = form.querySelector('button');
  if (!file || file.size > ${maxFileBytes}) {
    feedback.textContent = 'Selecione um arquivo de até 512 MiB.';
    return;
  }
  button.disabled = true;
  feedback.textContent = 'Enviando…';
  const params = new URLSearchParams({ caminho: path.value });
  if (version.value) params.set('versao', version.value);
  try {
    const data = file.size <= ${maxBrowserBytes}
      ? await send('/api/arquivos?' + params, 'PUT', file, 'application/octet-stream')
      : await sendInParts(file);
    feedback.textContent = data.caminho + ' gravado (' + data.bytes + ' bytes). Versão: ' + data.versao;
    version.value = data.versao;
  } catch (error) {
    feedback.textContent = error.message;
  } finally {
    button.disabled = false;
  }
});
`;

export async function saveBackup(env, state, origin) {
  const key = snapshotKey(state.revision);
  const payload = JSON.stringify(state);
  const put = await getBucket(env).put(key, payload, { onlyIf: { etagDoesNotMatch: '*' } });
  return {
    revisao: state.revision, total: state.tasks.length,
    gravado: Boolean(put), download: origin + '/api/backups/' + state.revision,
  };
}

export async function fetchBackup(env, revision) {
  return download(await getBucket(env).get(snapshotKey(revision)), 'PGS-Central-r' + revision + '.json');
}
