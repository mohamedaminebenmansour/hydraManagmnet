/**
 * T429 (ROAD-15 step 9): twenty-four things that go wrong when a subcontractor is paid. For each one: one picture before, one after, what HYDRA does (nothing, warning, reason, block), its exact words, who can go on, and what stays written.
 *   node e2e/stories/429-twenty-four.mjs        (settings: top of lib.mjs). « wanted » was written before the first run; it ends with 1 while HYDRA does less.   ONLY=1,4,9 plays some of them.
 * 3 and 5 stay red, and it is known: one paper may pay several lines (D359) and « dinars ou millimes » may be a good amount (T338), so these two only warn.
 */
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { OUT, Person, Table, done } from './lib.mjs';
import { EXPECTED as X, account, approveAll, flat, id, invoiced, must, papered, pay, r3, settled, sql, today, visas, world } from './finance-world.mjs';

const t = new Table('429-twenty-four'), LEVELS = ['nothing', 'warning', 'reason', 'block'], rows = [], ONLY = process.env.ONLY?.split(',').map(Number);
const w = await world(), { co, finance, gerant, chefProjet, conducteur, magasin } = w, c = `/api/subcontracts/${w.contract}`;
const form = (amount, party = co.st1, more = '') => `/tresorerie/operations/new?type=OUT&partyId=${party}&projectId=${co.siteA}&fromPotId=${co.bank}&amount=${amount}${more}`, HIS = `/sous-traitants/${w.contract}`;
/** What the form says before anything is sent. */
const ask = async more => {
  const q = { kind: 'OUT', fromPotId: co.bank, projectId: co.siteA, partyId: co.st1, date: today(), paymentMode: 'VIREMENT', ...more };
  const r = must(await finance.get('/api/cash/operations/check?' + Object.entries(q).filter(e => e[1] !== null && e[1] !== undefined).map(([k, v]) => `${k}=${encodeURIComponent(v)}`).join('&')), 'check');
  return [...r.lines.filter(l => l.level !== 'INFO').map(l => ({ level: l.level === 'WARN' ? 'warning' : 'block', text: l.text })), ...r.points.map(p => ({ level: p.mode === 'WARN' ? 'warning' : p.mode.toLowerCase(), text: p.text }))];
};
/** The answer of the server to the act itself, in one word. */
const levelOf = r => r.status >= 400 ? (/REASON|MOTIF|EXPLAIN/.test(r.code) || /[ée]crivez (le motif|pourquoi|une raison)/i.test(r.says) ? 'reason' : 'block') : (r.json?.warnings ?? []).length ? 'warning' : 'nothing';
/** What the page of the paper of the month says before it is validated. */
const sheet = async (contract, lines) => { const r = must(await chefProjet.post(`/api/subcontracts/${contract}/attachments/preview?end=${today()}`, lines), 'preview'); return [...[...r.warnings, ...r.changes, ...r.lines.flatMap(l => l.warnings ?? [])].map(text => ({ level: 'warning', text })), ...r.errors.map(text => ({ level: 'block', text })), ...r.points.map(x => ({ level: x.mode === 'WARN' ? 'warning' : x.mode.toLowerCase(), text: x.text }))]; };
const passes = async () => must(await gerant.get('/api/controls/passes?size=200')).items;
/**
 * about: the words that must be read for the level to count: another warning of the same page is not an answer to this problem.
 * act(reason): does it; said(): what the page says before; pass: what makes it go on once a reason is asked.
 */
