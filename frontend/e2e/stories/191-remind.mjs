/**
 * T191 (docs/modules/letter/relancer.md): « Relancer » a supplier, a client and a subcontractor, in French and in Arabic.
 * Played by the buyer, the finance person, the chef de projet, the conducteur, the outside accountant and the gérante. Invented data only.
 */
import { writeFileSync } from 'node:fs';
import { OUT, Person, Table, approveAll, company, done, id, must, sql, today } from './lib.mjs';

const t = new Table('191-remind'), co = company('SOC-191 Travaux');
const P = co.people, boss = await Person.signIn(P.gerant), buyer = await Person.signIn(P.achat), finance = await Person.signIn(P.finance), chef = await Person.signIn(P.chefProjet),
  driver = await Person.signIn(P.conducteur), outside = await Person.signIn(P.comptable);
const both = (p, name, near) => p.shot(`191-${name}`, [1280, 390], near);
const first = r => r.split('\n')[0], flat = s => s.replace(/\s+/g, ' ');
const page = async (p, kind, about) => (await p.get(`/api/reminders?kind=${kind}&id=${about}`)).json;
const todo = async p => (await p.get('/api/home')).json.lines.find(l => l.code === 'REMIND');
const part = p => p.page.locator('app-remind');
const press = async (p, label) => { await part(p).getByRole('button', { name: label, exact: true }).click(); await p.quiet(); };
/** The letters of this company made some days before: the clock of the story does not move, and a letter with a number is frozen. */
const earlier = days => sql(`set session_replication_role = replica; update let_letter set dated_on = dated_on - ${days}, sent_on = sent_on - ${days} where org_id = '${co.org}'`);
const paper = async (p, letter, name) => {
  const r = await p.page.request.get(new URL(`/api/reminders/${letter}/pdf`, p.page.url()).href), b = await r.body();
  writeFileSync(`${OUT}/191-${name}.pdf`, b);
  return b.subarray(0, 4).toString() === '%PDF' ? `a PDF of ${Math.round(b.length / 1024)} Ko` : `status ${r.status()}`;
};

