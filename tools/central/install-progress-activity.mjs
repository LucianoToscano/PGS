export function installActivity(source) {
  const replaceOne = (text, previous, next) => {
    const at = text.indexOf(previous);
    if (at < 0 || text.indexOf(previous, at + previous.length) !== -1) throw new Error('Unexpected source anchor: ' + previous.slice(0, 80));
    return text.slice(0, at) + next + text.slice(at + previous.length);
  };
  const catalogLine = source['catalog.js'].split('\n').find(line => line.startsWith('export const catalog = '));
  const catalog = JSON.parse(catalogLine.slice(23).replace(/;\s*$/, ''));
  catalog.html = replaceOne(catalog.html, '<div id="overallProgress"></div>',
    '<button type="button" id="overallProgress" aria-haspopup="dialog" aria-label="Abrir histórico de progresso" title="Histórico de progresso"></button>');
  const dialog = '<dialog id="progressActivityDialog" aria-labelledby="progressActivityTitle"><header><h2 id="progressActivityTitle">Histórico de progresso</h2><form method="dialog"><button type="submit">Fechar</button></form></header><p>Alterações de etapa e percentual. Horário de Fortaleza.</p><p role="status" aria-live="polite"></p><ol></ol><button type="button" data-older hidden>Ver alterações anteriores</button></dialog>';
  catalog.html = replaceOne(catalog.html, '</head>', '<link rel="stylesheet" href="/central/progress-activity.css?v=1"></head>');
  catalog.html = replaceOne(catalog.html, '</body>', dialog + '<script type="module" src="/central/progress-activity.js?v=1"></script></body>');
  const from = "    const { version, release } = await remoteJson('/api/app-version');";
  const to = "    const { version, release, currentVersion, currentUrl } = await remoteJson('/api/app-version');";
  const title = "    document.title = 'Central " + "PGS · ' + version;";
  const currentLabel = String.raw`    const repoUrl = release.split('/releases/')[0];
    const runPath = typeof currentUrl === 'string' && currentUrl.startsWith(repoUrl + '/actions/runs/')
      ? currentUrl.slice((repoUrl + '/actions/runs/').length) : '';
    if (/^\d+\.\d+\.\d+$/.test(currentVersion) && /^\d+$/.test(runPath)) {
      link.textContent = currentVersion;
      link.href = currentUrl;
      link.title = 'Versão atual em homologação · release pública ' + version;
      link.setAttribute('aria-label', 'Versão atual ' + currentVersion + ' em homologação. Abrir build.');
    } else {
      link.title = 'Abrir release oficial';
    }
    document.title = document.title.split(' · ')[0] + ' · ' + link.textContent;`;
  for (const mode of ['js', 'adminJs']) {
    catalog[mode] = replaceOne(replaceOne(catalog[mode], from, to), title, currentLabel);
  }
  catalog.html = catalog.html.replace(/\/central\/catalog\.js\?v=[a-f0-9]{64}/, '/central/catalog.js?v=activity-1');
  source['catalog.js'] = replaceOne(source['catalog.js'], catalogLine, 'export const catalog = ' + JSON.stringify(catalog) + ';');
  let worker = source['worker.js'];
  const oldViewerUrl = worker.match(/\/central\/catalog\.js\?v=[a-f0-9]{64}/)?.[0];
  const oldAdminUrl = worker.match(/\/central\/catalog-admin\.js\?v=[a-f0-9]{64}/)?.[0];
  if (!oldViewerUrl || !oldAdminUrl) throw new Error('Missing catalog versions');
  worker = replaceOne(worker, oldViewerUrl, '/central/catalog.js?v=activity-1');
  worker = replaceOne(worker, oldAdminUrl, '/central/catalog-admin.js?v=activity-1');
  // The existing viewer route sends no-store for the new URL.
  worker = "import { activityBetween, automationReturnError, currentBuild } from './progress-activity.js';\n" +
    "import activityClient from './progress-activity-client.txt';\n" +
    "import activityStyle from './progress-activity-css.txt';\n" +
    "import { callFileAction as readActivityFile } from './project-files.js';\n" + worker;
  const guard = ' if(!result.undo)requireStageChange(next,before,actor,allowManual,skipProgress);';
  worker = replaceOne(worker, guard, ` if(!result.undo){
   const reason = actor?.role === 'agent' ? automationReturnError(before,next) : null;
   if (reason) fail(422, reason);
   requireStageChange(next,before,actor,allowManual,skipProgress);
 }`);
  const marker = "      if (request.method === 'GET' && path === '/api/app-version') {";
  const route = String.raw`      if (request.method === 'GET' && path === '/api/progress-activity') {
        const parameter = url.searchParams.get('before');
        if (parameter !== null && !/^[1-9]\d{0,13}$/.test(parameter)) fail(400, 'Página de histórico inválida.');
        const head = await env.DB.prepare(sqlState).first();
        if (!head) fail(503, 'Histórico indisponível.');
        const current = JSON.parse(head.tasks);
        const visible = new Map(current.map(task => [task.id, task.title]));
        const before = parameter === null ? head.revision : Math.min(Number(parameter), head.revision);
        const older = await env.DB.prepare('SELECT revision, tasks, updated_at FROM central_history WHERE revision < ? ORDER BY revision DESC LIMIT 12')
          .bind(before === head.revision ? before : before + 1).all()
          .then(page => readHistoricalPage(env.DB, page));
        const rows = before === head.revision ? [head, ...older.results] : older.results;
        const groups = [];
        for (let index = 0; index + 1 < rows.length; index++) {
          const row = rows[index], prior = rows[index+1];
          if (row.revision !== prior.revision + 1) continue;
          const events = activityBetween(JSON.parse(prior.tasks), JSON.parse(row.tasks), visible);
          if (!events.length) continue;
          groups.push({ at: row.updated_at, omitted: Math.max(0, events.length - 50),
            events: events.slice(0, 50).map(event => ({...event, title:String(visible.get(event.id) ?? '').slice(0,200)})) });
        }
        return api(200, { groups, next: older.results.length === 12 ? rows.at(-1).revision : null }, {'Cache-Control':'no-store'});
      }`;
  worker = replaceOne(worker, marker, route + '\n' + marker);
  worker = replaceOne(worker, '        const { version, release } = await officialRelease();\n        return api(200, { version, release });', `        const { version, release, publicacao } = await officialRelease();
        let candidate;
        try {
          const file = await readActivityFile('ler_arquivo_' + 'pgs', env, { caminho:'versoes/atual.json' }, origin);
          candidate = JSON.parse(file.conteudo);
        } catch {}
        const repository = new URL(release).pathname.split('/').slice(1,3).join('/');
        const payload = currentBuild({ version, release, publicacao }, candidate, repository);
        return api(200, payload, {'Cache-Control':'no-store'});`);
  const staticAnchor = "        if (path === '/central/catalog.css')";
  worker = replaceOne(worker, staticAnchor, `        if (path === '/central/progress-activity.js') return reply(200, activityClient, 'text/javascript; charset=utf-8', {'Cache-Control':'no-cache'});
        if (path === '/central/progress-activity.css') return reply(200, activityStyle, 'text/css; charset=utf-8', {'Cache-Control':'no-cache'});
` + staticAnchor);
  source['worker.js'] = worker;
  return source;
}
