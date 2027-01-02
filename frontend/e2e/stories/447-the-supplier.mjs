/**
 * T447 (ROAD-16 step 7): a supplier, from the need of the chantier to the bank. One tube is missing and one valve is broken, the invoice has another price, a credit note, two payments with the tax kept, his statement beside our account, and who reads the prices.
 *   eval "$(e2e/stories/stack.sh env 4)"; node e2e/stories/447-the-supplier.mjs       Invented people and amounts. « By hand » was written before the first run.
 */
import { Person, Table, approveAll, company, done, id, must, open, print, sql, today } from './lib.mjs';
import { fr, same } from './days.mjs';

// ── By hand ─────────────────────────────────────────────────────────────────────────────────
const H = {
  order: 5280.000,            // 120 × 30,250 = 3 630,000  +  4 × 412,500 = 1 650,000
  orderTtc: 6283.200,         // + 19 % = 1 003,200
  good: 4837.250,             // what came in good state: 119 × 30,250 = 3 599,750  +  3 × 412,500 = 1 237,500
  billHt: 5382.000,           // his invoice: 120 × 31,100 = 3 732,000  +  1 650,000
  billVat: 1022.580, billTtc: 6404.580,
  creditHt: 544.750,          // 5 382,000 − 4 837,250 : 0,850 on 120 tubes = 102 ; 1 tube = 30,250 ; 1 valve = 412,500
  creditVat: 103.503, creditTtc: 648.253,
  due: 5756.327,              // 6 404,580 − 648,253
  first: 3000, firstTax: 30, firstNet: 2970,
  second: 2756.327, secondTax: 27.563, secondNet: 2728.764,
  bank: 44301.236,            // 50 000 − 2 970 − 2 728,764
};
const t = new Table('447-the-supplier'), say = r => `${r.status} ${r.code} ${r.says}`.trim(), ok = r => r.status < 300;
const line = (kind, who, did, says, right) => t.add(kind, who, did, says, right), money = (who, where, by, v) => line('same', who, `${where}: ${fr(by)} by hand`, v === null || v === undefined ? 'HYDRA says nothing' : fr(Number(v)), same(v, by));
await open(); const co = company('SOC-D Travaux'), P = co.people, one = q => sql(q).split('\n')[0], big = { width: 1440, height: 900 };
const [gerant, finance, achat, magasin, chefProjet, conducteur, chef] = await Promise.all([P.gerant, P.finance, P.achat, P.magasin, P.chefProjet, P.conducteur, P.chefChantier].map(p => Person.signIn(p, big)));
const family = one(`insert into item_family (org_id, prefix, name, unit, to_count) values ('${co.org}', 'TFO', 'Tuyau fonte', 'mL', true) returning id`); sql(`update stock_item set family_id = '${family}', identity_key = 'f1' where id = '${co.tube}'`);
const depot = one(`insert into stock_location (org_id, type, project_id, name, created_by) values ('${co.org}', 'SITE', '${co.siteA}', 'Dépôt PRJ-A', '${P.gerant.id}') returning id`);
const rule = must(await finance.get(`/api/cash/operations/check?kind=OUT&amount=5000&fromPotId=${co.bank}&projectId=${co.siteA}&partyId=${co.supplier}&date=${today()}&paymentMode=VIREMENT`)).rules.find(x => x.family === 'WITHHOLDING' && x.value === 1).id;
must(await gerant.put(`/api/parties/${co.supplier}/terms`, { supplier: true, sub: false, main: 'SUPPLIER', sells: null, contactName: null, email: null, paymentDays: 30, paymentEndOfMonth: false, usualTva: null, withholdingTaxId: rule, withholdingNone: null }), 'terms');
const paper = async words => { const p = await gerant.context.newPage(); await p.setContent(`<body style="margin:0;background:#e9e4d8;font:700 28px sans-serif"><div style="margin:24px;padding:24px;background:#fff;height:270px;white-space:pre-line">${words}`); const buffer = await p.screenshot({ type: 'jpeg', quality: 70, clip: { x: 0, y: 0, width: 640, height: 360 } }); await p.close(); return { name: 'papier.jpg', mimeType: 'image/jpeg', buffer }; };
const shot = async (p, name, path, words = [], near) => { await p.go(path); const text = (await p.text()).replace(/\s+/g, ' '), no = words.filter(x => !text.includes(x)); line('page', p.who.name, `reads ${path.split('?')[0].replace(/[0-9a-f-]{36}/g, '…')}`, no.length ? `absent: ${no.join(' ; ')}` : words.join(' ; ') || 'open', !no.length); if (process.env.SHOTS !== 'no') await p.shot(name, [1440, 390], near); };
/** Who may read a price at this step: what the server sends to each person, and the word « 30,25 » on no page of the others. */
const eyes = async (step, path, sign, may) => { for (const [who, p] of Object.entries({ gerant, finance, achat, chefProjet, conducteur, magasin, chef })) { const r = await p.get(path), sees = ok(r) && sign.test(r.text); line('prices', p.who.name, step, `${r.status} ${sees ? 'reads the price' : 'no price'}`, sees === may.includes(who)); } };
const OFFICE = ['gerant', 'finance', 'achat', 'chefProjet', 'conducteur'];   // « Commandes, lire » belongs to these five roles