const problem = async (no, name, wanted, { page, who = finance, about, act, said, after, why = 'Essai : raison écrite' }) => {
  if (ONLY && !ONLY.includes(no)) return;
  const shot = `429-${String(no).padStart(2, '0')}`, row = { no, name, wanted };
  try {
    const seen = new Set((await passes()).map(p => p.id));
    await who.go(page); await who.page.waitForTimeout(900); await who.shot(`${shot}-avant`, [1440, 390]);
    const before = said ? await said() : [], r = act ? await act(null) : { status: 200, json: {}, says: '' };
    const words = [...before, { level: levelOf(r), text: r.status >= 400 ? r.says : (r.json?.warnings ?? []).join(' ') }].filter(x => x.text && about.test(x.text));
    row.level = LEVELS[Math.max(0, ...words.map(x => LEVELS.indexOf(x.level)))]; row.words = [...new Set(words.map(x => x.text))].join(' | ') || '(nothing is said)';
    row.server = `${r.status} ${r.code ?? ''}`; row.others = [...before.filter(x => !about.test(x.text)).map(x => x.text)].join(' | ');
    let last = r;
    if (r.status >= 400 && levelOf(r) === 'reason') { last = await act(why); row.who = last.status < 300 ? `${who.who.name}, with a reason` : `still refused: ${last.code} ${last.says}`; } else row.who = r.status < 300 ? `${who.who.name}, alone with the button` : 'nobody from this page';
    row.done = last.status < 300;
    const kept = (await passes()).find(p => !seen.has(p.id) && about.test(p.message)); row.history = kept ? `${kept.by}: « ${kept.reason ?? 'no reason'} »` : 'nothing in « Contrôles »';
    const to = after ? await after(last) : last.json?.id ? `/tresorerie/operations/${last.json.id}` : page;
    await who.go(to); await who.page.waitForTimeout(500); await who.shot(`${shot}-apres`, [1440, 390]);
  } catch (e) { row.level = 'not played'; row.words = e.message.slice(0, 300); }
  rows.push(row);
  t.add(wanted, `${no}. ${name}`, `wanted: ${wanted}`, `${row.level}: ${row.words} [${row.who ?? ''}] [${row.history ?? ''}]`, row.level !== 'not played' && LEVELS.indexOf(row.level) >= LEVELS.indexOf(wanted));
  return row;
};
/** The request was for the test only: the first visa refuses it, so that it does not count in the next problem. */
const cancel = async r => {
  if (!r?.json?.id) return;
  for (const p of [chefProjet, gerant, finance]) for (const s of must(await p.get('/api/my-actions?size=100&type=CASH_MOVEMENT')).items.filter(x => x.subjectId === r.json.id)) await p.post(`/api/processes/${s.instanceId}/steps/${s.stepInstanceId}/reject`, { comment: 'Essai fini', reason: 'Essai fini' });
  const left = sql(`select m.status || coalesce(' ' || i.status, '') from cash_movement m left join process_instance i on i.id = m.process_instance_id where m.id = '${r.json.id}'`);
  if (/RUNNING|POSTED/.test(left)) console.log('   (still alive)', left);
};
/** A payment that is asked with and without a reason. */
const paying = (more, seen = {}) => ({ said: () => ask({ ...more, ...seen }), act: reason => pay(w, { ...more, noInvoiceReason: more.noInvoiceReason === undefined ? 'Document à venir' : more.noInvoiceReason, controlReason: reason }) });

await settled(w);
w.boots = await Person.signIn(co.people.chefChantier);
// T433: the gérant chooses the ready set of a large company, as the levels wanted below ask. SET=none plays the first day, where nearly everything only warns.
if (process.env.SET !== 'none') must(await gerant.post(`/api/controls/sets/${process.env.SET ?? 'GRANDE'}`, {}), 'the ready set');
// His quantities: a warning from the first metre and a reason above 20 % on the first day. This company wants the reason from the first metre: it writes 0 %.
if (process.env.SET !== 'none') for (const code of ['SUB_ABOVE_SITE', 'SUB_OVER']) must(await gerant.put('/api/controls/' + code, { mode: 'REASON', fromAmount: 0, limit: 0 }), code);

// ── The same paper, twice ───────────────────────────────────────────────────────────────────
await problem(1, 'The same payment twice', 'reason', { page: form(X.left), about: /Même bénéficiaire|déjà (payé|réglé)/, ...paying({ amount: X.left, paymentRef: 'V-103', label: 'Situation 1, CT-F1' }), after: async r => (await cancel(r), '/tresorerie/bons') });
const first = must(await pay(w, { amount: 40, paymentMode: 'CHEQUE', paymentRef: '5001', partyId: co.st2, label: 'Acompte ST-2', voucherNo: '118', controlReason: 'Essai : mise en place' }), 'the first cheque'); await visas(w, first.id);
await problem(2, 'The same cheque twice', 'reason', { page: form(55), about: /chèque/i, ...paying({ amount: 55, paymentMode: 'CHEQUE', paymentRef: '5001', label: 'Chèque 5001' }), after: async r => (await cancel(r), '/tresorerie/bons') });
await problem(3, 'The same paper number twice', 'reason', { page: form(56), about: /118/, ...paying({ amount: 56, voucherNo: '118', paymentRef: 'V-104', label: 'Bon 118' }), after: async r => (await cancel(r), '/tresorerie/bons') });

