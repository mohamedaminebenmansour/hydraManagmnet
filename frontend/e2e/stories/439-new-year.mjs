/**
 * T439 (ROAD-15 step 19): the night of the new year. A payment on 31/12, one twenty minutes after midnight, a page left open between the two, a payment of December written in January, and December closed.
 *   DAY0=2026-12-31 e2e/stories/clock.sh start, then with the variables of clock.sh: node e2e/stories/439-new-year.mjs       what must happen is written in each line before the act
 */
import { execFileSync } from 'node:child_process';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { SECRET, Table, clock, done, must, sql } from './lib.mjs';
import { EXPECTED as X, charged, fr, id, invoiced, papered, pay, r3, same, today, visas, worked, world } from './finance-world.mjs';

const HERE = dirname(fileURLToPath(import.meta.url)), t = new Table('439-new-year'), add = (part, what, must_, said, right) => t.add(part, what, must_, said, right);
const move = (d, hour) => { execFileSync(join(HERE, 'clock.sh'), ['set', d, hour]); clock.shift = new Date(`${d}T${hour}:00+01:00`) - Date.now(); };
move('2026-12-31', '22:40');
const w = await charged(await worked(await world('SOC-N Travaux'))), { co, gerant, finance, chefProjet } = w, { paper } = await papered(w), invoice = await invoiced(w, paper);
const to = (amount, more = {}) => ({ amount, factureId: invoice, noInvoiceReason: null, label: 'Situation 1', ...more });
const voucher = m => sql(`select coalesce(max(number), '') from payment_voucher where movement_id = '${m}'`), left = async () => must(await chefProjet.get(`/api/subcontracts/${w.contract}`), 'account').account.left;
const sign = async p => { await p.call('GET', '/api/auth/password-policy'); must(await p.call('POST', '/api/auth/login', { email: p.who.email, password: SECRET }), 'sign-in'); await p.get('/api/auth/me'); };

// ── 31/12 ────────────────────────────────────────────────────────────────────────────────────
const a = must(await pay(w, to(1000, { paymentRef: 'V-1' })), 'payment of December').id; await visas(w, a);
const before = await left();
add('31/12 22:40', 'pays 1 000,000 of his invoice', `a bon of 2026; ${fr(X.left - 1000)} left`, `${voucher(a)} | ${before}`, /2026/.test(voucher(a)) && same(before, r3(X.left - 1000)));
const old = await finance.context.newPage(); await old.clock.install({ time: new Date('2026-12-31T22:50:00+01:00') });
await old.goto(`/tresorerie/operations/new?type=OUT&partyId=${co.supplier}`); await old.waitForLoadState('networkidle');

// ── 01/01, twenty minutes after midnight: in London it is still 2026 ─────────────────────────
move('2027-01-01', '00:20'); for (const p of [gerant, finance, chefProjet]) { await p.context.clock.setSystemTime(new Date('2027-01-01T00:20:00+01:00')); await sign(p); }
add('01/01 00:20', 'nothing was done since', 'the account of the subcontractor is the same', `${await left()}`, same(await left(), before));
await old.clock.setSystemTime(new Date('2027-01-01T00:21:00+01:00')); await old.getByLabel('Montant', { exact: false }).first().fill('62'); await old.waitForTimeout(600);
let sent = ''; await old.route('**/api/cash/operations', r => { sent = r.request().postDataJSON()?.date ?? ''; return r.abort(); });
await old.getByRole('button', { name: /Garder en brouillon/ }).last().click(); await old.waitForTimeout(600); await old.close();
add('01/01 00:20', 'the page opened in December is used in January', 'the payment is of 01/01/2027', sent, sent === '2027-01-01');
const b = must(await pay(w, to(500, { paymentRef: 'V-2' })), 'payment of January').id; await visas(w, b);
add('01/01 00:20', 'pays 500,000', 'the first bon of 2027, not of 2026', voucher(b), /2027-0*1$/.test(voucher(b)));
const late = must(await pay(w, to(200, { paymentRef: 'V-3', date: '2026-12-31' })), 'payment of December, written in January').id; await visas(w, late);
add('01/01 00:20', 'writes a payment made on 31/12', 'the next bon of 2026, no number twice', voucher(late), /2026/.test(voucher(late)) && voucher(late) !== voucher(a));
add('01/01 00:20', 'the account after the three', fr(X.left - 1700), `${await left()}`, same(await left(), r3(X.left - 1700)));
const out = async (from, until) => must(await finance.get(`/api/cash/pots/${co.bank}/statement?from=${from}&to=${until}`), 'statement');
const dec = await out('2026-12-01', '2026-12-31'), jan = await out('2027-01-01', '2027-01-31'), mine = ls => r3(ls.filter(l => [a, b, late].includes(l.id)).reduce((n, l) => n + Number(l.amount), 0));
add('the two months', 'what left the bank for him', '1 % is kept for the State: December 1 188,000, January 495,000', `${mine(dec)} and ${mine(jan)}, ${dec.length} and ${jan.length} lines`, same(mine(dec), 1188) && same(mine(jan), 495));
const flow = async (from, until) => must(await finance.get(`/api/cash/insight/summary?from=${from}&to=${until}`), 'where the money goes').out, [f12, f1, both] = [await flow('2026-12-01', '2026-12-31'), await flow('2027-01-01', '2027-01-31'), await flow('2026-12-01', '2027-01-31')];
add('the two months', '« Où va l\'argent »', 'December + January = the two together, January 495,000', `${f12} + ${f1} = ${both}`, same(r3(f12 + f1), both) && same(f1, 495));
await finance.go('/'); await finance.shot('439-10-nouvel-an', [1440, 390]);

// ── December is closed ───────────────────────────────────────────────────────────────────────
let r = await gerant.post('/api/periods/close', { month: '2026-12', projectId: null, forceReason: 'Essai' });
add('December closed', 'the gérant closes December', 'closed', `${r.status} ${r.says ?? ''}`.slice(0, 200), r.status < 300);
r = await pay(w, to(100, { date: '2026-12-31', paymentRef: 'V-4' })); add('December closed', 'one more payment of 31/12', 'refused with its reason', `${r.status} ${r.says}`, r.status === 409 && /clôtur/.test(r.says));
r = await pay(w, to(100, { paymentRef: 'V-5' })); add('December closed', 'the same one on 01/01', 'saved', `${r.status} ${r.says ?? ''}`, r.status < 300);
r = await gerant.post(`/api/cash/movements/${a}/reverse`, { reason: 'Erreur' }); add('December closed', 'cancels the payment of December', 'the closed month does not move', `${r.status} ${r.says ?? ''}`.slice(0, 200), r.status >= 400 || sql(`select count(*) from cash_movement where reverses_id = '${a}' and movement_date < '2027-01-01'`) === '0');
for (const p of [gerant, finance, chefProjet]) for (const e of p.errors) add('errors of the pages', p.who.name, 'none', e, false);
const bad = t.end(); await done(); process.exit(bad ? 1 : 0);
