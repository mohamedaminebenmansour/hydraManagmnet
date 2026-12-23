import { StatusLook } from '@app/shared/list/grid.component';

export type RowState = 'NEW' | 'EXISTS' | 'SIMILAR' | 'ERROR';
export interface ImportRow { line: number; values: Record<string, string>; state: RowState; note: string | null }
export interface ImportPreview { columns: Record<string, string>; ignored: string[]; rows: ImportRow[] }
export interface ImportResult { created: number; already: number; leftOut: number }
export type ListKind = 'parties' | 'items';

export interface ListWords { title: string; sub: string; one: string; many: string; api: string; back: string; model: string; columns: { key: string; label: string }[] }

export const LISTS: Record<ListKind, ListWords> = {
  parties: { title: 'Importer des tiers', sub: 'Fournisseurs, sous-traitants et autres, depuis un fichier Excel.', one: 'tiers', many: 'tiers', api: '/api/imports/parties', back: '/tresorerie/parties', model: 'modele-tiers.xlsx',
    columns: [{ key: 'typeText', label: 'Type' }, { key: 'taxId', label: 'Matricule fiscal' }, { key: 'phone', label: 'Téléphone' }, { key: 'city', label: 'Ville' }] },
  items: { title: 'Importer des articles', sub: 'Les articles du stock et des achats, depuis un fichier Excel.', one: 'article', many: 'articles', api: '/api/imports/items', back: '/stock/articles', model: 'modele-articles.xlsx',
    columns: [{ key: 'uom', label: 'Unité' }, { key: 'code', label: 'Code' }, { key: 'aliases', label: 'Autres noms' }] },
};

export const LOOKS: Record<string, StatusLook> = {
  NEW: { label: 'Sera créé', icon: 'pi-plus', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  EXISTS: { label: 'Déjà là', icon: 'pi-check-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  SIMILAR: { label: 'À vérifier', icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  ERROR: { label: 'À corriger', icon: 'pi-exclamation-triangle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  SAME: { label: 'Le même : pas créé', icon: 'pi-check-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
};

export const count = (n: number, w: ListWords) => `${n} ${n < 2 ? w.one : w.many}`;

/** The state shown once the person has answered: `create` undefined = not yet. */
export function shownState(r: ImportRow, create: boolean | undefined): string {
  return r.state !== 'SIMILAR' || create === undefined ? r.state : create ? 'NEW' : 'SAME';
}

/** What the file had and HYDRA did not take. A RIB has its own sentence: people expect it. */
export function ignoredText(ignored: string[]): string {
  const rib = ignored.filter(t => /\b(rib|iban|compte)\b/i.test(t)), rest = ignored.filter(t => !rib.includes(t));
  return [rest.length ? `Colonnes non reprises : ${rest.map(t => `« ${t} »`).join(', ')}.` : '',
    rib.length ? 'Les RIB ne viennent jamais d\'un fichier : ils se saisissent sur la fiche et une deuxième personne les approuve.' : ''].filter(Boolean).join(' ');
}
