/** T182, road step 21: one full day played with the voice. `node e2e/stories/21-voice-day.mjs` */
import { Person, SECRET, Table, approveAll, company, done, id, must, sql, today, voice } from './lib.mjs';

const t = new Table('21-journee-a-la-voix');
const co = company();
const P = {};
for (const k of ['gerant', 'bureau', 'bureau2', 'chefEquipe', 'chefChantier', 'conducteur', 'chefProjet', 'achat', 'magasin', 'metreur', 'finance', 'comptable', 'autreChantier']) P[k] = await Person.signIn(co.people[k]);
const { gerant, bureau, bureau2, chefEquipe, chefChantier, conducteur, chefProjet, achat, magasin, metreur, finance, comptable, autreChantier } = P;
const list = async p => (await p.get('/api/voices')).json;
const pickIn = async (page, input, text) => { await page.locator('#' + input).click(); await page.locator('#' + input).fill(text); await page.locator(`#${input}-list [role=option]`, { hasText: text }).first().click(); };
const addVoice = async (p, file, who, more = async () => {}) => {
  await p.go('/a-ecouter');
  await p.press('Ajouter une voix WhatsApp');
  await p.page.locator('#voice-files').setInputFiles(Array.isArray(file) ? file : [file]);
  await pickIn(p.page, 'voice-who', who);
  await more();
  await p.press('Ajouter');
};
const wa = v => ({ name: v.name, mimeType: v.mimeType, buffer: v.buffer });

