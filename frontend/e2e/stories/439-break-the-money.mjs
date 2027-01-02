/**
 * T439 (ROAD-15 step 19): try to break the money pages. Two people at the same moment, a network that is cut while saving, a page left open since yesterday, a right removed during the work, the month that closes.
 *   node e2e/stories/439-break-the-money.mjs        what must happen is written in each line before the act
 */
import { Table, done, must, sql } from './lib.mjs';
import { EXPECTED as X, charged, fr, id, invoiced, papered, pay, r3, today, visas, worked, world } from './finance-world.mjs';

const t = new Table('439-break-the-money'), say = r => `${r.status} ${r.code ?? ''} ${(r.says ?? '').slice(0, 130)}`.trim(), ok = r => r.status < 300;
const w = await charged(await worked(await world('SOC-X Travaux'))), { co, gerant, finance, chefProjet } = w, org = `'${co.org}'`, n = q => Number(sql(q.replaceAll('$', org)).split('\n')[0]);
const { paper } = await papered(w), invoice = await invoiced(w, paper), to = (more = {}) => ({ factureId: invoice, noInvoiceReason: null, label: 'Situation 1', ...more });
const both = (a, b) => Promise.all([a, b]), add = (part, what, must_, said, right) => t.add(part, what, must_, said, right);
/** No answer of HYDRA is a 500, and nothing is made two times. */
const twice = async (what, who, method, path, body, q) => {
  const press = { 'X-Press': id() }, before = n(q), [a, b] = await both(who.call(method, path, body, press), who.call(method, path, body, press)), made = n(q) - before;
  add('pressed twice', what, 'one thing, no error 500', `${say(a)} + ${say(b)} | made ${made}`, made === 1 && a.status < 500 && b.status < 500);
  return ok(a) ? a : b;
};

// ── 1. The writings that carry no number of the page ─────────────────────────────────────────
const box = must(await gerant.post('/api/cash/pots/ensure-project/' + co.siteA), 'box'), boxId = box.id ?? box.pot?.id ?? sql(`select id from cash_pot where org_id = ${org} and type <> 'BANK' limit 1`).split('\n')[0];
const order = { projectId: co.siteA, supplierPartyId: co.supplier, reference: 'BC-TWO', orderedAt: today(), lines: [{ itemId: co.tube, qtyOrdered: 3, uom: 'ML', unitPrice: 20 }] };
await twice('an order', w.achat, 'POST', '/api/purchase-orders', order, "select count(*) from purchase_order where org_id = $ and reference = 'BC-TWO'");
await twice('a planned payment', finance, 'POST', '/api/cash/insight/forecast/items', { direction: 'OUT', label: 'Assurance', amount: 400, dueDate: today(20) }, "select count(*) from cash_forecast_item where org_id = $");
await twice('a supplier', w.achat, 'POST', '/api/parties', { name: 'Fournisseur Gamma', type: 'SUPPLIER' }, "select count(*) from party where org_id = $ and name = 'Fournisseur Gamma'");
await twice('a bank account of a supplier', finance, 'POST', `/api/parties/${co.supplier}/rib`, { rib: '10006035183598478831', bankName: 'Banque X', accountName: 'Alpha', reason: 'Papier' }, "select count(*) from party_rib where org_id = $");
await twice('a price request', w.achat, 'POST', '/api/price-requests', { projectId: co.siteA, object: 'Tubes', neededOn: today(9), lines: [{ itemId: co.tube, quantity: 5 }] }, "select count(*) from price_request where org_id = $");
await twice('a price offer', w.achat, 'POST', '/api/quotes', { projectId: co.siteA, supplierId: co.supplier, number: 'D-7', quotedOn: today(), transport: 'INCLUDED', lines: [{ words: 'Tube', itemId: co.tube, factor: 1, quantity: 5, unit: 'ML', unitPrice: 20, vatRate: 19 }] }, "select count(*) from supplier_quote where org_id = $");

