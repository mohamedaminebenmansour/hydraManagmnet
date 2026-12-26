/** T177, road step 30: what the contract says, beside the signed paper. `node e2e/stories/30-contract-facts.mjs` */
import { Person, Table, company, done, id, must, sql, today } from './lib.mjs';

const t = new Table('30-contrat-faits');
const co = company(), other = company('SOC-Z Concurrent');
const P = {};
for (const k of ['gerant', 'bureau', 'achat', 'metreur', 'chefProjet', 'conducteur', 'chefChantier', 'finance', 'autreChantier']) P[k] = await Person.signIn(co.people[k]);
const { gerant, bureau, achat, metreur, chefProjet, conducteur, chefChantier, finance, autreChantier } = P, stranger = await Person.signIn(other.people.gerant);
const fr = d => d.split('-').reverse().join('/');
const answer = r => `${r.status} ${r.says}`;
const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
const scan = { name: 'contrat-signe.png', mimeType: 'image/png', buffer: png };
const facts = async (c, who = gerant) => (await who.get(`/api/subcontracts/${c}/facts`)).json;
const said = async (c, kind) => (await facts(c)).facts.find(f => f.kind === kind)?.said;
const one = (kind, more = {}) => ({ kind, answer: 'VALUE', choice: [], levels: [], ...more }), nothing = kind => ({ kind, answer: 'NOTHING', choice: [], levels: [] });
const open = async (who, c) => { await who.go(`/sous-traitants/${c}?onglet=contrat`); await who.see('Ce que dit le contrat'); await who.quiet(); };
const row = (who, label) => who.page.locator('app-fact-row').filter({ has: who.page.locator('legend', { hasText: new RegExp(`^${label}$`) }) });
const line = (who, label) => who.page.locator('app-contract-facts li').filter({ has: who.page.locator('.what', { hasText: new RegExp(`^${label}$`) }) });
const toast = async (who, text) => { await who.see(text); await who.page.waitForTimeout(400); };
const party_ = name => sql(`insert into party (org_id, type, name) values ('${co.org}', 'SUB', '${name}') returning id`).split('\n')[0];
const stB = party_('ST-4 Pose nord'), stA = party_('ST-5 Réseau'), hire = party_('ST-6 Transport');
const contract = async (ref, party, title) => must(await gerant.post('/api/subcontracts', { reference: ref, title, projectId: co.siteA, partyId: party, priceBasis: 'TTC', vatRate: 19, retentionRate: 10, advanceCapRate: 10, supplyRule: 'ASK',
  note: null, lines: [{ designation: 'Pose de conduite DN 200', unit: 'ML', quantity: 1000, unitPrice: 100 }] }), 'contrat').id;
const work = async (c, quantity, end) => {
  const l = (await gerant.get(`/api/subcontracts/${c}`)).json.lines[0].id;
  const a = must(await metreur.post(`/api/subcontracts/${c}/attachments`, { periodEnd: end, lines: [{ contractLineId: l, quantity }] }), 'attachement').id;
  return must(await gerant.post(`/api/subcontracts/attachments/${a}/validate?version=${sql(`select version from sub_attachment where id = '${a}'`)}`), 'validation');
};
const payable = async (party, who = finance) => (await who.get(`/api/payables?supplierId=${party}`)).json;

