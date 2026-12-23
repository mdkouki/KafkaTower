/** "today", "1 day" or "N days" for the age of a request. */
export function ageLabel(days) {
  if (days <= 0) return 'today';
  return days === 1 ? '1 day' : `${days} days`;
}

/** The part of a bulk result list that failed, as one readable line per failure. */
export function failureLines(results) {
  return (results ?? []).filter((r) => !r.success).map((r) => `${r.topic}: ${r.message}`);
}

/** Summary shown after a bulk action: how many went through and which did not. */
export function bulkSummary(results) {
  const total = (results ?? []).length;
  const failed = failureLines(results);
  const done = total - failed.length;
  return failed.length === 0 ? `${done} of ${total} done.` : `${done} of ${total} done. Not done: ${failed.join('; ')}`;
}

/** Label of the counterparty's latest position. */
export function positionLabel(position) {
  if (!position) return 'no position yet';
  return `${position.decision === 'APPROVE' ? 'approved' : 'rejected'} by ${position.userName} (${position.teamName})`;
}

/** Owner column text for a topic: the team name, or an em dash when it has none. */
export function ownerText(owner) {
  return owner ? owner.teamName : '—';
}

/** Whether a topic passes the owner filter: 'all', 'mine', 'none' or a team id. */
export function matchesOwnerFilter(owner, filter, myTeamIds) {
  if (filter === 'all' || filter === undefined || filter === null) return true;
  if (filter === 'none') return !owner;
  if (filter === 'mine') return !!owner && myTeamIds.includes(owner.teamId);
  return !!owner && String(owner.teamId) === String(filter);
}
