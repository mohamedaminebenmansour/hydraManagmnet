import { StatusLook } from '@app/shared/list/grid.component';
import { moneyText } from '@app/shared/ui/money.component';

export type RowState = 'NEW' | 'EXISTS' | 'SIMILAR' | 'ERROR';
export interface ImportRow { line: number; values: Record<string, string>; state: RowState; note: string | null }
export interface ImportPreview { columns: Record<string, string>; ignored: string[]; rows: ImportRow[] }
export interface ImportResult { created: number; already: number; leftOut: number; importId?: string | null }
/** One import of the past. */
export interface ImportDone { id: string; fileName: string | null; name: string | null; lines: number; by: string; at: string; undoneBy: string | null; undoneAt: string | null }
export type ListKind = 'parties' | 'items' | 'subs' | 'stock' | 'cash';

/** made: « créé » unless the list writes something else. before: what must be in HYDRA already. */
export interface ListWords { title: string; sub: string; one: string; many: string; made?: [string, string]; before?: string; api: string; back: string; model: string; columns: { key: string; label: string; kind?: 'num' }[] }

export const LISTS: Record<ListKind, ListWords> = {
  parties: { title: 'Importer des tiers', sub: 'Fournisseurs, sous-traitants et autres, depuis un fichier Excel.', one: 'tiers', many: 'tiers', api: '/api/imports/parties', back: '/tresorerie/parties', model: 'modele-tiers.xlsx',
    columns: [{ key: 'typeText', label: 'Type' }, { key: 'taxId', label: 'Matricule fiscal' }, { key: 'phone', label: 'Téléphone' }, { key: 'city', label: 'Ville' }] },
  items: { title: 'Importer des articles', sub: 'Les articles du stock et des achats, depuis un fichier Excel.', one: 'article', many: 'articles', api: '/api/imports/items', back: '/stock/articles', model: 'modele-articles.xlsx',
    columns: [{ key: 'uom', label: 'Unité' }, { key: 'code', label: 'Code' }, { key: 'aliases', label: 'Autres noms' }] },
  subs: { title: 'Importer les sous-traitants en cours', sub: 'Une ligne par contrat : ce qui est fait et ce qui est déjà payé, depuis un fichier Excel.', one: 'contrat', many: 'contrats', api: '/api/imports/subs', back: '/sous-traitants', model: 'modele-sous-traitants.xlsx',
    before: 'Les chantiers existent déjà dans HYDRA, avec le même nom que dans votre fichier.',
    columns: [{ key: 'site', label: 'Chantier' }, { key: 'contract', label: 'Contrat HT', kind: 'num' }, { key: 'works', label: 'Travaux faits HT', kind: 'num' }, { key: 'paid', label: 'Déjà payé TTC', kind: 'num' }] },
  stock: { title: 'Importer le stock de départ', sub: 'Ce que vous avez en main aujourd\'hui, depuis un fichier Excel.', one: 'quantité', many: 'quantités', made: ['écrite', 'écrites'], api: '/api/imports/stock', back: '/stock/stocks', model: 'modele-stock.xlsx',
    before: 'Les articles existent déjà : importez d\'abord la liste des articles. Sans dépôt écrit, la quantité va au dépôt central.',
    columns: [{ key: 'quantity', label: 'Quantité' }, { key: 'uom', label: 'Unité' }, { key: 'place', label: 'Dépôt' }] },
  cash: { title: 'Importer les soldes', sub: 'Ce qu\'il y a dans chaque compte et chaque caisse aujourd\'hui, depuis un fichier Excel.', one: 'solde', many: 'soldes', made: ['écrit', 'écrits'], api: '/api/imports/cash', back: '/tresorerie/caisses', model: 'modele-soldes.xlsx',
    before: 'Les comptes et les caisses existent déjà dans HYDRA, avec le même nom que dans votre fichier.',
    columns: [{ key: 'amount', label: 'Solde', kind: 'num' }] },
};

/** An amount of the file, easy to read. What HYDRA is not sure to read is shown as it was typed. */
export function amountShown(typed: string): string {
  const t = (typed ?? '').replace(/\s/g, '').replace(',', '.');
  return /^-?\d+(\.\d+)?$/.test(t) && !/^-?\d{1,3}\.\d{3}$/.test((typed ?? '').trim()) ? moneyText(Number(t)) : typed;
}

/** « 3 quantités écrites ». */
export const madeText = (n: number, w: ListWords) => `${count(n, w)} ${(w.made ?? ['créé', 'créés'])[n < 2 ? 0 : 1]}`;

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