// ── The need and the order
const need = id(); must(await chef.form('/api/site-requests', 'request', { id: need, projectId: co.siteA, kind: 'MATERIAL', itemId: co.tube, quantity: 120, unit: 'ML', neededOn: today(7), note: 'Ligne nord' }, 'files'), 'need'); await approveAll(need, 'SITE_REQUEST', conducteur, chefProjet, gerant);
let r = await chef.get(`/api/site-requests/${need}`); line('good', 'Chef Chantier Un', 'asks 120 ML of tube', r.json?.row?.state, ok(r));
must(await achat.post(`/api/site-requests/${need}/to-buy`), 'to buy'); r = await achat.post(`/api/site-requests/${need}/order`, { key: id(), itemId: co.tube, quantity: 120 }); line('good', 'Achat Un', 'makes the order from the need', say(r), ok(r));
let order = r.json?.orderId;
const head = { projectId: co.siteA, supplierPartyId: co.supplier, reference: null, orderedAt: today(-12), expectedAt: today(-2) };
if (order) { const was = must(await achat.get(`/api/purchase-orders/${order}`)); r = await achat.put(`/api/purchase-orders/${order}/draft`, { ...head, updatedAt: was.updatedAt, notes: null, lines: [{ id: was.lines[0].id, itemId: co.tube, qtyOrdered: 120, uom: 'ML', unitPrice: 30.25 }, { itemId: co.valve, qtyOrdered: 4, uom: 'U', unitPrice: 412.5 }] }); line('good', 'Achat Un', 'writes the supplier, the prices and 4 valves', say(r), ok(r)); }
if (!ok(r)) order = must(await achat.post('/api/purchase-orders', { ...head, reference: 'BC-D1', lines: [{ itemId: co.tube, qtyOrdered: 120, uom: 'ML', unitPrice: 30.25 }, { itemId: co.valve, qtyOrdered: 4, uom: 'U', unitPrice: 412.5 }] }), 'order').id;
r = await achat.post(`/api/purchase-orders/${order}/confirm`, { reason: 'Besoin du chantier' }); line('good', 'Achat Un', 'sends the order for its visa (above 5 000)', say(r), ok(r)); await approveAll(order, 'PURCHASE_ORDER', chefProjet, finance, gerant);
const o = must(await achat.get(`/api/purchase-orders/${order}`)); money('Achat Un', 'the order without tax', H.order, o.lines.reduce((s, l) => s + l.qtyOrdered * l.unitPrice, 0)); line('good', 'Gérante Un', 'the order is confirmed', `${o.status} ${o.reference}`, o.status === 'CONFIRMED');
await eyes('the order', `/api/purchase-orders/${order}`, /30\.25/, OFFICE); await shot(achat, '447-01-commande', `/stock/commandes/${order}`, ['5 280,000']);
const [tube, valve] = [co.tube, co.valve].map(x => o.lines.find(l => l.itemId === x).id);

