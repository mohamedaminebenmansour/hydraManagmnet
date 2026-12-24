import { PERM } from '@app/core/permissions';
import type { IconName } from '@app/shared/ui/icons';
import type { Place } from './places';

/** One word of the menu on the left and at the bottom of a phone. A place, or one page of the short menu of the site. */
export type NavItem = Pick<Place, 'label' | 'icon' | 'path' | 'params'> & { code: string };

/** The short menu, in the order of the study. `short`: may leave the bar of a phone, which has room for four words beside « Menu »; the last one leaves first (the home page has its own big button). */
const SITE: { code: string; label: string; icon: IconName; path: string; short?: boolean }[] = [
  { code: 'accueil', label: 'Accueil', icon: 'home', path: '/' },
  { code: 'saisies', label: 'Mes saisies', icon: 'ticket', path: '/terrain' },
  { code: 'fiches', label: 'Fiche du jour', icon: 'work', path: '/fiches', short: true },
  { code: 'caisse', label: 'Ma caisse', icon: 'money', path: '/ma-caisse' },
  { code: 'problemes', label: 'Problèmes', icon: 'problem', path: '/tickets', short: true },
  { code: 'arrets', label: 'Arrêts', icon: 'late', path: '/arrets', short: true },
  { code: 'en-plus', label: 'En plus', icon: 'add', path: '/travaux-en-plus', short: true },
  { code: 'essais', label: 'Essais', icon: 'count', path: '/essais-chantier', short: true },
  { code: 'chantier', label: 'Chantier', icon: 'site', path: '/projects' },
];

/**
 * T76 (D206): who works on site, by rights, never by a role name. Records on site, receives and reports problems; sees no purchase, no money, no cost, checks nobody and does not
 * manage the stock. A storekeeper records nothing on site, or manages the stock: he keeps « Stock ».
 */
export function worksOnSite(can: (perm: string) => boolean): boolean {
  const all = [PERM.FIELD_CREATE, PERM.STOCK_MOVE, PERM.TICKET_READ, PERM.PROJECT_READ], none = [PERM.PURCHASE_READ, PERM.PURCHASE_WRITE, PERM.INVOICE_READ, PERM.CASH_READ, PERM.CASH_DRAFT,
    PERM.BANK_READ, PERM.COST_READ, PERM.FIELD_CHECK, PERM.STOCK_ADMIN];
  return all.every(can) && !none.some(can);
}

/**
 * The words of the menu. Everybody: the places. Who works on site: nine pages at most (« Arrêts », « En plus », « Essais » and « Fiche du jour » are under « Menu » on a phone, where the home page has a tile for the sheet; T94, T59, T123), each only if it is among the pages of this person.
 * It hides, it never removes: the places are unchanged, so « Ctrl K » finds every page and Stock keeps its tabs.
 */
export function navOf(places: Place[], can: (perm: string) => boolean): NavItem[] {
  if (!worksOnSite(can)) return places;
  const pages = new Set(places.flatMap(p => p.pages.map(e => e.path)));
  return SITE.filter(s => pages.has(s.path));
}

/** The word to light: the longest address that contains the open page. Null on a page that is not in the short menu (Stock). */
export function navAt(items: NavItem[], url: string): string | null {
  const path = url.split(/[?#]/)[0] || '/';
  return items.filter(i => path === i.path || (i.path !== '/' && path.startsWith(i.path + '/')) || (i.path === '/' && path === '/mes-actions'))
    .sort((a, b) => b.path.length - a.path.length)[0]?.code ?? null;
}

/** Five words at most on a phone, « Menu » included. Achats leaves first: on a phone people are on site, not ordering. */
export function phoneBar(items: NavItem[]): NavItem[] {
  let shown = items.filter(p => p.code !== 'reglages');
  for (const code of ['achats', ...SITE.filter(s => s.short).map(s => s.code).reverse()]) if (shown.length > 4) shown = shown.filter(p => p.code !== code);
  return shown.slice(0, 4);
}