// ── Contract B: levels, a notice, paid 30 days after the attachement. The office copies the paper on one page. ──
const b = await contract('ST-B-1', stB, 'Pose, lot 1');
await work(b, 60, today(-45));
await open(achat, b);
await achat.shot('30-01-rien-de-recopie');
t.add('good', 'Achat', 'opens « Contrat » of a new contract', (await achat.page.locator('app-contract-facts').innerText()).slice(0, 190), await achat.page.getByText('Rien de ceci ne compte avant la signature').count() === 1);
await achat.press('Recopier le contrat');
const r1 = label => row(achat, label);
await r1('Prix').getByLabel('Il est écrit').check();
await r1('Début des travaux').getByLabel('Un jour fixé').check();
await r1('Début des travaux').locator('#f-day').fill(fr(today(-59)));
await r1('Délai').locator('#f-DAYS').fill('400');
await r1('Délai').getByLabel(/Page du papier/).fill('3');
await r1('Jours qui ne comptent pas').getByLabel('Intempéries').check();
await r1("S'il est en retard").getByLabel('Des paliers').check();
await r1("S'il est en retard").getByLabel('Palier 1, jours de retard').fill('10');
await r1("S'il est en retard").getByLabel('Palier 1, part de la garantie').fill('2');
await achat.press('Ajouter un palier', r1("S'il est en retard"));
await r1("S'il est en retard").getByLabel('Palier 2, jours de retard').fill('20');
await achat.shot('30-02-recopier', [1280, 390], 'app-fact-row:nth-of-type(5)');
await achat.press('Enregistrer');
await achat.see(/chaque palier/);
await achat.shot('30-03-il-manque', [1280, 390], 'app-fact-row:nth-of-type(5)');
t.add('mistake', 'Achat', 'forgets a figure and saves', 'What is missing is said; nothing typed is lost', await r1('Délai').locator('#f-DAYS').inputValue() === '400' && (await facts(b)).facts.every(f => !f.now));
await r1("S'il est en retard").getByLabel('Palier 2, part de la garantie').fill('4');
await r1('Quand il est payé').getByLabel("Après l'attachement").check();
await r1('Quand il est payé').locator('#f-PAY').fill('30');
await r1('Papiers à donner avec chaque paiement').getByLabel('Attestation CNSS').check();
for (const k of ['Prix']) await r1(k).getByLabel(/Page du papier/).fill('p. 2');
await achat.press('Enregistrer');
await toast(achat, 'Réponses enregistrées');
let f = await facts(b);
t.add('good', 'Achat', 'copies the whole paper on one page, one « Enregistrer »', f.facts.filter(x => x.now).map(x => x.said).join(' ; '), f.facts.filter(x => x.now).length === 7);
await achat.shot('30-04-recopie');

// 40 typed as 400; corrected freely before the signature
await achat.press('Recopier le contrat');
await r1('Délai').locator('#f-DAYS').fill('40');
await achat.press('Enregistrer');
await toast(achat, 'Réponses enregistrées');
t.add('mistake', 'Achat', 'typed 400 days for 40, sees it, types 40 before the signature', await said(b, 'DAYS'), await said(b, 'DAYS') === '40 jours');

// Two people type at the same time
await open(metreur, b);
await metreur.press('Recopier le contrat');
await row(metreur, 'Préavis pour demander le matériel').locator('#f-NOTICE').fill('15');
await achat.press('Recopier le contrat');
await r1('Préavis pour demander le matériel').locator('#f-NOTICE').fill('10');
await achat.press('Enregistrer');
await toast(achat, 'Réponses enregistrées');
await metreur.press('Enregistrer');
await metreur.see('Non enregistré');
await metreur.shot('30-05-deux-personnes');
t.add('mistake', 'Achat and métreur', 'type the same contract at the same moment', `the second is refused; kept: ${await said(b, 'NOTICE')}`, await said(b, 'NOTICE') === '10 jours avant');
let r = await achat.put(`/api/subcontracts/${b}/facts`, { facts: [one('DAYS', { number: 0 })], rev: null });
t.add('mistake', 'Achat', 'a delay of 0 day', answer(r), r.status === 400);
r = await achat.put(`/api/subcontracts/${b}/facts`, { facts: [one('LATE', { choice: ['LEVELS'], levels: [{ from: 20, rate: 4 }, { from: 10, rate: 2 }] })], rev: null });
t.add('mistake', 'Achat', 'levels in the wrong order', answer(r), r.status === 400);

// The page closed in the middle
await achat.press('Recopier le contrat');
await r1('Délai').locator('#f-DAYS').fill('90');
await open(achat, b);
t.add('mistake', 'Achat', 'closes the page before « Enregistrer »', `still ${await said(b, 'DAYS')}`, await said(b, 'DAYS') === '40 jours');

// The gérante signs: what is not written is said before
await open(gerant, b);
await gerant.shot('30-06-avant-de-signer', [1280, 390], 'hydra-control-points');
t.add('good', 'Gérante', 'opens it before signing', (await facts(b)).points.map(p => p.text).join(' '), (await facts(b)).points.length > 0);
await gerant.page.locator('#cp-day').fill(fr(today(-20)));
await gerant.page.locator('hydra-button').getByRole('button', { name: 'Marquer signé' }).click();
await gerant.press('Oui, il est signé');
await gerant.page.getByText('Papier absent').first().waitFor();
await gerant.quiet();
f = await facts(b);
t.add('good', 'HYDRA', 'says the work done before the signature', f.early.join(' '), f.early.length === 1);
t.add('good', 'HYDRA', 'counts the days', f.days, f.days.startsWith('20 jours de retard'));
await gerant.shot('30-07-signe', [1280, 390], 'app-contract-facts ul');
let p = await payable(stB);
t.add('good', 'Finance', 'opens « À payer »: the day of payment is not read by a second person', `due: ${p.items[0].dueDate ?? 'none'}`, p.items.length === 1 && p.items[0].dueDate === null);

