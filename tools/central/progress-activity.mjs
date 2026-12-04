const stages = ['Pendentes', 'Andamento', 'Prontas', 'Validar', 'Concluídas'];

export function visibleStage(task) {
  if (!task) return null;
  if (task.status === 'done') return 'Concluídas';
  if (task.status === 'ready') return 'Prontas';
  if (['progress', 'partial', 'blocked'].includes(task.status)) return 'Andamento';
  if (task.status === 'review' && /^homologacao/i.test(
    String(task.maturity ?? '').trim().normalize('NFD').replace(/[\u0300-\u036f]/g, '')
  )) return 'Validar';
  return 'Pendentes';
}

export function automationReturnError(before, next) {
  if (!before) return null;
  const from = visibleStage(before), to = visibleStage(next);
  if (stages.indexOf(to) >= stages.indexOf(from)) return null;
  if (next.status === 'review' && to === 'Pendentes') {
    return 'A revisão interna apareceria em Pendentes. Use Andamento para trabalho iniciado ou registre Pendentes explicitamente com o motivo.';
  }
  const reason = String(next.auditDecision ?? '').trim();
  const beforeNotes = String(before.notes ?? '');
  const notes = String(next.notes ?? '');
  const added = notes.startsWith(beforeNotes) ? notes.slice(beforeNotes.length) : '';
  if ((reason && reason !== String(before.auditDecision ?? '').trim()) ||
      /(?:^|\n)\s*Motivo do retorno\s*[—:–-]\s*\S[^\n]*/iu.test(added)) return null;
  return 'Para devolver a tarefa a uma etapa anterior, registre o motivo em decisão técnica ou em uma linha “Motivo do retorno — …” nas notas.';
}

function publicReason(before, next, from, to) {
  if (!before) return 'Tarefa adicionada ao catálogo.';
  if (to === 'Validar') {
    return next.gate512Receipt ? 'Entrega comprovada. Aguardando avaliação.' : 'Tarefa encaminhada para avaliação.';
  }
  if (to === 'Concluídas') return 'Tarefa concluída.';
  if (stages.indexOf(to) < stages.indexOf(from)) {
    if (next.status === 'review' && to === 'Pendentes') {
      return 'A revisão interna fez a tarefa aparecer em Pendentes.';
    }
    if (from === 'Validar') return 'Tarefa reaberta para trabalho ou verificação adicional.';
    return 'Tarefa devolvida a uma etapa anterior para revisão.';
  }
  if (to === 'Andamento' && before.status === 'review' && from === 'Pendentes') {
    return 'Trabalho em curso reconhecido no quadro.';
  }
  return to === 'Andamento' ? 'Trabalho em andamento.' : 'Etapa atualizada na Central.';
}

export function activityBetween(previous, current, visibleIds) {
  const beforeById = new Map(previous.map(t => [t.id, t]));
  const events = [];
  for (const task of current) {
    if (!visibleIds.has(task.id)) continue;
    const before = beforeById.get(task.id);
    const from = visibleStage(before), to = visibleStage(task);
    const progressChanged = Number.isInteger(task.progress) && task.progress !== before?.progress;
    if (from === to && !progressChanged) continue;
    events.push({
      id: task.id,
      title: String(task.title ?? '').slice(0, 200),
      from,
      to,
      progress: progressChanged ? task.progress : null,
      reason: from === to ? 'Percentual de trabalho atualizado.' : publicReason(before, task, from, to),
    });
  }
  return events;
}

function versionParts(version) {
  return typeof version === 'string' && /^\d{1,5}\.\d{1,5}\.\d{1,5}$/.test(version)
    ? version.split('.').map(Number) : null;
}

export function currentBuild(publicRelease, candidate, repository) {
  const official = versionParts(publicRelease.version);
  const candidateParts = versionParts(candidate?.version);
  if (!official || !candidateParts || candidate.verification !== 'signed-verified' ||
      !Number.isSafeInteger(candidate.versionCode) || candidate.versionCode < 1 ||
      !Number.isSafeInteger(candidate.runId) || candidate.runId < 1 ||
      !Number.isFinite(Date.parse(candidate.verifiedAt))) return publicRelease;
  const firstDifference = candidateParts.findIndex((part, index) => part !== official[index]);
  if (firstDifference === -1 && !(Date.parse(candidate.verifiedAt) > Date.parse(publicRelease.publicacao))) return publicRelease;
  if (firstDifference !== -1 && candidateParts[firstDifference] < official[firstDifference]) return publicRelease;
  return {
    ...publicRelease,
    currentVersion: candidate.version,
    currentUrl: `https://github.com/${repository}/actions/runs/${candidate.runId}`,
    currentChannel: 'homologação',
    currentVersionCode: candidate.versionCode
  };
}
