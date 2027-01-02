/**
 * T459 (ROAD-16 step 19): a wrong amount found after 1 day, after the month is closed, and after the payment. For a ticket, an invoice, an
 * attachement and a payment: one normal person corrects it alone on the pages, the clicks are counted, and the old version is opened again.
 */
import { Person, Table, approveAll, company, done, id, must, open, sql, today } from './lib.mjs';
import { fr, same } from './days.mjs';

await open();
const big = { width: 1440, height: 900 }, t = new Table('459 found late'), yesterday = today(-1), old = `${today(-31).slice(0, 7)}-20`, month = old.slice(0, 7);
const only = process.env.ONLY ? process.env.ONLY.split(',') : null, play = w => !only || only.includes(w);
const pdf = Buffer.from('%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF');

/** One person on the pages; each press and each field is counted. */
const hand = p => { const c = { clicks: 0, typed: 0 }; return { c, p,
  press: async (name, near = p.page) => { await near.getByRole('button', { name }).or(near.getByRole('link', { name })).first().click({ timeout: 8000 }); c.clicks++; await p.quiet(); },
  type: async (at, v) => { const l = typeof at === 'string' ? p.page.locator(at) : at; await l.fill(v, { timeout: 8000 }); await l.blur(); c.typed++; await p.page.waitForTimeout(400); } }; };
const SEND = /^Envoyer|^Enregistrer|^Demander/;
const say = (what, h, right, more = '') => t.add('good', h.p.who.name, what, `${h.c.clicks} clicks, ${h.c.typed} fields. ${more}`, right);
const tryIt = async (what, f) => { try { await f(); } catch (e) { t.add('good', '?', what, `STOP: ${e.message.slice(0, 260)}`, false); } };

const co = company('SOC-L Travaux'), P = co.people;
const [gerant, finance, chefProjet] = await Promise.all([P.gerant, P.finance, P.chefProjet].map(p => Person.signIn(p, big)));
const box = sql(`insert into cash_pot (org_id, type, project_id, name, holder_id) values ('${co.org}', 'PROJECT', '${co.siteA}', 'Caisse PRJ-A', '${P.chefChantier.id}') returning id`).split('\n')[0];
sql(`insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by) values ('${co.org}', 'IN', 3000, 'TND', '${today(-50)}', '${box}', 'POSTED', '${P.gerant.id}')`);

const bill = async (reference, ttc, day) => {
  const f = must(await finance.post('/api/factures', { projectId: co.siteA, supplierPartyId: co.supplier, bcId: null, reference, invoiceDate: day, dueDate: null, amountHt: ttc, amountTva: 0, amountTtc: ttc, notes: null, lines: [{ description: 'Selon facture', qty: 1, uom: 'forfait', unitPrice: ttc }] }), 'bill').id;
  must(await finance.post(`/api/factures/${f}/validate`, { reason: 'Papier vu' }), 'validate the bill'); return f;
};
const ask = async (factureId, amount, day, paymentRef, more = {}) => must(await finance.post('/api/cash/operations', { key: id(), kind: 'OUT', send: true, date: day, fromPotId: co.bank, projectId: co.siteA, partyId: co.supplier, factureId, paymentMode: 'VIREMENT', paymentRef, amount, label: `Règlement ${paymentRef}`, ...more }), 'payment').id;
const pay = async (...a) => { const m = await ask(...a); await approveAll(m, 'CASH_MOVEMENT', chefProjet, gerant, finance); return m; };
sql(`update sub_contract set project_id = '${co.siteA}' where id = '${co.contracts.st3}'`);
for (const c of ['st2', 'st3']) sql(`insert into sub_contract_line (org_id, contract_id, position, code, designation, unit, quantity, unit_price, created_by) values ('${co.org}', '${co.contracts[c]}', 1, '101', 'Pose de conduite DN 200', 'ML', 100, 120, '${P.gerant.id}')`);
const work = async (st, quantity, day) => {
  const line = sql(`select id from sub_contract_line where contract_id = '${co.contracts[st]}'`), a = must(await gerant.post(`/api/subcontracts/${co.contracts[st]}/attachments`, { periodEnd: day, note: null, lines: [{ contractLineId: line, quantity }] }), 'attachement');
  must(await gerant.post(`/api/subcontracts/attachments/${a.id}/validate?version=0`, { reason: 'Vu' }), 'validate the work'); return a.id;
};
const ticket = async (amount, label, day, count) => {
  const b = must(await finance.post('/api/cash/batches', { kind: 'BOX', potId: box }), 'relevé').id;
  must(await finance.post(`/api/cash/batches/${b}/lines`, { date: day, label, partyName: 'Quincaillerie', nature: 'MATERIEL', amount }), 'ticket');
  if (count) { const shot = await finance.page.screenshot({ type: 'jpeg', quality: 40 }); must(await finance.form(`/api/cash/batches/${b}/files`, 'nothing', {}, 'files', [{ name: 'ticket.jpg', mimeType: 'image/jpeg', buffer: shot }]), 'photo'); must(await gerant.post(`/api/cash/batches/${b}/validate`, { refill: true, fromPotId: co.bank }), 'validate the relevé'); }
  return { batch: b, movement: sql(`select id from cash_movement where org_id = '${co.org}' and label like '${label}%' and movement_type = 'OUT' order by created_at desc limit 1`) };
};
const paid = f => Number(sql(`select coalesce(sum(a.amount), 0) from payment_allocation a where a.facture_id = '${f}'`));
const close = async () => must(await gerant.post('/api/periods/close', { month, projectId: null, forceReason: 'Essai' }), 'close the month');