// Frozen: a wrong try after the signature
r = await achat.put(`/api/subcontracts/${b}/facts`, { facts: [one('DAYS', { number: 60 })], rev: null });
t.add('mistake', 'Achat', 'changes the delay after the signature', answer(r), r.status === 409);
r = await chefProjet.post(`/api/subcontracts/${b}/facts/read`, { ids: f.facts.filter(x => x.waits).map(x => x.now.id), rev: null });
t.add('mistake', 'Chef de projet', 'reads the answers while the signed paper is not in HYDRA', answer(r), r.status >= 400 && r.status < 500);
await gerant.page.locator('label', { hasText: 'Ajouter le contrat signé' }).locator('input[type=file]').setInputFiles(scan);
await gerant.page.waitForTimeout(900);
r = await achat.post(`/api/subcontracts/${b}/facts/read`, { ids: f.facts.filter(x => x.waits).map(x => x.now.id), rev: null });
t.add('mistake', 'Achat', 'reads its own typing without the right', answer(r), r.status === 403);

// The second person
await open(chefProjet, b);
await chefProjet.shot('30-08-a-relire', [1280, 390], 'app-contract-facts ul');
await chefProjet.press('Tout relu');
await toast(chefProjet, 'Relu');
f = await facts(b);
p = await payable(stB);
t.add('good', 'Chef de projet', 'reads the money answers beside the paper: « Tout relu »', `${f.facts.filter(x => x.waits).length} left to read; due ${fr(p.items[0].dueDate ?? '')}; ${p.items[0].note}`, f.facts.every(x => !x.waits) && p.items[0].dueDate === today(30));
await finance.go('/tresorerie/a-payer');
await finance.see('ST-4 Pose nord');
await finance.shot('30-09-a-payer');
const party = (await gerant.get('/api/parties/list')).json.items.find(x => x.id === stB);
t.add('good', 'HYDRA', 'the same day on « Tiers » and « À payer »', `${fr(party.oldest)} and ${fr(p.items[0].dueDate)}`, party.oldest === p.items[0].dueDate);

// Late: proposed, never taken alone
await open(chefProjet, b);
t.add('good', 'HYDRA', 'calculates the price of the late days', f.late.words, Number(f.late.amount) === 400);
const before = (await gerant.get(`/api/subcontracts/${b}`)).json.account.left;
await chefProjet.page.getByRole('button', { name: 'Proposer cette déduction' }).dblclick();
await toast(chefProjet, 'Déduction proposée');
await chefProjet.shot('30-10-retard-propose', [1280, 390], 'app-contract-facts .late');
let account = (await gerant.get(`/api/subcontracts/${b}`)).json;
t.add('mistake', 'Chef de projet', 'presses « Proposer cette déduction » twice', `${account.charges.length} proposal; left to pay ${before} and ${account.account.left}`, account.charges.length === 1 && before === account.account.left);
await gerant.go(`/sous-traitants/${b}?onglet=deductions`);
await gerant.shot('30-11-deductions');
must(await gerant.put(`/api/subcontracts/charges/${account.charges[0].id}`, { decision: 'DEDUCT', unitPrice: null, note: 'Retard reconnu par lui', version: 0 }), 'décision');
account = (await gerant.get(`/api/subcontracts/${b}`)).json.account;
p = await payable(stB);
t.add('good', 'Gérante', 'decides « Déduire »', `left ${account.left} on the contract, ${p.items[0].leftToPay} on « À payer »`, Number(account.left) === Number(before) - 400 && Number(p.items[0].leftToPay) === Number(account.left));
await gerant.go(`/sous-traitants/${b}`);
await gerant.shot('30-12-compte');

// It rained: the conducteur asks, the chef de projet accepts
r = await conducteur.post(`/api/subcontracts/${b}/facts/days`, { first: today(-30), last: today(-26), cause: 'WEATHER', note: 'Pluie, tranchée pleine' });
await open(chefProjet, b);
await chefProjet.shot('30-13-jours-demandes', [1280, 390], 'app-contract-days ul');
await chefProjet.press('Accepter', chefProjet.page.locator('app-contract-days'));
await toast(chefProjet, 'Jours ajoutés à son délai');
f = await facts(b);
t.add('good', 'HYDRA', 'the line of « Déductions » was made with 20 days: now 15', f.late.words, f.late.words.includes('« Déductions » garde'));
t.add('good', 'Conducteur, chef de projet', 'one asks 5 days of rain, the other accepts', f.days, f.days.startsWith('15 jours de retard') && r.status < 300);
r = await conducteur.post(`/api/subcontracts/${b}/facts/days`, { first: today(-30), last: today(-26), cause: 'WEATHER', note: 'Pluie' });
t.add('mistake', 'Conducteur', 'asks the same days again', answer(r), r.status === 409);
r = await conducteur.post(`/api/subcontracts/${b}/facts/days`, { first: today(1), last: today(3), cause: 'WEATHER', note: 'Il va pleuvoir' });
t.add('mistake', 'Conducteur', 'asks days that have not come', answer(r), r.status === 400);

