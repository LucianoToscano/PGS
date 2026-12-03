export function landing(signedIn) {
  return `<!doctype html><html lang="pt-BR"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="robots" content="noindex,nofollow"><title>Central PGS</title><link rel="stylesheet" href="/portal.css"><script src="/portal.js" defer></script></head>
<body><main aria-labelledby="title"><h1 id="title">Central PGS</h1>
${signedIn ? `<p>Aguardando a importação da Central PGS.</p><div class="actions"><button id="invite" type="button">Conectar outro dispositivo</button><button id="logout" class="secondary" type="button">Sair</button></div><div id="share" hidden><label for="link">Convite de uso único · válido por 10 minutos</label><input id="link" type="url" readonly><button id="copy" type="button">Copiar link</button></div>` :
  `<form id="login"><label for="code">Convite de acesso</label><input id="code" name="code" placeholder="Cole o código ou link do convite" autocomplete="off" autocapitalize="off" spellcheck="false" required><button type="submit">Entrar</button></form><details id="first"><summary>Solicitar acesso</summary><p>Envie o código de aprovação na conversa do projeto. Volte a esta página após a aprovação.</p><button id="request" type="button">Gerar código de aprovação</button><div id="approval" hidden><label for="fingerprint">Código de aprovação</label><input id="fingerprint" type="text" readonly><button id="continue" type="button">Confirmar acesso</button></div></details>`}<p id="message" role="status"></p></main></body></html>`;
}

export const style = `
:root{color-scheme:light;font-family:system-ui,sans-serif;color:#18251e;background:#f4f7f5}
*{box-sizing:border-box}body{margin:0;min-height:100dvh;display:grid;place-items:center;padding:1rem}
main{width:min(100%,29rem);background:#fff;border:1px solid #dde5df;border-radius:1.1rem;padding:clamp(1rem,6vw,2rem)}
h1{margin:0 0 1.1rem;font-size:1.5rem}p{line-height:1.5}form,#share{margin-block:1rem;display:grid;gap:.55rem}
[hidden]{display:none!important}label{font-weight:650}input,button{font:inherit;border-radius:.55rem;min-height:2.75rem;padding:.6rem .8rem}
input{width:100%;border:1px solid #889890}button{border:0;background:#146446;color:#fff;font-weight:700;cursor:pointer}button:disabled{opacity:.6}
button.secondary{color:#234832;background:#edf3ee}.actions{display:flex;gap:.6rem;flex-wrap:wrap}#message{margin-bottom:0;color:#395e49}#message:empty{display:none}
#first summary{cursor:pointer;color:#234832}#approval{display:grid;gap:.55rem;margin-top:.7rem}
`;

export const script = `
const message = document.getElementById('message');
const login = document.getElementById('login');
const field = document.getElementById('code');
const fragment = location.hash.slice(1);
let returnTo = '/';
try {
  const target = new URL(new URLSearchParams(location.search).get('continuar') || '/', location.origin);
  if (target.origin === location.origin && target.pathname === '/oauth/authorize') returnTo = target.pathname + target.search;
} catch {}
if (fragment) {
  history.replaceState(null, '', location.pathname + location.search);
  if (field && /^[0-9a-f]{64}$/.test(fragment)) field.value = fragment;
}

async function call(path, body) {
  const options = { method: 'POST', cache: 'no-store' };
  if (body) {
    options.headers = { 'Content-Type': 'application/json' };
    options.body = JSON.stringify(body);
  }
  const response = await fetch(path, options);
  if (response.status === 204) return {};
  const result = await response.json();
  if (!response.ok) throw new Error(result.error);
  return result;
}

async function act(button, work) {
  button.disabled = true;
  message.textContent = '';
  try {
    await work();
  } catch (error) {
    message.textContent = error instanceof TypeError ? 'Falha de conexão. Tente novamente.' : error.message;
  } finally {
    button.disabled = false;
  }
}

if (login) login.onsubmit = event => {
  event.preventDefault();
  act(login.querySelector('button'), async () => {
    let code = field.value.trim();
    try {
      const url = new URL(code);
      if (url.origin === location.origin) code = url.hash.slice(1);
    } catch {}
    await call('/api/pair', { code });
    location.replace(returnTo);
  });
};

const request = document.getElementById('request');
if (request) {
  const key = 'pgs-pairing-request';
  const hex = bytes => Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('');
  const approval = document.getElementById('approval');
  const fingerprint = document.getElementById('fingerprint');
  const complete = document.getElementById('continue');
  let pending = sessionStorage.getItem(key);
  async function present() {
    const hash = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(pending));
    fingerprint.value = hex(new Uint8Array(hash));
    approval.hidden = false;
    document.getElementById('first').open = true;
  }
  if (pending) present();
  request.onclick = () => act(request, async () => {
    pending ||= hex(crypto.getRandomValues(new Uint8Array(32)));
    sessionStorage.setItem(key, pending);
    await present();
    fingerprint.select();
  });
  complete.onclick = () => act(complete, async () => {
    await call('/api/pair', { code: pending });
    sessionStorage.removeItem(key);
    location.replace(returnTo);
  });
}

const invite = document.getElementById('invite');
if (invite) {
  const share = document.getElementById('share');
  const link = document.getElementById('link');
  let expires;
  invite.onclick = () => act(invite, async () => {
    const result = await call('/api/invites');
    link.value = location.origin + '/parear#' + result.code;
    share.hidden = false;
    clearTimeout(expires);
    expires = setTimeout(() => {
      link.value = '';
      share.hidden = true;
    }, result.expiresIn * 1000);
  });
  const copy = document.getElementById('copy');
  copy.onclick = () => act(copy, async () => {
    link.select();
    await navigator.clipboard.writeText(link.value);
    message.textContent = 'Convite copiado.';
  });
  const logout = document.getElementById('logout');
  logout.onclick = () => act(logout, async () => {
    await call('/api/logout');
    location.replace('/');
  });
}
`;
