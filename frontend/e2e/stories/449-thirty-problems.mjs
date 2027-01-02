/**
 * T449 (ROAD-16 step 9): thirty things that go wrong with a cash box, a supplier and a client. For each one: one picture before, one after, what HYDRA does (nothing, warning, reason, block), its exact words, who can go on, and what stays written.
 *   eval "$(e2e/stories/stack.sh env 4)"; node e2e/stories/449-thirty-problems.mjs       « wanted » was written before the first run, for a company on its first day (no ready set chosen).   ONLY=1,4,9 plays some of them.   SET=MOYENNE
 */
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { OUT, Person, Table, approveAll, company, done, id, must, open, sql, today } from './lib.mjs';


const t = new Table('449-thirty-problems'), LEVELS = ['nothing', 'information', 'warning', 'reason', 'block'], rows = [], ONLY = process.env.ONLY?.split(',').map(Number), ok = r => r.status < 300;
await open(); const co = company('SOC-H Travaux'), P = co.people, one = q => sql(q).split('\n')[0], A = co.siteA, big = { width: 1440, height: 900 };
const [gerant, finance, achat, magasin, chefProjet, conducteur, metreur, chef] = await Promise.all([P.gerant, P.finance, P.achat, P.magasin, P.chefProjet, P.conducteur, P.metreur, P.chefChantier].map(p => Person.signIn(p, big)));
const paper = async words => { const p = await gerant.context.newPage(); await p.setContent(`<body style="margin:0;background:#e9e4d8;font:700 28px sans-serif"><div style="margin:24px;padding:24px;background:#fff;height:270px;white-space:pre-line">${words}`); const buffer = await p.screenshot({ type: 'jpeg', quality: 70, clip: { x: 0, y: 0, width: 640, height: 360 } }); await p.close(); return { name: 'papier.jpg', mimeType: 'image/jpeg', buffer }; };
const visas = m => approveAll(m, 'CASH_MOVEMENT', chefProjet, finance, gerant), bal = async pot => Number(must(await gerant.get(`/api/cash/pots/${pot}/balance`)).balance);

// ── The world: a box of 600 held by the chef, an order, a market, a décompte ─────────────────
if (process.env.SET) must(await gerant.post(`/api/controls/sets/${process.env.SET}`, {}), 'set');
const box = must(await gerant.post('/api/cash/pots/ensure-project/' + A), 'box').id, myBox = `/api/my-cash-boxes/${box}`; must(await gerant.put(`/api/cash/pots/${box}/holder`, { userId: P.chefChantier.id }), 'holder');
const op = (who, more) => who.post('/api/cash/operations', { key: id(), send: true, date: today(), projectId: A, ...more });
const fill = async amount => { const m = must(await op(gerant, { kind: 'TRANSFER', fromPotId: co.bank, toPotId: box, amount, label: 'Fonds de caisse' }), 'fill').id; await visas(m); return m; };
must(await chef.post(`${myBox}/arrivals/${await fill(600)}/receive`, {}), 'received');
const depot = one(`insert into stock_location (org_id, type, project_id, name, created_by) values ('${co.org}', 'SITE', '${A}', 'Dépôt PRJ-A', '${P.gerant.id}') returning id`);
const order = async (reference, lines, project = A) => { const o = must(await achat.post('/api/purchase-orders', { projectId: project, supplierPartyId: co.supplier, reference, orderedAt: today(-9), expectedAt: today(), lines }), reference).id; must(await gerant.post(`/api/purchase-orders/${o}/confirm`, { reason: 'Essai' }), 'confirm'); await approveAll(o, 'PURCHASE_ORDER', chefProjet, finance, gerant); return { id: o, lines: must(await gerant.get(`/api/purchase-orders/${o}`)).lines }; };
const tubes = await order('BC-H1', [{ itemId: co.tube, qtyOrdered: 100, uom: 'ML', unitPrice: 30 }]), valves = await order('BC-H2', [{ itemId: co.valve, qtyOrdered: 2, uom: 'U', unitPrice: 400 }]);
const deliver = async (o, reference, n) => magasin.form('/api/receptions', 'delivery', { id: id(), projectId: A, bcId: o.id, locationId: depot, day: today(), reference, signer: 'US', lines: [{ bcLineId: o.lines[0].id, itemId: o.lines[0].itemId, onPaper: n, counted: n, refused: 0, reason: null }] }, 'paper', [await paper(reference)]);
must(await deliver(tubes, 'BL-71', 60), 'BL-71');
const invoice = (reference, ht, more = {}) => finance.post('/api/factures', { projectId: A, supplierPartyId: co.supplier, reference, invoiceDate: today(), dueDate: today(30), amountHt: ht, amountTva: +(ht * 0.19).toFixed(3), amountTtc: +(ht * 1.19).toFixed(3), notes: null, lines: [{ description: 'Matériel', qty: 1, uom: 'F', unitPrice: ht, lineHt: ht }], ...more });
const validate = (f, reason) => finance.post(`/api/factures/${f}/validate`, reason ? { reason } : {});
const good = must(await invoice('FA-1', 1800, { bcId: tubes.id, lines: [{ itemId: co.tube, bcLineId: tubes.lines[0].id, description: 'Tube DN 200', qty: 60, uom: 'ML', unitPrice: 30, lineHt: 1800 }] }), 'FA-1').id; must(await validate(good), 'FA-1');
const version = one(`insert into bordereau_version (org_id, project_id, version_no, label, status, created_by) values ('${co.org}', '${A}', 1, 'V1', 'ACTIVE', '${P.gerant.id}') returning id`);
const pipe = one(`insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values ('${co.org}', '${version}', '1', 1, 'Conduite DN 200', 'ML', 400, 97.5) returning article_id`);
const client = one(`insert into party (org_id, type, name) values ('${co.org}', 'OTHER', 'Client Un') returning id`);
const market = must(await gerant.post('/api/markets', { projectId: A, partyId: client, reference: 'M-H1', signedOn: today(-150), vatRate: 19, retentionRate: 10, retentionBase: 'TTC', rsRate: 0, vatWithholdingRate: 0, advanceAmount: 0, advanceRecoveryRate: 0 }), 'market').id;
const bill = async (quantity, end) => must(await metreur.post(`/api/markets/${market}/decomptes`, { periodEnd: end, lines: [{ key: pipe, quantity }] }), 'décompte').id, issue = (d, reason) => chefProjet.post(`/api/markets/decomptes/${d}/issue`, { version: 0, reason: reason ?? null });
const d1 = await bill(100, today(-40)); must(await issue(d1, 'Mesuré avec le client'), 'D1'); const d2 = await bill(50, today(-10)); must(await issue(d2, 'Mesuré avec le client'), 'D2');