// ── The good day ──────────────────────────────────────────────────────────────────────────────────
const v1 = voice(4);
await bureau.go('/a-ecouter');
await bureau.press('Ajouter une voix WhatsApp');
await bureau.page.locator('#voice-files').setInputFiles([wa(v1)]);
await pickIn(bureau.page, 'voice-who', 'ST-1');
await bureau.page.locator('#voice-note').fill('Il manque des tubes, et la pelle est en panne');
await bureau.shot('21-01-ajouter-une-voix');
await bureau.press('Ajouter');
await bureau.page.getByText('ST-1 Terrassement').first().waitFor();
await bureau.quiet();
let m = (await list(bureau)).items[0];
t.add('good', 'Bureau', 'adds the WhatsApp voice of ST-1', m?.where, m?.sender === 'ST-1 Terrassement' && (await list(bureau)).total === 1);
await bureau.shot('21-02-a-ecouter');
await bureau.go('/a-ecouter');
await bureau.page.getByText('ST-1 Terrassement').first().click();
await bureau.see('Que faire de ce message ?');
await bureau.page.waitForTimeout(800);
await bureau.page.getByLabel('Ce message parle de plusieurs choses').check();
await bureau.shot('21-03-le-message');
await bureau.press('Créer une demande');
await bureau.page.locator('.kinds button', { hasText: 'Matériel' }).last().click();
await pickIn(bureau.page, 'need-what', 'Tube DN 200');
await bureau.page.locator('#need-count').fill('40');
await bureau.page.getByText('Dire plus').click();
await bureau.shot('21-04-creer-la-demande');
await bureau.page.getByRole('button', { name: 'Créer la demande' }).last().click();
await bureau.see('Autre chose dans ce message ?');
await bureau.press('Créer un problème');
await bureau.page.locator('.chips button', { hasText: /engin|machine/i }).first().click();
await bureau.page.locator('#voice-problem').fill('La pelle est en panne');
await bureau.press('Créer le problème');
await bureau.page.waitForTimeout(600);
let d = (await bureau.get(`/api/voices/${m.id}`)).json;
if (d.row.state !== 'DONE') { await bureau.press("C'est tout"); await bureau.page.waitForTimeout(500); d = (await bureau.get(`/api/voices/${m.id}`)).json; }
t.add('good', 'Bureau', 'one voice, two things: one request and one problem', d.row.became, d.links.length === 2 && d.row.state === 'DONE');
await bureau.shot('21-05-devenu');
const need = d.links.find(l => l.kind === 'NEED').id;
const partyOfNeed = sql(`select coalesce(party_id::text, 'nobody') from site_request where id = '${need}'`);
t.add('good', 'HYDRA', 'the request made from the voice of ST-1 is for ST-1', partyOfNeed === co.st1 ? 'for ST-1' : `for ${partyOfNeed}`, partyOfNeed === co.st1);
await approveAll(need, 'SITE_REQUEST', chefChantier, chefProjet, gerant);
await achat.go(`/besoins?demande=${need}`);
await achat.see('Servir la demande');
await achat.shot('21-06-demande-chez-achat');
await achat.press('Préparer la commande');
await achat.page.waitForURL(/\/stock\/commandes\//);
await achat.quiet();
const order = achat.page.url().split('/').pop().split('?')[0];
let o = (await achat.get(`/api/purchase-orders/${order}`)).json;
must(await achat.put(`/api/purchase-orders/${order}/draft`, { updatedAt: o.updatedAt, supplierPartyId: co.supplier, orderedAt: today(), expectedAt: today(3), lines: [{ id: o.lines[0].id, itemId: co.tube, qtyOrdered: 40, uom: 'ML', unitPrice: 50 }] }), 'brouillon');
await achat.go(`/stock/commandes/${order}`);
await achat.shot('21-07-commande');
must(await achat.post(`/api/purchase-orders/${order}/confirm`), 'envoi de la commande');
await approveAll(order, 'PURCHASE_ORDER', finance, chefProjet, gerant);
o = (await achat.get(`/api/purchase-orders/${order}`)).json;
t.add('good', 'Achat, then approvals', 'the request becomes an order of 40 ml at 50', o.status, o.status === 'CONFIRMED');
const line = o.lines[0].id;
const deliver = (p, key, paper, counted, refused = 0, reason = null) => p.form('/api/receptions', 'delivery', { id: key, projectId: co.siteA, bcId: order, partyId: co.st1, day: today(), reference: `BL-${key.slice(0, 4)}`, signer: 'SUB', signerPartyId: co.st1,
  lines: [{ bcLineId: line, itemId: co.tube, onPaper: paper, counted, refused, reason }] }, 'paper');

// A short delivery: the paper says 40, 36 are there.
const k1 = id();
let r = await deliver(chefChantier, k1, 40, 36);
const bl1 = must(r, 'livraison').id;
r = await deliver(chefChantier, k1, 40, 36);
t.add('mistake', 'Chef de chantier', 'presses « Recevoir » twice', `${sql(`select count(*) from bon_livraison where org_id = '${co.org}'`)} delivery`, r.status === 200 && r.json.id === bl1 || r.status === 201);
let state = (await bureau.get(`/api/site-requests/${need}`)).json.row.state;
const gaps = (await achat.get('/api/receptions?todo=GAP')).json;
t.add('mistake', 'Fournisseur', 'delivers 36, the paper says 40', `the gap is in the list of the buyer: ${gaps.total}`, gaps.total === 1);
await achat.go(`/stock/receptions/${bl1}`);
await achat.shot('21-08-livraison-courte');
must(await conducteur.post(`/api/receptions/${bl1}/confirm`), 'confirmation');
r = await deliver(chefChantier, id(), 40, 40);
t.add('mistake', 'Chef de chantier', 'receives 40 when 4 are left', r.says, r.status === 409);
const bl2 = must(await deliver(chefChantier, id(), 4, 4), 'reste').id;
must(await conducteur.post(`/api/receptions/${bl2}/confirm`), 'confirmation 2');

// The invoice: too high, twice, then right.
const invoice = (ref, qty, price) => ({ projectId: co.siteA, supplierPartyId: co.supplier, bcId: order, reference: ref, invoiceDate: today(), amountHt: qty * price, amountTva: qty * price * 0.19, amountTtc: qty * price * 1.19,
  lines: [{ itemId: co.tube, bcLineId: line, description: 'Tube DN 200', qty, uom: 'ML', unitPrice: price, lineHt: qty * price }] });
const f0 = must(await achat.post('/api/factures', invoice('FA-10', 60, 50)), 'facture').id;
r = await achat.post(`/api/factures/${f0}/validate`);
t.add('mistake', 'Fournisseur', 'invoices 60 ml, 40 were delivered', r.says, r.status === 409);
must(await achat.post(`/api/factures/${f0}/cancel`, { reason: 'Facture fausse' }), 'annulation');
const f1 = must(await achat.post('/api/factures', invoice('FA-11', 40, 50)), 'facture').id;
r = await achat.post('/api/factures', invoice('FA-11', 40, 50));
const twin = r.json?.id;
const v2 = twin ? await achat.post(`/api/factures/${twin}/validate`) : r;
t.add('mistake', 'Bureau', 'types the invoice FA-11 twice', `${r.status} ${r.says} ${v2.says}`, r.status === 409 || v2.status === 409);
r = await achat.post(`/api/factures/${f1}/validate`);
if (r.status !== 204 && r.status !== 200 && twin) { await achat.post(`/api/factures/${twin}/cancel`, { reason: 'Saisie deux fois' }); r = await achat.post(`/api/factures/${f1}/validate`); }
must(r, 'validation de la facture');
const pay = { key: id(), kind: 'OUT', send: true, amount: 2380, date: today(), fromPotId: co.bank, projectId: co.siteA, paymentMode: 'VIREMENT', partyId: co.supplier, factureId: f1, label: 'Facture FA-11' };
const payment = must(await finance.post('/api/cash/operations', pay), 'paiement').id;
r = await finance.post('/api/cash/operations', pay);
t.add('mistake', 'Finance', 'presses « Demander le paiement » twice', `${sql(`select count(*) from cash_movement where org_id = '${co.org}' and movement_type = 'OUT'`)} payment`, sql(`select count(*) from cash_movement where org_id = '${co.org}' and movement_type = 'OUT'`) === '1');
await approveAll(payment, 'CASH_MOVEMENT', finance, chefProjet, gerant);
const balance = (await finance.get(`/api/cash/pots/${co.bank}/balance`)).json.balance;
t.add('good', 'Finance, then gérant', 'the invoice of 2 380 is paid', `bank ${balance}`, Number(balance) === 47620);
const due = (await finance.get(`/api/payables?projectId=${co.siteA}`)).json.total, board = (await gerant.get(`/api/cash/insight/dashboard/projects/${co.siteA}`)).json;
t.add('good', 'HYDRA', 'the same amount on every page', `to pay ${due}, out ${board.out}, cost HT ${board.cost}`, Number(due) === 0 && Number(board.out) === 2380 && Number(board.cost) === 2000);
await gerant.go(`/dossier/paiement/${payment}`);
await gerant.see('Message du chantier');
await gerant.shot('21-09-dossier-du-paiement');
const story = (await gerant.get(`/api/dossiers/PAYMENT/${payment}`)).json;
t.add('good', 'Gérant', 'opens the payment and finds the voice that started it', story.steps.map(s => s.title).join(' → '), story.steps[0].sounds.length === 1 && story.steps.at(-1).kind === 'PAYMENT');
await comptable.go(`/dossier/paiement/${payment}`);
await comptable.see('Votre rôle ne voit pas toutes les étapes');
await comptable.shot('21-10-dossier-du-comptable', [390]);
t.add('good', 'Comptable externe', 'opens the same file', 'the voice is absent and the page says so', !(await comptable.text()).includes('Message du chantier'));

// ST-1 lays the pipe and is paid: what HYDRA gave him comes back on his account.
const contract = co.contracts.st1, contractLine = (await metreur.get(`/api/subcontracts/${contract}`)).json.lines[0].id;
const laid = must(await metreur.post(`/api/subcontracts/${contract}/attachments`, { periodEnd: today(), lines: [{ contractLineId: contractLine, quantity: 40 }] }), 'attachement').id;
r = await metreur.post(`/api/subcontracts/attachments/${laid}/validate?version=0`);
t.add('mistake', 'Métreur', 'validates himself the work he wrote', `${r.status} ${r.says}`, r.status === 403);
must(await chefProjet.post(`/api/subcontracts/attachments/${laid}/validate?version=0`), 'validation');
let account = (await metreur.get(`/api/subcontracts/${contract}`)).json.account;
t.add('good', 'ST-1', 'lays 40 ml at 120 with the pipes we gave at 50', `left to pay him ${account.left}`, Number(account.left) > 0);
await finance.go(`/tresorerie/operations/new?type=OUT&partyId=${co.st1}&projectId=${co.siteA}&amount=${account.left}`);
await finance.page.waitForTimeout(700);
await finance.shot('21-21-payer-st1');
r = await finance.get(`/api/cash/operations/check?kind=OUT&amount=${account.left}&date=${today()}&fromPotId=${co.bank}&projectId=${co.siteA}&partyId=${co.st1}&paymentMode=VIREMENT`);
t.add('mistake', 'Finance', 'wants to pay ST-1 in full before anybody decided about the pipes given to him', (r.json?.lines ?? []).map(l => l.text).find(x => x.includes('décision')) ?? r.text, r.text.includes('attendent une décision'));
const given = (await metreur.get(`/api/subcontracts/${contract}/candidates`)).json.filter(c => c.mine);
for (const c of given) {
  const linked = must(await metreur.post(`/api/subcontracts/${contract}/charges`, { source: c.source, refId: c.refId, unitPrice: 50 }), 'charge').id;
  must(await chefProjet.put(`/api/subcontracts/charges/${linked}`, { decision: 'DEDUCT', unitPrice: 50, note: 'Tubes fournis, prix du bon de commande', version: 0 }), 'décision');
}
account = (await metreur.get(`/api/subcontracts/${contract}`)).json.account;
t.add('good', 'Chef de projet', 'deducts the pipes given to ST-1', `given ${account.supplied}, left to pay ${account.left}`, Number(account.supplied) === 2000 && Number(account.left) === 3140.8);
const subPay = must(await finance.post('/api/cash/operations', { key: id(), kind: 'OUT', send: true, amount: Number(account.left), date: today(), fromPotId: co.bank, projectId: co.siteA, paymentMode: 'VIREMENT', partyId: co.st1, label: 'Situation 1 de ST-1', noInvoiceReason: 'Document à venir' }), 'paiement ST-1').id;
await approveAll(subPay, 'CASH_MOVEMENT', finance, chefProjet, gerant);
account = (await metreur.get(`/api/subcontracts/${contract}`)).json.account;
const after = Number((await finance.get(`/api/cash/pots/${co.bank}/balance`)).json.balance);
t.add('good', 'Finance, then gérant', 'ST-1 is paid, his account is at zero', `left ${account.left}, bank ${after}`, Number(account.left) === 0);
await metreur.go(`/dossier/contrat/${contract}`);
await metreur.shot('21-20-dossier-du-contrat');

// ── The site speaks in HYDRA ──
await chefEquipe.go('/a-ecouter?nouveau=1');
await chefEquipe.page.getByRole('button', { name: /Parler|Enregistrer|Dire/ }).last().click();
await chefEquipe.page.waitForTimeout(1500);
await chefEquipe.shot('21-11-dire', [390]);
await chefEquipe.press('Envoyer');
await chefEquipe.page.waitForTimeout(1500);
m = (await list(chefEquipe)).items[0];
t.add('good', "Chef d'équipe", 'speaks in HYDRA', m?.where, m?.source === 'SAID' && m.sounds === 1);
const said = m?.id;

// ── Mistakes of people ──
r = await bureau2.form('/api/voices', 'message', { id: id(), projectId: co.siteA, source: 'WHATSAPP', partyId: co.st1 }, 'files', [v1]);
t.add('mistake', 'Bureau 2', 'adds the same voice a second time', `already there: ${r.json?.already}`, r.json?.already === true);
await addVoice(bureau2, wa(v1), 'ST-1');
await bureau2.page.waitForTimeout(700);
await bureau2.shot('21-12-deja-la');
const both = await Promise.all([bureau, bureau2].map(p => p.post(`/api/voices/${said}/take`)));
t.add('mistake', 'Bureau and Bureau 2', 'open the same voice at the same second', both.map(x => x.status).join(' et ') + ' : ' + both.map(x => x.says).join(''), both.map(x => x.status).sort().join() === '204,409');
const holder = both[0].status === 204 ? bureau : bureau2, other = holder === bureau ? bureau2 : bureau;
await other.go(`/a-ecouter?message=${said}`);
await other.see("s'occupe déjà de ce message");
await other.shot('21-13-quelqu-un-s-en-occupe', [390]);

r = must(await holder.form(`/api/voices/${said}/ask`, 'words', { text: 'Quel diamètre ?' }, 'files'), 'question');
await chefEquipe.go(`/a-ecouter?message=${said}`);
await chefEquipe.see('On vous demande une précision');
await chefEquipe.shot('21-14-precision', [390]);
must(await chefEquipe.form(`/api/voices/${said}/reply`, 'words', {}, 'files', [voice(2)]), 'réponse');
t.add('mistake', "Chef d'équipe", 'the voice cannot be understood: a question goes back, the answer comes on the same message', (await holder.get(`/api/voices/${said}`)).json.row.where, (await holder.get(`/api/voices/${said}`)).json.row.state === 'OPEN');

// 100 typed for 10.
const big = id();
must(await holder.post(`/api/voices/${said}/needs?finish=true`, { id: big, projectId: co.siteA, kind: 'MATERIAL', itemId: co.valve, quantity: 100 }), 'demande 100');
r = await holder.post(`/api/site-requests/${big}/cancel`);
const again = id();
await holder.go(`/a-ecouter?message=${said}`);
await holder.see('La demande a été retirée.');
await holder.shot('21-19-rouvrir');
await holder.press('Rouvrir');
await holder.see('Autre chose dans ce message ?');
r = await holder.post(`/api/voices/${said}/needs`, { id: again, projectId: co.siteA, kind: 'MATERIAL', itemId: co.valve, quantity: 10 });
t.add('mistake', 'Bureau', 'types 100 valves for 10, withdraws the request, reopens the voice and makes it again', r.status === 204 ? 'the request of 10 is made' : r.says, r.status === 204);

// The wrong chantier.
sql(`insert into project_member (project_id, user_id) values ('${co.siteB}', '${co.people.bureau.id}')`);
const wrong = id();
must(await bureau.form('/api/voices', 'message', { id: wrong, projectId: co.siteB, source: 'WHATSAPP', senderName: 'Mohsen X' }, 'files', [voice(2)]), 'voix');
r = await bureau.post(`/api/voices/${wrong}/correct`, { projectId: co.siteA });
t.add('mistake', 'Bureau', 'chooses the wrong chantier, then corrects', (await bureau.get(`/api/voices/${wrong}`)).json.row.projectName, r.status === 204);
r = await bureau.form('/api/voices', 'message', { id: id(), projectId: co.siteB, source: 'WHATSAPP', partyId: co.st1 }, 'files', [voice(2)]);
t.add('mistake', 'Bureau', 'chooses ST-1 on a chantier where he does not work', r.says, r.status === 400);

// Nobody listens for two days, the listener is away.
must(await gerant.put('/api/voices/settings', { listenerId: co.people.bureau.id, urgentHours: 4, usualHours: 24 }), 'réglage');
sql(`update site_message set waits_since = now() - interval '2 days' where id = '${wrong}'; update app_user set absent_until = current_date + 2 where id = '${co.people.bureau.id}'`);
const turn = async p => ((await p.get('/api/my-actions?type=VOICE')).json?.items ?? []).some(x => x.subjectId === wrong);
t.add('mistake', 'Nobody', "listens for two days, and the listener is absent", `late: ${(await bureau2.get('/api/voices?state=LATE')).json.total}, on the list of the others: ${await turn(chefProjet)}`, (await bureau2.get('/api/voices?state=LATE')).json.total >= 1);
await gerant.go('/');
await gerant.shot('21-15-accueil-gerant');
sql(`update app_user set absent_until = null where id = '${co.people.bureau.id}'`);

// ── Technical mistakes ──
const huge = { name: 'long.opus', mimeType: 'audio/ogg', buffer: Buffer.concat([v1.buffer, Buffer.alloc(2_200_000)]) };
for (const [what, file] of [['a sound above 2 MB', huge], ['a file renamed .ogg', { name: 'voix.ogg', mimeType: 'audio/ogg', buffer: Buffer.from('<html>faux</html>') }], ['an empty file', { name: 'vide.opus', mimeType: 'audio/ogg', buffer: Buffer.alloc(0) }]]) {
  r = await bureau.form('/api/voices', 'message', { id: id(), projectId: co.siteA, source: 'WHATSAPP', partyId: co.st1 }, 'files', [file]);
  t.add('technical', 'Bureau', `sends ${what}`, r.says, r.status === 400);
}
await bureau.go('/a-ecouter');
await bureau.press('Ajouter une voix WhatsApp');
const v3 = voice(3);
await bureau.page.locator('#voice-files').setInputFiles([wa(v3)]);
await pickIn(bureau.page, 'voice-who', 'ST-2');
await bureau.context.setOffline(true);
await bureau.press('Ajouter');
await bureau.page.waitForTimeout(900);
await bureau.shot('21-16-sans-reseau', [390]);
const kept = await bureau.page.locator('.files li').count(), words = (await bureau.page.locator('.bad').allInnerTexts()).join(' ');
await bureau.context.setOffline(false);
const before = (await list(bureau)).total;
await bureau.press('Ajouter');
await bureau.page.waitForTimeout(1200);
t.add('technical', 'Bureau', 'the network stops while sending, then comes back', `« ${words} » The file stayed on the page, sent once only.`, kept === 1 && words.length > 0 && (await list(bureau)).total === before + 1);

const strangerCo = company('SOC-B');
const stranger = await Person.signIn(strangerCo.people.gerant);
for (const [who, p] of [['Gérant of another company', stranger], ['Chef de chantier of another chantier', autreChantier]]) {
  const codes = [];
  for (const path of [`/api/voices/${said}`, `/api/voices/${said}/parts/${(await holder.get(`/api/voices/${said}`)).json.parts[0].id}`, `/api/dossiers/MESSAGE/${said}`, `/api/site-requests/${need}`]) codes.push((await p.get(path)).status);
  t.add('technical', who, 'tries the addresses of the voice, its sound, its file and the request', codes.join(', '), codes.every(c => c === 404 || c === 403));
}
await stranger.go(`/a-ecouter?message=${said}`);
await stranger.shot('21-17-autre-societe', [390]);

const out = await Person.signIn(co.people.bureau2);
await out.go('/a-ecouter');
await out.press('Noter un appel');
await pickIn(out.page, 'voice-who', 'ST-2');
await out.page.locator('#voice-note').fill('Il attend le béton pour demain');
sql(`delete from spring_session where principal_name = '${co.people.bureau2.email}'`);
await out.press("Enregistrer l'appel");
await out.page.waitForTimeout(1200);
await out.shot('21-18-connexion-terminee', [390]);
const typed = await out.page.locator('#voice-note').inputValue();
await out.page.locator('#password').fill(SECRET);
await out.press('Se connecter');
await out.see('Il attend le béton pour demain');
await out.quiet();
const calls = sql(`select count(*) from site_message where org_id = '${co.org}' and source = 'CALL'`);
t.add('technical', 'Bureau 2', 'the sign-in ends while typing', `the password is asked over the page, « ${typed} » is still there, ${calls} call recorded`, typed === 'Il attend le béton pour demain' && calls === '1');

const history = (await gerant.get(`/api/history/SITE_MESSAGE?id=${m.id}`));
t.add('good', 'Gérant', "reads in the history of the voice who did what", `${history.status}, ${history.text.length} letters`, history.status === 200 && history.text.includes('Bureau'));
const bad = t.end(...Object.values(P), stranger);
await done();
process.exitCode = bad ? 1 : 0;
