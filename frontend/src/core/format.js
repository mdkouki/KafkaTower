const MS_PER_SECOND = 1000;
const RELATIVE_UNITS = [
  { unit: 'day', seconds: 86400 },
  { unit: 'hour', seconds: 3600 },
  { unit: 'minute', seconds: 60 },
  { unit: 'second', seconds: 1 }
];

const dateTimeFormat = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' });
const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium' });
const numberFormat = new Intl.NumberFormat();
const relativeFormat = new Intl.RelativeTimeFormat(undefined, { numeric: 'auto' });

export const formatNumber = (value) => numberFormat.format(value);

export const formatDate = (iso) => dateFormat.format(new Date(iso));

/** Returns null for missing input and the raw value when it is not a parseable date. */
export function formatDateTime(iso) {
  if (!iso) return null;
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? iso : dateTimeFormat.format(date);
}

/** "12 seconds ago", "2 hours ago"; null for missing or unparseable input. */
export function formatRelativeTime(iso, now = Date.now()) {
  if (!iso) return null;
  const elapsedSeconds = Math.round((new Date(iso).getTime() - now) / MS_PER_SECOND);
  if (Number.isNaN(elapsedSeconds)) return null;
  const { unit, seconds } = RELATIVE_UNITS.find((u) => Math.abs(elapsedSeconds) >= u.seconds)
    ?? RELATIVE_UNITS[RELATIVE_UNITS.length - 1];
  return relativeFormat.format(Math.trunc(elapsedSeconds / seconds), unit);
}