// ── One problem ─────────────────────────────────────────────────────────────────────────────
const levelOf = r => r.status >= 400 ? (/REASON|MOTIF|EXPLAIN/.test(r.code) || /[ée]crivez (le motif|pourquoi|une raison)/i.test(r.says) ? 'reason' : 'block') : (r.json?.warnings ?? []).length ? 'warning' : 'nothing';
const said = async more => { const q = { kind: 'OUT', fromPotId: co.bank, projectId: A, partyId: co.supplier, date: today(), paymentMode: 'VIREMENT', ...more }, r = must(await finance.get('/api/cash/operations/check?' + new URLSearchParams(Object.entries(q).filter(e => e[1] !== null && e[1] !== undefined))), 'check'); return [...r.lines.filter(l => l.level !== 'INFO' || /^Il manque/.test(l.text)).map(l => ({ level: l.level === 'INFO' ? 'information' : l.level === 'WARN' ? 'warning' : 'block', text: l.text })), ...r.points.map(p => ({ level: p.mode === 'WARN' ? 'warning' : p.mode.toLowerCase(), text: p.text }))]; };
const ENTRY = { PHOTO_REUSED: 'Photo déjà utilisée dans une autre saisie', NO_PHOTO: 'Sans photo', LATE: 'Saisi en retard' };
/** What a page shows: the lines of its text that answer. */
const onPage = async (who, path, about) => { await who.go(path); return (await who.text()).split('\n').map(x => x.trim()).filter(x => about.test(x)).slice(0, 3).map(text => ({ level: 'warning', text })); };
const problem = async (no, name, wanted, { page, who = finance, about, act, before = async () => [], after, why = 'Essai : raison écrite' }) => {
  if (ONLY && !ONLY.includes(no)) return;
  const shot = `449-${String(no).padStart(2, '0')}`, row = { no, name, wanted };
  try {
    const last0 = sql('select coalesce(max(id), 0) from event_log'), at = typeof page === 'function' ? await page() : page;
    await who.go(at); await who.page.waitForTimeout(700); await who.shot(`${shot}-avant`, [1440, 390]);
    const first = await before(), r = act ? await act(null) : { status: 200, json: {}, says: '' };
    const words = [...first, { level: levelOf(r), text: r.status >= 400 ? r.says : (r.json?.warnings ?? []).join(' ') }].filter(x => x.text && about.test(x.text));
    row.level = LEVELS[Math.max(0, ...words.map(x => LEVELS.indexOf(x.level)))]; row.words = [...new Set(words.map(x => x.text))].join(' | ') || '(nothing is said)'; row.server = `${r.status} ${r.code ?? ''}`; row.others = first.filter(x => !about.test(x.text)).map(x => x.text).join(' | ');
    let last = r; if (r.status >= 400 && levelOf(r) === 'reason') { last = await act(why); row.who = ok(last) ? `${who.who.name}, with a reason` : `still refused: ${last.code} ${last.says}`; } else row.who = ok(r) ? `${who.who.name}, alone with the button` : 'nobody from this page';
    row.done = ok(last); row.history = sql(`select coalesce(string_agg(distinct action, ', '), 'nothing') from event_log where id > ${last0} and org_id = '${co.org}' and action !~ 'LOGIN|VIEW|READ'`);
    const to = after ? await after(last) : at; await who.go(to); await who.page.waitForTimeout(400); await who.shot(`${shot}-apres`, [1440, 390]);
  } catch (e) { row.level = 'not played'; row.words = e.message.slice(0, 300); }
  rows.push(row); t.add(wanted, `${no}. ${name}`, `wanted: ${wanted}`, `${row.level}: ${row.words} [${row.who ?? ''}] [${row.history ?? ''}]`, row.level !== 'not played' && LEVELS.indexOf(row.level) >= LEVELS.indexOf(wanted));
};
const drop = async r => { if (!r?.json?.id) return; for (const p of [chefProjet, gerant, finance]) for (const s of must(await p.get('/api/my-actions?size=100&type=CASH_MOVEMENT')).items.filter(x => x.subjectId === r.json.id)) await p.post(`/api/processes/${s.instanceId}/steps/${s.stepInstanceId}/reject`, { comment: 'Essai fini', reason: 'Essai fini' }); };
/** A ticket of the box, and the words that its page shows to the office. */
const ticket = async (amount, note, photo, more = {}) => { const e = id(), r = await chef.form('/api/field-entries', 'entry', { id: e, projectId: A, kind: 'CASH', capturedAt: new Date().toISOString(), note, partyName: 'Quincaillerie Un', amount, ...more }, 'files', photo ? [photo] : []); return { ...r, e }; };
const told = async e => { const d = must(await finance.get(`/api/field-entries/${e}`)); return [...(d.entry.warnings ?? []).map(c => ({ level: 'warning', text: ENTRY[c] ?? c })), ...(d.points ?? d.checks ?? []).map(p => ({ level: p.mode === 'WARN' ? 'warning' : (p.mode ?? 'warning').toLowerCase(), text: p.text }))]; };
/** A person of the office opens the ticket and accepts it. */
const accept = (e, amount, reason, who = finance, pot = box) => who.post(`/api/field-entries/${e}/accept`, { cash: { potId: pot, amount, nature: 'MATERIEL', label: 'Ticket' }, reason, controlReason: reason });
const seen = async (x, amount) => { const c = await finance.post(`/api/field-entries/${x.e}/check`, { cash: { potId: box, amount, nature: 'MATERIEL', label: 'Ticket' } }); return [...await told(x.e), ...(Array.isArray(c.json) ? c.json : []).map(p => ({ level: p.mode === 'WARN' ? 'warning' : p.mode.toLowerCase(), text: p.text }))]; };
const form = (amount, more = '') => `/tresorerie/operations/new?type=OUT&partyId=${co.supplier}&projectId=${A}&fromPotId=${co.bank}&amount=${amount}${more}`;
const pay = (more, controlReason) => op(finance, { kind: 'OUT', fromPotId: co.bank, partyId: co.supplier, paymentMode: 'VIREMENT', label: 'Essai', noInvoiceReason: more.factureId ? null : 'Document à venir', ...more, controlReason });
const paying = more => ({ before: () => said(more), act: reason => pay(more, reason), after: async r => (await drop(r), '/tresorerie/bons') });

