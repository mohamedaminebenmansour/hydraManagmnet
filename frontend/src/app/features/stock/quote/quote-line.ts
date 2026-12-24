import { NameMatch, NamedItem, QuoteLine } from './quote.api';

/** A line of a quote being typed. link: who said which material it is. */
export interface LineDraft {
  id?: string; reference: string; words: string; itemId: string | null; itemName: string; itemUnit: string; factor: number | null;
  quantity: number | null; unit: string; price: number | null; discount: number | null; vat: number | null; printed: number | null;
  link: 'taught' | 'person' | null; proposals: NamedItem[];
}

export const newLine = (): LineDraft => ({ reference: '', words: '', itemId: null, itemName: '', itemUnit: '', factor: null, quantity: null, unit: '', price: null, discount: null, vat: null,
  printed: null, link: null, proposals: [] });

export const fromLine = (l: QuoteLine): LineDraft => ({ id: l.id, reference: l.reference ?? '', words: l.words ?? '', itemId: l.itemId, itemName: l.itemName ?? '', itemUnit: l.itemUnit ?? '', factor: l.factor,
  quantity: l.quantity, unit: l.unit ?? '', price: l.unitPrice, discount: l.discountPct || null, vat: l.vatRate, printed: l.printedTotal, link: l.itemId ? 'person' : null, proposals: [] });

export const isWritten = (l: LineDraft): boolean => !!(l.reference.trim() || l.words.trim() || l.itemId || l.price != null);

/** The same reading as QuoteRules.unitKey on the server. */
export const unitKey = (u: string): string => u.replace('²', '2').replace('³', '3').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[\s.]+/g, '');

/** A pipe sold by the bar and counted by the metre: somebody says how many metres a bar has. */
export const asksFactor = (l: LineDraft): boolean => !!l.itemId && !!l.unit.trim() && unitKey(l.unit) !== unitKey(l.itemUnit);

export const lineToSend = (l: LineDraft) => ({ id: l.id ?? null, reference: l.reference.trim() || null, words: l.words.trim() || null, itemId: l.itemId, factor: asksFactor(l) ? l.factor : null,
  quantity: l.quantity, unit: l.unit.trim() || null, unitPrice: l.price, discountPct: l.discount, vatRate: l.vat, printedTotal: l.printed });

const round = (n: number) => Math.round((n + Number.EPSILON) * 1000) / 1000;

export const lineTotal = (l: LineDraft): number | null => l.quantity == null || l.price == null ? null : round(l.quantity * l.price * (1 - (l.discount ?? 0) / 100));

/** Shown while typing; the server calculates it again when it is saved. */
export function quoteTotal(lines: LineDraft[], discount: number | null): number | null {
  const all = lines.map(lineTotal);
  return !all.length || all.some(t => t == null) ? null : round(all.reduce<number>((s, t) => s + t!, 0) * (1 - (discount ?? 0) / 100));
}

/** The answer of the server on the lines asked: a taught name is filled, a proposal waits for a person, a choice made by hand is never touched. */
export function applyNames(lines: LineDraft[], asked: number[], found: NameMatch[]): LineDraft[] {
  return lines.map((l, i) => {
    const m = found[asked.indexOf(i)];
    if (!m || l.link === 'person') return l;
    if (m.taught) return { ...l, itemId: m.taught.id, itemName: m.taught.name, itemUnit: m.taught.unit, factor: m.factor, link: 'taught' as const, proposals: [] };
    return { ...l, itemId: null, itemName: '', itemUnit: '', factor: null, link: null, proposals: m.proposals };
  });
}
