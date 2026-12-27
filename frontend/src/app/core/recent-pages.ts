import { Found } from './modules/places';

const KEY = 'hydra.vues.';
const KEPT = 6;

/**
 * T243 (docs/modules/platform/chercher-partout.md, CP7): the last pages opened on this device, by this person. Names only, no amount.
 * One list per person, erased when they sign out: a phone of the site changes hands.
 */
export function recentPages(user: string | null | undefined): Found[] {
  if (!user) return [];
  try {
    const list: unknown = JSON.parse(localStorage.getItem(KEY + user) ?? '[]');
    return Array.isArray(list) ? list.filter((f): f is Found => typeof f?.label === 'string' && typeof f?.path === 'string' && f.path.startsWith('/') && !f.path.startsWith('//')).slice(0, KEPT) : [];
  } catch { return []; }
}

export function rememberPage(user: string | null | undefined, page: Found): void {
  if (!user || !page.label.trim()) return;
  const kept = { label: page.label.trim().slice(0, 80), detail: page.detail.slice(0, 80), path: page.path };
  try { localStorage.setItem(KEY + user, JSON.stringify([kept, ...recentPages(user).filter(f => f.path !== page.path)].slice(0, KEPT))); } catch { /* private window: nothing is kept */ }
}

export function forgetPages(): void {
  try { Object.keys(localStorage).filter(k => k.startsWith(KEY)).forEach(k => localStorage.removeItem(k)); } catch { /* nothing was kept */ }
}

/** The title written on a page, without its Arabic word. */
export function titleOf(root: Element | null): string {
  const h1 = root?.querySelector('h1');
  return h1 ? Array.from(h1.childNodes).filter(n => n.nodeType === Node.TEXT_NODE || !(n as Element).matches?.('hydra-ar')).map(n => n.textContent ?? '').join('').replace(/\s+/g, ' ').trim() : '';
}