// ── The cash box ────────────────────────────────────────────────────────────────────────────
const photo = await paper('Quincaillerie Un\nVis\n24,500 TND'), T1 = await ticket(24.5, 'Vis', photo); must(T1, 'T1'); let x, w4;
await problem(1, 'The same ticket is sent two times', 'warning', { page: () => `/terrain/${T1.e}`, about: /déjà|même/i, act: async () => { x = await ticket(24.5, 'Vis', photo); return { ...x, json: { warnings: (await seen(x, 24.5)).map(w => w.text) } }; }, after: async () => `/terrain/${x.e}` });
await problem(2, 'The photo of another ticket, with another amount', 'warning', { page: () => `/terrain/${T1.e}`, about: /photo/i, act: async () => { x = await ticket(61, 'Peinture', photo); return { ...x, json: { warnings: (await seen(x, 61)).map(w => w.text) } }; }, after: async () => `/terrain/${x.e}` });
await problem(3, 'A ticket of last month', 'warning', { page: '/terrain', about: /retard|mois|ancien/i, act: async () => { x = await ticket(18, 'Cadenas', await paper('Cadenas 18'), { capturedAt: new Date(Date.now() - 40 * 86400000).toISOString() }); return { ...x, json: { warnings: x.status < 300 ? (await seen(x, 18)).map(w => w.text) : [] } }; }, after: async () => x.status < 300 ? `/terrain/${x.e}` : '/terrain' });
await problem(4, 'The cash is used for something private', 'reason', { page: '/tresorerie/releves', about: /motif|pourquoi|raison/i, act: async reason => { const s = must(await finance.post('/api/cash/batches', { kind: 'BOX', potId: box }), 'sheet'), b = must(await finance.get(`/api/cash/batches/${s.id}`)); w4 = s.id; for (const l of b.lines) must(await finance.put(`/api/cash/batches/${s.id}/lines/${l.id}`, { retained: false, retainedAmount: null, nature: null, reason }), 'line'); return finance.post(`/api/cash/batches/${s.id}/validate`, { refill: false }); }, after: async () => `/tresorerie/releves/${w4}` });

