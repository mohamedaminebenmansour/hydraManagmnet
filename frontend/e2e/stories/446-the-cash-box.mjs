/**
 * T446 (ROAD-16 step 6): the cash box of a chantier, November 2026. Money sent and received, 15 tickets with a photo from the phone, one refused, a relevé, a refill, an advance justified, a count that does not match, and the holder who leaves.
 *   e2e/stories/clock.sh start, then with the same variables: node e2e/stories/446-the-cash-box.mjs       Invented people and amounts. « By hand » was written before the first run; nothing in it is read in HYDRA.
 */
import { Person, Phone, approveAll, company, done, id, must, open, print, sql } from './lib.mjs';
import { Days, fr, same } from './days.mjs';

// ── By hand ─────────────────────────────────────────────────────────────────────────────────
const TICKETS = [ // day, amount, who, what, nature
  [3, 18.500, 'Épicerie Un', 'Eau du chantier', 'DIVERS'], [3, 42.750, 'Station Un', 'Gasoil pompe', 'CARBURANT'], [4, 23.400, 'Quincaillerie Un', 'Vis et joints', 'MATERIEL'],
  [5, 65.000, 'Transport Un', 'Transport de regards', 'TRANSPORT'], [5, 12.300, 'Épicerie Un', 'Eau du chantier', 'DIVERS'], [6, 37.850, 'Quincaillerie Un', 'Disques', 'MATERIEL'],
  [9, 54.200, 'Station Un', 'Gasoil pompe', 'CARBURANT'], [9, 9.900, 'Épicerie Un', 'Gants', 'DIVERS'], [10, 28.600, 'Quincaillerie Un', 'Cadenas', 'MATERIEL'], [10, 71.450, 'Loueur Un', 'Vibreur', 'LOCATION'],
  [11, 16.750, 'Épicerie Un', 'Eau du chantier', 'DIVERS'], [11, 33.300, 'Café Un', 'Repas', 'DIVERS'], [12, 48.000, 'Station Un', 'Gasoil groupe', 'CARBURANT'], [12, 5.650, 'Papeterie Un', 'Carnets', 'DIVERS'], [13, 22.150, 'Quincaillerie Un', 'Colle', 'MATERIEL']];
/** After the tickets of each day, what is really in the box: 600 less the tickets until then. */
const LEFT = { 3: 538.750, 4: 515.350, 5: 438.050, 6: 400.200, 9: 336.100, 10: 236.050, 11: 186.000, 12: 132.350, 13: 110.200 };
const HAND = {
  sent: 600, spent: 489.800, refused: 33.300, kept: 456.500,      // 489,800 − 33,300
  afterSheet: 143.500,                                            // 600 − 456,500; he puts back the 33,300 of the ticket that is refused: 110,200 + 33,300
  refilled: 600, afterAdvance: 400,                               // 200 given to a worker
  tickets: 172.350, back: 27.650, afterWorker: 427.650,           // 200 − 172,350
  counted: 415.650, gap: -12,
  bank: 48943.500,                                                // 50 000 − 600 − 456,500
  site: 640.850,                                                  // 456,500 + 172,350 + 12,000
};
if (!same(TICKETS.reduce((s, x) => s + x[1], 0), HAND.spent)) throw new Error('the hand is wrong');

const d = new Days('446-the-cash-box'), { table: t } = d, shots = process.env.SHOTS !== 'no';
await open(); await d.day(2, '08:00');
const co = company('SOC-C Travaux'), P = co.people;
const worker = sql(`insert into party (org_id, type, name) values ('${co.org}', 'OTHER', 'Ouvrier Un') returning id`).split('\n')[0];
const [gerant, finance, chef, second] = await Promise.all([P.gerant, P.finance, P.chefChantier, P.conducteur].map(p => Person.signIn(p, { width: 1440, height: 900 })));
d.web.push(gerant, finance, chef, second);
const phone = await Phone.signIn(P.chefChantier), pots = async p => must(await p.get('/api/cash/pots'));
await d.day(2, '08:30');
const box = must(await gerant.post('/api/cash/pots/ensure-project/' + co.siteA), 'box').id;
must(await gerant.put(`/api/cash/pots/${box}/holder`, { userId: P.chefChantier.id }), 'holder'); must(await gerant.put(`/api/cash/pots/${box}/box`, { floatAmount: HAND.sent, countEveryDays: 31 }), 'float');
const balance = async (p = gerant) => must(await p.get(`/api/cash/pots/${box}/balance`)).balance, bank = async () => must(await gerant.get(`/api/cash/pots/${co.bank}/balance`)).balance;
const mine = async () => must(await phone.call('GET', '/api/mobile/money')).boxes.find(b => b.box.id === box)?.box;
const op = (who, more) => who.post('/api/cash/operations', { key: id(), send: true, date: d.now, projectId: co.siteA, ...more });
const visas = m => approveAll(m, 'CASH_MOVEMENT', finance, gerant);
/** What is really in the drawer, and the two places where HYDRA says it: his phone and the page of the box. */
const drawer = async (real, waiting = 0) => { const b = await mine(); d.money('Chef Chantier Un', 'the money in the drawer = « Mon argent » on his phone', real, b?.inDrawer); d.money('Gérante Un', `the page of the box, before the ${fr(waiting)} of tickets that wait`, real + waiting, await balance()); };

