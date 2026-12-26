/** T226: cells copied from Excel are lines and tabs; from a file .csv they are semicolons. */
export interface Pasted { rows: string[][]; width: number; /** What the person chooses from: the title of the column, or its first cell. */ columns: string[]; titled: boolean }
const NAME = /^(noms?|pr[ée]noms?|nom et pr[ée]nom|ouvriers?|employ[ée]s?)\b/i, TRADE = /^(m[ée]tiers?|fonctions?|postes?|qualifications?|sp[ée]cialit[ée]s?)\b/i;

export function readCells(text: string): Pasted {
  const cut = text.includes('\t') ? '\t' : ';';
  const all = text.split(/\r?\n/).filter(l => l.trim()).map(l => l.split(cut).map(c => c.trim().replace(/^"(.*)"$/, '$1')));
  const width = Math.max(0, ...all.map(r => r.length)), titled = !!all[0]?.some(c => NAME.test(c) || TRADE.test(c));
  return { rows: titled ? all.slice(1) : all, width, titled, columns: Array.from({ length: width }, (_, i) => titled ? all[0][i] || `Colonne ${i + 1}` : `Colonne ${i + 1}${all[0]?.[i] ? ' : ' + all[0][i].slice(0, 24) : ''}`) };
}

/** By the titles; else the first two columns that hold words, not numbers. */
export function guessColumns(p: Pasted): { name: number; trade: number } {
  const byTitle = (r: RegExp) => p.titled ? p.columns.findIndex(c => r.test(c)) : -1;
  const words = p.columns.map((_, i) => i).filter(i => p.rows.some(r => /\p{L}{2}/u.test(r[i] ?? '')));
  const name = byTitle(NAME) >= 0 ? byTitle(NAME) : words[0] ?? 0;
  return { name, trade: byTitle(TRADE) >= 0 ? byTitle(TRADE) : words.find(i => i !== name) ?? (name ? 0 : 1) };
}

/** Only these two cells of each line are ever sent. */
export function peopleOf(p: Pasted, c: { name: number; trade: number }): { name: string; trade: string }[] {
  return p.rows.map(r => ({ name: r[c.name] ?? '', trade: r[c.trade] ?? '' })).filter(x => x.name || x.trade);
}