// ── Delivered in two parts
const deliver = async (reference, day, lines) => must(await magasin.form('/api/receptions', 'delivery', { id: id(), projectId: co.siteA, bcId: order, locationId: depot, day, reference, signer: 'US', lines }, 'paper', [await paper(`${reference}\nFournisseur Alpha`)]), reference);
const d1 = await deliver('BL-1', today(-3), [{ bcLineId: tube, itemId: co.tube, onPaper: 80, counted: 80, refused: 0, reason: null }, { bcLineId: valve, itemId: co.valve, onPaper: 4, counted: 4, refused: 1, reason: 'Corps cassé' }]);
const d2 = await deliver('BL-2', today(-1), [{ bcLineId: tube, itemId: co.tube, onPaper: 40, counted: 39, refused: 0, reason: null }]);
const stock = item => one(`select coalesce(sum(case when to_location_id = '${depot}' then qty else -qty end), 0) from stock_move where org_id = '${co.org}' and item_id = '${item}' and '${depot}' in (to_location_id, from_location_id)`);
money('Magasin Un', 'the store: tubes', 119, stock(co.tube)); money('Magasin Un', 'the store: valves in good state', 3, stock(co.valve)); await eyes('the delivery', `/api/receptions/${d1.id}`, /30\.25|412\.5/, []); await shot(magasin, '447-02-reception', `/stock/receptions/${d2.id}`, ['39']);

// ── His invoice, at another price, for everything
const bill = async (reference, ht, vat, lines, more = {}) => finance.post('/api/factures', { projectId: co.siteA, supplierPartyId: co.supplier, bcId: order, reference, invoiceDate: today(), dueDate: today(30), amountHt: ht, amountTva: vat, amountTtc: Math.round((ht + vat) * 1000) / 1000, notes: null, lines, ...more });
const invoice = must(await bill('FA-77', H.billHt, H.billVat, [{ itemId: co.tube, bcLineId: tube, description: 'Tube DN 200', qty: 120, uom: 'ML', unitPrice: 31.1, lineHt: 3732 }, { itemId: co.valve, bcLineId: valve, description: 'Vanne DN 200', qty: 4, uom: 'U', unitPrice: 412.5, lineHt: 1650 }]), 'invoice').id;
must(await finance.form(`/api/factures/${invoice}/file`, 'nothing', {}, 'file', [await paper(`Facture FA-77\nFournisseur Alpha\n${fr(H.billTtc)} TTC`)]), 'file');
const match = must(await finance.get(`/api/factures/${invoice}/match`)), said = JSON.stringify(match); console.log('match', said.slice(0, 1500));
line('warn', 'Finance Un', 'the invoice says another price than the order', said.match(/[^"]*31,1[^"]*/)?.[0] ?? 'nothing', /31,1/.test(said)); line('warn', 'Finance Un', 'the invoice counts the missing tube and the broken valve', said.match(/[^"]*(reçu|livré)[^"]*/)?.[0] ?? 'nothing', /119/.test(said) && /\b3\b/.test(said));
await eyes('the invoice', `/api/factures/${invoice}`, /31\.1/, ['gerant', 'finance', 'achat', 'chefProjet']); await shot(finance, '447-03-facture-autre-prix', `/stock/factures/${invoice}`, ['6 404,580']);
r = await finance.post(`/api/factures/${invoice}/validate`, {}); line('mistake', 'Finance Un', 'validates the invoice of too much, without a word', say(r), r.status === 409);
r = await finance.post(`/api/factures/${invoice}/validate`, { reason: 'Avoir demandé au fournisseur' }); line('warn', 'Finance Un', 'validates with a reason: the higher price of the order needs its visa', say(r), r.code === 'ORDER_PRICE_TO_APPROVE');
await approveAll(order, 'PURCHASE_ORDER', chefProjet, finance, gerant); r = await finance.post(`/api/factures/${invoice}/validate`, { reason: 'Avoir demandé au fournisseur' }); line('good', 'Finance Un', 'validates after the visa', say(r), ok(r));
const payable = async () => must(await finance.get(`/api/payables?partyId=${co.supplier}&size=50`)), total = p => p.total?.left ?? p.leftTotal ?? p.totals?.left ?? (p.items ?? []).reduce((s, x) => s + Number(x.left ?? x.leftToPay ?? 0), 0);
money('Finance Un', '« À payer » before the credit note', H.billTtc, total(await payable()));