// ── 2: the money is sent. On its way it is not in the box
const first = must(await op(gerant, { kind: 'TRANSFER', fromPotId: co.bank, toPotId: box, amount: HAND.sent, label: 'Fonds de caisse' }), 'send'); await visas(first.id);
d.money('Gérante Un', 'sent, not received: in the box', 0, await balance()); d.money('Chef Chantier Un', 'his phone says what comes', 600, (await mine()).toReceive); d.money('Gérante Un', 'the bank', 49400, await bank());
await d.read(chef, '446-01-argent-en-route', '/ma-caisse', ['600,000']);

// ── 3 to 13: received, then the 15 tickets
for (const n of [3, 4, 5, 6, 9, 10, 11, 12, 13]) {
  await d.day(n, '17:00');
  if (n === 3) { must(await chef.post(`/api/my-cash-boxes/${box}/arrivals/${first.id}/receive`, {}), 'received'); d.money('Chef Chantier Un', 'received, in the box', 600, await balance()); }
  for (const x of TICKETS.filter(y => y[0] === n)) {
    const [, amount, partyName, note] = x, e = { id: id(), projectId: co.siteA, kind: 'CASH', capturedAt: d.at, files: 1, amount, partyName, note };
    const s = must(await phone.call('POST', '/api/mobile/entries', { sentAt: d.at, entries: [e] }), 'ticket').results[0]; if (s.state !== 'created' && s.state !== 'CREATED') throw new Error(JSON.stringify(s));
    const p = await gerant.context.newPage(); await p.setContent(`<body style="margin:0;background:#e9e4d8;font:700 28px sans-serif"><div style="margin:24px;padding:24px;background:#fff;height:270px;white-space:pre-line">${partyName}\n${d.now}\n${note}\n${fr(amount)} TND`);
    const photo = await p.screenshot({ type: 'jpeg', quality: 70, clip: { x: 0, y: 0, width: 640, height: 360 } }); await p.close();
    must(await phone.call('PUT', `/api/mobile/media/${id()}?entryId=${e.id}&kind=PHOTO&sha256=${print(photo)}`, photo), 'photo'); x.entry = e.id;
  }
  await drawer(LEFT[n], HAND.sent - LEFT[n]);
}
await d.read(chef, '446-02-ma-caisse', '/ma-caisse', ['110,200']);
let r = must(await chef.post(`/api/my-cash-boxes/${box}/counts`, { countedAmount: LEFT[13] }), 'count while the tickets wait'); d.money('Chef Chantier Un', 'counts on a Friday: every dinar missing has its ticket, the gap', 0, r.gap);

// ── 16: the relevé. One ticket is refused, the refill is the sum that was kept
await d.day(16);
const sheet = must(await finance.post('/api/cash/batches', { kind: 'BOX', potId: box }), 'sheet'), read = async () => must(await finance.get(`/api/cash/batches/${sheet.id}`));
d.line('good', 'Finance Un', 'prepares the relevé', `${sheet.added} tickets`, sheet.added === 15);
for (const l of (await read()).lines) { const x = TICKETS.find(y => y[3] === l.label && same(l.amount, y[1])) ?? TICKETS.find(y => same(l.amount, y[1])), no = same(l.amount, HAND.refused);
  must(await finance.put(`/api/cash/batches/${sheet.id}/lines/${l.id}`, { retained: !no, retainedAmount: null, nature: x[4], reason: no ? 'Repas sans rapport avec le chantier' : null }), 'line'); }
