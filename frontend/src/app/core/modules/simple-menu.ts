import type { Place } from './places';

/**
 * T207 (D312, docs/core/FRONT-V2.md §3): the simple menu. The pages a company opens in its first weeks: the money, what waits for a decision, the voices of the
 * chantier. T289: the voices, the requests and the problems that wait are in « Mes actions », so on « Chantiers » their registers wait under « Plus » and the day of the site comes first.
 * They stay tabs; the other pages of a place wait under « Plus ». Nothing is removed: addresses, rights and « Ctrl K » do not change.
 */
export const FIRST_PAGES: readonly string[] = [
  '/', '/ma-caisse', '/mes-actions', '/tableau-de-bord',
  '/projects', '/ce-soir', '/avancement', '/terrain', '/fiches',
  '/stock/commandes', '/stock/receptions', '/stock/factures', '/sous-traitants',
  '/stock', '/stock/stocks', '/stock/sorties',
  '/tresorerie/a-payer', '/tresorerie/caisses', '/tresorerie/a-expliquer', '/tresorerie/bons', '/tresorerie/ou-va-argent',
  '/mise-en-route', '/essai', '/entreprise', '/users',
];

/** Up to here a line of tabs is read in one look: nothing is moved. */
const FEW = 5;

/** The same place, its rare pages at the end and under « Plus ». A place with few pages, or without any of the first ones, stays as it is. */
export function simpler(place: Place): Place {
  const first = FIRST_PAGES.flatMap(path => place.pages.filter(p => p.path === path));                  // in the order of the list
  if (place.pages.length <= FEW || first.length === 0 || place.code === 'compte') return place;
  const rest = place.pages.filter(p => !first.includes(p)).map(p => ({ ...p, tab: { ...p.tab, more: true } }));
  return { ...place, pages: [...first, ...rest], path: first[0].path, params: first[0].tab.opensOn?.params };
}
