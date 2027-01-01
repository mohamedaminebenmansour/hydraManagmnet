/**
 * T426 (ROAD-15 step 6): ST-1 comes to the office and asks his six questions. The page of the office and his phone are read side by side, to the millime; what he must never see is looked for in every answer that his phone receives.
 *   node e2e/stories/426-the-visit.mjs      (settings: top of lib.mjs; PHONE=<file> writes the steps of the real phone app, played by hydra_v0 testing/live/play.dart)
 * The expected amounts are in finance-world.mjs, written by hand first. It ends with 1 while something is not as he has the right to expect.
 */
import { writeFileSync } from 'node:fs';
import { Table, done } from './lib.mjs';
import { EXPECTED as X, HisPhone, PRICE, account, charged, flat, fr, invoiced, must, papered, pay, same, visas, worked, world } from './finance-world.mjs';

const t = new Table('426-the-visit'), SIZES = [1440, 390];
const ask = (q, says, right) => t.add('question', 'ST-1', q, says, right), office = (who, did, says, right) => t.add('office', who, did, says, right);
const w = await worked(await world()), { co, gerant, finance, chefProjet } = w;
const open = async (who, tab) => { await who.go(`/sous-traitants/${w.contract}${tab ? `?onglet=${tab}` : ''}`); await who.see('Reste à payer'); await who.quiet(); return flat(await who.text()); };
const top = async who => flat(await who.page.locator('section.top').innerText());

// ── Before his first paper: the work is accepted, the money is not written anywhere ─────────
await charged(w);
await open(chefProjet); let said = await top(chefProjet);
await chefProjet.shot('426-01-accepte-sans-papier', SIZES);
ask('work is accepted and on no paper yet: does the first sentence say so?', said, /pas encore|sans attachement|sur aucun papier/i.test(said) && !/de plus que son dû/.test(said));

// ── The paper of the month, his invoice, the payment that waits ─────────────────────────────
const { paper } = await papered(w);
let a = (await account(w)).account;
office('HYDRA', 'the account after the attachement, each row against the hand', `HT ${a.works}, TVA ${a.vat}, TTC ${a.worksTtc}, garantie ${a.retention}, fourni ${a.supplied}, à sa place ${a.paidForHim}, retard ${a.late}, dû ${a.due}, reste ${a.left}, avance ouverte ${a.advanceOpen}`,
  [[a.works, X.ht], [a.vat, X.vat], [a.worksTtc, X.ttc], [a.retention, X.kept], [a.supplied, X.supplied], [a.paidForHim, X.forHim], [a.late, X.late], [a.due, X.due], [a.left, X.left], [a.advanceOpen, X.advanceOpen]].every(([h, e]) => same(h, e)));
const invoice = await invoiced(w, paper);
office('Finance', 'puts the photo of his invoice', `${w.invoicePhoto.status} ${w.invoicePhoto.says}`, w.invoicePhoto.status < 300);
const bon = must(await pay(w, { amount: X.left, factureId: invoice, noInvoiceReason: null, paymentRef: 'V-102', label: 'Situation 1, CT-F1' }), 'payment').id;
await open(chefProjet); said = await top(chefProjet);
await chefProjet.shot('426-02-un-bon-attend', SIZES);
ask('my bon only waits for a signature: does the page say that I am paid?', said, !/payé de tout son dû/.test(said) && /attend/.test(said));
await visas(w, bon);
a = (await account(w)).account;
office('Finance', 'the payment is made', `payé ${a.paid}, reste ${a.left}`, same(a.paid, X.advance + X.left) && same(a.left, 0));

// ── He works again: accepted, on no paper ───────────────────────────────────────────────────
await w.laid(108, 132); await w.dug(108, 132, 21.6);

