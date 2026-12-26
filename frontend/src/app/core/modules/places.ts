import type { IconName } from '@app/shared/ui/icons';
import type { MenuEntry, ModuleManifest } from './menu';

/**
 * T18 (D151, FRONT-V2.md §3): the menu has six places named after the work; the pages of a place are its tabs.
 * Built from the module manifests and the person's permissions, never from a role name.
 * `compte` is not in the menu: it is the list that opens on the person's name, at the top right.
 */
export type PlaceCode = 'accueil' | 'chantiers' | 'achats' | 'stock' | 'argent' | 'reglages' | 'compte';

/** T58 (D197), T138: the pages of « Argent » and « Chantiers » by moment: what is done each day, what is checked, what helps to decide, what is with the client. In this order. */
export const TAB_GROUPS = ['Chaque jour', 'Contrôler', 'Décider', 'Client'] as const;
export type TabGroup = (typeof TAB_GROUPS)[number];

const PLACES: { code: PlaceCode; label: string; icon: IconName }[] = [
  { code: 'accueil', label: 'Accueil', icon: 'home' },
  { code: 'chantiers', label: 'Chantiers', icon: 'site' },
  { code: 'achats', label: 'Achats', icon: 'buy' },
  { code: 'stock', label: 'Stock', icon: 'stock' },
  { code: 'argent', label: 'Argent', icon: 'money' },
  { code: 'reglages', label: 'Réglages', icon: 'settings' },
  { code: 'compte', label: 'Mon compte', icon: 'person' },
];

export interface Place {
  code: PlaceCode;
  label: string;
  icon: IconName;
  /** The page that opens from the menu: the first tab the person may see. */
  path: string;
  /** Filter the first page opens with, if this person has one. */
  params?: Record<string, string>;
  pages: MenuEntry[];
}

/**
 * Pure: manifests + « may the person see this page » → the places, in order, each with its pages in order.
 * `can` says which default filters (`opensOn`) are for this person; the others are removed.
 */
export function buildPlaces(manifests: ModuleManifest[], visible: (e: MenuEntry) => boolean,
                            can: (perm: string) => boolean = () => false): Place[] {
  const entries = manifests.flatMap(m => m.menu).filter(visible)
    .map(e => (e.tab.opensOn && !can(e.tab.opensOn.perm) ? { ...e, tab: { ...e.tab, opensOn: undefined } } : e));
  const open = new Set(entries.filter(e => !e.tab.otherwise).map(e => e.tab.place));
  const placeOf = (e: MenuEntry) => (e.tab.otherwise && !open.has(e.tab.place) ? e.tab.otherwise : e.tab.place);
  return PLACES.map(p => {
    // A page that came from another place goes after the pages of this one.
    const rank = (e: MenuEntry) => e.tab.order + (e.tab.place === p.code ? 0 : 50) + (e.tab.more ? 100 : 0);
    const pages = entries.filter(e => placeOf(e) === p.code).sort((a, b) => rank(a) - rank(b));
    return { ...p, pages, path: pages[0]?.path ?? '', params: pages[0]?.tab.opensOn?.params };
  }).filter(p => p.pages.length > 0);
}

/** Up to here one line of tabs is read faster than groups of one or two pages. */
const ONE_LINE = 5;

/** The groups of a place that have a page for this person, with their pages. Empty when there is nothing to choose between, or few pages. */
export function groupsOf(place: Place): { label: TabGroup; pages: MenuEntry[] }[] {
  if (place.pages.filter(p => !p.tab.more).length <= ONE_LINE) return [];
  const groups = TAB_GROUPS.map(label => ({ label, pages: place.pages.filter(p => p.tab.group === label) })).filter(g => g.pages.length > 0);
  return groups.length > 1 ? groups : [];
}

const pathOf = (url: string) => url.split(/[?#]/)[0] || '/';

/** The place and the page an address belongs to: `/tresorerie/caisses/12` → Argent, « Caisses ». */
export function locate(places: Place[], url: string): { place: Place; page: MenuEntry; exact: boolean } | null {
  const path = pathOf(url);
  let best: { place: Place; page: MenuEntry; exact: boolean } | null = null;
  let length = 0;
  for (const place of places) {
    for (const page of place.pages) {
      for (const root of [page.path, ...(page.tab.also ?? [])]) {
        const inside = path === root || (root !== '/' && path.startsWith(root + '/'));
        if (inside && root.length > length) {
          best = { place, page, exact: path === root };
          length = root.length;
        }
      }
    }
  }
  return best;
}

export interface Found {
  label: string;
  detail: string;
  path: string;
  params?: Record<string, string>;
}

const plain = (s: string) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[’']/g, ' ').toLowerCase();

/** « Ctrl K »: pages found by their new name, their old name or their place. Accents and capitals do not matter. */
export function searchPages(places: Place[], query: string): Found[] {
  const words = plain(query).split(/\s+/).filter(Boolean);
  return places
    .flatMap(place => place.pages.map(page => ({ place, page, text: plain(`${page.tab.label} ${page.label} ${place.label}`) })))
    .filter(x => words.every(w => x.text.includes(w)))
    .map(x => ({ ...x, first: words.length > 0 && [x.page.tab.label, x.page.label].some(l => plain(l).startsWith(words[0])) }))
    .sort((a, b) => Number(b.first) - Number(a.first))
    .map(({ place, page }) => ({
      label: page.tab.label,
      detail: page.label === page.tab.label || page.label === place.label ? place.label : `${place.label} (${page.label})`,
      path: page.path,
      params: page.tab.opensOn?.params,
    }));
}
