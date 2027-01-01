/**
 * T428 (ROAD-15 step 8): the bon de paiement three ways. A: HYDRA prepares it. B: the company writes its own paper by hand, with its number and its photo. C: prepared, then changed by a person, with a reason.
 *   node e2e/stories/428-three-bons.mjs      (settings: top of lib.mjs). It ends with 1 while one way is not as written in ROAD-15.
 */
import { execFileSync } from 'node:child_process';
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { OUT, Table, done } from './lib.mjs';
import { EXPECTED as X, account, charged, flat, fr, invoiced, must, papered, pay, visas, worked, world } from './finance-world.mjs';

const t = new Table('428-three-bons'), SIZES = [1440, 390], w = await charged(await worked(await world())), { finance, gerant, chefProjet, co } = w;
const { paper } = await papered(w), invoice = await invoiced(w, paper), way = (k, did, says, right) => t.add(k, 'Finance', did, says, right);

// ── A. Prepared by HYDRA: from his account, « Demander le paiement » ────────────────────────
await finance.go(`/sous-traitants/${w.contract}`); await finance.see('Reste à payer'); await finance.quiet();
const ask = finance.page.getByRole('link', { name: 'Demander le paiement' }).or(finance.page.getByRole('button', { name: 'Demander le paiement' })).first();
await ask.click(); await finance.quiet(); await finance.page.waitForTimeout(700);
await finance.shot('428-A1-prepare', SIZES);
const filled = await finance.page.locator('input, textarea').evaluateAll(l => l.filter(e => e.offsetParent && e.value).map(e => `${e.id || e.getAttribute('aria-label') || e.name}=${e.value}`));
way('A', 'opens the bon from his account: how much is already written?', `${filled.length} boxes: ${filled.join(' ; ')}`, filled.some(x => x.replace(/[\s\u202f\u00a0]/g, '').includes('2711,641')));
const a = must(await pay(w, { amount: 1000, factureId: invoice, noInvoiceReason: null, paymentRef: 'V-201', label: 'Situation 1, première part' }), 'A').id;
await visas(w, a);
const bonOf = async m => (await finance.get(`/api/cash/vouchers/${m}`)).json ?? {}, one = await bonOf(a);
way('A', 'the bon has its number', JSON.stringify(one).slice(0, 160), /BP-/.test(JSON.stringify(one)));
/** The words of the PDF, as a person reads them. */
const pdfOf = async (m, name) => { const r = await finance.context.request.get(`/api/cash/vouchers/${m}/pdf`), f = join(OUT, name); writeFileSync(f, await r.body()); return flat(execFileSync('pdftotext', ['-layout', f, '-'], { encoding: 'utf8' })); };
const printed = await pdfOf(a, '428-A.pdf');
way('A', 'the printed bon says the amount, what is kept for the State, and what leaves the bank', ['1 000,000', '10,000', '990,000'].map(x => `${x} ${printed.includes(x)}`).join(' ; '), ['1 000,000', '10,000', '990,000'].every(x => printed.includes(x)));
way('A', `the printed bon explains how ${fr(X.ttc)} became ${fr(X.left)}`, [X.ttc, X.kept, X.supplied, X.forHim, X.late].map(n => `${fr(n)} ${printed.includes(fr(n))}`).join(' ; '), [X.ttc, X.kept, X.supplied, X.forHim, X.late].every(n => printed.includes(fr(n))));

