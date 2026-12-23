import { TaxFamily, TaxInForce, TaxMode } from '@app/core/services/purchase-tax.service';

/**
 * T93 (docs/modules/purchase/taxes-achat.md): one tax being typed on an invoice. id: its tax of the list, null when written by hand (PX9).
 * base: only for a second TVA (PX8). typed: a person wrote the amount, the calculation no longer replaces it (PX6).
 */
export interface TaxDraft {
  key: number; id: string | null; name: string; family: TaxFamily; mode: TaxMode; value: number | null; inVatBase: boolean;
  base: number | null; amount: number | null; typed: boolean; bad: boolean;
}

/** More than this between the paper and the calculation is said. */
export const TAX_GAP = 0.01;

const round = (n: number) => Math.round(n * 1000) / 1000;
/** In millimes and hundredths of a percent, so 0.5 millime rounds as on the server. */
const share = (base: number, percent: number) => Math.round(Math.round(base * 1000) * Math.round(percent * 100) / 10000) / 1000;

/** The first TVA is always on the form, empty. It takes what the other TVA leave (PX8). */
export const emptyVat = (key: number): TaxDraft =>
  ({ key, id: null, name: 'TVA', family: 'VAT', mode: 'AMOUNT', value: null, inVatBase: false, base: null, amount: null, typed: false, bad: false });

export const fromList = (t: TaxInForce, key: number): TaxDraft =>
  ({ key, id: t.id, name: t.name, family: t.family, mode: t.mode, value: t.value, inVatBase: t.inVatBase, base: null, amount: null, typed: false, bad: false });

export const byHand = (key: number): TaxDraft => ({ ...emptyVat(key), name: '', family: 'OTHER' });

const vats = (all: TaxDraft[]) => all.filter(t => t.family === 'VAT');
const sum = (all: TaxDraft[]) => round(all.reduce((s, t) => s + (t.amount ?? 0), 0));

/** PX7: HT and the taxes that enter the base of the TVA. */
export const vatBase = (ht: number | null, all: TaxDraft[]): number => round((ht ?? 0) + sum(all.filter(t => t.inVatBase)));

/** What a rate is applied on. */
export function baseOf(ht: number | null, all: TaxDraft[], t: TaxDraft): number | null {
  if (ht == null) return null;
  if (t.family !== 'VAT') return ht;
  const [first, ...others] = vats(all);
  return t.key === first.key ? round(vatBase(ht, all) - others.reduce((s, o) => s + (o.base ?? 0), 0)) : t.base;
}

/** The calculation, or null when there is nothing to calculate. */
export function expectedOf(ht: number | null, all: TaxDraft[], t: TaxDraft): number | null {
  if (t.value == null) return null;
  if (t.mode === 'AMOUNT') return t.value;
  const base = baseOf(ht, all, t);
  return base == null || base < 0 ? null : share(base, t.value);
}

/** Writes the amounts nobody typed, in the order of PX7: the taxes of the base first. */
export function calculate(ht: number | null, all: TaxDraft[]): TaxDraft[] {
  const write = (list: TaxDraft[], when: (t: TaxDraft) => boolean) => list.map(t => {
    if (!when(t) || t.typed || t.value == null) return t;
    const amount = expectedOf(ht, list, t);
    return amount === t.amount ? t : { ...t, amount };
  });
  return write(write(all, t => t.inVatBase), t => !t.inVatBase);
}

export const totalTaxes = (all: TaxDraft[]): number => sum(all);
/** Only the TVA of the start may stay empty: it is then not sent. */
export const isWritten = (t: TaxDraft): boolean => t.amount != null;

/** What stops the saving, or null. */
export function taxProblem(ht: number | null, all: TaxDraft[]): string | null {
  if (all.some(t => t.bad)) return 'Montant illisible. Exemple : 1 250,500.';
  if (all.some(t => t.name.trim().length < 2)) return 'Écrivez le nom de la taxe ajoutée à la main, ou retirez-la.';
  const [first, ...others] = vats(all);
  if (others.some(t => t.base == null)) return 'Indiquez sur quel montant HT porte la deuxième TVA.';
  if (first && ht != null && (baseOf(ht, all, first) ?? 0) < 0) return 'La deuxième TVA porte sur plus que le total HT.';
  const empty = all.slice(1).find(t => !isWritten(t));
  return ht != null && empty ? `Écrivez le montant de « ${empty.name.trim()} », ou retirez-la.` : null;
}

export const toSend = (ht: number | null, all: TaxDraft[]) => all.filter(isWritten).map(t => ({
  taxId: t.id, name: t.name.trim(), family: t.family, value: t.id || t.mode === 'AMOUNT' ? null : t.value, base: t.family === 'VAT' ? baseOf(ht, all, t) : null, amount: t.amount,
}));

/** Another date, another list (PX2). A tax that is not in force that day stays as written on the paper, by hand; its name is returned so the page says it. */
export function onAnotherDay(all: TaxDraft[], list: TaxInForce[]): { drafts: TaxDraft[]; gone: string[] } {
  const gone: string[] = [];
  const drafts = all.map(t => {
    if (!t.id) {   // the date is right again, or the person wrote a name of the list: it is the same tax
      const same = list.find(x => x.name.toLowerCase() === t.name.trim().toLowerCase() && x.family === t.family && !all.some(o => o.id === x.id));
      return same ? { ...fromList(same, t.key), base: t.base, amount: t.amount, typed: t.typed } : t;
    }
    const now = list.find(x => x.id === t.id);
    if (now) return { ...t, name: now.name, value: now.value, inVatBase: now.inVatBase };
    gone.push(t.name);
    return { ...t, id: null, inVatBase: false, typed: true, ...(t.mode === 'AMOUNT' ? { value: null } : {}) };
  });
  return { drafts, gone };
}