let s = await read(); d.money('Finance Un', 'the relevé: tickets', HAND.spent, s.ticketTotal); d.money('Finance Un', 'the relevé: kept', HAND.kept, s.retainedTotal); d.money('Finance Un', 'the relevé: refused', HAND.refused, s.refusedTotal);
await d.read(finance, '446-03-releve', `/tresorerie/releves/${sheet.id}`, [fr(HAND.kept), fr(HAND.refused)]);
r = await chef.post(`/api/cash/batches/${sheet.id}/validate`, { refill: true, fromPotId: co.bank }); d.line('mistake', 'Chef Chantier Un', 'validates his own tickets', `${r.status} ${r.says}`, r.status === 403);
const ok = must(await finance.post(`/api/cash/batches/${sheet.id}/validate`, { refill: true, fromPotId: co.bank }), 'validate');
d.line('good', 'Finance Un', 'validates', `${ok.number}, ${ok.payments} payments, refill ${ok.refillState}`, ok.payments === 14);
if (ok.refillState !== 'IN_TRANSIT' && ok.refillState !== 'ROAD') { r = await gerant.post(`/api/cash/batches/${sheet.id}/refill`); d.line('good', 'Gérante Un', 'sends the refill that waited', `${r.status} ${r.says}`, r.status < 300); }
await drawer(HAND.afterSheet); const his = must(await chef.get(`/api/field-entries/${TICKETS[11].entry}`)).entry;
d.line('good', 'Chef Chantier Un', 'sees why one ticket is refused', `${his.status} ${JSON.stringify(his).match(/Repas sans rapport[^"]*/)?.[0] ?? 'no reason'}`, /REFUS|REJECT/.test(his.status) && JSON.stringify(his).includes('Repas sans rapport'));
await d.read(chef, '446-04-ticket-refuse', `/terrain/${TICKETS[11].entry}`, ['Repas sans rapport avec le chantier']);

// ── 17: the refill arrives
await d.day(17); must(await chef.post(`/api/my-cash-boxes/${box}/arrivals/${(await read()).refillMovementId}/receive`, {}), 'refill received'); await drawer(HAND.refilled); d.money('Gérante Un', 'the bank', HAND.bank, await bank());

// ── 18 and 20: an advance to a worker, then his tickets and the rest
await d.day(18); const adv = must(await op(finance, { kind: 'OUT', fromPotId: box, amount: 200, partyId: worker, paymentMode: 'ESPECE', moneyKind: 'ADVANCE', label: 'Avance achats', noInvoiceReason: 'Avance à justifier' }), 'advance'); await visas(adv.id);
await drawer(HAND.afterAdvance); const openOf = async () => must(await finance.get('/api/cash/advances?state=ALL&size=50')).items.find(x => x.partyId === worker)?.open;
d.money('Finance Un', 'the worker still has to justify', 200, await openOf());
await d.day(20); const late = must(await finance.post('/api/cash/batches', { kind: 'ADVANCE', partyId: worker, potId: box, projectId: co.siteA }), 'relevé of the worker');
for (const [amount, label] of [[120.350, 'Peinture'], [52.000, 'Brosses']]) must(await finance.post(`/api/cash/batches/${late.id}/lines`, { date: d.now, label, partyName: 'Droguerie Un', nature: 'MATERIEL', amount }), 'typed');
const paper = await finance.page.screenshot({ type: 'jpeg', quality: 60 }); must(await finance.form(`/api/cash/batches/${late.id}/files`, 'nothing', {}, 'files', [{ name: 'tickets.jpg', mimeType: 'image/jpeg', buffer: paper }]), 'photo of the tickets');
r = await finance.post(`/api/cash/batches/${late.id}/validate`, {}); d.line('mistake', 'Finance Un', 'validates the tickets they typed', `${r.status} ${r.says}`, r.status >= 400);
must(await gerant.post(`/api/cash/batches/${late.id}/validate`, {}), 'validate the worker'); d.money('Finance Un', 'the worker, after his tickets', HAND.back, await openOf());
const back = must(await op(finance, { kind: 'IN', toPotId: box, amount: HAND.back, partyId: worker, paymentMode: 'ESPECE', moneyKind: 'ADVANCE', label: 'Retour avance' }), 'back'); await visas(back.id);
d.money('Finance Un', 'the worker, after the money he gives back', 0, (await openOf()) ?? 0); await drawer(HAND.afterWorker);
await d.read(finance, '446-05-avances', '/tresorerie/avances?etat=toutes', ['Avances']);

