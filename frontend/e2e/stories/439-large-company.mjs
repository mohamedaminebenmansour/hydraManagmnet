/**
 * T439 (ROAD-15 step 19): the money pages in a company with about 90,000 records. One month is played by hand, then every record is copied with its links (speed/big-company.sql, the same as SpeedTest).
 * Each page is opened in the browser by finance and by the gérant; the time is from the press to the last number. Then one payment is made, and must be found.
 *   node e2e/stories/439-large-company.mjs       WORK=1000 (times the work)
 */
import { execFileSync } from 'node:child_process';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { Table, done, must, sql } from './lib.mjs';
import { charged, id, invoiced, papered, today, visas, worked, world } from './finance-world.mjs';

const t = new Table('439-large-company'), HERE = dirname(fileURLToPath(import.meta.url)), MAX = path => ['/', '/tableau-de-bord'].includes(path) ? 6000 : 4000;      // these two add up the whole company
const w = await world('SOC-L Travaux'); await worked(w); await charged(w); const { paper } = await papered(w); await invoiced(w, paper);
const { co, finance, gerant } = w;
execFileSync('psql', ['-qAt', '-v', 'ON_ERROR_STOP=1', '-f', join(HERE, '../../../backend/src/test/resources/speed/big-company.sql')]);
const made = sql(`select tab || ' ' || rows from big_company('${co.org}', ${process.env.WORK ?? 1000}, 20, 1500)`).split('\n').map(l => l.split(' ')), total = made.reduce((n, l) => n + Number(l[1]), 0);
sql('analyze');
t.add('the company', 'HYDRA', 'records made', `${total} in ${made.length} lists: ${made.sort((a, b) => b[1] - a[1]).slice(0, 6).map(l => l.join(' ')).join(', ')}`, total > 80_000);
const PAGES = [['Accueil', '/'], ['Caisses et banques', '/tresorerie/caisses'], ['À payer', '/tresorerie/a-payer'], ['Bons pour paiement', '/tresorerie/bons'], ['Nouveau paiement', '/tresorerie/operations/new?type=OUT'],
  ['Où va l’argent', '/tresorerie/ou-va-argent'], ['Factures', '/stock/factures'], ['Sous-traitants', '/sous-traitants'], ['Son compte', `/sous-traitants/${w.contract}`], ['Tiers', '/tresorerie/parties'], ['Égal ou pas ?', '/egal'],
  ['Papiers du mois', '/papiers-du-mois'], ['Mes actions', '/mes-actions'], ['Coûts par lot', '/couts'], ['Tableau de bord', '/tableau-de-bord']];
for (const [who, p] of [['Finance', finance], ['Gérant', gerant]]) for (const [name, path] of PAGES) {
  const from = Date.now(); let slow = '', worst = 0;
  const see = r => { if (!r.url().includes('/api/')) return; const ms = r.request().timing().responseEnd; if (ms > worst) { worst = ms; slow = new URL(r.url()).pathname; } };
  p.page.on('requestfinished', async q => { const r = await q.response().catch(() => null); if (r) see(r); });
  await p.go(path); await p.page.waitForLoadState('networkidle').catch(() => {}); await p.page.waitForFunction(() => !document.querySelector('main hydra-loading, hydra-loading, [aria-busy=true]'), null, { timeout: 20_000 }).catch(() => {});
  const ms = Date.now() - from, words = (await p.text()).replace(/\s+/g, ' '); p.page.removeAllListeners('requestfinished');
  t.add('a page', who, `${name}, ${path.replace(w.contract, '…')}`, `${ms} ms; the slowest address ${Math.round(worst)} ms ${slow}; ${words.length} letters`, ms < MAX(path) && words.length > 200 && !/Impossible|introuvable|cette page n'existe pas/i.test(words));
}
await finance.go('/tresorerie/a-payer'); await finance.shot('439-20-grande-entreprise', [1440, 390]);
const from = Date.now(), one = must(await finance.post('/api/cash/operations', { key: id(), kind: 'OUT', send: true, date: today(), fromPotId: co.bank, projectId: co.siteA, partyId: co.supplier, amount: 777.123, paymentMode: 'VIREMENT', paymentRef: 'V-777', label: 'Grande entreprise', noInvoiceReason: 'Ticket à venir' }), 'payment').id, ms = Date.now() - from;
await visas(w, one); t.add('a payment', 'Finance', 'one payment in this company', `${ms} ms, ${sql(`select status from cash_movement where id = '${one}'`)}`, ms < 2000 && sql(`select status from cash_movement where id = '${one}'`) === 'POSTED');
const found = must(await finance.get('/api/cash/insight/lines?q=grande%20entreprise&size=50'), 'search'); t.add('a payment', 'Finance', 'it is found by its words', JSON.stringify(found).slice(0, 120), JSON.stringify(found).includes(one));
for (const p of [gerant, finance]) for (const e of p.errors) t.add('errors of the pages', p.who.name, 'none', e, false);
const bad = t.end(); await done(); process.exit(bad ? 1 : 0);
