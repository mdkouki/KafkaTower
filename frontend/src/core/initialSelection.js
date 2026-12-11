/** The requested value when it is one of the values, otherwise the first value (null when there are none). */
export function pickInitial(values, requested) {
  if (requested !== null && requested !== undefined && values.includes(requested)) return requested;
  return values[0] ?? null;
}
