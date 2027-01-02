/**
 * T426 to T430: the work of one subcontractor, from the contract to the payment, in an invented company. Each story of the group starts from here.
 * EXPECTED is calculated below from the quantities and the prices, by hand, before any page is opened; nothing in it is read in HYDRA. docs/product/ROAD-15.md, group B.
 */
import { Person, Phone, URL_, approveAll, company, id, must, open, print, sql, today } from './lib.mjs';

/** Three digits, half up, as the rule of the money of HYDRA (numeric(18,3)). Written here again on purpose. */
export const r3 = n => Math.round((n + Number.EPSILON * Math.sign(n)) * 1000 + 1e-6) / 1000;
/** 2756.641 → « 2 756,641 » as on the pages. */
export const fr = (n, d = 3) => { const [a, b] = Math.abs(n).toFixed(d).split('.'); return (n < 0 ? '−' : '') + a.replace(/\B(?=(\d{3})+$)/g, ' ') + (d ? ',' + b : ''); };
export const same = (a, b) => a !== null && a !== undefined && Math.abs(Number(a) - b) < 0.0005;
export const flat = s => s.replace(/[\u202f\u00a0]/g, ' ').replace(/\s+/g, ' ');

// ── By hand ─────────────────────────────────────────────────────────────────────────────────
export const PRICE = { pipe: 58.300, manhole: 412.750, trench: 13.640, tube: 30.250, digger: 52.000, fuel: 2.180, day: 45.000, client: 97.500 };
export const QTY = { pipe: [58, 50], manhole: 2, trench: [52.2, 45], given: 130, back: 12, scrap: 3, hours: 5, litres: 60, late: 4 };
const sum = a => a.reduce((x, y) => x + y, 0);
const E = {};
E.pipe = r3(sum(QTY.pipe) * PRICE.pipe);                    // 108 ML × 58,300   =  6 296,400
E.manhole = r3(QTY.manhole * PRICE.manhole);                // 2 U × 412,750     =    825,500
E.trench = r3(sum(QTY.trench) * PRICE.trench);              // 97,2 m3 × 13,640  =  1 325,808
E.ht = r3(E.pipe + E.manhole + E.trench);                   //                      8 447,708
E.vat = r3(E.ht * 0.19);                                    //                      1 605,065
E.ttc = r3(E.ht + E.vat);                                   //                     10 052,773
E.kept = r3(E.ttc * 0.10);                                  //                      1 005,277
E.tube = r3(QTY.given * PRICE.tube);                        // 130 × 30,250      =  3 932,500
E.tubeBack = r3(QTY.back * PRICE.tube);                     // 12 × 30,250       =    363,000
E.digger = r3(QTY.hours * PRICE.digger);                    // 5 h × 52,000      =    260,000
E.fuel = r3(QTY.litres * PRICE.fuel);                       // 60 L × 2,180      =    130,800
E.supplied = r3(E.tube - E.tubeBack + E.digger + E.fuel);   //                      3 960,300
E.forHim = 185;                                             // a pump paid in his place
E.late = r3(QTY.late * PRICE.day);                          // 4 days × 45,000   =    180,000
E.due = r3(E.ttc - E.kept - E.supplied - E.forHim - E.late);  //                    4 722,196
E.advance = 2500;
E.advanceBack = r3(E.ttc * 0.20);                           // 20 % of 10 052,773 = 2 010,555
E.advanceOpen = r3(E.advance - E.advanceBack);              //                        489,445
E.left = r3(E.due - E.advance + E.advanceOpen);             //                      2 711,641
E.rs = r3(E.left * 0.01);                                   // 1 % kept for the State = 27,116
E.net = r3(E.left - E.rs);                                  //                      2 684,525
E.inHands = QTY.given - sum(QTY.pipe) - QTY.back - QTY.scrap;   // 130 − 108 − 12 − 3 = 7 ML
export const EXPECTED = Object.freeze(E);

/** His phone: the door of the subcontractors, never the one of the office. */
export class HisPhone {
  async call(method, path, body) {
    const r = await fetch(URL_ + '/api/sub' + path, { method, headers: { 'Content-Type': 'application/json', ...(this.token ? { Authorization: 'Bearer ' + this.token } : {}) }, body: body && JSON.stringify(body) });
    const text = await r.text(); let json = null; try { json = JSON.parse(text); } catch { /* nothing */ }
    return { status: r.status, text, json, code: json?.code ?? '', says: json?.message ?? '' };
  }
}