// ── A supplier who is late ──
const order = must(await buyer.post('/api/purchase-orders', { projectId: co.siteA, supplierPartyId: co.supplier, orderedAt: today(-9), expectedAt: today(2), lines: [{ itemId: co.tube, qtyOrdered: 120, uom: 'ML', unitPrice: 45 }] }), 'order').id;
must(await buyer.post(`/api/purchase-orders/${order}/confirm`, { reason: 'Essai' }), 'confirm');
await approveAll(order, 'PURCHASE_ORDER', finance, chef, boss);
await buyer.go(`/stock/commandes/${order}`);
t.add('good', 'Achat', 'opens an order awaited in 2 days', (await part(buyer).locator('section').count()) ? '« Relancer » is shown' : 'nothing is said', !(await part(buyer).locator('section').count()));
sql(`update purchase_order set expected_at = '${today(-3)}' where id = '${order}'`);
await buyer.go(`/stock/commandes/${order}`); await buyer.see('il y a 3 jours');
await both(buyer, '1-commande-en-retard', 'app-remind');
await press(buyer, 'Relancer');
const said = await buyer.page.locator('#rm-body').inputValue();
t.add('good', 'Achat', 'three days after, presses « Relancer »', flat(said).slice(0, 190) + '…', said.includes('120 ML') && said.includes('3 jours après'));
await both(buyer, '2-la-lettre');
await buyer.page.locator('#rm-body').fill(said + '\n[à compléter : nom du chauffeur]');
t.add('mistake', 'Achat', 'leaves an empty place in the text', (await part(buyer).getByRole('button', { name: 'Faire la lettre' }).isDisabled()) ? 'the button waits, « Il reste un vide »' : 'the letter is made', await part(buyer).getByRole('button', { name: 'Faire la lettre' }).isDisabled());
await buyer.page.locator('#rm-body').fill(said);
await press(buyer, 'Faire la lettre');
await buyer.see('Ouvrir le PDF');
await both(buyer, '3-lettre-faite');
let p = await page(buyer, 'SUPPLIER_ORDER', order), one = p.past[0];
t.add('good', 'Achat', 'presses « Faire la lettre »: the PDF is one press further', `${one.number}, ${await paper(buyer, one.id, 'fr')}`, one.number === `COU-${today().slice(0, 4)}-0001`);
let r = await chef.post('/api/reminders', { id: id(), kind: 'SUPPLIER_ORDER', aboutId: order, lang: 'FR', subject: 'Encore', body: 'Encore' });
t.add('mistake', 'Chef de projet', 'writes to the same supplier while the first letter waits', `${r.status} ${r.says}`, r.code === 'REMIND_WAITING');
await press(buyer, 'Par e-mail');
await buyer.see('Prochaine relance proposée');
await both(buyer, '4-envoyee', 'app-remind');
p = await page(buyer, 'SUPPLIER_ORDER', order);
t.add('good', 'Achat', 'sends it from their mailbox, then says « Par e-mail »', `${p.past[0].says} ${p.next}`, p.state === 'WAIT' && p.past[0].sent);
r = await buyer.post(`/api/reminders/${one.id}/sent`, { on: today(), how: 'EMAIL', version: 0 });
t.add('mistake', 'Achat', 'says it a second time from another tab', `${r.status} ${r.says}`, r.status === 409);
t.add('good', 'Achat', 'the same evening, « Accueil »', (await todo(buyer)) ? 'a line' : 'quiet', !(await todo(buyer)));
earlier(8); sql(`update purchase_order set expected_at = expected_at - 8 where id = '${order}'`);
const line = await todo(buyer);
await buyer.go('/'); await buyer.see('Relance à envoyer ou à refaire');
await both(buyer, '5-accueil', 'text=Relance à envoyer ou à refaire');
await buyer.page.getByText('Relance à envoyer ou à refaire').first().click(); await buyer.quiet(); await buyer.see('Toujours rien');
t.add('good', 'Achat', '8 days later nothing came: one press on the line of « Accueil »', `${line?.count} line; ${(await page(buyer, 'SUPPLIER_ORDER', order)).next}`, buyer.page.url().includes(order));
await press(buyer, 'Relancer encore');
const again = await buyer.page.locator('#rm-body').inputValue();
t.add('good', 'Achat', 'writes again', flat(again).match(/Nous vous avons déjà écrit[^.]*\./)?.[0] ?? 'the first letter is not named', again.includes(one.number));
await buyer.go(`/dossier/commande/${order}`); await buyer.see('Relance écrite');
await both(buyer, '6-le-dossier', 'text=Relance écrite');
t.add('good', 'Achat', 'opens « Le dossier » of the order', flat(await buyer.text()).includes('Dite envoyée') ? 'the letter, who wrote it, who said it left' : 'not there', flat(await buyer.text()).includes('Dite envoyée'));
r = await outside.get(`/api/reminders?kind=SUPPLIER_ORDER&id=${order}`);
t.add('mistake', 'Comptable externe', 'opens the same order', r.json?.canWrite === false && !Object.keys(r.json.texts).length ? 'reads what was sent, cannot write' : `${r.status}`, r.json?.canWrite === false);
const slip = { id: id(), projectId: co.siteA, day: today(), reference: 'BL-9', signer: 'US', bcId: order,
  lines: [{ itemId: co.tube, bcLineId: (await buyer.get(`/api/purchase-orders/${order}`)).json.lines[0].id, onPaper: 120, counted: 120, refused: 0, reason: null }] };
const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
must(await boss.form('/api/receptions', 'delivery', slip, 'paper', [{ name: 'bl.png', mimeType: 'image/png', buffer: png }]), 'delivery');
p = await page(buyer, 'SUPPLIER_ORDER', order);
t.add('good', 'Achat', 'the 120 ML arrive', `${p.late ? 'still late' : 'nothing late any more'}, ${(await todo(buyer)) ? '« Accueil » has a line' : '« Accueil » is quiet'}`, !p.late && !(await todo(buyer)));