// ── B. By hand: the paper of the company, n° 118, with its photo ───────────────────────────
// T432: the company says once that it writes its own bons. A company that never chose keeps the bon of HYDRA (way A).
await gerant.go('/tresorerie/reglages-paiement'); await gerant.quiet(); await gerant.page.getByText('Nous écrivons notre bon').click(); await gerant.shot('428-B0-reglage', SIZES);
await gerant.page.getByRole('button', { name: 'Enregistrer' }).click(); await gerant.quiet();
must(await gerant.get('/api/cash/payment-settings')).own || way('B', 'the gérant chooses « Nous écrivons notre bon »', 'not kept', false);
await finance.go(`/tresorerie/operations/new?type=OUT&partyId=${co.st1}&projectId=${co.siteA}&amount=300`); await finance.quiet(); await finance.page.waitForTimeout(700); await finance.shot('428-B0-saisie', SIZES);
const hand = must(await pay(w, { amount: 300, factureId: invoice, noInvoiceReason: null, voucherNo: '118', paymentRef: 'V-202', label: 'Bon 118, avance de la semaine' }), 'B').id;
const photo = await finance.form(`/api/cash/vouchers/${hand}/proof`, 'nothing', {}, 'file', [await w.drawn('BON DE PAIEMENT n° 118\nST-1 Terrassement\n300,000 TND', true)]);
way('B', 'adds the photo of the paper', `${photo.status} ${photo.says} ${photo.text.slice(0, 120)}`, photo.status < 300);
await visas(w, hand);
const d = JSON.stringify(await bonOf(hand)); await pdfOf(hand, '428-B.pdf');
way('B', 'one payment, one number: is 118 the number of this bon?', d.slice(0, 200), d.includes('118') && !/BP-\d{4}-\d+/.test(d));
await finance.go(`/tresorerie/operations/${hand}`); await finance.quiet(); await finance.shot('428-B1-a-la-main', SIZES);
for (const path of ['/tresorerie/bons']) {
  await finance.go(path); await finance.quiet(); const page = flat(await finance.text());
  way('B', `n° 118 in the list ${path}`, page.includes('118') ? 'read' : 'not read', page.includes('118'));
  await finance.shot(`428-B2-liste${path.replaceAll('/', '-')}`, SIZES);
}
const found = await finance.get('/api/find?q=118');
way('B', 'the search (Ctrl K) finds 118', JSON.stringify(found.json).slice(0, 200), JSON.stringify(found.json).includes('118'));
const file = must(await finance.get(`/api/dossiers/PAYMENT/${hand}`));
way('B', '« Le dossier »: contract, attachement, his paper', `${file.steps.map(s => s.kind).join(' > ')}; ${file.steps.find(s => s.kind === 'PAYMENT')?.papers.map(p => p.name)}`, file.steps.some(s => s.kind === 'CONTRACT') && file.steps.find(s => s.kind === 'PAYMENT')?.papers.length > 0);
way('B', 'his photo is called what it is', file.steps.find(s => s.kind === 'PAYMENT')?.papers.map(p => p.name).join(), file.steps.find(s => s.kind === 'PAYMENT')?.papers.every(p => !/FACTURE/i.test(p.name)));
const none = await pay(w, { amount: 50, factureId: invoice, noInvoiceReason: null, voucherNo: '119', paymentRef: 'V-203', label: 'Bon 119 sans photo' });
way('B', 'a paper number without its paper: is something said?', JSON.stringify(none.json?.warnings ?? none.says), none.status >= 400 || (none.json?.warnings ?? []).some(x => /photo|papier|scan/i.test(x)));

// ── C. Prepared, then changed ───────────────────────────────────────────────────────────────
const left = (await account(w)).account.left;
const less = await pay(w, { amount: 800, claimedAmount: left, factureId: invoice, noInvoiceReason: null, paymentRef: 'V-204', label: 'Situation 1, suite' });
way('C', `HYDRA proposed ${fr(left)}, the person writes 800,000: is a reason asked?`, `${less.status} ${less.code} ${less.says} ${JSON.stringify(less.json?.warnings ?? [])}`, less.status === 409 || less.status === 400);
const said = await pay(w, { amount: 800, claimedAmount: left, varianceReason: 'Le reste après le contrôle du remblai', factureId: invoice, noInvoiceReason: null, paymentRef: 'V-205', label: 'Situation 1, suite' });
way('C', 'the same with a reason', `${said.status} ${said.says}`, said.status < 300);
if (said.status < 300) { const c = JSON.stringify((await finance.get(`/api/cash/movements/${said.json.id}/detail`)).json); way('C', 'the reason is in the history of the payment', c.includes('remblai') ? 'kept' : 'not there', c.includes('remblai')); await finance.go(`/tresorerie/operations/${said.json.id}`); await finance.quiet(); await finance.shot('428-C1-change', SIZES); }
const bad = t.end(finance, gerant, chefProjet);
await done();
process.exit(bad ? 1 : 0);
