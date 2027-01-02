/**
 * T437 (ROAD-15 step 17): the ten tasks that each office role does the most, done for real from « Accueil », counted: presses, pages opened, words typed. What HYDRA already knows must not be typed again.
 *   node e2e/stories/437-ten-tasks.mjs        ROLE=finance,achat plays some roles; ONLY=3,7 some lines; SHOTS=no. The table goes in OUT/437-counts.json. It ends with 1 when a task cannot be done, or costs more than its budget.
 * Invented people and amounts only.
 */
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { OUT, Person, Table, done } from './lib.mjs';
import { approveAll, id, invoiced, must, pay, print, settled, sql, today, world } from './finance-world.mjs';

const t = new Table('437-dix-taches'), ONLY = process.env.ONLY?.split(',').map(Number), ROLES = process.env.ROLE?.split(','), SHOTS = process.env.SHOTS !== 'no', counts = [];
const w = await world('SOC-T Travaux'), { co } = w; await settled(w);

// ── A normal morning ──────────────────────────────────────────────────────────────────────
w.box = must(await w.gerant.post(`/api/cash/pots/ensure-project/${co.siteA}`, {}), 'the box of the site').id;
const metres = (from, to) => w.say(`Pose ${from} à ${to} m`, { articleId: w.article.pipe, quantity: to - from, uom: 'ML', place: { lineId: w.line, step: 'Pose', fromPk: from, toPk: to, pictured: true } });
const first = await metres(108, 114); { const p = await Person.signIn(co.people.chefProjet, { width: 1440, height: 900 }); await p.go(`/morceau/${first}`); await p.page.getByRole('radio', { name: /ST-1/ }).click(); await p.quiet(); await p.page.getByRole('button', { name: /^Accepter/ }).first().click(); await p.see('Morceau accepté'); }
for (const [a, b] of [[114, 120], [120, 132], [132, 140]]) await metres(a, b);
must(await w.gerant.post('/api/cash/operations', { key: id(), kind: 'TRANSFER', send: true, date: today(), amount: 500, fromPotId: co.bank, toPotId: w.box }), 'money in the box');
const ticket = async (amount, who) => { const e = { id: id(), projectId: co.siteA, kind: 'CASH', capturedAt: new Date().toISOString(), files: 1, amount, partyName: who, note: 'Vis et joints' }; must(await w.chief.send(e), 'ticket'); const p = await w.drawn(`Ticket ${who}\n${amount} TND`, true); must(await w.chief.file(e.id, p, id(), print(p.buffer), 'PHOTO'), 'photo'); };
await ticket(9.5, 'Quincaillerie');
{ // yesterday's ticket was decided, and one expense of this supplier has its lot: HYDRA may propose them
  const e = sql(`select id from site_entry where org_id = '${co.org}' and kind = 'CASH'`);
  must(await w.finance.post(`/api/field-entries/${e}/accept`, { cash: { potId: w.box, amount: 9.5, date: today(), partyId: null, nature: 'MATERIEL', differenceReason: null } }), 'first ticket');
}
await ticket(18.5, 'Quincaillerie');
for (const n of [1, 2]) await w.say(`${n} regard`, { articleId: w.article.manhole, quantity: n, uom: 'U' });
for (const n of [1, 2, 3, 4]) { const o = must(await w.achat.post('/api/purchase-orders', { projectId: co.siteA, supplierPartyId: co.supplier, reference: `BC-T${n}`, orderedAt: today(-20 - n), expectedAt: today(), lines: [{ itemId: co.tube, qtyOrdered: 100 + n, uom: 'ML', unitPrice: 26.900 }] }), 'order').id; if (n === 1) w.o = o; must(await w.gerant.post(`/api/purchase-orders/${o}/confirm`, { reason: 'Essai' }), 'confirm'); await approveAll(o, 'PURCHASE_ORDER', w.finance, w.chefProjet, w.gerant); }
must(await pay(w, { amount: 320, partyId: co.supplier, paymentRef: 'V-300', label: 'Coudes' }), 'a payment that waits');
must(await w.finance.post('/api/factures', { projectId: co.siteA, supplierPartyId: co.supplier, reference: 'FA-90', invoiceDate: today(), dueDate: today(5), amountHt: 200, amountTva: 38, amountTtc: 238, notes: null, lines: [{ description: 'Coudes DN 200', qty: 10, uom: 'U', unitPrice: 20, lineHt: 200 }] }).then(async r => { const f = must(r, 'invoice').id; return w.finance.post(`/api/factures/${f}/validate`, { reason: 'Conforme' }); }), 'valid');
must(await w.finance.post('/api/factures', { projectId: co.siteA, supplierPartyId: co.supplier, reference: 'FA-91', invoiceDate: today(), dueDate: today(20), amountHt: 100, amountTva: 19, amountTtc: 119, notes: null, lines: [{ description: 'Joints', qty: 10, uom: 'U', unitPrice: 10, lineHt: 100 }] }), 'draft invoice');
{ const lot = must(await w.finance.get(`/api/costs/options/${co.siteA}`), 'lots').lots[0].name, f = sql(`select id from facture where org_id = '${co.org}' and reference = 'FA-90'`);
  must(await w.finance.put(`/api/costs/key/FACTURE/${f}`, { shares: [{ projectId: co.siteA, place: 'LOT', lot, articleKey: null, nature: 'MATERIEL', percent: 100 }] }), 'lot'); }