/** The company, its market, its store, and the contract of ST-1. Nothing is done yet. */
export async function world(name = 'SOC-F Travaux') {
  const co = company(name), P = co.people, owner = P.gerant.id, one = q => sql(q).split('\n')[0], w = { co, P, one };
  await open();
  const pages = ['gerant', 'chefProjet', 'finance', 'conducteur', 'magasin', 'achat'];
  for (const [i, p] of (await Promise.all(pages.map(k => Person.signIn(P[k], { width: 1440, height: 900 })))).entries()) w[pages[i]] = p;
  w.chief = await Phone.signIn(P.chefChantier);
  // A true picture, with what it is about: a trench and its stretch, a bon, a delivery paper
  w.drawn = async (words, paper = false) => {
    const p = await w.gerant.context.newPage();
    await p.setContent(`<body style="margin:0;background:${paper ? '#e9e4d8' : '#a9845b'};font:700 ${paper ? 30 : 38}px sans-serif;color:${paper ? '#26303a' : '#fff'}">${paper ? `<div style="margin:24px;padding:24px;background:#fff;height:270px;white-space:pre-line">${words}</div>` : `<div style="margin:110px 0;height:90px;background:#1f3a5f;padding:24px">${words}</div>`}`);
    const buffer = await p.screenshot({ type: 'jpeg', quality: 70, clip: { x: 0, y: 0, width: 640, height: 360 } });
    await p.close();
    return { name: `${words.split('\n')[0].replace(/[^\w-]+/g, '-').toLowerCase()}.jpg`, mimeType: 'image/jpeg', buffer };
  };

  // The market of the client: his price must never be seen by ST-1
  const version = one(`insert into bordereau_version (org_id, project_id, version_no, label, status, created_by) values ('${co.org}', '${co.siteA}', 1, 'V1', 'ACTIVE', '${owner}') returning id`);
  const article = (no, words, unit, quantity, price) => one(`insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values ('${co.org}', '${version}', '${no}', ${no}, '${words}', '${unit}', ${quantity}, ${price}) returning article_id`);
  w.article = { pipe: article(1, 'Conduite DN 200', 'ML', 900, PRICE.client), manhole: article(2, 'Regard de visite', 'U', 30, 640), trench: article(3, 'Fouille en tranchée', 'M3', 1100, 21.300) };
  w.line = id();
  must(await w.gerant.put('/api/places/lines', { id: w.line, projectId: co.siteA, name: 'Ligne nord', text: 'R1;0\nR2;58\nR3;108\nR4;166\nR5;220\nR6;300', version: null }), 'line');

  // The store: a family that is counted, fuel, and the need of pipe for a metre
  const pipes = one(`insert into item_family (org_id, prefix, name, unit, to_count) values ('${co.org}', 'TFO', 'Tuyau fonte', 'mL', true) returning id`);
  sql(`update stock_item set family_id = '${pipes}', uom = 'ML', identity_key = 'f1' where id = '${co.tube}'`);
  const cans = one(`insert into item_family (org_id, prefix, name, unit, fuel) values ('${co.org}', 'CAR', 'Carburant', 'L', true) returning id`);
  w.fuel = one(`insert into stock_item (org_id, code, name, uom, family_id, identity_key, created_by) values ('${co.org}', 'CAR-1', 'Gasoil', 'L', '${cans}', 'f2', '${owner}') returning id`);
  w.depot = one(`insert into stock_location (org_id, type, project_id, name, created_by) values ('${co.org}', 'SITE', '${co.siteA}', 'Dépôt PRJ-A', '${owner}') returning id`);
  sql(`insert into stock_move (org_id, move_type, qty, uom, item_id, to_location_id, project_id, created_by) values ('${co.org}', 'IN', 300, 'L', '${w.fuel}', '${w.depot}', '${co.siteA}', '${owner}')`);
  sql(`insert into item_need (org_id, project_id, item_id, article_id, per_unit, created_by) values ('${co.org}', '${co.siteA}', '${co.tube}', '${w.article.pipe}', 1, '${owner}')`);

  sql(`delete from sub_contract_line where contract_id = '${co.contracts.st1}'; delete from sub_contract where id = '${co.contracts.st1}'`);   // the ready contract of company(): this one is written in the office
  // His tax rule: 1 % is kept for the State from 1 000 TND
  w.rule = must(await w.finance.get(`/api/cash/operations/check?kind=OUT&amount=5000&fromPotId=${co.bank}&projectId=${co.siteA}&partyId=${co.st1}&date=${today()}&paymentMode=VIREMENT`)).rules.find(x => x.family === 'WITHHOLDING' && x.value === 1).id;
  for (const party of [co.st1, co.st2]) must(await w.gerant.put(`/api/parties/${party}/terms`, { supplier: false, sub: true, main: 'SUB', sells: null, contactName: null, email: null, paymentDays: null, paymentEndOfMonth: false, usualTva: null, withholdingTaxId: w.rule, withholdingNone: null }), 'tax rule of the party');
  // His contract: three prices HT, 10 % kept, the advance comes back by 20 % of each paper, who brings what, the delay
  w.contract = must(await w.chefProjet.post('/api/subcontracts', { reference: 'CT-F1', title: 'Pose lot nord', projectId: co.siteA, partyId: co.st1, signedOn: today(-60), priceBasis: 'HT', vatRate: 19, retentionRate: 10, advanceCapRate: 20, supplyRule: 'DEDUCT', note: null,
    lines: [{ code: '1', designation: 'Conduite DN 200', unit: 'ML', quantity: 300, unitPrice: PRICE.pipe, articleId: w.article.pipe }, { code: '2', designation: 'Regard de visite', unit: 'U', quantity: 10, unitPrice: PRICE.manhole, articleId: w.article.manhole },
      { code: '3', designation: 'Fouille en tranchée', unit: 'M3', quantity: 350, unitPrice: PRICE.trench, articleId: w.article.trench }], advanceWay: 'SHARE', advanceShare: 20 }), 'contract').id;
  const lines = must(await w.chefProjet.get(`/api/subcontracts/${w.contract}`)).lines;
  w.his = { pipe: lines[0].id, manhole: lines[1].id, trench: lines[2].id };
  const supply = `/api/subcontracts/supply?contractId=${w.contract}`, term = (kind, who, price = null, unit = null, itemId = null) => ({ kind, itemId, who, price, unit });
  must(await w.chefProjet.put(supply, { rev: must(await w.chefProjet.get(supply)).rev, terms: [term('MATERIAL', 'DEDUCT'), term('MATERIAL', 'DEDUCT', PRICE.tube, 'ML', co.tube), term('MACHINE', 'DEDUCT', PRICE.digger, 'H'), term('FUEL', 'DEDUCT', PRICE.fuel, 'L')] }), 'who brings what');
  const fact = (kind, more) => ({ kind, answer: 'VALUE', choice: [], levels: [], page: '2', ...more });
  must(await w.chefProjet.put(`/api/subcontracts/${w.contract}/facts`, { rev: must(await w.chefProjet.get(`/api/subcontracts/${w.contract}/facts`)).rev, facts: [
    fact('START', { choice: ['DAY'], day: today(-60) }), fact('DAYS', { number: 57 }), fact('LATE', { choice: ['DAY_AMOUNT'], number: PRICE.day })] }), 'facts');   // day 1 is the 1st: 57 days end 4 days ago
  must(await w.chefProjet.form(`/api/subcontracts/${w.contract}/proofs/file?paper=CONTRACT`, 'nothing', {}, 'file', [{ ...await w.drawn('Contrat CT-F1\nsigné par les deux', true), name: 'contrat-signe.jpg' }]), 'scan of the contract');
  const f = must(await w.gerant.get(`/api/subcontracts/${w.contract}/facts`));
  must(await w.gerant.post(`/api/subcontracts/${w.contract}/facts/read`, { ids: f.facts.filter(x => x.waits).map(x => x.now.id), rev: f.rev }), 'read again by another person');
  must(await w.gerant.post(`/api/subcontracts/${w.contract}/proofs/sign`, { signedOn: today(-60), version: must(await w.gerant.get(`/api/subcontracts/${w.contract}/proofs`)).version, reason: 'Invented company' }), 'sign');
  return w;
}