// ── what was entered before, wrong ──────────────────────────────────────────────────────────────────────────
const B = {};
if (play('invoice')) { B.a = await bill('FA-A', 1200, yesterday); B.b = await bill('FA-B', 1200, old); B.c = await bill('FA-C', 1200, yesterday); B.cp = await pay(B.c, 1200, yesterday, 'V-C'); }
if (play('payment')) { B.p = await bill('FA-P', 5000, old); B.pa = await ask(B.p, 480, yesterday, 'V-1'); B.pb = await pay(B.p, 480, old, 'V-2'); B.pc = await pay(B.p, 480, yesterday, 'V-3'); }
if (play('ticket')) { B.tb = await ticket(48, 'Ciment du mois clos', old, true); B.tc = await ticket(48, 'Ciment payé', yesterday, true); B.ta = await ticket(48, 'Ciment hier', yesterday, false); }
if (play('work')) { B.wa = await work('st2', 10, yesterday); B.wb = await work('st1', 10, old); B.wc = await work('st3', 10, yesterday); await pay(null, 500, yesterday, 'V-ST', { partyId: co.st3, noInvoiceReason: 'Acompte sur attachement' }); }
await close();

const replace = async (what, f, ref, more) => tryIt(what, async () => {
  const h = hand(finance), p = finance.page;
  await finance.go(`/stock/factures/${f}`); await finance.shot(`459-facture-${ref}-1`, [1440]);
  await h.press('Corriger'); await p.locator('#f-why').waitFor();
  await h.type('#f-why', 'Montant mal recopié'); await h.type('#f-ht', '1020');
  await finance.shot(`459-facture-${ref}-2`, [1440, 390]);
  await h.press('Remplacer la facture'); await p.waitForTimeout(600); await finance.shot(`459-facture-${ref}-3`, [1440, 390]);
  const next = sql(`select id from facture where corrects_id = '${f}'`), now = Number(sql(`select amount_ttc from facture where id = '${next}'`));
  await finance.go(`/stock/factures/${f}`); const before = await finance.text(); await finance.shot(`459-facture-${ref}-4`, [1440]);
  say(what, h, same(now, 1020) && before.includes(fr(1200)) && /Remplacée|remplacée/.test(before) && await more(next), `1 200,000 becomes ${fr(now)}; the old one is still read`);
});
if (play('invoice')) {
  await replace('invoice, after 1 day', B.a, 'A', async () => true);
  await replace('invoice, after the month is closed', B.b, 'B', async () => true);
  await replace('invoice, after the payment', B.c, 'C', async next => same(paid(next), 1020) && same(paid(B.c), 0));
}

