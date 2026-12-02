import { execFile } from 'node:child_process';
import { access, mkdtemp, readFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { createInterface } from 'node:readline';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';

const root = fileURLToPath(new URL('..', import.meta.url));
const runFile = promisify(execFile);
const windows = process.platform === 'win32';
const python = process.env.PGS_PYTHON || (windows ? 'python.exe' : 'python3');
const npmArgs = windows ? [join(dirname(process.execPath), 'node_modules', 'npm', 'bin', 'npm-cli.js')] : [];
const version = '1.0.0';
const recipes = {
  hundo: {
    description: 'Executa os testes locais do Worker Hundo com dados simulados.',
    command: process.execPath,
    args: ['--test', 'tools/hundo-feed/cloudflare/worker.test.mjs'],
    cwd: root,
  },
  site: {
    description: 'Compila o site PGS com as dependências já instaladas.',
    command: windows ? process.execPath : 'npm',
    args: [...npmArgs, 'run', 'build'],
    cwd: join(root, 'website'),
  },
  android: {
    description: 'Compila a prévia Android local dos controles do PGS.',
    command: python,
    args: ['-B', 'pgs/build.py'],
    cwd: root,
  },
};

async function runRecipe(name) {
  if (!Object.hasOwn(recipes, name)) throw new Error('Verificação desconhecida.');
  const { command, args, cwd } = recipes[name];
  const result = await runFile(command, args, {
    cwd, timeout: 180_000, maxBuffer: 2_000_000, windowsHide: true,
  });
  return result.stdout.trim();
}

async function localAnswer(prompt) {
  const backend = process.env.PGS_LOCAL_AI || 'llama';
  if (backend !== 'llama' && backend !== 'ollama') throw new Error('Modelo local inválido.');
  const ollama = backend === 'ollama';
  const model = process.env.PGS_LOCAL_MODEL || (ollama ? 'qwen2.5-coder:1.5b' : 'pgs-local');
  if (ollama && model.includes('cloud')) throw new Error('Selecione um modelo local do Ollama.');
  const response = await fetch(ollama ? 'http://127.0.0.1:11434/api/chat' :
    'http://127.0.0.1:8787/v1/chat/completions', {
    method: 'POST',
    redirect: 'error',
    headers: { 'Content-Type': 'application/json' },
    signal: AbortSignal.timeout(120_000),
    body: JSON.stringify({
      model, stream: false, messages: [{ role: 'user', content: prompt }],
      ...(ollama ? { options: { num_predict: 350 } } : { max_tokens: 350 }),
    }),
  });
  if (!response.ok) throw new Error(`Modelo local retornou HTTP ${response.status}.`);
  const body = await response.json();
  const answer = ollama ? body.message?.content : body.choices?.[0]?.message?.content;
  if (!answer?.trim()) throw new Error('O modelo local retornou uma resposta vazia.');
  return {
    provider: backend, model, answer: answer.trim(),
    inputTokens: ollama ? body.prompt_eval_count : body.usage?.prompt_tokens,
    outputTokens: ollama ? body.eval_count : body.usage?.completion_tokens,
  };
}

async function copilotAnswer(prompt) {
  const scratch = await mkdtemp(join(tmpdir(), 'pgs-copilot-'));
  try {
    const usagePath = join(scratch, 'usage.json');
    const { stdout } = await runFile('copilot', [
      '--trust-folder', '--disable-builtin-mcps', '--available-tools', 'pgs_no_tools',
      '--no-ask-user', '--no-auto-update', '--no-custom-instructions', '--no-color', '--silent',
      '--usage-output-file', usagePath, '--prompt', prompt,
    ], { cwd: scratch, timeout: 120_000, maxBuffer: 1_000_000, windowsHide: true });
    const usage = JSON.parse(await readFile(usagePath, 'utf8'));
    if (!stdout.trim() || !usage.currentModel) throw new Error('Resposta do Copilot não verificada.');
    return {
      provider: 'copilot', model: usage.currentModel, answer: stdout.trim(),
      inputTokens: usage.lastCallInputTokens, outputTokens: usage.lastCallOutputTokens,
      aiCredits: Number.isFinite(usage.totalNanoAiu) ? usage.totalNanoAiu / 1e9 : undefined,
    };
  } finally {
    await rm(scratch, { recursive: true, force: true });
  }
}

async function ask(promptPath, { cloud = false, cross = false } = {}) {
  const prompt = (await readFile(promptPath, 'utf8')).trim();
  if (!prompt || prompt.length > 6_000 || prompt.includes('\0')) {
    throw new Error('Use um arquivo de texto com 1 a 6.000 caracteres.');
  }
  const call = async (provider, work) => {
    try { return await work(prompt); }
    catch (error) { return { provider, error: error.code || error.cause?.code || 'provedor indisponível' }; }
  };
  if (cross) return Promise.all([call('local', localAnswer), call('copilot', copilotAnswer)]);
  const local = await call('local', localAnswer);
  return !local.error || !cloud ? [local] : [local, await call('copilot', copilotAnswer)];
}

async function serveMcp() {
  const supported = ['2025-11-25', '2025-06-18', '2025-03-26', '2024-11-05'];
  const inputSchema = { type: 'object', properties: {}, additionalProperties: false };
  const tools = ['hundo', 'site'].map(name => ({
    name, description: recipes[name].description, inputSchema,
  }));
  const input = createInterface({ input: process.stdin, crlfDelay: Infinity });
  for await (const line of input) {
    let request;
    const send = fields => console.log(JSON.stringify({ jsonrpc: '2.0', id: request?.id ?? null, ...fields }));
    try { request = JSON.parse(line); }
    catch { send({ error: { code: -32700, message: 'Invalid JSON' } }); continue; }
    if (request?.jsonrpc !== '2.0' || typeof request.method !== 'string') {
      send({ error: { code: -32600, message: 'Invalid request' } });
      continue;
    }
    if (!Object.hasOwn(request, 'id')) continue;
    const { method, params } = request;
    if (method === 'initialize') {
      const wanted = params?.protocolVersion;
      send({ result: {
        protocolVersion: supported.includes(wanted) ? wanted : supported[0],
        serverInfo: { name: 'pgs-dev', version }, capabilities: { tools: {} },
      } });
    } else if (method === 'ping') {
      send({ result: {} });
    } else if (method === 'tools/list') {
      send({ result: { tools } });
    } else if (method === 'tools/call') {
      if (!tools.some(tool => tool.name === params?.name) ||
          Object.keys(params?.arguments ?? {}).length) {
        send({ error: { code: -32602, message: 'Invalid tool or arguments' } });
        continue;
      }
      try {
        send({ result: { content: [{ type: 'text', text: await runRecipe(params.name) }] } });
      } catch (error) {
        send({ result: { isError: true, content: [{ type: 'text', text: String(error.stderr || error.message).slice(-8000) }] } });
      }
    } else {
      send({ error: { code: -32601, message: 'Method not found' } });
    }
  }
}

const [action, argument, ...flags] = process.argv.slice(2);
try {
  if (action === 'mcp') {
    await serveMcp();
  } else if (action === 'check') {
    await access(join(root, 'website', 'package.json'));
    console.log(await runRecipe(argument));
  } else if (['ask', 'review'].includes(action) && argument && flags.every(flag => flag === '--cloud')) {
    const cloud = flags.includes('--cloud');
    if (action === 'review' && !cloud) throw new Error('A revisão cruzada exige --cloud para enviar o texto ao Copilot.');
    const answers = await ask(argument, { cloud, cross: action === 'review' });
    console.log(JSON.stringify(answers, null, 2));
    if (action === 'review' ? answers.some(answer => answer.error) : answers.every(answer => answer.error)) {
      process.exitCode = 1;
    }
  } else {
    console.log('node tools/pgs-dev.mjs check hundo|site|android\nnode tools/pgs-dev.mjs ask arquivo.txt [--cloud]\nnode tools/pgs-dev.mjs review arquivo.txt --cloud\nnode tools/pgs-dev.mjs mcp');
    if (action && action !== '--help') process.exitCode = 2;
  }
} catch (error) {
  console.error(error.stderr || error.message);
  process.exitCode = 1;
}