/** What the chantier and the store did, until the paper of the month is ready to write. */
export async function worked(w) {
  const { co } = w, day = today(0);
  /** A stretch or a count, from the phone of the chef de chantier, with its photo; the conducteur accepts it for ST-1. */
  w.say = async (words, more) => {
    const e = { id: id(), projectId: co.siteA, kind: 'WORK', capturedAt: new Date().toISOString(), files: 1, ...more };
    const sent = must(await w.chief.send(e), 'send').results[0]; if (!['created', 'CREATED'].includes(sent.state)) throw new Error(`${words}: ${JSON.stringify(sent)}`);
    const photo = await w.drawn(words);
    must(await w.chief.file(e.id, photo, id(), print(photo.buffer), 'PHOTO'), 'photo');
    return e.id;
  };
  w.accept = (e, article, quantity, contractId = w.contract) => w.conducteur.post(`/api/field-entries/${e}/accept`, { work: { articleKey: w.article[article], quantity, contractId } });
  const laid = async (from, to) => { const e = await w.say(`Pose ${from} à ${to} m`, { place: { lineId: w.line, step: 'Pose', fromPk: from, toPk: to, pictured: true } }); must(await w.accept(e, 'pipe', to - from), 'pipe'); return e; };
  const dug = async (from, to, m3) => { const e = await w.say(`Fouille ${from} à ${to} m`, { place: { lineId: w.line, step: 'Tranchée', fromPk: from, toPk: to, pictured: true } }); must(await w.accept(e, 'trench', m3), 'trench'); return e; };
  w.laid = laid; w.dug = dug;

  // The pipe: ordered, delivered, given. He gives 12 m back and shows 3 m of offcuts
  w.order = must(await w.achat.post('/api/purchase-orders', { projectId: co.siteA, supplierPartyId: co.supplier, reference: 'BC-F1', orderedAt: today(-20), expectedAt: day, lines: [{ itemId: co.tube, qtyOrdered: 400, uom: 'ML', unitPrice: 26.900 }] }), 'order').id;
  must(await w.gerant.post(`/api/purchase-orders/${w.order}/confirm`, { reason: 'Essai' }), 'confirm'); await approveAll(w.order, 'PURCHASE_ORDER', w.chefProjet, w.finance, w.gerant);
  const waits = must(await w.gerant.get(`/api/purchase-orders/${w.order}`)).lines[0].id;
  w.delivery = must(await w.magasin.form('/api/receptions', 'delivery', { id: id(), projectId: co.siteA, bcId: w.order, locationId: w.depot, day, reference: 'BL-71', signer: 'US', lines: [{ bcLineId: waits, itemId: co.tube, onPaper: 300, counted: 300, refused: 0, reason: null }] }, 'paper', [await w.drawn('BL-71\nFournisseur Alpha\n300 ML tube DN 200', true)]), 'delivery').id;
  must(await w.magasin.form('/api/stock/exits', 'exit', { id: id(), kind: 'WORK', locationId: w.depot, projectId: co.siteA, day, lines: [{ itemId: co.tube, quantity: QTY.given }], articleId: w.article.pipe, wholeSite: false, partyId: co.st1, receiver: null, note: 'Bon de sortie 14' }, 'files', [await w.drawn('Bon de sortie 14\nST-1\n130 ML tube DN 200', true)]), 'exit');
  w.holder = w.one(`select id from stock_location where org_id = '${co.org}' and type = 'HOLDER' and party_id = '${co.st1}'`);
  w.act = (kind, quantity, { paper, ...more } = {}) => (kind === 'RETURN' ? w.magasin : w.gerant).form(`/api/stock/holders/${w.holder}/acts`, 'act', { id: id(), itemId: co.tube, kind, quantity, day, toLocationId: kind === 'RETURN' ? w.depot : null, reason: null, ...more }, 'paper', paper ? [paper] : []);

  // The chantier
  w.entries = { pipe: [await laid(0, 58), await laid(58, 108)], trench: [await dug(0, 58, 52.2), await dug(58, 108, 45)] };
  const m = await w.say('2 regards', { articleId: w.article.manhole, quantity: 2, uom: 'U' }); must(await w.accept(m, 'manhole', 2), 'manholes'); w.entries.manhole = [m];
  // The day sheet: our digger worked 5 hours for him and took 60 litres
  must(await w.conducteur.form('/api/site-days', 'sheet', { id: id(), projectId: co.siteA, day, version: null, works: [], lines: [{ kind: 'MACHINE', name: 'Pelle 1', quantity: 1, hours: QTY.hours, fuel: QTY.litres, lentTo: w.contract }] }), 'day sheet');
  must(await w.act('RETURN', QTY.back, { paper: await w.drawn('Bon de retour 3\nST-1\n12 ML tube DN 200', true) }), 'return');
  must(await w.act('OFFCUT', QTY.scrap, { reason: 'Coupes aux regards', paper: await w.drawn('Coupes 3 ML') }), 'offcuts');
  return w;
}

