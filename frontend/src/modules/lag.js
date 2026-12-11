export const HIGH_LAG_THRESHOLD = 1000;

export const LAG_SEVERITY = { OK: 'ok', WARN: 'warn', HIGH: 'high' };

export function lagSeverity(lag, highLagThreshold = HIGH_LAG_THRESHOLD) {
  if (lag > highLagThreshold) return LAG_SEVERITY.HIGH;
  if (lag > 0) return LAG_SEVERITY.WARN;
  return LAG_SEVERITY.OK;
}

/** Share of the table's worst lag, clamped to [0, 1]; 0 when there is no lag to compare against. */
export function lagRatio(lag, maxLag) {
  if (maxLag <= 0) return 0;
  return Math.min(1, Math.max(0, lag / maxLag));
}

export function maxLag(lags) {
  return lags.reduce((max, lag) => Math.max(max, lag), 0);
}