// ── The amount ─────────────────────────────────────────────────────────────────────────────
await problem(4, 'More than what is left', 'reason', { page: form(3000), about: /dû|dus/, ...paying({ amount: 3000, paymentRef: 'V-105', label: 'Situation 1, encore' }), after: async r => (await cancel(r), HIS) });
await problem(5, 'Dinars typed as millimes', 'reason', { page: form(27116.41), about: /millimes|mille|habitude/, ...paying({ amount: 27116.41, paymentRef: 'V-106', label: 'Situation 1' }), after: async r => (await cancel(r), '/tresorerie/bons') });
await problem(6, 'No document', 'reason', { page: form(57), about: /document|justificatif|facture/i, ...paying({ amount: 57, noInvoiceReason: null, paymentRef: 'V-107', label: 'Divers' }), after: async r => (await cancel(r), '/tresorerie/bons') });
await problem(7, 'Too much cash', 'warning', { page: form(6000), about: /Espèces/, ...paying({ amount: 6000, paymentMode: 'ESPECE', label: 'Situation 1 en espèces' }), after: async r => (await cancel(r), '/tresorerie/bons') });
await problem(12, 'A large payment cut into small ones', 'warning', { page: form(900), about: /autres paiements|total|30 jours/i, said: async () => { sql(`insert into company_profile (org_id, raison_sociale, matricule_fiscal, adresse, ville) values ('${co.org}', 'SOC-F Travaux', '0000001A/B/C/000', 'Avenue des Essais', 'Ville A') on conflict (org_id) do nothing`); must(await gerant.put('/api/cash/pay-circuit', { model: 'EQUILIBREE', financeUpTo: 1000, ownerAbove: 10000 }), 'who pays how much'); const parts = []; for (const n of [1, 2, 3]) { const made = must(await pay(w, { amount: 900 + n, paymentRef: `V-12${n}`, label: `Acompte ${n}`, controlReason: 'Essai : acompte' }), 'part').id; parts.push(made); await visas(w, made); } w.parts = parts; const r = must(await finance.get(`/api/cash/operations/check?kind=OUT&amount=904&fromPotId=${co.bank}&projectId=${co.siteA}&partyId=${co.st1}&date=${today()}&paymentMode=VIREMENT`)); return r.lines.filter(l => /30 jours|coupé/.test(l.text)).map(l => ({ level: 'warning', text: l.text })); }, act: () => pay(w, { amount: 904, paymentRef: 'V-124', label: 'Acompte 4', controlReason: 'Essai : acompte' }), after: async r => { await cancel(r); for (const m of w.parts) must(await gerant.post(`/api/cash/movements/${m}/reverse`, { reason: 'Essai fini' }), 'the parts go back: they were for this problem only'); return '/tresorerie/bons'; } });

