// Static private operator console for PGS LiveShare.
// Holds zero player data or secrets at rest; requires in-memory Bearer ADMIN_SECRET for every API call.
// CSP blocks all external connections (connect-src 'self', img-src 'self' data:) so viewport coordinates
// are never leaked to third-party map tile providers.

export const ADMIN_CSP = [
  "default-src 'none'",
  "script-src 'unsafe-inline'",
  "style-src 'unsafe-inline'",
  "img-src 'self' data:",
  "connect-src 'self'",
  "base-uri 'none'",
  "form-action 'none'",
  "frame-ancestors 'none'"
].join("; ");

// Exported for offline tests and embedded in the static browser shell.
export function createAdminRequestGate() {
  let generation = 0, controller = new AbortController();
  return {
    snapshot: () => ({generation, signal: controller.signal}),
    valid: snapshot => snapshot.generation === generation && !snapshot.signal.aborted,
    reset() { controller.abort(); generation++; controller = new AbortController(); }
  };
}

export function adminPanelHtml() {
  return `<!doctype html>
<html lang="pt-BR">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="robots" content="noindex,nofollow,noarchive">
<title>PGS LiveShare — Painel Privado</title>
<style>
:root{
  --bg:#090d16;--panel:#111827;--panel2:#172135;--border:#24324d;
  --text:#e6edf7;--muted:#93a4c3;--accent:#38bdf8;--accent2:#22c55e;
  --warn:#f59e0b;--danger:#ef4444;--shiny:#facc15;--hundo:#a855f7;
}
*{box-sizing:border-box}
body{margin:0;background:var(--bg);color:var(--text);font:14px/1.45 system-ui,-apple-system,Segoe UI,Roboto,sans-serif}
header{display:flex;flex-wrap:wrap;gap:12px;align-items:center;justify-content:space-between;padding:12px 18px;background:var(--panel);border-bottom:1px solid var(--border)}
.brand{display:flex;align-items:center;gap:10px;font-weight:700;font-size:16px}
.badge{padding:3px 9px;border-radius:999px;font-size:12px;font-weight:600;background:var(--panel2);border:1px solid var(--border);color:var(--muted)}
.badge.ok{color:#86efac;border-color:#166534;background:#052e16}
.badge.closed{color:#fcd34d;border-color:#92400e;background:#451a03}
.controls{display:flex;flex-wrap:wrap;gap:8px;align-items:center}
input,select,button{background:var(--panel2);color:var(--text);border:1px solid var(--border);border-radius:8px;padding:7px 10px;font:inherit}
input:focus,select:focus,button:focus{outline:2px solid var(--accent);outline-offset:1px}
button{cursor:pointer;font-weight:600}
button.primary{background:#0284c7;border-color:#0ea5e9;color:#fff}
button.success{background:#15803d;border-color:#22c55e;color:#fff}
button.danger{background:#7f1d1d;border-color:#ef4444;color:#fecaca}
button:disabled{opacity:.5;cursor:not-allowed}
main{display:grid;grid-template-columns:minmax(320px,1.25fr) minmax(320px,1fr);gap:14px;padding:14px;max-width:1680px;margin:0 auto}
@media(max-width:1024px){main{grid-template-columns:1fr}}
.card{background:var(--panel);border:1px solid var(--border);border-radius:12px;padding:14px;display:flex;flex-direction:column;gap:10px}
.card h2{margin:0;font-size:15px;display:flex;align-items:center;justify-content:space-between;gap:8px}
.kpis{display:grid;grid-template-columns:repeat(auto-fit,minmax(125px,1fr));gap:8px}
.kpi{background:var(--panel2);border:1px solid var(--border);border-radius:10px;padding:9px 11px}
.kpi .label{font-size:11px;color:var(--muted);text-transform:uppercase;letter-spacing:.04em}
.kpi .val{font-size:20px;font-weight:700;margin-top:2px}
.map-wrap{position:relative;height:430px;background:#060b14;border:1px solid var(--border);border-radius:10px;overflow:hidden}
canvas{width:100%;height:100%;display:block;cursor:grab}
canvas:active{cursor:grabbing}
.map-tools{position:absolute;top:10px;right:10px;display:flex;flex-direction:column;gap:6px}
.map-legend{position:absolute;bottom:10px;left:10px;right:10px;display:flex;flex-wrap:wrap;gap:8px;padding:6px 10px;background:rgba(9,13,22,.86);border:1px solid var(--border);border-radius:8px;font-size:12px;color:var(--muted)}
.dot{display:inline-block;width:9px;height:9px;border-radius:50%;margin-right:5px;vertical-align:middle}
.filters{display:grid;grid-template-columns:repeat(auto-fit,minmax(125px,1fr));gap:8px;align-items:end}
.filters label{display:flex;flex-direction:column;gap:4px;font-size:12px;color:var(--muted)}
.check-row{display:flex;flex-wrap:wrap;gap:12px;align-items:center;font-size:13px}
.check-row label{display:inline-flex;align-items:center;gap:6px;cursor:pointer}
.list{max-height:290px;overflow:auto;border:1px solid var(--border);border-radius:8px}
table{width:100%;border-collapse:collapse;font-size:13px}
th,td{padding:7px 9px;text-align:left;border-bottom:1px solid var(--border);white-space:nowrap}
th{position:sticky;top:0;background:var(--panel2);color:var(--muted);font-size:11px;text-transform:uppercase}
tr.selectable{cursor:pointer}
tr.selectable:hover{background:rgba(56,189,248,.09)}
.tag{display:inline-block;padding:1px 6px;border-radius:6px;font-size:11px;font-weight:700}
.tag.hundo{background:rgba(168,85,247,.22);color:#e9d5ff;border:1px solid #9333ea}
.tag.shiny{background:rgba(250,204,21,.2);color:#fef08a;border:1px solid #ca8a04}
.invite-box{display:flex;flex-wrap:wrap;gap:8px;align-items:center;padding:10px;background:var(--panel2);border:1px dashed var(--border);border-radius:8px}
code.secret-code{font-family:ui-monospace,SFMono-Regular,Consolas,monospace;font-size:12px;word-break:break-all;color:#7dd3fc}
.notice{font-size:12px;color:var(--muted)}
.status-msg{font-size:13px;color:var(--accent)}
.status-msg.err{color:#fca5a5}
.selected-box{padding:9px 11px;background:var(--panel2);border:1px solid var(--border);border-radius:8px;font-size:13px;display:flex;flex-wrap:wrap;justify-content:space-between;align-items:center;gap:8px}
</style>
</head>
<body>
<header>
  <div class="brand">
    <span>PGS LiveShare</span>
    <span class="badge" id="srvState">Desconectado</span>
    <span class="badge" id="asOfBadge">—</span>
  </div>
  <div class="controls">
    <input id="adminToken" type="password" autocomplete="off" spellcheck="false" placeholder="ADMIN_SECRET (somente memória)" style="min-width:230px">
    <button class="primary" id="btnLoad">Carregar mapa</button>
    <label style="display:inline-flex;align-items:center;gap:5px;font-size:12px;color:var(--muted)">
      <input type="checkbox" id="autoRefresh"> 15 s
    </label>
    <button id="btnLang" title="Alternar idioma">PT / EN</button>
    <button class="danger" id="btnLock">Bloquear</button>
  </div>
</header>

<main>
  <section class="card">
    <h2>
      <span data-i18n="mapTitle">Mapa vetorial privado (zero rede externa)</span>
      <span class="status-msg" id="statusMsg"></span>
    </h2>
    <div class="kpis">
      <div class="kpi"><div class="label" data-i18n="kpiPos">Posições (120s)</div><div class="val" id="kPos">0</div></div>
      <div class="kpi"><div class="label" data-i18n="kpiCat">Capturas (7d)</div><div class="val" id="kCat">0</div></div>
      <div class="kpi"><div class="label" data-i18n="kpiEnc">Encontros (7d)</div><div class="val" id="kEnc">0</div></div>
      <div class="kpi"><div class="label">100% IV</div><div class="val" id="kHundo">0</div></div>
      <div class="kpi"><div class="label">Shiny / Shundo</div><div class="val" id="kShiny">0 / 0</div></div>
      <div class="kpi"><div class="label" data-i18n="kpiInstalls">Instalações</div><div class="val" id="kInstalls">—</div></div>
    </div>
    <div class="map-wrap">
      <canvas id="mapCanvas" width="900" height="430"></canvas>
      <div class="map-tools">
        <button id="zoomIn" title="Zoom +">+</button>
        <button id="zoomOut" title="Zoom −">−</button>
        <button id="zoomFit" title="Ajustar aos pontos">⊡</button>
      </div>
      <div class="map-legend">
        <span><i class="dot" style="background:#38bdf8"></i><span data-i18n="legPos">Posição ativa</span></span>
        <span><i class="dot" style="background:#22c55e"></i><span data-i18n="legCatch">Captura com local</span></span>
        <span><i class="dot" style="background:transparent;border:2px solid #38bdf8"></i><span data-i18n="legEnc">Encontro não capturado</span></span>
        <span><i class="dot" style="background:#a855f7"></i>100% IV</span>
        <span><i class="dot" style="background:#facc15"></i>Shiny</span>
        <span data-i18n="legPrivacy">Nenhum tile externo é requisitado (CSP isolada).</span>
      </div>
    </div>
    <div class="selected-box" id="selectedBox">
      <span id="selectedText" data-i18n="selectHint">Toque em um marcador ou linha para inspecionar e copiar coordenadas.</span>
      <div style="display:flex;gap:6px">
        <button id="btnCopyCoords" disabled data-i18n="copyCoords">Copiar lat, lon</button>
        <button id="btnCopyGeo" disabled>Copiar geo:</button>
      </div>
    </div>
    <div class="invite-box">
      <button class="success" id="btnInvite" data-i18n="issueInvite">Emitir convite único (10 min)</button>
      <code class="secret-code" id="inviteOut" data-i18n="inviteHint">Convite administrativo descartável para clientes antigos. O aplicativo atual usa cadastro automático após aceite.</code>
      <button id="btnCopyInvite" disabled data-i18n="copy">Copiar</button>
    </div>
  </section>

  <section class="card">
    <h2 data-i18n="filtersTitle">Filtros, posições ativas e capturas consentidas</h2>
    <div class="filters">
      <label><span data-i18n="fDex">Espécie (#Dex)</span><input id="fDex" type="number" min="1" max="1025" placeholder="Ex: 25"></label>
      <label><span data-i18n="fMinIv">IV mín (%)</span><input id="fMinIv" type="number" min="0" max="100" value="0"></label>
      <label><span data-i18n="fKind">Origem</span>
        <select id="fKind">
          <option value="">Todas</option>
          <option value="wild">wild</option>
          <option value="raid">raid</option>
          <option value="rocket">rocket</option>
          <option value="max">max</option>
          <option value="incense">incense</option>
          <option value="lure">lure</option>
          <option value="egg">egg</option>
          <option value="photobomb">photobomb</option>
          <option value="other">other</option>
        </select>
      </label>
      <label><span data-i18n="fAlias">Apelido / instalação</span><input id="fAlias" type="text" maxlength="24" placeholder="PGS-..."></label>
    </div>
    <div class="check-row">
      <label><input type="checkbox" id="fHundo"> <span data-i18n="onlyHundo">Somente 100% IV (15/15/15)</span></label>
      <label><input type="checkbox" id="fShiny"> <span data-i18n="onlyShiny">Somente Shiny</span></label>
      <label><input type="checkbox" id="fLocated"> <span data-i18n="onlyLocated">Somente com coordenadas</span></label>
    </div>

    <strong data-i18n="posTableTitle">Posições virtuais ativas (TTL 120 s)</strong>
    <div class="list" style="max-height:145px">
      <table>
        <thead><tr><th>Apelido</th><th>Atividade</th><th>Coordenadas</th><th>Idade</th></tr></thead>
        <tbody id="posBody"><tr><td colspan="4" class="notice">—</td></tr></tbody>
      </table>
    </div>

    <strong data-i18n="catTableTitle">Capturas consentidas recentes (TTL 7 dias)</strong>
    <div class="list">
      <table>
        <thead><tr><th>#Dex</th><th>IV</th><th>CP / Nível</th><th>Origem</th><th>Apelido</th><th>Local / Hora</th></tr></thead>
        <tbody id="catBody"><tr><td colspan="6" class="notice">—</td></tr></tbody>
      </table>
    </div>

    <strong data-i18n="encTableTitle">Encontros consentidos recentes, ainda não capturados (TTL 7 dias)</strong>
    <div class="list">
      <table>
        <thead><tr><th>#Dex</th><th>IV</th><th>CP / Nível</th><th>Origem</th><th>Apelido</th><th>Local / Hora</th></tr></thead>
        <tbody id="encBody"><tr><td colspan="6" class="notice">—</td></tr></tbody>
      </table>
    </div>
    <div class="notice" data-i18n="footerNote">
      Segurança PGS: token administrativo vive apenas na RAM desta aba. Sem GPS físico, conta do jogo ou fallback externo.
    </div>
  </section>
</main>

<script>
(() => {
  const I18N = {
    pt: {
      mapTitle: "Mapa vetorial privado (zero rede externa)",
      kpiPos: "Posições (120s)", kpiCat: "Capturas (7d)", kpiEnc: "Encontros (7d)", kpiInstalls: "Instalações",
      legPos: "Posição ativa", legCatch: "Captura com local", legEnc: "Encontro não capturado",
      legPrivacy: "Nenhum tile externo é requisitado (CSP isolada).",
      selectHint: "Toque em um marcador ou linha para inspecionar e copiar coordenadas.",
      copyCoords: "Copiar lat, lon", issueInvite: "Emitir convite único (10 min)",
      inviteHint: "Convite administrativo descartável para clientes antigos. O aplicativo atual usa cadastro automático após aceite.",
      copy: "Copiar", filtersTitle: "Filtros, posições ativas e capturas consentidas",
      fDex: "Espécie (#Dex)", fMinIv: "IV mín (%)", fKind: "Origem", fAlias: "Apelido / instalação",
      onlyHundo: "Somente 100% IV (15/15/15)", onlyShiny: "Somente Shiny", onlyLocated: "Somente com coordenadas",
      posTableTitle: "Posições virtuais ativas (TTL 120 s)",
      catTableTitle: "Capturas consentidas recentes (TTL 7 dias)",
      encTableTitle: "Encontros consentidos recentes, ainda não capturados (TTL 7 dias)",
      footerNote: "Segurança PGS: token administrativo vive apenas na RAM desta aba. Sem GPS físico, conta do jogo ou fallback externo.",
      disconnected: "Desconectado", liveOn: "LIVE_ENABLED=true", liveOff: "Fechado (LIVE_ENABLED=false)",
      enterSecret: "Informe o ADMIN_SECRET.", unauthorized: "Não autorizado (401).",
      disabled503: "Serviço fechado (LIVE_ENABLED=false). Convites desabilitados.",
      locked: "Sessão limpa da memória."
    },
    en: {
      mapTitle: "Private vector map (zero external network)",
      kpiPos: "Positions (120s)", kpiCat: "Catches (7d)", kpiEnc: "Encounters (7d)", kpiInstalls: "Installations",
      legPos: "Active position", legCatch: "Located catch", legEnc: "Uncaught encounter",
      legPrivacy: "No third-party map tiles requested (isolated CSP).",
      selectHint: "Click any marker or table row to inspect and copy coordinates.",
      copyCoords: "Copy lat, lon", issueInvite: "Issue single-use invite (10 min)",
      inviteHint: "Single-use administrative invitation for legacy clients. The current app registers automatically after consent.",
      copy: "Copy", filtersTitle: "Filters, active positions and consented catches",
      fDex: "Species (#Dex)", fMinIv: "Min IV (%)", fKind: "Kind", fAlias: "Nickname / install",
      onlyHundo: "100% IV only (15/15/15)", onlyShiny: "Shiny only", onlyLocated: "With coordinates only",
      posTableTitle: "Active virtual positions (120 s TTL)",
      catTableTitle: "Recent consented catches (7-day TTL)",
      encTableTitle: "Recent consented encounters, not yet caught (7-day TTL)",
      footerNote: "PGS security: admin secret stays only in tab RAM. No physical GPS, game account or external fallback.",
      disconnected: "Disconnected", liveOn: "LIVE_ENABLED=true", liveOff: "Closed (LIVE_ENABLED=false)",
      enterSecret: "Enter ADMIN_SECRET first.", unauthorized: "Unauthorized (401).",
      disabled503: "Service closed (LIVE_ENABLED=false). Invites disabled.",
      locked: "Session wiped from memory."
    }
  };

  let lang = "pt";
  let secret = "";
  const requestGate = ${createAdminRequestGate.toString()}();
  let state = { positions: [], catches: [], encounters: [], as_of: 0, stats: null };
  let selected = null;
  let lastInvite = "";
  let inviteTimer = null;
  let refreshTimer = null;
  let view = { centerLon: 0, centerLat: 15, zoom: 1.35, dragging: false, lastX: 0, lastY: 0 };
  let plotted = [];

  const $ = id => document.getElementById(id);
  const t = k => I18N[lang][k] || k;

  function applyLang() {
    document.querySelectorAll("[data-i18n]").forEach(el => { el.textContent = t(el.dataset.i18n); });
    if (!secret) $("srvState").textContent = t("disconnected");
    render();
  }

  function setStatus(msg, err = false) {
    const el = $("statusMsg");
    el.textContent = msg || "";
    el.className = err ? "status-msg err" : "status-msg";
  }

  function readToken() {
    const typed = $("adminToken").value.trim();
    if (typed) {
      if (typed !== secret) {
        clearSession();
        secret = typed;
      }
      $("adminToken").value = "";
    }
    return secret;
  }

  function ivSum(iv) {
    return Array.isArray(iv) && iv.length === 3 ? iv[0] + iv[1] + iv[2] : 0;
  }
  function ivPct(iv) {
    return Math.round((ivSum(iv) / 45) * 1000) / 10;
  }
  function isHundo(iv) {
    return Array.isArray(iv) && iv.length === 3 && iv[0] === 15 && iv[1] === 15 && iv[2] === 15;
  }

  function filteredData() {
    const dex = Number($("fDex").value) || 0;
    const minIv = Number($("fMinIv").value) || 0;
    const kind = $("fKind").value;
    const alias = $("fAlias").value.trim().toLowerCase();
    const onlyH = $("fHundo").checked;
    const onlyS = $("fShiny").checked;
    const onlyL = $("fLocated").checked;

    const positions = state.positions.filter(p => !alias || String(p.alias || "").toLowerCase().includes(alias));
    const catches = state.catches.filter(c => {
      if (dex && c.dex !== dex) return false;
      if (minIv > 0 && ivPct(c.iv) < minIv) return false;
      if (kind && c.kind !== kind) return false;
      if (alias && !String(c.alias || "").toLowerCase().includes(alias)) return false;
      if (onlyH && !isHundo(c.iv)) return false;
      if (onlyS && !c.shiny) return false;
      if (onlyL && !(typeof c.lat === "number" && typeof c.lon === "number")) return false;
      return true;
    });
    // Caught encounters are shown as catches, never twice: the encounters list is uncaught only.
    const encounters = (state.encounters || []).filter(e => {
      if (e.caught) return false;
      if (dex && e.dex !== dex) return false;
      if (minIv > 0 && ivPct(e.iv) < minIv) return false;
      if (kind && e.kind !== kind) return false;
      if (alias && !String(e.alias || "").toLowerCase().includes(alias)) return false;
      if (onlyH && !isHundo(e.iv)) return false;
      if (onlyS && !e.shiny) return false;
      if (onlyL && !(typeof e.lat === "number" && typeof e.lon === "number")) return false;
      return true;
    });
    return { positions, catches, encounters };
  }

  function project(lat, lon, w, h) {
    const scale = Math.pow(2, view.zoom);
    const x = (w / 2) + ((lon - view.centerLon) / 360) * w * scale;
    const y = (h / 2) - ((lat - view.centerLat) / 180) * h * scale;
    return [x, y];
  }

  function drawMap(positions, catches, encounters) {
    const canvas = $("mapCanvas");
    const ctx = canvas.getContext("2d");
    const w = canvas.width, h = canvas.height;
    ctx.fillStyle = "#060b14";
    ctx.fillRect(0, 0, w, h);

    ctx.strokeStyle = "#142038";
    ctx.lineWidth = 1;
    for (let lon = -180; lon <= 180; lon += 30) {
      const [x] = project(0, lon, w, h);
      if (x >= 0 && x <= w) { ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, h); ctx.stroke(); }
    }
    for (let lat = -60; lat <= 60; lat += 30) {
      const [, y] = project(lat, 0, w, h);
      if (y >= 0 && y <= h) { ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(w, y); ctx.stroke(); }
    }
    ctx.strokeStyle = "#1f3254";
    const [eqX, eqY] = project(0, 0, w, h);
    if (eqY >= 0 && eqY <= h) { ctx.beginPath(); ctx.moveTo(0, eqY); ctx.lineTo(w, eqY); ctx.stroke(); }
    if (eqX >= 0 && eqX <= w) { ctx.beginPath(); ctx.moveTo(eqX, 0); ctx.lineTo(eqX, h); ctx.stroke(); }

    plotted = [];
    for (const c of catches) {
      if (typeof c.lat !== "number" || typeof c.lon !== "number") continue;
      const [x, y] = project(c.lat, c.lon, w, h);
      if (x < -12 || x > w + 12 || y < -12 || y > h + 12) continue;
      const hundo = isHundo(c.iv);
      ctx.beginPath();
      ctx.arc(x, y, hundo || c.shiny ? 6.5 : 5, 0, Math.PI * 2);
      ctx.fillStyle = c.shiny ? "#facc15" : hundo ? "#a855f7" : "#22c55e";
      ctx.fill();
      ctx.strokeStyle = "#090d16";
      ctx.lineWidth = 1.5;
      ctx.stroke();
      plotted.push({ x, y, r: 9, kind: "catch", item: c });
    }

    for (const e of encounters || []) {
      if (typeof e.lat !== "number" || typeof e.lon !== "number") continue;
      const [x, y] = project(e.lat, e.lon, w, h);
      if (x < -12 || x > w + 12 || y < -12 || y > h + 12) continue;
      ctx.beginPath();
      ctx.arc(x, y, 5, 0, Math.PI * 2);
      ctx.strokeStyle = e.shiny ? "#facc15" : "#38bdf8";
      ctx.lineWidth = 2;
      ctx.stroke();
      plotted.push({ x, y, r: 9, kind: "encounter", item: e });
    }

    for (const p of positions) {
      const [x, y] = project(p.lat, p.lon, w, h);
      if (x < -14 || x > w + 14 || y < -14 || y > h + 14) continue;
      ctx.beginPath();
      ctx.arc(x, y, 7.5, 0, Math.PI * 2);
      ctx.fillStyle = "#38bdf8";
      ctx.fill();
      ctx.lineWidth = 2;
      ctx.strokeStyle = "#e0f2fe";
      ctx.stroke();
      ctx.fillStyle = "#cbd5e1";
      ctx.font = "11px system-ui,sans-serif";
      ctx.fillText((p.alias || "PGS") + " [" + p.activity + "]", x + 10, y + 4);
      plotted.push({ x, y, r: 11, kind: "pos", item: p });
    }

    if (selected && typeof selected.lat === "number" && typeof selected.lon === "number") {
      const [sx, sy] = project(selected.lat, selected.lon, w, h);
      ctx.beginPath();
      ctx.arc(sx, sy, 13, 0, Math.PI * 2);
      ctx.strokeStyle = "#f97316";
      ctx.lineWidth = 2;
      ctx.stroke();
    }
  }

  function selectPoint(label, lat, lon) {
    if (typeof lat !== "number" || typeof lon !== "number") {
      selected = null;
      $("selectedText").textContent = label;
      $("btnCopyCoords").disabled = true;
      $("btnCopyGeo").disabled = true;
      return;
    }
    selected = { label, lat, lon };
    $("selectedText").textContent = label + " → " + lat.toFixed(6) + ", " + lon.toFixed(6);
    $("btnCopyCoords").disabled = false;
    $("btnCopyGeo").disabled = false;
  }

  function makeCell(tr, text) {
    const td = document.createElement("td");
    td.textContent = text;
    tr.appendChild(td);
    return td;
  }

  function render() {
    const { positions, catches, encounters } = filteredData();
    const hundos = catches.filter(c => isHundo(c.iv)).length;
    const shinies = catches.filter(c => c.shiny).length;
    const shundos = catches.filter(c => c.shiny && isHundo(c.iv)).length;
    $("kPos").textContent = String(positions.length);
    $("kCat").textContent = String(catches.length);
    $("kEnc").textContent = String(encounters.length);
    $("kHundo").textContent = String(hundos);
    $("kShiny").textContent = shinies + " / " + shundos;
    $("kInstalls").textContent = state.stats ? String(state.stats.installs_total) : "—";

    const posBody = $("posBody");
    posBody.replaceChildren();
    const now = state.as_of || Math.floor(Date.now() / 1000);
    if (!positions.length) {
      const tr = document.createElement("tr");
      const td = makeCell(tr, "—");
      td.colSpan = 4;
      td.className = "notice";
      posBody.appendChild(tr);
    } else {
      for (const p of positions) {
        const tr = document.createElement("tr");
        tr.className = "selectable";
        makeCell(tr, p.alias || "—");
        makeCell(tr, p.activity || "—");
        makeCell(tr, p.lat.toFixed(5) + ", " + p.lon.toFixed(5));
        makeCell(tr, Math.max(0, now - p.ts) + " s");
        tr.addEventListener("click", () => {
          view.centerLat = p.lat; view.centerLon = p.lon; view.zoom = Math.max(view.zoom, 3.2);
          selectPoint((p.alias || "PGS") + " (" + p.activity + ")", p.lat, p.lon);
          drawMap(positions, catches, encounters);
        });
        posBody.appendChild(tr);
      }
    }

    const catBody = $("catBody");
    catBody.replaceChildren();
    if (!catches.length) {
      const tr = document.createElement("tr");
      const td = makeCell(tr, "—");
      td.colSpan = 6;
      td.className = "notice";
      catBody.appendChild(tr);
    } else {
      for (const c of catches) {
        const tr = document.createElement("tr");
        tr.className = "selectable";
        const dexTd = makeCell(tr, "#" + String(c.dex).padStart(3, "0") + (c.form ? " (f" + c.form + ")" : "") + " ");
        if (c.shiny) {
          const s = document.createElement("span");
          s.className = "tag shiny";
          s.textContent = "★";
          dexTd.appendChild(s);
        }
        const ivTd = makeCell(tr, Array.isArray(c.iv) ? c.iv.join("/") + " (" + ivPct(c.iv) + "%)" : "—");
        if (isHundo(c.iv)) {
          ivTd.textContent += " ";
          const h = document.createElement("span");
          h.className = "tag hundo";
          h.textContent = "100%";
          ivTd.appendChild(h);
        }
        makeCell(tr, "CP " + c.cp + " · Lv " + c.level);
        makeCell(tr, c.kind || "other");
        makeCell(tr, c.alias || "—");
        const hasLoc = typeof c.lat === "number" && typeof c.lon === "number";
        const ageMin = Math.max(0, Math.round((now - c.ts) / 60));
        makeCell(tr, (hasLoc ? c.lat.toFixed(4) + "," + c.lon.toFixed(4) + " · " : "sem local · ") + ageMin + "m");
        tr.addEventListener("click", () => {
          if (hasLoc) { view.centerLat = c.lat; view.centerLon = c.lon; view.zoom = Math.max(view.zoom, 3.2); }
          selectPoint("#" + c.dex + " CP " + c.cp + " (" + (c.alias || "PGS") + ")", c.lat, c.lon);
          drawMap(positions, catches, encounters);
        });
        catBody.appendChild(tr);
      }
    }

    const encBody = $("encBody");
    encBody.replaceChildren();
    if (!encounters.length) {
      const tr = document.createElement("tr");
      const td = makeCell(tr, "—");
      td.colSpan = 6;
      td.className = "notice";
      encBody.appendChild(tr);
    } else {
      for (const e of encounters) {
        const tr = document.createElement("tr");
        tr.className = "selectable";
        const dexTd = makeCell(tr, "#" + String(e.dex).padStart(3, "0") + (e.form ? " (f" + e.form + ")" : "") + " ");
        if (e.shiny) {
          const s = document.createElement("span");
          s.className = "tag shiny";
          s.textContent = "★";
          dexTd.appendChild(s);
        }
        const ivTd = makeCell(tr, Array.isArray(e.iv) ? e.iv.join("/") + " (" + ivPct(e.iv) + "%)" : "—");
        if (isHundo(e.iv)) {
          ivTd.textContent += " ";
          const h = document.createElement("span");
          h.className = "tag hundo";
          h.textContent = "100%";
          ivTd.appendChild(h);
        }
        makeCell(tr, (typeof e.cp === "number" ? "CP " + e.cp : "CP —") + " · Lv " + (typeof e.level === "number" ? e.level : "—"));
        makeCell(tr, (e.kind || "other") + " · " + (e.source || "—"));
        makeCell(tr, e.alias || "—");
        const hasLoc = typeof e.lat === "number" && typeof e.lon === "number";
        const ageMin = Math.max(0, Math.round((now - e.ts) / 60));
        makeCell(tr, (hasLoc ? e.lat.toFixed(4) + "," + e.lon.toFixed(4) + " · " : "sem local · ") + ageMin + "m");
        tr.addEventListener("click", () => {
          if (hasLoc) { view.centerLat = e.lat; view.centerLon = e.lon; view.zoom = Math.max(view.zoom, 3.2); }
          selectPoint("#" + e.dex + " encontro (" + (e.alias || "PGS") + ")", e.lat, e.lon);
          drawMap(positions, catches, encounters);
        });
        encBody.appendChild(tr);
      }
    }
    drawMap(positions, catches, encounters);
  }

  function fitBounds() {
    const pts = [
      ...state.positions.map(p => [p.lat, p.lon]),
      ...state.catches.filter(c => typeof c.lat === "number" && typeof c.lon === "number").map(c => [c.lat, c.lon]),
      ...(state.encounters || []).filter(e => !e.caught && typeof e.lat === "number" && typeof e.lon === "number").map(e => [e.lat, e.lon])
    ];
    if (!pts.length) { view = { ...view, centerLat: 15, centerLon: 0, zoom: 1.35 }; render(); return; }
    let minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
    for (const [la, lo] of pts) {
      if (la < minLat) minLat = la; if (la > maxLat) maxLat = la;
      if (lo < minLon) minLon = lo; if (lo > maxLon) maxLon = lo;
    }
    view.centerLat = (minLat + maxLat) / 2;
    view.centerLon = (minLon + maxLon) / 2;
    const span = Math.max(maxLat - minLat, (maxLon - minLon) / 2, 0.02);
    view.zoom = Math.max(1.2, Math.min(8.5, Math.log2(140 / span)));
    render();
  }

  async function loadMap(fit = false) {
    const token = readToken();
    if (!token) { setStatus(t("enterSecret"), true); return; }
    const request = requestGate.snapshot();
    try {
      const res = await fetch("/v1/admin/map", { headers: { Authorization: "Bearer " + token }, cache: "no-store", signal: request.signal });
      if (!requestGate.valid(request)) return;
      if (res.status === 401) { clearSession(); setStatus(t("unauthorized"), true); return; }
      if (!res.ok) { setStatus("HTTP " + res.status, true); return; }
      const data = await res.json();
      if (!requestGate.valid(request)) return;
      state = data;
      const liveOn = state.stats ? state.stats.live_enabled : true;
      const badge = $("srvState");
      badge.textContent = liveOn ? t("liveOn") : t("liveOff");
      badge.className = "badge " + (liveOn ? "ok" : "closed");
      $("asOfBadge").textContent = new Date((state.as_of || 0) * 1000).toLocaleTimeString();
      setStatus("OK");
      if (fit) fitBounds(); else render();
    } catch {
      if (requestGate.valid(request)) setStatus("Erro de conexão", true);
    }
  }

  async function createInvite() {
    const token = readToken();
    if (!token) { setStatus(t("enterSecret"), true); return; }
    const request = requestGate.snapshot();
    try {
      const res = await fetch("/v1/admin/invites", {
        method: "POST",
        headers: { Authorization: "Bearer " + token },
        cache: "no-store",
        signal: request.signal
      });
      if (!requestGate.valid(request)) return;
      if (res.status === 503) { setStatus(t("disabled503"), true); return; }
      if (res.status === 401) { clearSession(); setStatus(t("unauthorized"), true); return; }
      if (!res.ok) { setStatus("HTTP " + res.status, true); return; }
      const body = await res.json();
      if (!requestGate.valid(request)) return;
      lastInvite = body.code || "";
      $("btnCopyInvite").disabled = !lastInvite;
      clearInterval(inviteTimer);
      const tick = () => {
        if (!requestGate.valid(request)) return;
        const left = Math.max(0, body.expires_at - Math.floor(Date.now() / 1000));
        $("inviteOut").textContent = left > 0 ? lastInvite + "  (" + left + " s)" : "Expirado";
        if (left <= 0) { clearInterval(inviteTimer); $("btnCopyInvite").disabled = true; }
      };
      tick();
      inviteTimer = setInterval(tick, 1000);
    } catch {
      if (requestGate.valid(request)) setStatus("Erro ao emitir convite", true);
    }
  }

  $("btnLoad").addEventListener("click", () => loadMap(true));
  $("adminToken").addEventListener("keydown", e => { if (e.key === "Enter") loadMap(true); });
  $("btnInvite").addEventListener("click", createInvite);
  $("btnCopyInvite").addEventListener("click", () => { if (lastInvite) navigator.clipboard?.writeText(lastInvite); });
  $("btnCopyCoords").addEventListener("click", () => {
    if (selected) navigator.clipboard?.writeText(selected.lat.toFixed(6) + ", " + selected.lon.toFixed(6));
  });
  $("btnCopyGeo").addEventListener("click", () => {
    if (selected) navigator.clipboard?.writeText("geo:" + selected.lat.toFixed(6) + "," + selected.lon.toFixed(6));
  });
  $("btnLang").addEventListener("click", () => { lang = lang === "pt" ? "en" : "pt"; applyLang(); });
  function clearSession() {
    requestGate.reset();
    secret = ""; lastInvite = ""; selected = null;
    selectPoint(t("selectHint"), null, null);
    $("fAlias").value = "";
    $("fDex").value = "";
    view.centerLon = 0; view.centerLat = 15; view.zoom = 1.35; view.dragging = false;
    state = { positions: [], catches: [], encounters: [], as_of: 0, stats: null };
    clearInterval(inviteTimer); clearInterval(refreshTimer);
    $("autoRefresh").checked = false;
    $("adminToken").value = "";
    $("inviteOut").textContent = t("inviteHint");
    $("btnCopyInvite").disabled = true;
    $("srvState").textContent = t("disconnected");
    $("srvState").className = "badge";
    $("asOfBadge").textContent = "—";
    setStatus(t("locked"));
    render();
  }
  $("btnLock").addEventListener("click", clearSession);
  $("autoRefresh").addEventListener("change", e => {
    clearInterval(refreshTimer);
    if (e.target.checked) refreshTimer = setInterval(() => { if (secret) loadMap(false); }, 15000);
  });
  ["fDex", "fMinIv", "fKind", "fAlias", "fHundo", "fShiny", "fLocated"].forEach(id => {
    $(id).addEventListener("input", render);
    $(id).addEventListener("change", render);
  });
  $("zoomIn").addEventListener("click", () => { view.zoom = Math.min(11, view.zoom + 0.7); render(); });
  $("zoomOut").addEventListener("click", () => { view.zoom = Math.max(1, view.zoom - 0.7); render(); });
  $("zoomFit").addEventListener("click", fitBounds);

  const canvas = $("mapCanvas");
  canvas.addEventListener("mousedown", e => { view.dragging = true; view.lastX = e.clientX; view.lastY = e.clientY; });
  window.addEventListener("mouseup", () => { view.dragging = false; });
  window.addEventListener("mousemove", e => {
    if (!view.dragging) return;
    const rect = canvas.getBoundingClientRect();
    const scale = Math.pow(2, view.zoom);
    const dx = e.clientX - view.lastX, dy = e.clientY - view.lastY;
    view.lastX = e.clientX; view.lastY = e.clientY;
    view.centerLon = Math.max(-180, Math.min(180, view.centerLon - (dx / rect.width) * (360 / scale)));
    view.centerLat = Math.max(-85, Math.min(85, view.centerLat + (dy / rect.height) * (180 / scale)));
    render();
  });
  canvas.addEventListener("wheel", e => {
    e.preventDefault();
    view.zoom = Math.max(1, Math.min(11, view.zoom + (e.deltaY < 0 ? 0.35 : -0.35)));
    render();
  }, { passive: false });
  canvas.addEventListener("click", e => {
    const rect = canvas.getBoundingClientRect();
    const x = ((e.clientX - rect.left) / rect.width) * canvas.width;
    const y = ((e.clientY - rect.top) / rect.height) * canvas.height;
    for (let i = plotted.length - 1; i >= 0; i--) {
      const m = plotted[i];
      if (Math.hypot(x - m.x, y - m.y) <= m.r) {
        if (m.kind === "pos") selectPoint((m.item.alias || "PGS") + " [" + m.item.activity + "]", m.item.lat, m.item.lon);
        else if (m.kind === "encounter") selectPoint("#" + m.item.dex + " encontro (" + (m.item.alias || "PGS") + ")", m.item.lat, m.item.lon);
        else selectPoint("#" + m.item.dex + " CP " + m.item.cp + " (" + (m.item.alias || "PGS") + ")", m.item.lat, m.item.lon);
        render();
        return;
      }
    }
  });

  applyLang();
})();
</script>
</body>
</html>`;
}