await problem(5, 'More cash than the box holds', 'block', { page: () => `/tresorerie/caisses/${box}`, about: /caisse/i, act: () => op(gerant, { kind: 'OUT', fromPotId: box, amount: 5000, partyId: co.supplier, paymentMode: 'ESPECE', label: 'Sable', noInvoiceReason: 'Ticket' }) });
let road; await problem(6, 'A refill is sent and never received', 'warning', { page: '/tresorerie/caisses', who: gerant, about: /route|reçu|transit/i, act: async () => { road = await fill(150); return { status: 200, json: { warnings: (await onPage(gerant, `/tresorerie/caisses/${box}`, /route|pas encore reçu|transit/i)).map(w => w.text) } }; }, after: async () => `/tresorerie/caisses/${box}` });
await problem(7, 'The holder accepts his own ticket', 'block', { page: '/terrain', who: chef, about: /permission|propre|droit/i, act: async () => { x = await ticket(33, 'Scie', await paper('Scie 33')); return accept(x.e, 33, null, chef); }, after: async () => `/terrain/${x.e}` });
await problem(8, 'A ticket without a photo', 'warning', { page: '/terrain', about: /photo/i, act: async () => { x = await ticket(12, 'Clous', null); return { ...x, json: { warnings: x.status < 300 ? (await seen(x, 12)).map(w => w.text) : [] } }; }, after: async () => x.status < 300 ? `/terrain/${x.e}` : '/terrain' });
await problem(9, 'A big ticket, above the limit of the company (500)', 'block', { page: '/tresorerie/releves', about: /plafond/i, act: async () => { const s = must(await finance.post('/api/cash/batches', { kind: 'BOX', potId: box }), 'sheet'); w4 = s.id; return finance.post(`/api/cash/batches/${s.id}/lines`, { date: today(), label: 'Pompe', partyName: 'Loueur Un', nature: 'LOCATION', amount: 620 }); }, after: async () => `/tresorerie/releves/${w4}` });
await problem(10, 'The refill arrives with 20 less', 'warning', { page: '/ma-caisse', who: chef, about: /écart|pourquoi/i, act: async reason => { const r = await chef.post(`${myBox}/arrivals/${road ?? await fill(150)}/receive`, { receivedAmount: 130, note: reason }); return { ...r, json: { warnings: ok(r) ? (await onPage(chef, '/ma-caisse', /écart/i)).map(w => w.text) : [] } }; }, after: async () => '/ma-caisse' });
await problem(11, 'The box is counted with 40 less, every ticket is sent', 'warning', { page: '/ma-caisse', who: chef, about: /écart|moins|manque/i, act: async () => { const r = await chef.post(`${myBox}/counts`, { countedAmount: await bal(box) - 40 }); return { ...r, json: { warnings: [`écart ${r.json?.gap}`, ...(await onPage(chef, '/ma-caisse', /écart|moins/i)).map(w => w.text)] } }; }, after: async () => '/ma-caisse' });
const man = one(`insert into party (org_id, type, name) values ('${co.org}', 'OTHER', 'Ouvrier Un') returning id`), advance = { amount: 90, partyId: man, fromPotId: co.bank, moneyKind: 'ADVANCE', label: 'Avance', noInvoiceReason: 'Avance à justifier' };
if (!ONLY || ONLY.includes(12)) await visas(must(await pay(advance), 'advance').id);
await problem(12, 'A second advance, the first one is not justified', 'warning', { page: () => form(90), about: /avance/i, ...paying({ ...advance, amount: 91 }) });