// ── The person ─────────────────────────────────────────────────────────────────────────────
await problem(8, 'Paid to another person in his place', 'warning', { page: form(200, co.st2, `&forPartyId=${co.st1}`), about: /Pour |place|autre (personne|sous-traitant)|ST-1/, said: async () => must(await finance.get(`/api/cash/operations/check?kind=OUT&amount=200&fromPotId=${co.bank}&projectId=${co.siteA}&partyId=${co.st2}&forPartyId=${co.st1}&date=${today()}&paymentMode=VIREMENT`)).lines.filter(l => l.level !== 'INFO').map(l => ({ level: 'warning', text: l.text })), act: reason => pay(w, { amount: 200, partyId: co.st2, forPartyId: co.st1, paymentRef: 'V-108', label: 'Pour ST-1', controlReason: reason }), after: async r => (await cancel(r), HIS) });
await problem(9, 'The invoice of another subcontractor', 'block', { page: form(300, co.st2), about: /facture|bénéficiaire|tiers/i, act: reason => pay(w, { amount: 300, partyId: co.st2, factureId: w.invoice, noInvoiceReason: null, paymentRef: 'V-109', label: 'Situation 1', controlReason: reason }) });
await problem(10, 'A payment cancelled after the validation', 'reason', { page: `/tresorerie/operations/${w.forHim}`, who: gerant, about: /motif|raison|annul/i, act: reason => gerant.post(`/api/cash/movements/${w.forHim}/void`, { reason }), after: async r => { const a = (await account(w)).account; t.add('block', '10 bis', 'his account after the cancelled pump', `left ${a.left}`, Math.abs(Number(a.left) - r3(X.forHim - 2706)) < 0.0005 || r.status < 300); return HIS; } });
await problem(11, 'One person asks, approves and pays', 'block', { page: form(700), who: gerant, about: /même personne|vous-même|autre personne|seul/i, act: async reason => { const r = must(await pay(w, { amount: 700, paymentRef: 'V-110', label: 'Travaux', controlReason: reason ?? 'Essai : travaux du mois' }, gerant), 'asks'); const stop = await approveAll(r.id, 'CASH_MOVEMENT', gerant).then(() => '', e => e.message); const now = sql(`select status from cash_movement where id = '${r.id}'`); w.alone = now; return { status: now === 'POSTED' ? 200 : 409, code: now, says: now === 'POSTED' ? '' : stop || 'Une autre personne valide', json: { id: r.id, warnings: r.warnings } }; }, after: async r => (await cancel(r), '/tresorerie/bons') });

// ── The papers ─────────────────────────────────────────────────────────────────────────────
const st2 = co.contracts.st2;
if (!ONLY || ONLY.includes(15)) { sql(`insert into sub_contract_line (org_id, contract_id, position, code, designation, unit, quantity, unit_price, created_by) values ('${co.org}', '${st2}', 1, '1', 'Pose de regard', 'U', 20, 90, '${co.people.gerant.id}')`); w.line2 = must(await chefProjet.get(`/api/subcontracts/${st2}`)).lines[0].id; }
await problem(15, 'No signed contract', 'warning', { page: `/sous-traitants/${st2}`, who: chefProjet, about: /sign/i, said: () => sheet(st2, [{ contractLineId: w.line2, quantity: 2 }]),
  act: async reason => { const a = w.open2 ??= must(await chefProjet.post(`/api/subcontracts/${st2}/attachments`, { periodEnd: today(), lines: [{ contractLineId: w.line2, quantity: 2 }], note: null }), 'paper of ST-2').id; return chefProjet.post(`/api/subcontracts/attachments/${a}/validate?version=0`, reason ? { reason } : {}); } });