// ── 24 and 25: the count
await d.day(24); r = must(await chef.post(`/api/my-cash-boxes/${box}/counts`, { countedAmount: HAND.counted, note: null }), 'count'); d.money('Chef Chantier Un', 'counts; the gap', HAND.gap, r.gap);
await d.read(gerant, '446-06-ecart', '/tresorerie/ecarts', ['12,000']);
const e0 = await chef.post(`/api/cash/gaps/${r.gapId}/decide`, { decision: 'COMPANY', note: 'Oubli' }); d.line('mistake', 'Chef Chantier Un', 'decides the gap of his own box', `${e0.status} ${e0.says}`, e0.status === 403);
must(await chef.post(`/api/my-cash-boxes/${box}/gaps/${r.gapId}/explain`, { explanation: 'Parking payé sans ticket' }), 'explain');
await d.day(25); must(await gerant.post(`/api/cash/gaps/${r.gapId}/decide`, { decision: 'COMPANY', note: 'Accepté une fois' }), 'decide'); await drawer(HAND.counted);

// ── 27: the holder leaves
await d.day(27); const held = must(await gerant.get(`/api/users/${P.chefChantier.id}/held`)); d.line('good', 'Gérante Un', 'opens « Fermer le compte »', JSON.stringify(held).slice(0, 180), JSON.stringify(held).includes('415,650'));
r = await gerant.post(`/api/users/${P.chefChantier.id}/deactivate`, { cutNow: false }); d.line('mistake', 'Gérante Un', 'closes the account while he holds the box', `${r.status} ${r.code} ${r.says}`, r.status === 409);
r = await gerant.put(`/api/cash/pots/${box}/holder`, { userId: P.conducteur.id }); d.line('mistake', 'Gérante Un', 'gives the box to another person without a count of the day', `${r.status} ${r.code} ${r.says}`, r.status >= 400);
await d.read(gerant, '446-07-caisse-du-partant', `/tresorerie/caisses/${box}`, [fr(HAND.counted)]);
const last = must(await chef.post(`/api/my-cash-boxes/${box}/counts`, { countedAmount: HAND.counted }), 'last count'); d.money('Chef Chantier Un', 'counts before he leaves; the gap', 0, last.gap);
must(await gerant.put(`/api/cash/pots/${box}/holder`, { userId: P.conducteur.id }), 'new holder'); must(await second.post(`/api/my-cash-boxes/${box}/counts/${last.id}/sign`, { agreed: true }), 'the new holder signs');
r = await gerant.post(`/api/users/${P.chefChantier.id}/deactivate`, { cutNow: false }); d.line('good', 'Gérante Un', 'closes the account, he holds nothing', `${r.status} ${r.says}`, r.status < 300);
r = await phone.call('GET', '/api/mobile/money'); d.line('mistake', 'Chef Chantier Un', 'opens « Mon argent » after he left', `${r.status}`, r.status === 401 || r.status === 403);
d.money('Conducteur Un', 'the new holder has', HAND.counted, await balance(second));

// ── 30: the same numbers everywhere
d.web.splice(d.web.indexOf(chef), 1); await d.day(30, '18:00'); d.money('Gérante Un', 'end of the month, the box', HAND.counted, await balance()); d.money('Gérante Un', 'end of the month, the bank', HAND.bank, await bank());
const st = must(await gerant.get(`/api/cash/pots/${box}/statement?from=2026-11-01&to=2026-11-30&size=200`)), lines = st.lines ?? st.items ?? st; writeLast(st);
d.money('Gérante Un', 'the cost of the chantier by « Où va l’argent »', HAND.site, sql(`select coalesce(sum(signed_amount * -1), 0) from cash_pot_leg l join cash_movement m on m.id = l.movement_id where m.org_id = '${co.org}' and l.pot_id = '${box}' and m.money_kind = 'REAL'`));
await d.read(gerant, '446-08-fin-du-mois', `/tresorerie/caisses/${box}`, [fr(HAND.counted)]); await d.read(gerant, '446-09-comptes', '/tresorerie/caisses', [fr(HAND.counted), fr(HAND.bank)]); await d.read(gerant, '446-10-ou-va-argent', '/tresorerie/ou-va-argent', [fr(HAND.site)]);
function writeLast(x) { console.log(JSON.stringify(x).slice(0, 700)); }
const bad = t.end(gerant, finance, chef, second); await done(); process.exit(bad ? 1 : 0);