// ── His phone ───────────────────────────────────────────────────────────────────────────────
must(await gerant.put('/api/sub-accounts/door', { open: true }), 'door');
const shown = must(await gerant.post('/api/sub-accounts', { partyId: co.st1, name: 'Chef ST-1' }), 'his code'), phone = new HisPhone();
const live = process.env.PHONE ? must(await gerant.post('/api/sub-accounts', { partyId: co.st1, name: 'Chef ST-1 bis' }), 'second code').code : null;
phone.token = (await phone.call('POST', '/sign-in', { code: shown.code, phoneName: 'Téléphone exemple' })).json.token;
const read = async () => (await phone.call('GET', '/work')).json.contracts.find(c => c.id === w.contract);

// 1. What did I do?
let page = await open(gerant, 'travaux'), his = await read();
await gerant.shot('426-03-q1-ce-que-j-ai-fait', SIZES, '[role=tablist]');
ask('1. What did I do? (office)', page.match(/Conduite DN 200.{0,120}/)?.[0] ?? '', page.includes(fr(X.pipe)) && page.includes(fr(X.manhole)) && page.includes(fr(X.trench)));
ask('1. What did I do? (phone)', his.works.map(x => `${x.done} ${x.unit} = ${x.amount}`).join(' ; '), same(his.works[0].amount, X.pipe) && same(his.works[1].amount, X.manhole) && same(his.works[2].amount, X.trench));
// 2. Accepted, and on no paper
await open(gerant); said = await top(gerant);
await gerant.shot('426-04-q2-accepte-sans-papier', SIZES, '[role=tablist]');
const waiting = 24 * PRICE.pipe + 21.6 * PRICE.trench;       // 1 399,200 + 294,624 = 1 693,824 HT
ask('2. What is accepted but not on a paper? (office, without a click)', said, said.includes(fr(waiting)));
ask('2. What is accepted but not on a paper? (phone)', his.works.map(x => x.accepted ?? 0).join(' ; '), same(his.works[0].accepted, 24) && same(his.works[2].accepted, 21.6));
// 3. What did you take, and why?
page = await open(gerant, 'deductions');
await gerant.shot('426-05-q3-ce-que-vous-avez-pris', SIZES, '[role=tablist]');
ask('3. What did you take, and why? (office)', [X.tube, X.tubeBack, X.digger, X.fuel, X.forHim, X.late].map(n => `${fr(n)} ${page.includes(fr(n))}`).join(' ; '), [X.tube, X.tubeBack, X.digger, X.fuel, X.forHim, X.late].every(n => page.includes(fr(n))));
const taken = his.taken.map(x => `${x.kind} ${x.what ?? ''} ${x.quantity ?? ''} ${x.amount}`);
ask('3. What did you take, and why? (phone)', taken.join(' ; '), same(his.taken.reduce((n, x) => n + Number(x.amount), 0), X.supplied + X.forHim + X.late));
ask('3. ... and « a purchase paid for you »: paid for what?', JSON.stringify(his.taken.find(x => x.kind === 'PAYMENT')), !!his.taken.find(x => x.kind === 'PAYMENT')?.what);
// 4. What did you pay, when, how?
page = await open(gerant, 'paiements');
await gerant.shot('426-06-q4-ce-que-vous-avez-paye', SIZES, '[role=tablist]');
ask('4. What did you pay, when, how? (office)', page.match(/Paiements? .{0,20}Situation.*?(?=Historique|$)/)?.[0]?.slice(0, 200) ?? page.slice(-420, -200), page.includes(fr(X.left)) && page.includes(fr(X.advance)) && page.includes('Virement'));
ask('4. What did you pay? (phone)', JSON.stringify(his.paid), his.paid.length === 2 && same(his.paid.reduce((n, x) => n + Number(x.amount), 0), X.advance + X.left));
ask('4. ... the bank gave him less: is the part kept for the State said? (phone)', `${fr(X.left)} paid, ${fr(X.net)} received, ${fr(X.rs)} for the State`, his.paid.some(x => same(x.withheld, X.rs)));
ask('4. ... the same on the page of the office', `${fr(X.rs)}`, page.includes(fr(X.rs)));
// 5. What is left, and who holds it?
ask('5. What is left, and who holds it? (phone)', `reste ${his.left}, ${JSON.stringify(his.next)}`, same(his.left, (await account(w)).account.left) && !!his.next?.holder);
ask('5. What is left, and who holds it? (office)', said, said.includes(fr(0)) && /retenue|garantie/i.test(said + ' ' + await open(gerant)));
// Row by row, the two sides
const rows = Object.fromEntries(his.rows.map(r => [r.code, Number(r.amount)])); a = (await account(w)).account;
office('HYDRA', 'his phone and the office, row by row', JSON.stringify(rows), [a.works, a.vat, a.retention, a.supplied, a.paidForHim, a.late].every(v => Object.values(rows).some(x => same(Math.abs(x), v))));
// 6. I do not agree
const choice = must(await chefProjet.get(`/api/subcontracts/${w.contract}/answer`)).choices.find(c => c.kind === 'CHARGE' && same(Math.abs(c.amount), X.late));
office('Chef de projet', 'the late days are among what he can contest', JSON.stringify(choice), !!choice);
must(await chefProjet.form(`/api/subcontracts/${w.contract}/answer/no`, 'no', { id: crypto.randomUUID(), kind: choice.kind, refId: choice.refId, reason: 'Le tuyau est arrivé en retard' }, 'paper', [await w.drawn('Sa lettre\nretard du tuyau', true)]), 'he contests');
page = await open(gerant); await gerant.shot('426-07-q6-il-conteste', SIZES, '[role=tablist]');
ask('6. I do not agree: what does the office keep?', page.match(/conteste.{0,160}/)?.[0] ?? 'nothing', page.includes('Le tuyau est arrivé en retard'));
his = await read();
ask('6. ... is my question still on my phone?', JSON.stringify(his.taken.filter(x => x.kind === 'LATE')), his.taken.some(x => x.kind === 'LATE' && x.said?.state === 'OPEN' && !x.counted));
const mine = his.taken.find(x => x.kind === 'PAYMENT'), sent = await phone.call('POST', `/contracts/${w.contract}/answer`, { id: crypto.randomUUID(), kind: 'CHARGE', refId: mine.id, reason: 'Pas notre travail' });
ask('6. ... and may I say it myself, from my phone?', `${sent.status}, ${JSON.stringify((await read()).taken.find(x => x.id === mine.id)?.said)}`, sent.status === 204 && (await read()).taken.find(x => x.id === mine.id)?.said?.state === 'OPEN');

// ── What he must never see ──────────────────────────────────────────────────────────────────
const heard = [];
for (const path of ['/start', '/work', '/entries', '/proposals', '/words']) heard.push((await phone.call('GET', path)).text);
const all = flat(heard.join(' ')), secret = { 'the price of the client': '97.5', 'the price of the pipe at the supplier': '26.9', 'ST-2': 'ST-2', 'the supplier': 'Fournisseur Alpha', 'a person of the office': 'Finance Un', 'a note of the store': 'Bon de sortie 14', margin: 'marge' };
for (const [what, words] of Object.entries(secret)) t.add('never', 'ST-1', `sees ${what}`, all.includes(words) ? 'HE SEES IT' : 'no', !all.includes(words));
if (live) writeFileSync(process.env.PHONE, `# His account, on the real app\ntap Taper les chiffres\ntap mon code a 10 chiffres\nkeys ${live.replace(/\D/g, '')}\nwait 3\nshot tel-1-ses-contrats\ntap CT-F1\nwait 2\nshot tel-2-reste\nsay\ndown\nshot tel-3-suite\ndown\nshot tel-4-suite\ndown\nshot tel-5-fin\n`);
const bad = t.end(chefProjet, finance, gerant);
await done();
process.exit(bad ? 1 : 0);