const again = async (what, m, ref, amount, who = gerant) => tryIt(what, async () => {
  const h = hand(who), p = who.page;
  await who.go(`/tresorerie/operations/${m}`); await who.shot(`459-paiement-${ref}-1`, [1440]);
  await h.press('Corriger'); await h.type('#rev-reason', 'Le papier dit autre chose'); await who.shot(`459-paiement-${ref}-2`, [1440, 390]);
  await h.press('Continuer'); await p.getByText('Refaire le paiement').waitFor({ timeout: 8000 }); await p.waitForTimeout(900);
  await h.type(p.locator('#op-amount, #amount, input[id*=amount]').first(), amount); await who.shot(`459-paiement-${ref}-3`, [1440, 390]);
  await h.press(SEND); await p.waitForTimeout(900); await who.shot(`459-paiement-${ref}-4`, [1440, 390]);
  const next = sql(`select m.id from cash_movement m left join payment_voucher v on v.movement_id = m.id where m.redoes_id = '${m}' or v.replaces_id = (select id from payment_voucher where movement_id = '${m}')`);
  const now = next ? Number(sql(`select amount from cash_movement where id = '${next}'`)) : null;
  await who.go(`/tresorerie/operations/${m}`); const before = await who.text();
  say(what, h, same(now, Number(amount.replace(',', '.'))) && before.includes(fr(48).length && m === B.tb?.movement || m === B.tc?.movement ? fr(48) : fr(480)), `${now === null ? 'nothing new' : fr(now)}; the old one is still read`);
});
if (play('payment')) {
  await tryIt('payment, after 1 day, not approved yet', async () => {
    const h = hand(finance), p = finance.page; await finance.go(`/tresorerie/operations/${B.pa}`); await finance.shot('459-paiement-A-1', [1440]);
    await h.press('Reprendre ma demande'); await h.press(/^Reprendre$/); await p.waitForTimeout(700); await h.press('Compléter et envoyer'); await p.waitForTimeout(900); await finance.shot('459-paiement-A-2', [1440, 390]); console.log(p.url());
    await h.type(p.locator('#op-amount, #amount, input[id*=amount]').first(), '840'); await h.press(SEND); await p.waitForTimeout(900); await finance.shot('459-paiement-A-3', [1440]);
    const now = sql(`select coalesce(string_agg(amount::text || ' ' || status, ', ' order by created_at), '') from cash_movement where label = 'Règlement V-1' and org_id = '${co.org}'`);
    say('payment, after 1 day, not approved yet', h, now.includes('840'), now);
  });
  await again('payment, after the month is closed', B.pb, 'B', '840');
  await again('payment, after it was paid', B.pc, 'C', '840');
}
if (play('ticket')) {
  await tryIt('ticket, after 1 day, in the relevé', async () => {
    const h = hand(finance), p = finance.page; await finance.go(`/tresorerie/releves/${B.ta.batch}`); await finance.shot('459-ticket-A-1', [1440]);
    await p.getByTitle('Supprimer ce ticket').click(); h.c.clicks++; await finance.quiet();
    await h.press('Ajouter un ticket'); await h.type('#bl-amount', '84'); await h.type('#bl-label', 'Ciment hier'); await h.press('Ajouter et fermer'); await p.waitForTimeout(700);
    await finance.shot('459-ticket-A-2', [1440]);
    await p.getByText('Qui a changé quoi').click().catch(() => {}); await p.waitForTimeout(900); const said = await finance.text(); await finance.shot('459-ticket-A-3', [1440]);
    say('ticket, after 1 day, in the relevé', h, said.includes(fr(84)), said.includes(fr(48)) ? 'the history still says 48,000' : 'the old amount is not read any more');
  });
  await again('ticket, after the month is closed', B.tb.movement, 'TB', '84');
  await again('ticket, after its relevé was paid', B.tc.movement, 'TC', '84');
}

const right = async (what, st, a, ref, total, before) => tryIt(what, async () => {
  const h = hand(chefProjet), p = chefProjet.page;
  await chefProjet.go(`/dossier/attachement/${a}`); await chefProjet.shot(`459-attachement-${ref}-1`, [1440]);
  await h.press('Corriger une quantité'); await p.waitForTimeout(900);
  await h.type(p.locator('input.num').first(), total); await p.waitForTimeout(500); await chefProjet.shot(`459-attachement-${ref}-2`, [1440, 390]);
  await h.press(/^Enregistrer/); await p.waitForTimeout(700); await chefProjet.shot(`459-attachement-${ref}-3`, [1440]);
  const sum = Number(sql(`select coalesce(sum(l.quantity), 0) from sub_attachment_line l join sub_attachment x on x.id = l.attachment_id where x.contract_id = '${co.contracts[st]}'`));
  say(what, h, same(sum, Number(total.replace(',', '.'))) && same(Number(sql(`select sum(quantity) from sub_attachment_line where attachment_id = '${a}'`)), before), `total now ${sum}; the old paper still says ${before}`);
});
if (play('work')) {
  await right('attachement, after 1 day', 'st2', B.wa, 'A', '12,5', 10);
  await right('attachement, after the month is closed', 'st1', B.wb, 'B', '8', 10);
  await right('attachement, after the payment', 'st3', B.wc, 'C', '8', 10);
}
const bad = t.end(gerant, finance, chefProjet);
await done();
process.exit(bad ? 1 : 0);