const paid = (w, who, more) => who.post('/api/cash/operations', { key: id(), kind: 'OUT', send: true, date: today(), fromPotId: w.co.bank, projectId: w.co.siteA, paymentMode: 'VIREMENT', moneyKind: null, noInvoiceReason: 'Document à venir', ...more });
/** A payment as the finance person writes it; then the visas of the circuit. The answer of the server is given as it is. */
export const pay = (w, more, who = w.finance) => paid(w, who, { partyId: w.co.st1, ...more });
export const visas = (w, movement) => approveAll(movement, 'CASH_MOVEMENT', w.chefProjet, w.gerant, w.finance);
export const account = async (w, contract = w.contract) => must(await w.chefProjet.get(`/api/subcontracts/${contract}`), 'account');

/** The money before the paper: the advance, the pump paid in his place, what the office decides on his account. */
export async function charged(w) {
  const a = must(await pay(w, { amount: EXPECTED.advance, paymentRef: 'V-100', label: 'Avance CT-F1', nature: 'SOUS_TRAITANCE', moneyKind: 'ADVANCE' }), 'advance'); w.advance = a.id; await visas(w, a.id);
  const p = must(await pay(w, { amount: EXPECTED.forHim, partyId: w.co.supplier, forPartyId: w.co.st1, paymentRef: 'V-101', label: 'Location de pompe', nature: 'LOCATION' }), 'for him'); w.forHim = p.id; await visas(w, p.id);
  must(await w.gerant.post(`/api/subcontracts/${w.contract}/facts/late`), 'late');
  for (const c of w.candidates = must(await w.chefProjet.get(`/api/subcontracts/${w.contract}/candidates`))) must(await w.chefProjet.post(`/api/subcontracts/${w.contract}/charges`, { source: c.source, refId: c.refId, unitPrice: c.price ?? null, note: null }), 'link ' + c.source);
  for (const c of (await account(w)).charges.filter(c => !c.decision || c.decision === 'ASK')) must(await w.gerant.put(`/api/subcontracts/charges/${c.id}`, { decision: 'DEDUCT', unitPrice: c.unitPrice, note: null, version: c.version }), 'decide ' + c.source);
  return w;
}