// The typing was wrong: corrected from the paper, the old answer stays
await chefProjet.press('Corriger', line(chefProjet, 'Quand il est payé'));
await row(chefProjet, 'Quand il est payé').locator('#f-PAY').fill('60');
await chefProjet.page.locator('#cf-why').fill('Mal lu, page 4');
await chefProjet.shot('30-14-corriger', [1280, 390], '#cf-why');
await chefProjet.press('Enregistrer');
await toast(chefProjet, 'Réponse corrigée');
p = await payable(stB);
t.add('mistake', 'Achat, then chef de projet', 'typed 30 days, the paper says 60: corrected with a reason', `${await said(b, 'PAY')}; « À payer » still ${fr(p.items[0].dueDate)} until a person has read it`, await said(b, 'PAY') === "60 jours après l'attachement" && p.items[0].dueDate === today(30));
await line(chefProjet, 'Quand il est payé').locator('summary').click();
await chefProjet.shot('30-15-avant', [1280, 390], 'details[open]');
await open(gerant, b);
await gerant.press("C'est bien ça", line(gerant, 'Quand il est payé'));
await toast(gerant, 'Relu');
p = await payable(stB);
t.add('good', 'Gérante', 'reads the correction', `« À payer »: ${fr(p.items[0].dueDate)}`, p.items[0].dueDate === today(60));

// An avenant: the contract itself changed
await gerant.press('Avenant : le contrat a changé');
await gerant.page.locator('#cf-day').fill(fr(today()));
await gerant.page.locator('#cf-object').fill('Paiement plus court et 10 jours de plus');
await gerant.page.locator('#cf-file').setInputFiles({ ...scan, name: 'avenant-1.png' });
await row(gerant, 'Délai').locator('#f-DAYS').fill('50');
await row(gerant, 'Quand il est payé').locator('#f-PAY').fill('15');
await gerant.shot('30-16-avenant');
await gerant.press("Enregistrer l'avenant");
await toast(gerant, 'Avenant enregistré');
await gerant.shot('30-17-apres-avenant');
f = await facts(b);
r = await chefProjet.post(`/api/subcontracts/${b}/facts/read`, { ids: f.facts.filter(x => x.waits).map(x => x.now.id), rev: null });
p = await payable(stB);
t.add('good', 'Gérante', 'types an avenant with its paper: 50 days, paid after 15', `${f.days} ${await said(b, 'DAYS')}; the old work keeps ${fr(p.items[0].dueDate)}`, f.days.startsWith('5 jours de retard') && p.items[0].dueDate === today(60) && r.status < 300
  && sql(`select count(*) from sub_amendment where contract_id = '${b}' and document_id is not null`) === '1');
r = await gerant.post(`/api/subcontracts/${b}/facts/amendment`, { signedOn: today(), object: 'Rien ne change', facts: [one('DAYS', { number: 50 })], rev: null });
t.add('mistake', 'Gérante', 'an avenant that changes nothing', answer(r), r.status === 400);