// ── The credit note
r = await finance.post(`/api/factures/${invoice}/credits`, { reference: 'AV-12', date: today(), amountHt: H.creditHt, amountTva: H.creditVat, reason: '1 tube manquant, 1 vanne cassée, prix du bon' });
line('good', 'Finance Un', `writes the credit note of the supplier from his invoice, ${fr(H.creditTtc)}`, say(r), ok(r));
money('Finance Un', '« À payer » after the credit note', H.due, total(await payable()));

// ── Two payments, 1 % kept for the State on each
const pay = (amount, paymentRef, more = {}) => finance.post('/api/cash/operations', { key: id(), kind: 'OUT', send: true, date: today(), fromPotId: co.bank, projectId: co.siteA, partyId: co.supplier, factureId: invoice, paymentMode: 'VIREMENT', paymentRef, amount, label: 'Règlement FA-77', ...more });
const visas = m => approveAll(m, 'CASH_MOVEMENT', chefProjet, gerant, finance), m1 = must(await pay(H.first, 'V-1'), 'first').id; await visas(m1);
const check = must(await finance.get('/api/cash/operations/check?' + new URLSearchParams({ kind: 'OUT', amount: H.billTtc - H.first, fromPotId: co.bank, projectId: co.siteA, partyId: co.supplier, factureId: invoice, date: today(), paymentMode: 'VIREMENT' })));
line('warn', 'Finance Un', 'wants to pay all the invoice, the credit note is forgotten', [...check.points, ...check.lines].map(x => x.text).find(x => /avoir|livré|reçu/i.test(x)) ?? 'nothing is said', [...check.points, ...check.lines].some(x => /avoir/i.test(x.text)));
const m2 = must(await pay(H.second, 'V-2'), 'second').id; await visas(m2);
const kept = one(`select coalesce(sum(w.amount), 0) from payment_withholding w where w.org_id = '${co.org}'`);
money('Finance Un', 'kept for the State', H.firstTax + H.secondTax, kept); money('Finance Un', 'the bank', H.bank, must(await gerant.get(`/api/cash/pots/${co.bank}/balance`)).balance); money('Finance Un', '« À payer » at the end', 0, total(await payable()));
await shot(finance, '447-04-apres-paiement', `/tresorerie/parties/${co.supplier}`, []); await shot(finance, '447-05-a-payer', '/tresorerie/a-payer', []);

// ── His statement, compared with our account
// He forgot his own credit note: his paper still asks 648,253. Our account says 0,000, so the difference is one paper, and the page must name it.
await finance.go(`/tresorerie/parties/${co.supplier}`); await finance.page.fill('#pa-his', fr(H.creditTtc)); await finance.press('Comparer'); await finance.quiet();
const his = (await finance.page.locator('app-party-account .answer').innerText().catch(() => 'no page does it')).replace(/\s+/g, ' ');
line('good', 'Finance Un', 'compares the statement of the supplier with our account', his, his.includes('648,253') && his.includes('AV-12')); await finance.shot('447-06-son-releve', [1440, 390], '.answer');
const bad = t.end(gerant, finance, achat, magasin, chefProjet, conducteur, chef); await done(); process.exit(bad ? 1 : 0);