/** The paper of the month with the quantities of the chantier, his invoice, then the payment. */
export async function papered(w, quantities = { pipe: 108, manhole: 2, trench: 97.2 }, reference = 'F-ST1-07', contract = w.contract, his = w.his) {
  const lines = Object.entries(quantities).map(([k, quantity]) => ({ contractLineId: his[k], quantity }));
  const paper = must(await w.chefProjet.post(`/api/subcontracts/${contract}/attachments`, { periodEnd: today(), lines, note: null }), 'attachement').id;
  const answer = await w.chefProjet.post(`/api/subcontracts/attachments/${paper}/validate?version=0`, {}); must(answer, 'validate');
  return { paper, warnings: answer.json.warnings };
}
/** His invoice with its photo, tied to the paper, checked. */
export async function invoiced(w, paper, ht = EXPECTED.ht, vat = EXPECTED.vat, reference = 'F-ST1-07', party = w.co.st1) {
  const ttc = r3(ht + vat);
  const invoice = must(await w.finance.post('/api/factures', { projectId: w.co.siteA, supplierPartyId: party, reference, invoiceDate: today(), dueDate: today(30), amountHt: ht, amountTva: vat, amountTtc: ttc, notes: null,
    lines: [{ description: 'Travaux de la situation', qty: 1, uom: 'F', unitPrice: ht, lineHt: ht }], sub: { situations: paper ? [paper] : [], other: !paper } }), 'invoice').id;
  w.invoicePhoto = await w.finance.form(`/api/factures/${invoice}/file`, 'nothing', {}, 'file', [await w.drawn(`Facture ${reference}\nST-1 Terrassement\n${fr(ttc)} TTC`, true)]);
  must(await w.finance.post(`/api/factures/${invoice}/validate`, { reason: 'Identique à la situation' }), 'validate the invoice');
  return invoice;
}
/** From the contract to the payment of the first paper: the normal story of one month. */
export async function settled(w, before = async () => {}) {
  await worked(w); await charged(w); await before(w);
  w.paper = (await papered(w)).paper; w.invoice = await invoiced(w, w.paper);
  w.bon = must(await pay(w, { amount: EXPECTED.left, factureId: w.invoice, noInvoiceReason: null, paymentRef: 'V-102', label: 'Situation 1, CT-F1' }), 'payment').id; await visas(w, w.bon);
  return w;
}
export { approveAll, must, sql, today, id, print };
