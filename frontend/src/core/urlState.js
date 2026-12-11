export const PARAM = {
  PAGE: 'page',
  CLUSTER: 'cluster',
  PRINCIPAL: 'principal',
  TOPIC: 'topic',
  TAB: 'tab'
};

export const readParam = (name) => new URLSearchParams(window.location.search).get(name);

/** Sets each given query param (null/empty removes it) without adding a history entry. */
export function writeParams(changes) {
  const url = new URL(window.location.href);
  for (const [name, value] of Object.entries(changes)) {
    if (value === null || value === undefined || value === '') {
      url.searchParams.delete(name);
    } else {
      url.searchParams.set(name, value);
    }
  }
  window.history.replaceState(window.history.state, '', url);
}