// ── Contract A: paid after the client ──
const a = await contract('ST-A-1', stA, 'Réseau, tout le lot');
must(await achat.put(`/api/subcontracts/${a}/facts`, { facts: [one('PRICE', { choice: ['YES'] }), one('START', { choice: ['ORDER'] }), one('DAYS', { number: 90 }), nothing('LATE'), nothing('NOTICE'), one('PAY', { choice: ['CLIENT'], number: 15, share: 80 })], rev: null }), 'faits');
must(await gerant.post(`/api/subcontracts/${a}/proofs/sign`, { signedOn: today(-10), reason: null }), 'signé');
await open(gerant, a);
await gerant.page.locator('label', { hasText: 'Ajouter le contrat signé' }).locator('input[type=file]').setInputFiles(scan);
await gerant.page.waitForTimeout(900);
f = await facts(a);
must(await chefProjet.post(`/api/subcontracts/${a}/facts/read`, { ids: f.facts.filter(x => x.waits).map(x => x.now.id), rev: null }), 'relu');
await open(achat, a);
await achat.page.locator('#cd-order').fill(fr(today(-5)));
await achat.press('Noter ce jour');
await toast(achat, 'Jour noté');
t.add('good', 'Achat', 'writes the day of the order to start', (await facts(a)).days, (await facts(a)).days.includes('reste 84 jours'));
await work(a, 100, today());
p = await payable(stA);
t.add('good', 'Finance', 'opens « À payer »: 80 % waits for the client', `${p.items[0].leftToPay} left; ${p.items[0].note}`, Number(p.items[0].waitingClient) === 7200);
await finance.go('/tresorerie/a-payer');
await finance.see('ST-5 Réseau');
await finance.shot('30-18-attend-le-client');
r = await finance.get(`/api/cash/operations/check?kind=OUT&amount=9000&date=${today()}&fromPotId=${co.bank}&projectId=${co.siteA}&partyId=${stA}&paymentMode=VIREMENT`);
const w = (r.json?.lines ?? []).map(l => l.text).find(x => x.includes('attend le paiement du client'));
t.add('mistake', 'Finance', 'pays all of it before the client has paid', w ?? 'NOTHING SAID', !!w);
const weeks = (await gerant.get('/api/cash/insight/forecast')).json.plan;
t.add('good', 'Gérante', 'opens the 13 weeks', `in the weeks ${weeks.lines.filter(l => ['SUBCONTRACT', 'FACTURE'].includes(l.source)).map(l => l.out).join(' + ')}, later ${weeks.toPayLater}`,
  weeks.lines.filter(l => ['SUBCONTRACT', 'FACTURE'].includes(l.source)).reduce((n, l) => n + Number(l.out), 0) + Number(weeks.toPayLater) === Number((await finance.get('/api/payables')).json.totalLeft));

// ── The hire of a truck without a price ──
const l = await contract('LOC-1', hire, 'Location de camion');
must(await achat.put(`/api/subcontracts/${l}/facts`, { facts: [nothing('PRICE'), one('PAY', { choice: ['ATTACHMENT'], number: 0 })], rev: null }), 'faits');
await open(gerant, l);
await gerant.shot('30-19-prix-absent', [1280, 390], 'hydra-control-points');
t.add('good', 'Gérante', 'opens a hire before signing', (await facts(l)).points.map(x => x.text).join(' '), (await facts(l)).points[0].text.includes('prix'));

// ── A contract without any answer: nothing changes ──
f = await facts(co.contracts.st1);
t.add('good', 'HYDRA', 'a contract of before, without answers', `${f.facts.filter(x => x.now).length} answers, days: ${f.days ?? 'nothing'}, late: ${f.late ?? 'nothing'}`, !f.days && !f.late);

// ── People who may not ──
r = [await stranger.get(`/api/subcontracts/${b}/facts`), await autreChantier.get(`/api/subcontracts/${b}/facts`), await chefChantier.get(`/api/subcontracts/${b}/facts`), await bureau.get(`/api/subcontracts/${b}/facts`), await stranger.put(`/api/subcontracts/${b}/facts/order`, { day: today() })];
t.add('mistake', 'Another company, another chantier, chef de chantier, bureau', 'try the address directly', r.map(answer).join(' ; '), r.every(x => [403, 404].includes(x.status)));
r = await chefProjet.post(`/api/subcontracts/${b}/facts/${id()}/correct`, { fact: one('DAYS', { number: 9 }), reason: 'essai', rev: null });
t.add('technical', 'Chef de projet', 'corrects an answer that does not exist', answer(r), r.status === 404 || r.status === 409);
await gerant.context.clearCookies();
r = await gerant.put(`/api/subcontracts/${a}/facts`, { facts: [one('LOSSES', { number: 2 })], rev: null });
t.add('technical', 'Gérante', 'her sign-in ended while she types', `${r.status}; nothing written: ${await (async () => (await facts(a, achat)).facts.find(x => x.kind === 'LOSSES').now === null)()}`, [401, 403].includes(r.status));
t.add('good', 'HYDRA', 'the history', sql(`select string_agg(action || ' ' || n, ', ' order by action) from (select action, count(*) n from event_log where entity_id in ('${a}', '${b}') and action like '%FACT%' group by action) x`) || 'NOTHING', sql(`select count(*) from event_log where entity_id = '${b}'`) !== '0');
const bad = t.end(...Object.values(P));
await done();
process.exit(bad ? 1 : 0);
