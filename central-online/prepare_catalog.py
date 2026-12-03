"""Prepare the private V34 bundle and the D1 update."""
import argparse
import base64
import hashlib
import io
import json
import re
from pathlib import Path

from PIL import Image


def replace_once(value, pattern, replacement):
    updated, count = re.subn(pattern, lambda _: replacement, value, flags=re.S)
    if count != 1:
        raise ValueError(f'Estrutura inesperada no trecho {pattern}: {count} ocorrências.')
    return updated


def json_text(obj):
    return json.dumps(obj, ensure_ascii=False, separators=(',', ':'))


def icons(logo):
    image = Image.open(io.BytesIO(base64.b64decode(logo))).convert('RGBA')
    result = {}
    for size in (192, 512):
        fit = image.copy()
        fit.thumbnail((round(size * .88), round(size * .88)), Image.Resampling.LANCZOS)
        if size > max(fit.size):
            scale = size * .88 / max(fit.size)
            fit = fit.resize(tuple(round(d * scale) for d in fit.size), Image.Resampling.LANCZOS)
        canvas = Image.new('RGBA', (size, size))
        canvas.paste(fit, ((size - fit.width) // 2, (size - fit.height) // 2))
        output = io.BytesIO()
        canvas.save(output, 'PNG')
        result[str(size)] = base64.b64encode(output.getvalue()).decode()
    return result


def prepare(source, output):
    if source.name != 'PGS_Central_V34.html':
        raise ValueError('Use a edição oficial PGS_Central_V34.html.')
    raw = source.read_bytes()
    html = raw.decode('utf-8-sig')
    data = re.search(r'<script id="catalog-data" type="application/json">(.*?)</script>', html, re.S)
    stylesheet = re.search(r'<style>(.*?)</style>', html, re.S)
    script = re.search(r'<script>\s*(.*?)</script>', html, re.S)
    logo = re.search(r'<img alt="PGS" src="data:image/png;base64,([^"]+)"', html)
    if not (data and stylesheet and script and logo):
        raise ValueError('A edição está sem os dados, estilos, código ou logotipo esperados.')
    tasks = json.loads(data[1])
    if len(tasks) != 480 or {row['id'] for row in tasks} != set(range(1, 481)):
        raise ValueError('A V34 precisa conter os 480 registros distintos.')
    # Os IDs 472 e 473 já constam no histórico online.
    id_map = {472: 481, 473: 482}
    for row in tasks:
        row['id'] = id_map.get(row['id'], row['id'])
        if 'related' in row:
            row['related'] = [id_map.get(id_, id_) for id_ in row['related']]
    tasks.sort(key=lambda row: row['id'])
    visual = re.search(r'<script id="visual-data" type="application/json">(.*?)</script>', html, re.S)
    data_visual = json.loads(visual[1])
    data_visual['items'] = {str(id_map.get(int(key), int(key))): value for key, value in data_visual['items'].items()}
    html = html[:visual.start(1)] + json_text(data_visual).replace('<', r'\u003c') + html[visual.end(1):]
    html = replace_once(html, r'<script id="catalog-data" type="application/json">.*?</script>', '')
    html = replace_once(html, r'<style>.*?</style>', '<link rel="stylesheet" href="/central/catalog.css"><link rel="manifest" href="/manifest.webmanifest">')
    html = replace_once(html, r'<script>.*?</script>', '<script src="/central/catalog.js" type="module"></script>')
    html = replace_once(html, r'<h1>Central PGS</h1>', '<h1>Central PGS <span id="pgsAppVersion" class="app-version">0.0.6</span></h1>')
    html = replace_once(html, r'<title>.*?</title>', '<title>Central PGS</title>')
    html = replace_once(html, r'<button id="logout" hidden>Sair</button>', '<a id="editorAccess" href="/parear" hidden>Acesso de edição</a><button id="inviteDevice" type="button" hidden>Conectar outro dispositivo</button><button id="logout" hidden>Sair</button>')
    html = replace_once(html, r'aria-live="polite"></div></header>', 'aria-live="polite">Conectando…</div></header>')

    bundle = Path(__file__).parent
    js = script[1]
    assets = json.loads(re.search(r'^const MENU_ASSETS=(\{[^\n]+\});$', js, re.M)[1])
    css = stylesheet[1].replace('stroke:var(--ring-color);', '')
    css += '\n.app-version{font-size:.72em;color:var(--muted);white-space:nowrap}'
    css += '\n' + '\n'.join(f".glyph-{key}{{--glyph:url('{value}')}}" for key, value in assets.items())
    boot = """'use strict';
async function loadCatalog(path) {
  for (;;) {
    try {
      const response = await fetch(path, {cache:'no-store'});
      if (response.status === 401) {
        location.replace('/parear');
        return await new Promise(() => {});
      }
      if (!response.ok) throw Error('Falha ao conectar ao catálogo.');
      return await response.json();
    } catch {
      document.getElementById('syncIndicator').textContent = 'Aguardando conexão com a Central…';
      await new Promise(done => setTimeout(done, 5000));
    }
  }
}
const [session, initialState] = await Promise.all([loadCatalog('/api/session'), loadCatalog('/api/state')]);
const canEdit = session.role === 'browser';
const original = canEdit ? await loadCatalog('/api/baseline') : initialState;
"""
    js = replace_once(js, r"'use strict';\s*", boot)
    js = replace_once(js, r"JSON\.parse\(\$\('catalog-data'\)\.textContent\)", 'original.tasks')
    js = replace_once(js, r"KEY2='pgs-central-v31-state'", "KEY2='pgs-central-v34-online-draft'")
    js = re.sub(r'(?m)^const (?:LEGACY|LAST_REVIEW|GROUPS)=.*$', lambda line: re.sub(r'\b(?:472|473)\b', lambda match: str(id_map[int(match[0])]), line[0]), js)
    js = js.replace('id>V31_MAX&&initialById.has(id)', 'id>V31_MAX&&(initialById.has(id)||id===381||id===473)')
    js = replace_once(js, r"if\(!validUrl\(r.evidence\|\|''\)\)missing.push", "if(!validPgsEvidence(r.evidence))missing.push")
    js = replace_once(js, r'function auditMissing\(r\)', r'''function validPgsEvidence(value){
  try {
    const url=new URL(validUrl(value||''));
    return url.origin==='https://github.com'&&/^\/LucianoToscano\/PGS\/(?:commit\/[\da-f]+|pull\/\d+|releases\/tag\/[^/]+)\/?$/i.test(url.pathname);
  } catch { return false; }
}
function auditMissing(r)''')
    js = replace_once(js, r'let tasks=clone\(initial\).*?remotePending=false;',
        "let tasks=clone(initialState.tasks),filterStatus='all',timer,highId=initialState.highId,storageBlocked=false,damagedRaw='',localHistory=[],lastSnapshot=clone(tasks),baseRemote=clone(tasks),remoteRevision=initialState.revision;")
    js = replace_once(js, r"const MENU_ASSETS=\{[^\n]+\};", 'const MENU_ASSETS=' + json_text({k: True for k in assets}) + ';')
    js = replace_once(js, r'const glyphStyle=document\.createElement\(.*?document\.head\.append\(glyphStyle\);', '')
    js = replace_once(js, r'function localState\(\)\{[^\n]+\}',
        "function localState(){const d=differences(initial,tasks);return {schema:2,catalogRevision:CATALOG_REVISION,changes:d.filter(x=>x.after).map(x=>x.after),deleted:d.filter(x=>!x.after).map(x=>x.id),highId,history:localHistory,remoteRevision,baseRemote}}")
    js = replace_once(js, r"try\{const modern=localStorage\.getItem\(KEY2\).*?(?=const oldSources)", """try {
  const legacyV33 = localStorage.getItem('pgs-central-v33-online-draft');
  const legacyDraftKey = legacyV33 ? 'pgs-central-v33-online-draft' : 'pgs-central-v31-online-draft';
  const currentDraft = localStorage.getItem(KEY2);
  const draft = canEdit ? currentDraft ?? localStorage.getItem(legacyDraftKey) : null;
  if (draft) {
    damagedRaw = draft;
    const data = JSON.parse(draft);
    if (!Number.isSafeInteger(data.remoteRevision) || data.remoteRevision < 1 || !Array.isArray(data.baseRemote)) throw Error('Rascunho inválido.');
    if (currentDraft) {
      tasks = readDelta(data);
      baseRemote = strictRows(data.baseRemote);
      remoteRevision = data.remoteRevision;
    } else {
      const originalV31 = await loadCatalog(legacyV33 ? '/api/history/9' : '/api/history/1');
      const draftRows = new Map(originalV31.tasks.map(row => [row.id, row]));
      for (const row of strictRows(data.changes)) draftRows.set(row.id, row);
      for (const id of data.deleted) draftRows.delete(id);
      const local = strictRows([...draftRows.values()]);
      damagedRaw = JSON.stringify({schema:1,catalogRevision:legacyV33 ? 33 : 31,canonicalIds:true,tasks:local,highId:data.highId});
      tasks = rebaseDraft(local, data.baseRemote, initialState.tasks);
      localStorage.setItem(KEY2, JSON.stringify(localState()));
      localStorage.removeItem(legacyDraftKey);
    }
    highId = Math.max(highId, Number.isSafeInteger(data.highId) ? data.highId : 0, ...tasks.map(row => row.id));
    localHistory = Array.isArray(data.history) ? data.history.slice(-100) : [];
  }
  damagedRaw = '';
  markStorage(draft ? 'Alterações pendentes' : 'Sincronizado');
} catch {
  storageBlocked = Boolean(damagedRaw);
  $('recoverData').hidden = !damagedRaw;
  markStorage(damagedRaw ? 'Dados inválidos · edição bloqueada' : 'Armazenamento local indisponível');
}
""")
    js = replace_once(js, r'const oldSources=\{[^\n]+\}\s*;[^\n]*\n', '')
    js = replace_once(js, r'localStorage\.setItem\(KEY2,JSON\.stringify\(localState\(\)\)\);', 'if(differences(baseRemote,tasks).length)localStorage.setItem(KEY2,JSON.stringify(localState()));else localStorage.removeItem(KEY2);')
    js = replace_once(js, r'function allowEdit\(\)\{', "function allowEdit(){if(!canEdit){show('Abra Acesso de edição no menu para alterar tarefas.');return false}")
    js = replace_once(js, r"\$\('editor'\)\.showModal\(\);if\(isNew\)", "if(!canEdit){$('editorBody').querySelectorAll('form input,form textarea,form select,form button,[data-advance],[data-history]').forEach(element=>{element.disabled=true});$('editorBody').querySelector('.actions').hidden=true}$('editor').showModal();if(isNew)")
    js = replace_once(js, r'const onlineMode=location\.protocol=[^\n]+;', 'const onlineMode=true;')
    js = replace_once(js, r'exportedAt:new Date\(\).toISOString\(\),highId,tasks', 'exportedAt:new Date().toISOString(),canonicalIds:true,highId,tasks')
    js = replace_once(js, r'validated\(o.tasks,o.catalogRevision,o.highId\)', 'validated(remapOfflineBackup(o.tasks,o.catalogRevision,o.canonicalIds,o.highId),o.catalogRevision,o.highId)')
    js = replace_once(js, r'async function showTaskHistory\(id\).*?(?=window\.addEventListener\(\'keydown\')', (bundle/'catalog-online.js').read_text() + '\n')
    js = replace_once(js, r'let returnFocus=null;function openEditor', 'let editorBase=null,returnFocus=null;function openEditor')
    js = replace_once(js, r'if\(!r\)return;const v=visual\(r\);returnFocus', 'if(!r)return;editorBase=isNew?null:clone(r);const v=visual(r);returnFocus')
    js = replace_once(js, r'if\(!r\)return;const title=String', "if(!r)return;if(!isNew&&!same(r,editorBase)){show('A tarefa mudou enquanto o editor estava aberto. Confira a versão sincronizada antes de salvar.');return}const title=String")
    js = js.replace('style="--ring-color:${color}"', '').replace('class="ring-arc" cx=', 'class="ring-arc" stroke="${color}" cx=')
    js = js.replace("(validProgress(r.progress)??0):100", "validProgress(r.progress):100")
    js = js.replace("const value=pctText(p??0)", "const value=p===null?'—':pctText(p)")
    js = js.replace('Progresso ainda não informado; 0% inicial.', 'Progresso ainda não informado.')
    js = js.replace('placeholder="0% inicial"', 'placeholder="Não medido"')
    js = js.replace('o cartão indica 0% inicial, não medido.', 'o cartão indica que o progresso não foi medido.')
    js = js.replace('0% inicial', '—')
    js = js.replace("g.cue.textContent=(g.dx>0?'→  ':'←  ')+statusNames[k]", "g.cue.textContent=statusNames[k]")

    output.mkdir(mode=0o700, parents=True, exist_ok=True)
    for module in ('worker.js', 'portal.js', 'chat-mcp.js', 'project-files.js'):
        (output/module).write_bytes((bundle/module).read_bytes())
    seed = {'source': source.name, 'sourceSha256': hashlib.sha256(raw).hexdigest(), 'tasks': tasks}
    result = {'edition': 34, 'html': html, 'css': css, 'js': js, 'icons': icons(logo[1])}
    (output/'catalog.js').write_text('export const catalog = ' + json_text(result) + ';\n', encoding='utf-8')
    (output/'seed.json').write_text(json_text(seed), encoding='utf-8')
    print(json_text({'records': len(tasks), 'sourceSha256': seed['sourceSha256']}))


if __name__ == '__main__':
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('source', type=Path)
    args.add_argument('output', type=Path)
    options = args.parse_args()
    prepare(options.source, options.output)