const needed = id(), need = await w.conducteur.form('/api/site-requests', 'request', { id: needed, projectId: co.siteA, kind: 'MATERIAL', what: 'Coude DN 200', quantity: 6, unit: 'U', neededOn: today(3) }, 'files'); must(need, 'need'); await approveAll(needed, 'SITE_REQUEST', await Person.signIn(co.people.chefChantier), w.conducteur, w.chefProjet, w.gerant);
const picture = await w.drawn('Facture FA-95\nFournisseur Alpha\n357,000 TTC', true);

/**
 * A step: [what, name, value]. link, button, text: one press. type: the words are counted. pick: a list where one types a few letters, then presses. choose: a native list, one press. file: one press. see: reads, costs nothing.
 */
const first1 = l => l.filter({ visible: true }).first();
async function step(p, [what, name, value], n) {
  const page = p.page, open = await page.locator('dialog[open]').count() ? page.locator('dialog[open]').last() : page, role = r => first1(open.getByRole(r, { name })), field = () => first1(typeof name === 'string' && /^[#.[]/.test(name) ? open.locator(name) : open.getByLabel(name).or(open.getByPlaceholder(name))), T = { timeout: 3500 };
  switch (what) {
    case 'link': n.clicks++; await role('link').click(T); break;
    case 'button': n.clicks++; await role('button').click(T); break;
    case 'text': n.clicks++; await first1(open.getByText(name)).click(T); break;
    case 'press': n.clicks++; await first1(page.locator(name)).click(T); break;
    case 'type': n.words += String(value).trim().split(/\s+/).length; await field().fill(String(value), T); break;
    case 'pick': n.words++; n.clicks++; await field().click(T); await page.keyboard.type(String(value), { delay: 15 }); await first1(page.getByRole('option').filter({ hasText: value })).click(T); break;
    case 'choose': n.clicks++; await first1((typeof name === 'string' && /^[#.[]/.test(name) ? page.locator(name) : page.getByLabel(name)).and(page.locator('select'))).selectOption(typeof value === 'number' ? { index: value } : { label: value }, T); break;
    case 'file': n.clicks++; await page.locator(name ?? 'input[type=file]').first().setInputFiles(picture, T); break;
    case 'wait': await page.waitForTimeout(1500); return;
    case 'see': await first1(page.getByText(name)).waitFor({ timeout: 5000 }); return;
    default: throw new Error(what);
  }
  await p.quiet();
}
/** budget: the most presses this task may cost. */
const TASKS = {
  gerant: [
    ['Approve a payment', 2, ['button', /^(Approuver|Valider|Envoyer)/], ['see', /Décision enregistrée|approuvé|validé|payé|Envoyé/i]],
    ['How much is in the bank', 0, ['see', 'Banques']],
    ['Read the day of the sites', 1, ['link', 'Lire la journée'], ['see', 'Copier pour WhatsApp']],
    ['Where does the money go', 1, ['press', 'main a:has-text("Argent")'], ['see', /Ce mois|Dépensé|Sorti/i]],
    ['Who blocks what', 1, ['link', 'Qui bloque quoi'], ['see', /Qui bloque/]],
    ['The account of a subcontractor', 3, ['link', /^Achats/], ['link', 'Sous-traitants'], ['text', /ST-1/], ['see', 'Reste à payer']],
    ['What we owe', 1, ['link', /À payer, en tout/], ['see', /Rien à payer|Fournisseur Alpha|ST-1/]],
    ['Accept the work of the day', 5, ['link', /À faire/], ['text', /2 U — 2/], ['press', '.p-select:has-text("Choisir qui")'], ['press', '[role=option]:has-text("Notre équipe")'], ['button', /^Accepter/], ['see', /accept/i]],
    ['The papers of the month of the subcontractors', 3, ['link', /^Achats/], ['link', 'Sous-traitants'], ['link', 'Papiers du mois'], ['see', /Papiers du mois/]],
    ['How far is a site', 2, ['link', /^Chantiers/], ['link', 'Avancement'], ['see', /m sur 300 m/]],
  ],
  finance: [
    ['Pay an invoice', 4, ['link', /À payer, en tout/], ['text', 'FA-90'], ['button', /^Envoyer/], ['see', /envoyé|Opération OP/i]],
    ['Pay a subcontractor without an invoice', 6, ['link', /^Payer/], ['pick', 'Payer à', 'ST-1'], ['pick', /^Chantier/, 'PRJ-A'], ['type', /Montant/, '150'], ['type', 'Désignation', 'Acompte'], ['button', /Envoyer/], ['see', /envoyé|Opération OP/i]],
    ['Check a ticket of the site', 4, ['link', /Saisie de terrain à vérifier/], ['button', /^(Accepter|Créer)/], ['see', /accepté/i]],
    ['Enter an invoice with its photo', 8, ['link', 'Nouvelle facture'], ['pick', 'Fournisseur', 'Alpha'], ['pick', 'Chantier', 'PRJ-A'], ['type', '#f-ref', 'FA-95'], ['file', '#f-file'], ['type', 'Total HT', '300'], ['button', '19 %'], ['button', 'Enregistrer la facture'], ['see', 'FA-95']],
    ['Complete a bon de paiement', 3, ['link', /Bons? de paiement à compléter/], ['press', 'tbody tr:has-text("Location")'], ['see', /Il manque/]],
    ['Receive money of the client', 6, ['link', 'Encaisser'], ['pick', 'Reçu de', 'Fournisseur'], ['type', /Montant/, '500'], ['pick', 'Reçu sur', 'Compte'], ['type', 'Désignation', 'Avoir'], ['button', /^Encaisser/], ['see', /Opération OP|enregistré/i]],
    ['The lines of an account', 2, ['link', /^Banques/], ['link', /Compte principal/], ['see', /Situation 1/]],
    ['Explain the bank', 1, ['link', 'Banque à expliquer'], ['see', /relevé/i]],
    ['Send money to the box of a site', 6, ['link', /^Opération/], ['press', 'label:has-text("Transférer")'], ['type', 'Montant', '200'], ['pick', /^De/, 'Compte'], ['pick', /^Vers/, 'PRJ-A'], ['button', /^Transférer/], ['see', /Opération enregistrée/]],
    ['Put a lot on an expense', 4, ['link', /Dépenses à classer par lot/], ['press', 'tbody tr'], ['button', 'Reprendre et enregistrer'], ['see', /imputée|Imput/i]],
  ],
  chefProjet: [
    ['Accept the work of the day, several together', 4, ['link', /^Chantiers/], ['link', 'Avancement'], ['link', 'À vérifier'], ['see', /morceaux simples/], ['wait'], ['button', /^Accepter les/], ['see', /morceaux acceptés/]],
    ['Prepare the paper of the month of a subcontractor', 6, ['link', /^Achats/], ['link', 'Sous-traitants'], ['text', /ST-1/], ['button', 'Nouvel attachement'], ['button', 'Prendre les quantités du chantier'], ['button', 'Enregistrer le brouillon'], ['see', 'Reprendre le brouillon']],
    ['Read the account of a subcontractor', 3, ['link', /^Achats/], ['link', 'Sous-traitants'], ['text', /ST-1/], ['see', /Reste à payer|Reste/]],
    ['Order material', 8, ['link', 'Nouvelle commande'], ['pick', 'Chantier', 'PRJ-A'], ['pick', 'Fournisseur', 'Alpha'], ['pick', /Article/, 'Tube'], ['type', '#o-qty-0', '20'], ['type', /Prix/, '30'], ['button', 'Enregistrer le brouillon'], ['see', /Brouillon|BC-/]],
    ['Read the day of the sites', 2, ['link', /^Chantiers/], ['link', 'Ce soir'], ['see', 'Copier pour WhatsApp']],
    ['How far is the site', 2, ['link', /^Chantiers/], ['link', 'Avancement'], ['see', /m sur 300 m/]],
    ['Receive a delivery', 3, ['link', /Livraison/], ['link', /BC-\d+-0002/], ['type', /^Compté/, '100'], ['button', 'Recevoir'], ['see', /BR-|réceptionné/i]],
    ['Complete a bon de paiement', 3, ['button', /Voir tout/], ['link', /Bons? de paiement à compléter/], ['press', 'tbody tr:has-text("Location")'], ['see', /Il manque/]],
    ['The bills of the client', 1, ['link', 'Marchés et décomptes'], ['see', /marché/i]],
    ['Answer what the site needs', 3, ['link', /^Chantiers/], ['press', 'main details > summary:has-text("Plus")'], ['link', /Demandes|Besoins/], ['see', 'Coude DN 200']],
  ],
  conducteur: [
    ['The sheet of the day', 4, ['link', 'Fiche du jour'], ['see', /Engin|Métier/], ['press', 'app-day-fuel button >> nth=0'], ['button', /^Enregistrer/], ['see', /enregistrée/i]],
    ['How far the team is', 4, ['link', /Jusqu'où/], ['choose', /Jusqu'au point/, 'R4'], ['file', undefined], ['button', /^Enregistrer/], ['see', /environ 166 m/]],
    ['I need…', 5, ['link', /J'ai besoin/], ['press', '[role=radio]:has-text("Matériel")'], ['type', /Quel matériel/, 'Colle'], ['text', /Écrire : /], ['type', /^Combien/, '4'], ['type', 'Unité', 'U'], ['button', 'Envoyer la demande'], ['see', /envoyée/i]],
    ['A problem', 3, ['link', 'Signaler un problème'], ['button', 'Rocher'], ['button', 'Enregistrer'], ['see', 'Marquer résolu']],
    ['The site stops: rain', 4, ['link', 'Arrêt de chantier'], ['choose', 'Cause', 'Pluie'], ['button', /Déclarer l'arrêt/], ['see', 'Pluie']],
    ['Check the work that was sent', 5, ['link', /Saisies? de terrain à vérifier/], ['text', /1 U — 2/], ['press', '.p-select:has-text("Choisir qui")'], ['press', '[role=option]:has-text("Notre équipe")'], ['button', /^Accepter/], ['see', /accept/i]],
    ['Receive a delivery', 3, ['link', /Livraison/], ['link', /BC-\d+-0003/], ['type', /^Compté/, '100'], ['button', 'Recevoir'], ['see', /BR-|réceptionné/i]],
    ['A ticket paid in cash', 5, ['link', 'Bon de caisse'], ['file', undefined], ['see', /Montant/], ['type', /Montant/, '12'], ['button', 'Enregistrer la saisie'], ['see', /Quincaillerie|12,000/]],
    ['A machine is down', 3, ['link', 'Engin en panne'], ['pick', /Engin/, 'Pelle'], ['type', /ne va pas/, 'Fuite huile'], ['button', 'Dire en panne'], ['see', /noté|en panne/i]],
    ['Read the day', 1, ['link', 'Lire la journée'], ['see', 'Copier pour WhatsApp']],
  ],
  magasin: [
    ['Receive a truck', 3, ['link', /Livraison/], ['choose', 'Commande', 1], ['type', /^Compté/, '100'], ['button', 'Recevoir'], ['see', /BR-|réceptionné/i]],
    ['Give material to our team', 6, ['link', 'Sortir du matériel'], ['pick', /Chercher un matériel/, 'Tube'], ['type', /^Quantité, /, '5'], ['choose', 'Article du bordereau', 'Tout le chantier'], ['type', 'Pris par', 'Salah'], ['button', 'Enregistrer la sortie'], ['see', /enregistrée/i]],
    ['Give material to a subcontractor', 7, ['link', 'Sortir du matériel'], ['pick', /Chercher un matériel/, 'Tube'], ['type', /^Quantité, /, '6'], ['choose', 'Article du bordereau', 1], ['choose', 'Remis à', 'ST-1 Terrassement'], ['button', 'Enregistrer la sortie'], ['see', /enregistrée/i]],
    ['Something is broken', 6, ['link', 'Sortir du matériel'], ['button', 'Perte ou casse'], ['pick', /Chercher un matériel/, 'Tube'], ['type', /^Quantité, /, '2'], ['choose', 'Cause', 1], ['file', undefined], ['button', 'Déclarer la perte'], ['see', /Perte/]],
    ['A subcontractor gives back', 5, ['link', 'Matériel rendu'], ['text', /ST-1/], ['button', 'Reprendre'], ['type', /^Quantité|Combien/, '3'], ['button', 'Enregistrer le retour'], ['see', /Rendu : 3/]],
    ['Open a move from one store to another', 3, ['link', /^Stock/], ['link', "Vue d'ensemble"], ['link', /^Transfert/], ['see', /Emplacement destination/]],
    ['How much is left', 2, ['link', /^Stock/], ['link', 'En stock'], ['see', 'Tube DN 200']],
    ['I need…', 4, ['link', /J'ai besoin/], ['press', '[role=radio]:has-text("Matériel")'], ['type', /Quel matériel/, 'Colle'], ['text', /Écrire : /], ['type', /^Combien/, '4'], ['type', 'Unité', 'U'], ['button', 'Envoyer la demande'], ['see', /envoyée/i]],
    ['What a subcontractor holds', 4, ['link', /^Stock/], ['press', 'main details > summary:has-text("Plus")'], ['link', 'Chez qui'], ['see', /ST-1/]],
    ['What moved', 3, ['link', /^Stock/], ['press', 'main details > summary:has-text("Plus")'], ['link', 'Mouvements'], ['see', 'Tube DN 200']],
  ],
  achat: [
    ['Order from a need of the site', 7, ['link', /^Chantiers/], ['press', 'main details > summary:has-text("Plus")'], ['link', /Demandes|Besoins/], ['text', 'Coude DN 200'], ['pick', /Choisir/, 'Tube'], ['button', 'Préparer la commande'], ['see', /BC-|Commande/]],
    ['Order', 8, ['link', 'Nouvelle commande'], ['pick', 'Chantier', 'PRJ-A'], ['pick', 'Fournisseur', 'Alpha'], ['pick', /Article/, 'Tube'], ['type', '#o-qty-0', '20'], ['type', /Prix/, '30'], ['button', 'Enregistrer le brouillon'], ['see', /Brouillon|BC-/]],
    ['Orders not delivered', 1, ['link', /^Achats/], ['see', 'BC-']],
    ['Enter an invoice with its photo', 8, ['link', 'Nouvelle facture'], ['pick', 'Fournisseur', 'Alpha'], ['pick', 'Chantier', 'PRJ-A'], ['type', '#f-ref', 'FA-96'], ['file', '#f-file'], ['type', 'Total HT', '300'], ['button', '19 %'], ['button', 'Enregistrer la facture'], ['see', 'FA-96']],
    ['Receive a truck', 3, ['link', /Livraison/], ['link', /BC-\d+-0005/], ['type', /^Compté/, '100'], ['button', 'Recevoir'], ['see', /BR-|réceptionné/i]],
    ['A new supplier', 6, ['link', /^Achats/], ['press', 'main details > summary:has-text("Plus")'], ['link', 'Nos fournisseurs'], ['button', 'Nouveau fournisseur'], ['type', /^Nom/, 'Alpha Beta Négoce'], ['button', /^Créer/], ['see', /Fournisseur créé/]],
    ['Open the page of a price offer', 4, ['link', /^Achats/], ['press', 'main details > summary:has-text("Plus")'], ['link', 'Devis'], ['link', 'Ajouter un devis'], ['see', 'Nouveau devis']],
    ['Compare the prices', 3, ['link', /^Achats/], ['press', 'main details > summary:has-text("Plus")'], ['link', /comparer/i], ['see', /comparer/i]],
    ['Is the invoice the delivery?', 3, ['link', /^Achats/], ['press', 'main details > summary:has-text("Plus")'], ['link', /Rapprochement/], ['see', /Rapprochement/]],
    ['The invoices still in draft', 2, ['link', /^Achats/], ['link', 'Factures'], ['see', 'FA-91']],
  ],
};

await Promise.all(Object.entries(TASKS).filter(([role]) => !ROLES || ROLES.includes(role)).map(async ([role, tasks]) => {
  const p = await Person.signIn(co.people[role], { width: 1440, height: 900 });
  for (const [i, [name, budget, ...steps]] of tasks.entries()) {
    if (ONLY && !ONLY.includes(i + 1)) continue;
    const n = { role, no: i + 1, name, budget, clicks: 0, words: 0, pages: 0 }, seen = [];
    await p.go('/');
    const watch = f => { if (f === p.page.mainFrame()) { const path = new URL(f.url()).pathname; if (path !== '/' && path !== seen.at(-1)) { seen.push(path); n.pages++; } } };
    p.page.on('framenavigated', watch);
    try { for (const s of steps) { n.at = `${s[0]} ${s[1]}`; await step(p, s, n); } delete n.at; } catch (e) { n.stuck = `${n.at}: ${e.message.split('\n')[0].slice(0, 120)}`; writeFileSync(join(OUT, `437-stuck-${role}-${i + 1}.txt`), await p.page.locator('body').ariaSnapshot()); await p.page.screenshot({ path: join(OUT, `437-stuck-${role}-${i + 1}.png`) }); }
    p.page.off('framenavigated', watch);
    if (SHOTS && !n.stuck) await p.shot(`437-${role}-${String(i + 1).padStart(2, '0')}`, [1440, 390]);
    counts.push(n);
    t.add('good', co.people[role].name, `${i + 1}. ${name}`, n.stuck ?? `${n.clicks} presses (${budget}), ${n.pages} pages, ${n.words} words`, !n.stuck && n.clicks <= budget);
  }
}));
writeFileSync(join(OUT, '437-counts.json'), JSON.stringify(counts, null, 1));
const bad = t.end();
await done();
process.exit(bad ? 1 : 0);