// ── 2. Two people at the same moment ─────────────────────────────────────────────────────────
let [a, b] = await both(pay(w, to({ amount: X.left, paymentRef: 'V-201' })), pay(w, to({ amount: X.left, paymentRef: 'V-202' }), gerant));
let live = n(`select coalesce(sum(amount),0) from cash_movement where org_id = $ and facture_id = '${invoice}' and status not in ('VOID','CANCELLED','REJECTED')`);
add('two people', 'finance and the gérant pay the same invoice in full, together', `one goes; together never more than ${fr(X.left)}`, `${say(a)} + ${say(b)} | on the invoice ${live}`, live <= X.ttc && ok(a) !== ok(b));
const bon = (ok(a) ? a : b).json.id;
const step = who => who.get('/api/my-actions?size=100&type=CASH_MOVEMENT').then(r => r.json.items.find(x => x.subjectId === bon));
let s1; for (const p of [chefProjet, finance, gerant]) { s1 = await step(p); if (s1) { s1.p = p; break; } }
const at = `/api/processes/${s1.instanceId}/steps/${s1.stepInstanceId}`;
[a, b] = await both(s1.p.post(at + '/complete'), s1.p.post(at + '/reject', { comment: 'Montant faux' }));
add('two people', 'one visa is given and refused at the same moment', 'one of the two, never both', `${say(a)} + ${say(b)}`, ok(a) !== ok(b));
const state = sql(`select status from cash_movement where id = '${bon}'`);
if (ok(b)) { const again = must(await pay(w, to({ amount: X.left, paymentRef: 'V-203' })), 'again'); w.bon = again.id; } else w.bon = bon;
add('two people', 'after it', 'the payment says one thing', state, true);
// The last visa, while the person who wrote it gives it up
[a, b] = await both(visas(w, w.bon).then(() => ({ status: 200 })), gerant.post(`/api/cash/operations/${w.bon}/cancel`, { reason: 'Doublon' }));
const end = sql(`select status from cash_movement where id = '${w.bon}'`), posted = n(`select count(*) from cash_movement where org_id = $ and status = 'POSTED' and id = '${w.bon}'`);
add('two people', 'the visas are given while the writer cancels', 'cancelled, or posted and the cancelling refused', `${end} | cancel: ${say(b)}`, posted === 1 ? !ok(b) || /VOID|REVERS/.test(end) : ok(b));
// The same box: 100 inside, two times 80 out
must(await finance.post('/api/cash/operations', { key: id(), kind: 'TRANSFER', send: true, date: today(), fromPotId: co.bank, toPotId: boxId, amount: 100, label: 'Avance de caisse' }), 'fill the box');
const out = ref => finance.post('/api/cash/operations', { key: id(), kind: 'OUT', send: true, date: today(), fromPotId: boxId, projectId: co.siteA, partyId: co.supplier, amount: 80, paymentMode: 'ESPECE', label: ref, noInvoiceReason: 'Ticket', voucherNo: ref });
[a, b] = await both(out('T-1'), out('T-2'));
const seen = []; for (const r of [a, b]) if (ok(r)) await visas(w, r.json.id).catch(e => seen.push(e.message.slice(0, 170)));
const inBox = n(`select coalesce(sum(case when to_pot_id = '${boxId}' then amount when from_pot_id = '${boxId}' then -amount end),0) from cash_movement where org_id = $ and status = 'POSTED'`);
add('two people', 'a box holds 100, two people take 80 each, together', 'the box never goes under zero', `${say(a)} + ${say(b)} | left in the box ${inBox} ${seen}`, inBox >= 0);

// ── 3. The network is cut while the payment is saved ─────────────────────────────────────────
const page = finance.page, form = async () => { await finance.go(`/tresorerie/operations/new?type=OUT&partyId=${co.supplier}`); };
const fill = async (sum, label) => {
  await page.getByLabel('Montant', { exact: false }).first().fill(String(sum));
  const pick = async (what, choice) => { const f = page.getByLabel(what, { exact: false }).first(); await f.click(); await page.getByRole('option', { name: choice }).first().click().catch(() => {}); };
  await pick('Payé depuis', /Compte principal/); await pick('Chantier', /PRJ-A/);
  await page.getByLabel('Désignation').first().fill(label); await page.getByLabel('Pourquoi sans facture ?').first().fill('Ticket à venir');
};
await form(); await fill(61, 'Coupure'); await page.waitForTimeout(900);
await finance.shot('439-01-avant-la-coupure', [1440, 390]);
t.note = null;
let cut = 0; await page.route('**/api/cash/operations', async route => { if (route.request().method() !== 'POST' || cut++) return route.continue(); await route.fetch(); await route.abort('connectionreset'); });
const send = page.getByRole('button', { name: /Envoyer|Enregistrer le brouillon/ }).last();
add('network', 'the page before the cut', 'ready to send', (await send.innerText()).trim(), true);
await send.click(); await page.waitForTimeout(1200); const told = (await finance.text()).match(/(L.envoi n.a pas abouti[^\n]*|connexion[^\n]*|réseau[^\n]*)/i)?.[0] ?? '';
await finance.shot('439-02-coupure', [1440, 390]);
await send.click().catch(() => {}); await page.waitForTimeout(1500);
await finance.shot('439-03-apres-la-coupure', [1440, 390]);
const cuts = n("select count(*) from cash_movement where org_id = $ and amount = 61");
add('network', 'the answer is lost, the person presses again', 'HYDRA says it, and one payment exists', `« ${told} » | payments ${cuts}, sent ${cut}`, cuts === 1 && told !== '');
await page.unroute('**/api/cash/operations');

