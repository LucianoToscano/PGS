const folder = 'historico/automacoes/';
const prefix = 'files:' + folder;
// The character after '/' bounds this folder's keys in binary sort order.
const end = prefix.slice(0, -1) + '0';
const pageSize = 4;
const labels = {
  pendentes: 'Pendentes → Em andamento',
  andamento: 'Em andamento → Prontas',
  avanco: 'Prontas → Validar',
  homologacao: 'Homologação e selo GPT',
  revisao: 'Revisão e avanço',
  auditoria: 'Auditoria',
  progresso: 'Progresso e qualidade',
  central: 'Central'
};
const namePattern = /^(\d{4})(\d\d)(\d\d)T(\d\d)(\d\d)(\d\d)Z-([a-z]+)\.json$/;

function reportIdentity(name) {
  const parts = typeof name === 'string' && name.match(namePattern);
  if (!parts || !Object.hasOwn(labels, parts[7])) return null;
  const [, year, month, day, hour, minute, second, routine] = parts;
  const at = `${year}-${month}-${day}T${hour}:${minute}:${second}Z`;
  const date = new Date(at);
  if (!Number.isFinite(+date) || date.toISOString().replace('.000', '') !== at) return null;
  return { at, title: labels[routine] };
}

const cleanText = (value, limit) => typeof value === 'string'
  ? value.replace(/[\s\u0000-\u001f]+/g, ' ').trim().slice(0, limit) : '';

export function normalizeAutomationReport(name, contents) {
  const identity = reportIdentity(name);
  if (!identity || typeof contents !== 'string') return null;
  let body;
  try { body = JSON.parse(contents); } catch { return null; }
  if (body?.publicar !== true) return null;
  const summary = cleanText(body.resumo, 220);
  if (!summary) return null;
  const details = Array.isArray(body.detalhes)
    ? body.detalhes.slice(0, 10).map(detail => cleanText(detail, 240)).filter(Boolean) : [];
  return { ...identity, summary, details };
}

export async function readAutomationActivity(db, before, readFile) {
  if (before !== null && (!before || before.length > 240 - folder.length || /\u0000/.test(before))) return null;
  const { results } = await db.prepare(`SELECT key FROM central_config
    WHERE key >= ? AND key < ? AND coalesce(json_extract(value,'$.excluido'),0) = 0
    ORDER BY key DESC LIMIT ?`)
    .bind(prefix, before === null ? end : prefix + before, pageSize + 1).all();
  const names = results.slice(0, pageSize).map(row => row.key.slice(prefix.length));
  const reports = await Promise.all(names.map(async (name) => {
    if (!reportIdentity(name)) return null;
    try {
      const file = await readFile(folder + name);
      return normalizeAutomationReport(name, file.conteudo);
    } catch (error) {
      if (error.status === 404) return null;
      throw error;
    }
  }));
  return { reports: reports.filter(Boolean), next: results.length > pageSize ? names.at(-1) : null };
}