const later = { pipe: 10 };                                              // a second paper: 10 m more, accepted on the chantier
w.entries.pipe.push(await w.laid(108, 118)); const second = (await papered(w, later)).paper, ht2 = r3(10 * 58.3), vat2 = r3(ht2 * 0.19);
// All that is due to him: the first invoice covers a part of it, the work of the second paper has none yet.
const due = r3(Number((await account(w)).account.left));
await problem(17, 'Work of a paper, no invoice', 'warning', { page: form(due), about: /n'ont pas de facture/i, ...paying({ amount: due, paymentRef: 'V-111', label: 'Situation 2' }), after: async r => (await cancel(r), HIS) });
await problem(16, 'The invoice is not the paper', 'reason', { page: '/stock/factures', about: /situation|écart/i, act: async reason => {
  const ht = r3(ht2 + 150), vat = r3(ht * 0.19), made = w.second ? { id: w.second } : must(await finance.post('/api/factures', { projectId: co.siteA, supplierPartyId: co.st1, reference: 'F-ST1-08', invoiceDate: today(), dueDate: today(30), amountHt: ht, amountTva: vat, amountTtc: r3(ht + vat), notes: null, lines: [{ description: 'Situation 2', qty: 1, uom: 'F', unitPrice: ht, lineHt: ht }], sub: { situations: [second], other: false } }), 'invoice');
  const r = await finance.post(`/api/factures/${made.id}/validate`, reason ? { reason } : {}); w.second = w.shown = made.id; return { ...r, json: { warnings: r.json?.warnings } }; }, after: async () => `/stock/factures/${w.shown}` });
await problem(18, 'His insurance ended', 'warning', { page: form(101), about: /Papier fini|assurance/i, said: async () => { must(await gerant.post('/api/dated-papers', { id: id(), kind: 'INSURANCE', who: 'ST-1 Terrassement', endsOn: today(-4), remindDays: 30, version: 0 }), 'paper'); return ask({ amount: 101 }); }, act: reason => pay(w, { amount: 101, paymentRef: 'V-112', label: 'Situation 2', controlReason: reason }), after: async r => (await cancel(r), '/papiers') });

// ── After the signature ────────────────────────────────────────────────────────────────────
await problem(19, 'An entry corrected after the paper', 'warning', { page: HIS, who: chefProjet, about: /corrig|de moins|de trop|à reprendre|situation/i, act: async () => { const e = await w.say('Pose 108 à 114 m', { correctsId: w.entries.pipe[2], place: { lineId: w.line, step: 'Pose', fromPk: 108, toPk: 114, pictured: true } }); const r = await w.accept(e, 'pipe', 6); await chefProjet.go(HIS); const page = flat(await chefProjet.text()); return { ...r, json: { warnings: [...(r.json?.warnings ?? []), ...(await sheet(w.contract, [{ contractLineId: w.his.pipe, quantity: 1 }])).map(x => x.text), ...(page.match(/[^.]*(corrig|de trop|à reprendre)[^.]*\./gi) ?? [])] } }; } });
await problem(20, 'A contested line, paid before the answer', 'warning', { page: form(102), about: /contest/i, said: async () => { must(await chefProjet.form(`${c}/answer/no`, 'no', await (async () => { const line = (await account(w)).charges.find(x => x.decision === 'DEDUCT'); return { id: id(), kind: 'CHARGE', refId: line.id, reason: 'Le tuyau est arrivé en retard' }; })(), 'paper', [await w.drawn('Sa lettre', true)]), 'he contests'); return ask({ amount: 102 }); }, act: reason => pay(w, { amount: 102, paymentRef: 'V-113', label: 'Situation 2', controlReason: reason }), after: async r => (await cancel(r), HIS) });

// ── Things and fuel ────────────────────────────────────────────────────────────────────────
const give = (item, quantity, note) => magasin.form('/api/stock/exits', 'exit', { id: id(), kind: 'WORK', locationId: w.depot, projectId: co.siteA, day: today(), lines: [{ itemId: item, quantity }], articleId: w.article.pipe, wholeSite: false, partyId: co.st1, receiver: null, note }, 'files', []);
await problem(21, 'More pipe received than laid', 'warning', { page: form(103), about: /matériel|reçu plus|expliqu/i, said: async () => { must(await give(co.tube, 50, 'Bon de sortie 15'), 'exit'); return ask({ amount: 103 }); }, act: reason => pay(w, { amount: 103, paymentRef: 'V-114', label: 'Situation 2', controlReason: reason }), after: async r => (await cancel(r), HIS) });
await problem(22, 'Material without a price', 'warning', { page: HIS, who: chefProjet, about: /prix/i, act: async () => { sql(`insert into stock_move (org_id, move_type, qty, uom, item_id, to_location_id, project_id, created_by) values ('${co.org}', 'IN', 5, 'U', '${co.valve}', '${w.depot}', '${co.siteA}', '${co.people.gerant.id}')`); must(await give(co.valve, 2, 'Bon de sortie 16'), 'exit'); const one = must(await chefProjet.get(`${c}/candidates`)).find(x => JSON.stringify(x).includes('Vanne')); if (!one) return { status: 200, json: { warnings: [] } }; const r = await chefProjet.post(`${c}/charges`, { source: one.source, refId: one.refId, unitPrice: null, note: null }); if (r.status >= 300) return r; const mine = (await account(w)).charges.find(x => !x.unitPrice && JSON.stringify(x).includes('Vanne')); return gerant.put(`/api/subcontracts/charges/${mine.id}`, { decision: 'DEDUCT', unitPrice: null, note: null, version: mine.version }); } });
await problem(23, 'A delivery signed by him alone', 'reason', { page: '/stock/factures', about: /confirm|signé/i, act: async reason => {
  w.truck ??= must(await w.boots.form('/api/receptions', 'delivery', { id: id(), projectId: co.siteA, bcId: w.order, partyId: co.st1, day: today(), reference: 'BL-72', signer: 'SUB', signerPartyId: co.st1, lines: [{ bcLineId: must(await gerant.get(`/api/purchase-orders/${w.order}`)).lines[0].id, itemId: co.tube, onPaper: 10, counted: 10, refused: 0, reason: null }] }, 'paper', [await w.drawn('BL-72', true)]), 'delivery').id;
  const inv = must(await finance.post('/api/factures', { projectId: co.siteA, supplierPartyId: co.supplier, reference: `FA-72${reason ? 'b' : ''}`, invoiceDate: today(), dueDate: today(30), bcId: w.order, amountHt: 269, amountTva: 51.11, amountTtc: 320.11, notes: null, lines: [{ description: 'Tube DN 200', itemId: co.tube, qty: 10, uom: 'ML', unitPrice: 26.9, lineHt: 269, receptionId: w.truck }] }), 'invoice');
  w.shown = inv.id; const r = await finance.post(`/api/factures/${inv.id}/validate`, reason ? { reason } : {}); return { ...r, json: { warnings: r.json?.warnings } }; }, after: async () => `/stock/factures/${w.shown}` });
await problem(24, 'Fuel never written on a sheet, a machine lent without a name', 'warning', { page: '/clotures', who: gerant, after: async () => `/clotures/${today().slice(0, 7)}`, about: /gasoil|litres|prêt/i, act: async () => { must(await magasin.form('/api/stock/exits', 'exit', { id: id(), kind: 'WORK', locationId: w.depot, projectId: co.siteA, day: today(), lines: [{ itemId: w.fuel, quantity: 150 }], articleId: w.article.trench, wholeSite: false, partyId: null, receiver: 'Chauffeur', note: 'Bidon' }, 'files', []), 'fuel'); const r = must(await gerant.get(`/api/periods/review?month=${today().slice(0, 7)}`)); return { status: 200, json: { warnings: r.warnings.map(x => x.text ?? x.message ?? JSON.stringify(x)) } }; } });

// ── Quantities, last: these papers stay on his account ──────────────────────────────────────
const paper = quantities => async reason => {
  const lines = Object.entries(quantities).map(([k, quantity]) => ({ contractLineId: w.his[k], quantity })), made = w.open ??= must(await chefProjet.post(`${c}/attachments`, { periodEnd: today(), lines, note: null }), 'draft').id;
  const r = await chefProjet.post(`/api/subcontracts/attachments/${made}/validate?version=0`, reason ? { reason } : {});
  if (r.status < 300) w.open = null;
  return r;
};
await problem(13, 'Quantity above the site (15 %)', 'reason', { page: HIS, who: chefProjet, about: /chantier/i, said: () => sheet(w.contract, [{ contractLineId: w.his.pipe, quantity: 18 }]), act: paper({ pipe: 18 }) });
if (!ONLY || ONLY.includes(14)) must(await w.accept(await w.say('9 regards', { articleId: w.article.manhole, quantity: 9, uom: 'U' }), 'manhole', 9), '11 manholes accepted for 10 in the contract');
await problem(14, 'Quantity above the contract (10 %)', 'reason', { page: HIS, who: chefProjet, about: /dépasse le contrat|au contrat/i, said: () => sheet(w.contract, [{ contractLineId: w.his.manhole, quantity: 9 }]), act: paper({ manhole: 9 }) });

writeFileSync(join(OUT, '429-rows.json'), JSON.stringify(rows.sort((a, b) => a.no - b.no), null, 1));
const bad = t.end(finance, gerant, chefProjet, conducteur, magasin);
await done();
process.exit(bad ? 1 : 0);