// ── A client who has not paid ──
const client = first(sql(`insert into party (org_id, type, name) values ('${co.org}', 'OTHER', 'Maître Ouvrage A') returning id`));
const version = first(sql(`insert into bordereau_version (org_id, project_id, version_no, label, status) values ('${co.org}', '${co.siteA}', 1, 'Initial', 'ACTIVE') returning id`));
sql(`insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values ('${co.org}', '${version}', '101', 1, 'Pose de conduite DN 200', 'ML', 1000, 100)`);
const market = must(await boss.post('/api/markets', { projectId: co.siteA, partyId: client, reference: 'M-1', vatRate: 19, retentionRate: 10, retentionBase: 'TTC', rsRate: 1.5, vatWithholdingRate: 25, advanceAmount: 0, advanceRecoveryRate: 0 }), 'market').id;
const key = (await boss.get(`/api/markets/${market}`)).json.lines[0].key;
const bill = must(await boss.post(`/api/markets/${market}/decomptes`, { periodEnd: today(-130), lines: [{ key, quantity: 100 }] }), 'bill').id;
must(await boss.post(`/api/markets/decomptes/${bill}/issue`, { version: 0, reason: 'Essai' }), 'issue');
must(await boss.post(`/api/markets/decomptes/${bill}/steps`, { kind: 'FILED', day: today(-120) }), 'filed');
p = await page(finance, 'CLIENT_BILL', bill);
t.add('good', 'Finance', 'the client had to answer, nobody said that he accepted: what does the letter say?', `${p.says} « ${flat(p.texts.FR.body).match(/Nous attendions[^;]*/)?.[0]}»`, p.says.startsWith('Réponse du client') && p.texts.FR.body.includes('votre réponse'));
must(await finance.put(`/api/markets/${market}/expected`, { billId: bill, day: today(2), note: 'dit au téléphone' }), 'a date');
sql(`set session_replication_role = replica; update mkt_expected_date set expected_on = '${today(-10)}' where decompte_id = '${bill}'`);
await finance.go('/tresorerie/a-payer/on-nous-doit?state=LATE'); await finance.see('Décompte');
await finance.page.locator('hydra-grid').getByText(/Décompte/).filter({ visible: true }).first().click(); await finance.quiet(); await finance.see('Relancer');
t.add('good', 'Finance', '« On nous doit », « Date passée »: one press on the late décompte', flat(await part(finance).innerText()), finance.page.url().includes(bill));
await both(finance, '7-decompte-en-retard', 'app-remind');
await press(finance, 'Relancer');
await press(finance, 'العربية');
await both(finance, '8-la-lettre-en-arabe');
await press(finance, 'Faire la lettre'); await finance.see('Ouvrir le PDF');
p = await page(finance, 'CLIENT_BILL', bill);
const left = (await boss.get(`/api/markets/${market}`)).json.life.bills.find(b => b.id === bill).left;
t.add('good', 'Finance', 'writes it in Arabic', `${p.past[0].number}, ${await paper(finance, p.past[0].id, 'ar')}, ${left} TND to receive`, p.past[0].lang === 'AR');
await press(finance, 'Cette lettre est fausse');
await finance.page.locator('#rm-why').fill('Mauvaise personne');
await press(finance, 'Annuler la lettre');
p = await page(finance, 'CLIENT_BILL', bill);
t.add('mistake', 'Finance', 'sees that the letter is for another person, cancels it', `${p.past[0].number} : ${p.past[0].says} A new one can be written: ${p.texts.FR ? 'yes' : 'no'}`, p.past[0].cancelled && !!p.texts.FR);
r = await buyer.get(`/api/reminders?kind=CLIENT_BILL&id=${bill}`);
t.add('mistake', 'Achat', 'asks for the letter of the client', `${r.status}`, [403, 404].includes(r.status));

// ── A subcontractor who does not start ──
const c = co.contracts.st1;
must(await chef.put(`/api/subcontracts/${c}/facts`, { facts: [{ kind: 'START', answer: 'VALUE', choice: ['DAY'], day: today(-6) }], rev: null }), 'start');
sql(`insert into site_entry (id, org_id, project_id, kind, source, status, captured_at, author_id, quantity, uom, article_label) values ('${id()}', '${co.org}', '${co.siteA}', 'WORK', 'web', 'PENDING', now() - interval '1 day', '${P.chefChantier.id}', 12, 'ML', 'Pose')`);
await chef.go(`/sous-traitants/${c}`); await chef.see('Relancer');
await press(chef, 'Relancer');
await both(chef, '9-sous-traitant');
p = await page(chef, 'SUB_CONTRACT', c);
t.add('good', 'Chef de projet', 'ST-1 had to start 6 days ago', `${p.says} Before writing: ${p.careful.join(' ')}`, p.late && p.careful.some(x => x.includes('attend sa vérification')));
const same = b => b.post('/api/reminders', { id: id(), kind: 'SUB_CONTRACT', aboutId: c, lang: 'FR', subject: p.texts.FR.subject, body: p.texts.FR.body });
const two = await Promise.all([same(chef), same(boss)]);
t.add('mistake', 'Chef de projet, Gérante', 'write to him at the same second', `${two.map(x => x.status).sort().join(' and ')}: ${sql(`select count(*) from let_letter where about_id = '${c}'`)} letter`, sql(`select count(*) from let_letter where about_id = '${c}'`) === '1');
r = await driver.get(`/api/reminders?kind=SUB_CONTRACT&id=${c}`);
t.add('good', 'Conducteur', 'is he asked something more?', `${r.status}; « Accueil » ${(await todo(driver)) ? 'a line' : 'quiet'}`, !(await todo(driver)));

// ── What the company decides ──
await boss.go('/courriers'); await boss.see('livraison attendue');
await both(boss, '10-courriers');
await boss.press(/Règles/); await boss.see('Jours entre deux relances');
await boss.page.locator('#lr-remind').fill('3');
await both(boss, '11-les-regles', '#lr-remind');
await boss.press('Enregistrer les règles');
t.add('good', 'Gérante', 'sets 3 days between two reminders', sql(`select remind_days from let_setting where org_id = '${co.org}'`), sql(`select remind_days from let_setting where org_id = '${co.org}'`) === '3');

t.end(boss, buyer, finance, chef, driver, outside);
await done();