// ── The supplier ────────────────────────────────────────────────────────────────────────────
await problem(13, 'The same delivery note is entered two times', 'block', { page: '/stock/receptions', who: magasin, about: /BL-71|déjà/i, act: () => deliver(tubes, 'BL-71', 60) });
const own = (o, qty, price) => ({ bcId: o.id, lines: [{ itemId: o.lines[0].itemId, bcLineId: o.lines[0].id, description: 'Ligne', qty, uom: o.lines[0].uom, unitPrice: price, lineHt: qty * price }] });
const bad = (reference, ht, more) => async reason => { w5[reference] ??= must(await invoice(reference, ht, more), reference).id; return validate(w5[reference], reason); }, w5 = {}, open5 = ref => async () => `/stock/factures/${w5[ref] ?? ''}`;
await problem(14, 'The invoice comes before the delivery', 'reason', { page: '/stock/factures', about: /reçu/i, act: bad('FA-2', 800, own(valves, 2, 400)), after: open5('FA-2') });
await problem(15, 'The invoice of another chantier', 'block', { page: '/stock/factures', about: /chantier|projet/i, act: () => invoice('FA-3', 300, { ...own(tubes, 10, 30), projectId: co.siteB }) });
await problem(16, 'The price changed after the order', 'reason', { page: '/stock/factures', about: /prix/i, act: async reason => { if (!w5.d) { must(await deliver(tubes, 'BL-73', 40), 'BL-73'); w5.d = 1; } return bad('FA-4', 1360, own(tubes, 40, 34))(reason); }, after: open5('FA-4') });
await problem(17, 'The bank details of the supplier changed, and he is paid at once', 'warning', { page: () => `/tresorerie/parties/${co.supplier}`, about: /RIB/i, before: async () => { const r = await finance.post(`/api/parties/${co.supplier}/rib`, { rib: '10006035183598478831', bankName: 'Banque X', accountName: 'Alpha', reason: 'Reçu par e-mail' }); must(r, 'rib'); return said({ amount: 200, factureId: good }); }, act: reason => pay({ amount: 200, factureId: good }, reason), after: async r => (await drop(r), `/tresorerie/parties/${co.supplier}`) });
if (!ONLY || ONLY.includes(18)) await visas(must(await pay({ amount: 500, moneyKind: 'ADVANCE', label: 'Acompte commande BC-H1' }), 'deposit').id);
await problem(18, 'The deposit is forgotten in the last invoice', 'warning', { page: () => form(2142, `&factureId=${good}`), about: /avance|acompte/i, ...paying({ amount: 2142, factureId: good }) });
await problem(19, 'The credit note is forgotten', 'warning', { page: () => form(2142, `&factureId=${good}`), about: /avoir/i, before: async () => { const c = await invoice('AV-1', -100); if (ok(c)) await validate(c.json.id, 'Avoir'); return said({ amount: 2142, factureId: good }); }, act: reason => pay({ amount: 2142, factureId: good }, reason), after: async r => (await drop(r), '/tresorerie/a-payer') });
if (!ONLY || ONLY.includes(20)) { w5.cash = must(await invoice('FA-6', 100), 'FA-6').id; must(await validate(w5.cash, 'Livré'), 'FA-6'); await visas(must(await op(gerant, { kind: 'OUT', fromPotId: box, amount: 119, partyId: co.supplier, factureId: w5.cash, paymentMode: 'ESPECE', label: 'FA-6' }), 'cash').id); }
await problem(20, 'Paid by the cash box, then by the bank', 'block', { page: () => `/stock/factures/${w5.cash}`, about: /reste|payée|payé|même/i, before: () => said({ amount: 119, factureId: w5.cash }), act: reason => pay({ amount: 119, factureId: w5.cash }, reason) });
await problem(21, 'Paid by cash, then by the bank without saying the invoice', 'warning', { page: () => form(119), about: /même|déjà/i, ...paying({ amount: 119 }) });
await problem(22, 'The same invoice is typed two times', 'block', { page: '/stock/factures', about: /FA-1|déjà/i, act: () => invoice('FA-1', 1800) });
await problem(23, 'An invoice that nobody validated is paid', 'block', { page: '/stock/factures', about: /valid/i, act: async () => { w5.draft ??= must(await invoice('FA-7', 70), 'FA-7').id; return pay({ amount: 83.3, factureId: w5.draft }); } });
await problem(24, 'A supplier is paid without any paper', 'warning', { page: () => form(77), about: /facture|papier/i, before: () => said({ amount: 77 }), act: reason => pay({ amount: 77, noInvoiceReason: null }, reason), after: async r => (await drop(r), '/tresorerie/a-payer/sans-facture') });
await problem(25, 'More tubes arrive than the order says', 'warning', { page: '/stock/receptions', who: magasin, about: /plus|commandé|en trop/i, act: async () => { const r = await deliver(tubes, 'BL-74', 30); w5.r = r.json?.id; return { ...r, json: { ...r.json, warnings: ok(r) ? [...(r.json.warnings ?? []), ...(await onPage(magasin, `/stock/receptions/${r.json.id}`, /en trop|de plus|plus que/i)).map(w => w.text)] : [] } }; }, after: async () => w5.r ? `/stock/receptions/${w5.r}` : '/stock/receptions' });

