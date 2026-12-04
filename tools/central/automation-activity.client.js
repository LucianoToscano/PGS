const automationDialog = document.getElementById('progressActivityDialog');
const automationLog = document.getElementById('automationActivity');
if (automationDialog && automationLog) {
  const logEntries = automationLog.querySelector('ol');
  const logStatus = automationLog.querySelector('[role=status]');
  const olderReports = automationLog.querySelector('[data-older-reports]');
  const openHistory = document.getElementById('overallProgress');
  const localTime = new Intl.DateTimeFormat('pt-BR', {
    timeZone: 'America/Fortaleza', dateStyle: 'short', timeStyle: 'short'
  });
  let reportCursor = null;
  let reportRequest;

  function addReport(parent, tag, contents) {
    const element = document.createElement(tag);
    element.textContent = contents;
    parent.append(element);
    return element;
  }

  async function loadReports(append) {
    reportRequest?.abort();
    const pending = new AbortController();
    reportRequest = pending;
    olderReports.hidden = true;
    logStatus.textContent = 'Carregando registros das automações…';
    try {
      const query = append ? '?before=' + encodeURIComponent(reportCursor) : '';
      const response = await fetch('/api/progress-activity/automations' + query, { signal: pending.signal });
      if (!response.ok) throw new Error('Registros indisponíveis');
      const { reports, next } = await response.json();
      if (reportRequest !== pending || !automationDialog.open) return;
      for (const report of reports) {
        const entry = addReport(logEntries, 'li', '');
        addReport(entry, 'time', localTime.format(new Date(report.at))).dateTime = report.at;
        addReport(entry, 'p', report.title);
        if (!report.details.length) {
          addReport(entry, 'strong', report.summary);
          continue;
        }
        const expandedReport = addReport(entry, 'details', '');
        addReport(expandedReport, 'summary', report.summary);
        const details = addReport(expandedReport, 'ul', '');
        for (const detail of report.details) addReport(details, 'li', detail);
      }
      reportCursor = next;
      logStatus.textContent = logEntries.children.length ? '' : 'Nenhum registro de automação.';
      olderReports.hidden = !reportCursor;
      olderReports.textContent = 'Ver registros anteriores';
    } catch (error) {
      if (reportRequest !== pending || pending.signal.aborted) return;
      logStatus.textContent = 'Os registros das automações não carregaram.';
      olderReports.hidden = false;
      olderReports.textContent = 'Tentar novamente';
    }
  }

  openHistory.addEventListener('click', () => {
    if (!automationDialog.open) return;
    reportCursor = null;
    logEntries.replaceChildren();
    loadReports(false);
  });
  olderReports.addEventListener('click', () => loadReports(Boolean(reportCursor)));
  automationDialog.addEventListener('close', () => reportRequest?.abort());
}
