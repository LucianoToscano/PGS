"""Build a private Worker bundle from the supplied, self-contained PGS catalog."""
import argparse
import hashlib
import json
import re
from pathlib import Path


def replace_once(value, pattern, replacement):
    replaced, total = re.subn(pattern, lambda _: replacement, value, flags=re.S)
    if total != 1:
        raise ValueError(f'Verifique a estrutura do HTML de origem. Ocorrências de {pattern}: {total}.')
    return replaced


def json_text(obj):
    return json.dumps(obj, ensure_ascii=False, separators=(',', ':'))


def prepare(source, output, fixture=False):
    if not fixture and source.name != 'PGS_Central_V29.html':
        raise ValueError('Use a edição oficial PGS_Central_V29.html.')
    raw = source.read_bytes()
    html = raw.decode('utf-8-sig')
    data = re.search(r'<script id="catalog-data" type="application/json">(.*?)</script>', html, re.S)
    stylesheet = re.search(r'<style>(.*?)</style>', html, re.S)
    script = re.search(r'<script>\s*(.*?)</script>', html, re.S)
    if not (data and stylesheet and script):
        raise ValueError('Verifique os blocos de dados, estilo e script da V29.')
    tasks = json.loads(data[1])
    if len(tasks) != 380 or len({row['id'] for row in tasks}) != 380:
        raise ValueError('A origem precisa conter 380 registros distintos.')
    html = replace_once(html, r'<script id="catalog-data" type="application/json">.*?</script>', '')
    html = replace_once(html, r'<style>.*?</style>', '<link rel="stylesheet" href="/central/catalog.css">')
    html = replace_once(html, r'<script>.*?</script>', '<script src="/central/catalog.js" type="module"></script>')
    html = replace_once(html, r'<title>.*?</title>', '<title>Central PGS</title>')
    html = replace_once(html, r'<small id="storageState">.*?</small>', '<button type="button" id="storageState" aria-live="polite">Conectando…</button>')
    html = html.replace('</head>', '<meta name="robots" content="noindex,nofollow"></head>')

    js = script[1]
    init = """'use strict';
import { connectCatalog } from './sync.js';
import { mountCatalogControls } from './controls.js';
const statusIndicator = document.getElementById('storageState');
const sync = connectCatalog({
  updateView: rows => { tasks = rows; render(); },
  indicate: message => {
    statusIndicator.textContent = message;
    statusIndicator.title = message;
  },
  paused: () => $('editor').open || Boolean(gesture),
});
const { original, state } = await sync.open();
sync.setInitial(state);
"""
    js = replace_once(js, r"'use strict';\s*", init)
    js = replace_once(js, r"JSON\.parse\(\$\('catalog-data'\)\.textContent\)", 'original.tasks')
    js = replace_once(js, r'let tasks=clone\(initial\)', 'let tasks=state.tasks')
    js = replace_once(js, r'try\{const v=localStorage\.getItem\(KEY\).*?(?=function persist)', '')
    js = replace_once(js, r'function persist\(\).*?(?=function lookup)', 'function persist(){return sync.change(tasks)}\n')
    js = replace_once(js, r"\$\('importBtn'\)\.onclick=.*?(?=document\.addEventListener\('click')", '')
    js = replace_once(js, r"render\(\);\s*\Z", 'render();\nmountCatalogControls(sync, show);\nsync.start();\n')
    js = js.replace("style=\"--ring-color:${color}\"", '').replace('class="ring-arc" cx=', 'class="ring-arc" stroke="${color}" cx=')
    js = re.sub(r"\$\{pr!=='normal'\?\x60<span class=\"prio\">.*?</span>\x60:''\}", '', js)
    js = js.replace('A faixa colorida na lateral e a etiqueta indicam a prioridade.', 'A cor de fundo indica a prioridade.')
    js = js.replace('As alterações são locais. Exporte um backup para transferi-las a outro dispositivo.', 'As alterações são salvas na Central e sincronizadas entre dispositivos.')
    if 'localStorage' in js or 'sessionStorage' in js:
        raise ValueError('Verifique as rotinas locais restantes antes de publicar a V29.')

    css = stylesheet[1].replace('stroke:var(--ring-color);', '') + """
.card[data-priority=normal]{background:#fff;border-color:var(--line)}
.card[data-priority=important]{background:#fff1ae;border-color:var(--line)}
.card[data-priority=urgent]{background:#ffc5ed;border-color:var(--line)}
.card[data-priority=critical]{background:#ffc3c3;border-color:var(--line)}
.card::before,.card .prio{display:none}
.central-sync-content{padding:1rem}
.central-sync-actions{display:flex;flex-wrap:wrap;gap:.45rem}
.central-sync-content button{padding:.55rem .65rem;border:1px solid #bcc9c1;border-radius:.45rem;margin:.2rem}
.central-sync-content pre{white-space:pre-wrap;overflow-wrap:anywhere}
.central-sync-content input{width:100%}
"""
    output.mkdir(mode=0o700, parents=True, exist_ok=True)
    bundle = Path(__file__).parent
    for module in ('worker.js', 'portal.js'):
        (output / module).write_bytes((bundle / module).read_bytes())
    seed = {
        'source': source.name,
        'sourceSha256': hashlib.sha256(raw).hexdigest(),
        'tasks': tasks,
    }
    result = {'html': html, 'css': css, 'js': js}
    (output / 'catalog.js').write_text('export const catalog = ' + json_text(result) + ';\n', encoding='utf-8')
    clients = dict(catalogClient='catalog-sync.js', catalogControls='catalog-tools.js')
    strings = [f'export const {export} = {json_text((bundle / path).read_text())};' for export, path in clients.items()]
    (output / 'catalog-clients.js').write_text('\n'.join(strings) + '\n', encoding='utf-8')
    (output / 'seed.json').write_text(json_text(seed), encoding='utf-8')
    print(json_text({'records': len(tasks), 'sourceSha256': seed['sourceSha256']}))


if __name__ == '__main__':
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('source', type=Path)
    args.add_argument('output', type=Path)
    args.add_argument('--fixture', action='store_true', help='Allow a local test reference without changing its source label.')
    options = args.parse_args()
    prepare(options.source, options.output, options.fixture)