// ── The client ──────────────────────────────────────────────────────────────────────────────
const inForm = amount => `/tresorerie/operations/new?type=IN&partyId=${client}&projectId=${A}&toPotId=${co.bank}&amount=${amount}`, MK = `/marches/${market}?onglet=encaissements`;
const take = async (amount, label, more = {}) => { const r = await op(finance, { kind: 'IN', send: false, amount, toPotId: co.bank, partyId: client, label, paymentMode: 'VIREMENT', ...more }); if (ok(r)) must(await gerant.post(`/api/cash/movements/${r.json.id}/post`), 'post'); return r; };
const asks = (amount, more = {}) => said({ kind: 'IN', fromPotId: null, toPotId: co.bank, partyId: client, amount, ...more });
await problem(26, 'The client deducts a penalty of 442,250', 'information', { page: () => inForm(10000), about: /442,250/, before: () => asks(10000), act: () => take(10000, 'Décompte 1'), after: async () => MK });
await problem(27, 'The client pays two papers in one transfer', 'warning', { page: () => inForm(1663.375), about: /n° ?1.*n° ?2/i, before: () => asks(1663.375), act: () => take(1663.375, 'Solde 1 et acompte 2'), after: async () => MK });
await problem(28, 'The same transfer of the client is typed two times', 'warning', { page: () => inForm(1663.375), about: /même|déjà/i, before: () => asks(1663.375), act: () => op(finance, { kind: 'IN', send: false, amount: 1663.375, toPotId: co.bank, partyId: client, label: 'Solde 1 et acompte 2', paymentMode: 'VIREMENT' }), after: async () => MK });
await problem(29, 'The money of the client is written on another chantier', 'warning', { page: () => inForm(700).replace(A, co.siteB), about: /march[ée]|chantier/i, before: () => asks(700, { projectId: co.siteB }), act: () => op(finance, { kind: 'IN', send: false, amount: 700, toPotId: co.bank, partyId: client, projectId: co.siteB, label: 'Décompte', paymentMode: 'VIREMENT' }), after: async () => MK });
let d3; await problem(30, 'The décompte asks 500 metres, the market has 400', 'reason', { page: () => `/marches/${market}?onglet=decomptes`, who: chefProjet, about: /marché|400/i, act: async reason => { d3 ??= await bill(350, today()); return issue(d3, reason); } });

writeFileSync(join(OUT, '449-rows.json'), JSON.stringify(rows.sort((a, b) => a.no - b.no), null, 1));
const faults = t.end(finance, gerant, chefProjet, conducteur, magasin, metreur, achat, chef); await done(); process.exit(faults ? 1 : 0);