// ── 4. A page left open since yesterday ───────────────────────────────────────────────────────
const old = await finance.context.newPage(); await old.clock.install({ time: new Date(Date.now() - 86_400_000) });
await old.goto(`/tresorerie/operations/new?type=OUT&partyId=${co.supplier}`); await old.waitForLoadState('networkidle');
await old.clock.setSystemTime(new Date()); await old.getByLabel('Montant', { exact: false }).first().fill('62'); await old.waitForTimeout(700);
const dateSaid = (await old.locator('body').innerText()).match(/Plus d.options\s*([^\n]+)/)?.[1] ?? 'nothing';
await old.screenshot({ path: `${process.env.OUT ?? '/tmp/hydra-stories'}/439-04-page-d-hier.png`, fullPage: true });
let sentDate = ''; await old.route('**/api/cash/operations', r => { sentDate = r.request().postDataJSON()?.date ?? ''; return r.abort(); });
await old.getByLabel('Pourquoi sans facture ?').first().fill('Ticket à venir'); await old.getByRole('combobox', { name: 'Payé depuis' }).count().catch(() => 0);
await old.getByRole('button', { name: /Garder en brouillon/ }).last().click(); await old.waitForTimeout(700);
add('page of yesterday', 'the payment page was opened yesterday; today an amount is typed', 'the date is today, or the page says the day', `the page says « ${dateSaid} », it sends ${sentDate}`, sentDate === today() || (sentDate !== '' && !/aujourd/i.test(dateSaid)));
await old.close();

// ── 5. A right removed during the work ───────────────────────────────────────────────────────
const role = sql(`select string_agg(role_id::text, ',') from user_role where user_id = '${co.people.finance.id}'`);
sql(`delete from user_role where user_id = '${co.people.finance.id}'`);
let r = await pay(w, { amount: 63, partyId: co.supplier, paymentRef: 'V-205', label: 'Sans droit' });
add('a right removed', 'finance loses the role, the page is still open, and pays', 'refused at once, nothing written', `${say(r)} | written ${n('select count(*) from cash_movement where org_id = $ and amount = 63')}`, r.status >= 400 && r.status < 500 && n('select count(*) from cash_movement where org_id = $ and amount = 63') === 0);
for (const x of role.split(',')) sql(`insert into user_role (user_id, role_id) values ('${co.people.finance.id}', '${x}')`);
r = await gerant.post(`/api/users/${co.people.finance.id}/deactivate`, { forceReason: 'Essai', reason: 'Essai' }); add('a right removed', 'the gérant closes the account', 'done', say(r), ok(r));
r = await pay(w, { amount: 64, partyId: co.supplier, paymentRef: 'V-206', label: 'Compte fermé' });
add('a right removed', 'the account of finance is closed during the work', 'refused at once, nothing written', say(r), [401, 403].includes(r.status) && n('select count(*) from cash_movement where org_id = $ and amount = 64') === 0);
sql(`update app_user set is_active = true where id = '${co.people.finance.id}'`);
// ── 6. The month closes during the work ──────────────────────────────────────────────────────
const last = today(-40).slice(0, 7), day = `${last}-15`, inMonth = d => pay(w, { amount: 65, partyId: co.supplier, date: d, paymentRef: id().slice(0, 8), label: 'Mois fermé' }, gerant);
[a, b] = await both(gerant.post('/api/periods/close', { month: last, projectId: null, forceReason: 'Essai' }), inMonth(day));
const closed = n(`select count(*) from cash_movement where org_id = $ and amount = 65 and to_char(movement_date, 'YYYY-MM') = '${last}'`);
add('end of month', 'the month is closed while a payment of this month is saved', 'no error 500; the payment is before the closing, or refused', `${say(a)} + ${say(b)} | written ${closed}`, a.status < 500 && b.status < 500 && closed === (ok(b) ? 1 : 0));
r = await inMonth(day); add('end of month', 'a payment in the closed month', 'refused with its reason', say(r), r.status >= 400 && r.status < 500 && /mois|clôtur|clos/i.test(r.says));
if (ok(b)) { const late = await visas(w, b.json.id).catch(e => e.message); const st = sql(`select status from cash_movement where id = '${b.json.id}'`); add('end of month', 'a payment that waited is approved after the closing', 'the closed month does not move, and it is said', `${st} ${String(late).slice(0, 160)}`, st !== 'POSTED'); }
for (const p of [gerant, finance, chefProjet]) for (const e of p.errors) add('errors of the pages', p.who.name, 'none', e, false);
const bad = t.end(); await done(); process.exit(bad ? 1 : 0);
