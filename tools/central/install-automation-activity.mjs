export function installAutomationActivity(source, modules) {
  const replaceOne = (text, previous, next) => {
    const at = text.indexOf(previous);
    if (at < 0 || text.indexOf(previous, at + previous.length) !== -1) {
      throw new Error('Unexpected source anchor: ' + previous.slice(0, 100));
    }
    return text.slice(0, at) + next + text.slice(at + previous.length);
  };
  const catalogLine = source['catalog.js'].split('\n').find(line => line.startsWith('export const catalog = '));
  const catalog = JSON.parse(catalogLine.slice(23).replace(/;\s*$/, ''));
  const reportList = '<details id="automationActivity" open><summary>Registros das automações</summary><p role="status" aria-live="polite"></p><ol></ol><button type="button" data-older-reports hidden>Ver registros anteriores</button></details>';
  catalog.html = replaceOne(catalog.html,
    '<p>Alterações de etapa e percentual. Horário de Fortaleza.</p>',
    '<p>Horário de Fortaleza.</p>' + reportList + '<p>Alterações de etapa e percentual das tarefas.</p>');
  catalog.html = replaceOne(catalog.html, '/central/progress-activity.js?v=1', '/central/progress-activity.js?v=2');
  catalog.html = replaceOne(catalog.html, '/central/progress-activity.css?v=1', '/central/progress-activity.css?v=2');
  source['catalog.js'] = replaceOne(source['catalog.js'], catalogLine, 'export const catalog = ' + JSON.stringify(catalog) + ';');

  const marker = "      if (request.method === 'GET' && path === '/api/progress-activity') {";
  const route = `      if (request.method === 'GET' && path === '/api/progress-activity/automations') {
        const page = await readAutomationActivity(env.DB, url.searchParams.get('before'),
          caminho => readActivityFile('ler_arquivo_' + 'pgs', env, { caminho }, origin));
        if (!page) fail(400, 'Página de histórico inválida.');
        return api(200, page, {'Cache-Control':'no-store'});
      }
`;
  source['worker.js'] = "import { readAutomationActivity } from './automation-activity.js';\n" +
    replaceOne(source['worker.js'], marker, route + marker);
  source['automation-activity.js'] = modules.server;
  let client = source['progress-activity-client.txt'];
  client = replaceOne(client, "dialog.querySelector('ol')", "dialog.querySelector(':scope > ol')");
  client = replaceOne(client, "dialog.querySelector('[role=status]')", "dialog.querySelector(':scope > [role=status]')");
  source['progress-activity-client.txt'] = client + '\n' + modules.client;
  source['progress-activity-css.txt'] += '\n#automationActivity summary { cursor: pointer; font-weight: 650; overflow-wrap: anywhere; }\n';
  return source;
}
