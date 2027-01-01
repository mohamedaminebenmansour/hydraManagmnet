/**
 * T409 (docs/modules/market/mois-joue.md): one month of a chantier, November 2026, from the first photo of the phone to the money in the bank. The clock of the server moves (clock.sh). Invented people and things only.
 *   e2e/stories/clock.sh start, then with the same variables: node e2e/stories/409-the-month.mjs   (SHOTS=no takes no picture; PHOTO=<file.jpg>). It ends with 1 when one amount differs by one millime.
 * Each figure below is counted by hand, from the plan and the two contracts. None is read in HYDRA.
 */
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { Person, Phone, SECRET, Table, approveAll, clock, company, done, id, must, print, sql, today } from './lib.mjs';

// ── Counted by hand ────────────────────────────────────────────────────────────────────────
// Trench: 0,60 m wide, 0,10 m of bed under the pipe. Depth 1,30 at 0 m, 1,55 at 60 m, 1,675 at 100 m and after.
const HAND = {
  trench1: 43.20,            //   0 →  48 m : (1,300 + 1,500) / 2 + 0,10 = 1,5000 ;  1,5000 × 0,60 × 48
  trench2: 52.80,            //  48 → 100 m : 12 m at 1,6250 and 40 m at 1,7125 ;    0,60 × (19,500 + 68,500)
  trench3: 27.69,            // 100 → 126 m : 1,675 + 0,10 = 1,7750 ;                1,7750 × 0,60 × 26     (the chantier had said 130)
  trench: 123.69,            // 43,20 + 52,80 + 27,69
  rock: 19.30,               //  40 →  60 m : (1,46667 + 1,55) / 2 + 0,10 = 1,60833 ; 1,60833 × 0,60 × 20
  clientDig: 104.39,         // 123,69 − 19,30 : for the client the rock has its whole price
  pipe: 126,                 // 0 → 126 m
  // The client: 104,39 × 10,375 = 1 083,046 ; 19,30 × 45,650 = 881,045 ; 126 × 148,750 = 18 742,500
  bill: { works: 20706.591, vat: 3934.252, ttc: 24640.843, kept: 2464.084, net: 22176.759 },
  // The subcontractor: 123,69 × 6,125 = 757,601 ; 19,30 × 20,250 = 390,825 ; 126 × 118,500 = 14 931,000
  his: { works: 16079.426, vat: 3055.091, ttc: 19134.517, kept: 1913.452, net: 17221.065 },
  margin: 4627.165,          // 20 706,591 − 16 079,426
  bank: 54955.694,           // 50 000,000 + 22 176,759 − 17 221,065
  tooMuch: 10, tooMuchPrice: 1185,   // 10 × 118,500, an attachement typed by memory
};

const HERE = dirname(fileURLToPath(import.meta.url)), t = new Table('409-le-mois'), SHOTS = process.env.SHOTS !== 'no', SIZES = [390, 1440];
const num = v => Number(v ?? 0), same = (a, b) => Math.abs(num(a) - b) < 0.0005, fr = (n, d = 3) => n.toLocaleString('fr-FR', { minimumFractionDigits: d, maximumFractionDigits: d }).replace(/\s/g, ' ');
const web = [];
let now;
/** A session ends after twelve hours: each day everybody signs in again. A thread of the server may still read the hour before: it is asked once more. */
const wait = ms => new Promise(ok => setTimeout(ok, ms));
async function enter(p) {
  p.plain ??= p.call.bind(p);
  p.call = async (...a) => { let r = await p.plain(...a); for (let n = 0; r.status === 401 && n < 4; n++) { await wait(1100); await login(p); r = await p.plain(...a); } return r; };
  await login(p); await p.get('/api/auth/me');
}
const login = async p => { await p.plain('GET', '/api/auth/password-policy'); must(await p.plain('POST', '/api/auth/login', { email: p.who.email, password: SECRET }), 'sign-in of the day'); };
async function day(n, hour = '09:00', month = 11) {
  now = `2026-${month}-${String(n).padStart(2, '0')}`;
  const at = new Date(`${now}T${hour}:00+01:00`);
  execFileSync(join(HERE, 'clock.sh'), ['set', now, hour]);
  clock.shift = at - Date.now();
  for (const p of web) { await p.context.clock.setSystemTime(at); await enter(p); }
  console.log(`\n── ${day_(now)} ${hour}`);
}
const day_ = d => d.split('-').reverse().join('/');
const good = (who, did, says, right) => t.add('good', who, `${day_(now).slice(0, 5)} ${did}`, says, right), odd = (who, did, says, right) => t.add('mistake', who, `${day_(now).slice(0, 5)} ${did}`, says, right);
const shot = async (who, name, near) => { if (SHOTS) await who.shot(`409-${name}`, SIZES, near); };
const read = async (who, name, path, near, ...words) => {
  await who.go(path);
  const text = (await who.text()).replace(/\s+/g, ' '), missing = words.filter(x => !text.includes(x));
  t.add('same', who.who.name, `${day_(now).slice(0, 5)} reads ${path.split('?')[0].replace(/[0-9a-f-]{36}/g, '…')}`, missing.length ? `absent : ${missing.join(' ; ')}` : words.join(' ; '), !missing.length);
  await shot(who, name, near);
};
const one = text => sql(text).split('\n')[0];

// ── Sunday 1: the company, the plan, the two contracts ─────────────────────────────────────
await day(1);
const co = company('SOC-A'), { people } = co, site = co.siteA, line = id(), contract = co.contracts.st1;
const [boss, checker, project, finance] = [await Person.signIn(people.gerant), await Person.signIn(people.conducteur), await Person.signIn(people.chefProjet), await Person.signIn(people.finance)];
web.push(boss, checker, project, finance);
const chief = await Phone.signIn(people.chefChantier);
await day(1, '09:10');
sql(`update project_member set can_upload = true where project_id = '${site}' and user_id = '${people.chefChantier.id}'`);
const version = one(`insert into bordereau_version (org_id, project_id, version_no, label, status) values ('${co.org}', '${site}', 1, 'Initial', 'ACTIVE') returning id`);
const article = (no, n, name, unit, quantity, price) => one(`insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values ('${co.org}', '${version}', '${no}', ${n}, '${name}', '${unit}', ${quantity}, ${price}) returning article_id`);
const dig = article('3.1', 1, 'Fouille en tranchée', 'm3', 900, 10.375), hard = article('3.2', 2, 'Fouille en rocher', 'm3', 200, 45.65), pipe = article('4.1', 3, 'Conduite posée DN 160', 'ML', 800, 148.75);
const client = one(`insert into party (org_id, type, name) values ('${co.org}', 'OTHER', 'Client A') returning id`);
const market = must(await boss.post('/api/markets', { projectId: site, partyId: client, reference: 'M-1', signedOn: today(-60), vatRate: 19, retentionRate: 10, retentionBase: 'TTC', rsRate: 0, vatWithholdingRate: 0, advanceAmount: 0, advanceRecoveryRate: 0 }), 'market').id;
sql(`update sub_contract_line set code = '1', designation = 'Conduite', article_id = '${pipe}', quantity = 800, unit_price = 118.5 where contract_id = '${contract}'`);
for (const [n, name, price, a] of [[2, 'Fouille', 6.125, dig], [3, 'Supplément rocher', 20.25, hard]]) sql(`insert into sub_contract_line (org_id, contract_id, position, code, designation, unit, quantity, unit_price, article_id, created_by) values ('${co.org}', '${contract}', ${n}, '${n}', '${name}', 'm3', 900, ${price}, '${a}', '${people.gerant.id}')`);
must(await checker.put('/api/places/lines', { id: line, projectId: site, name: 'Conduite 1', text: 'Point;PK;Latitude;Longitude;Profondeur;Diamètre\nP1;0;36,8000;10,1800;1,30;160\nP2;60;36,8005;10,1800;1,55;160\nP3;100;36,8009;10,1800;1,675;160\nP4;200;36,8018;10,1800;1,675;160', version: null }), 'line');
const price = async (name, way, pay, ordinary) => {
  await boss.page.locator('hydra-rock-price li', { hasText: name }).getByRole('button', { name: 'Dire le prix' }).click();
  await boss.page.getByRole('radio', { name: way }).click();
  await boss.page.locator('#rp-rock').selectOption({ label: pay });
  if (ordinary) await boss.page.locator('#rp-dig').selectOption({ label: ordinary });
  await boss.press('Enregistrer'); await boss.quiet();
};
await boss.go(`/avancement?chantier=${site}&vue=rocher`);
await price('marché M-1', 'Prix entier', '3.2 — Fouille en rocher (au m³)', '3.1 — Fouille en tranchée (au m³)');
await price('CT-1', 'Supplément', '3 — Supplément rocher (au m³)');
good('Gérante', 'says the price of the rock: whole for the client, a supplement for the subcontractor', one(`select string_agg(way, ' ' order by way) from lin_rock_price where org_id = '${co.org}'`), (await boss.text()).includes('enlevés de « 3.1'));
await shot(boss, '01-prix-du-rocher', 'h2:has-text("Prix du rocher")');

// ── The phone of the chef de chantier ──────────────────────────────────────────────────────
let drawn = 0;
const jpeg = async words => {
  if (process.env.PHOTO) return Buffer.concat([readFileSync(process.env.PHOTO), Buffer.from([drawn++])]);
  const p = await boss.context.newPage();
  await p.setContent(`<body style="margin:0;background:#a9845b;font:700 34px sans-serif;color:#fff"><div style="margin:120px 0;height:90px;background:#1f3a5f;padding:20px">${words}</div>`);
  const b = await p.screenshot({ type: 'jpeg', quality: 60, clip: { x: 0, y: 0, width: 640, height: 360 } });
  await p.close();
  return b;
};
const sends = async (place, more = {}) => {
  const e = { id: id(), projectId: site, kind: 'WORK', capturedAt: new Date(clock.now()).toISOString(), files: 1, place: { lineId: line, pictured: true, ...place }, ...more };
  must(await chief.send(e), 'send');
  const b = await jpeg(`Conduite 1, ${place.step}, ${place.fromPk ?? ''} ${place.toPk}`);
  must(await chief.file(e.id, { buffer: b }, id(), print(b), 'PHOTO'), 'photo');
  return e.id;
};
const phone = async () => (await chief.call('GET', '/api/mobile/places')).json.sites.find(s => s.id === site);
const accept = (who, entry, a, measure) => who.post(`/api/places/stretches/${entry}/accept`, { team: contract, lines: [{ articleId: a, measure, quantity: null }] });
const counted = a => num(one(`select coalesce(sum(done_quantity), 0) from site_work_done where project_id = '${site}' and article_id = '${a}'`));

// ── Tuesday 3 and Wednesday 4: the trench, and a rock over two days ─────────────────────────
await day(3, '15:00');
const first = await sends({ step: 'Tranchée', fromPk: 0, toPk: 48 }), begins = await sends({ step: 'Tranchée', rock: 'BEGIN', toPk: 40 });
await day(4, '07:30');
good('Chef de chantier', 'the day after, his phone still says that the rock of yesterday is open', JSON.stringify((await phone()).rocks), (await phone()).rocks.length === 1);
await day(4, '16:00');
await sends({ step: 'Tranchée', rock: 'END', rockId: begins, toPk: 60 });
const second = await sends({ step: 'Tranchée', fromPk: 48, toPk: 100 });
good('Chef de chantier', 'the rock ends at 60 m: 20 m over two days', JSON.stringify((await phone()).rockToMeasure), (await phone()).rocks.length === 0 && (await phone()).rockToMeasure.length === 1);

// ── Thursday 5: accepted ───────────────────────────────────────────────────────────────────
await day(5);
await checker.go(`/avancement?chantier=${site}&vue=verifier`);
await checker.see('Tranchée, 48 m');
await shot(checker, '02-a-verifier');
await checker.page.locator('.wait').getByRole('link', { name: 'Vérifier' }).last().click();
await checker.see('Tous ses articles en une fois');
const from48 = (await checker.text()).includes('52 m');
if (!from48) { await checker.go(`/avancement?chantier=${site}&vue=verifier`); await checker.page.locator('.wait').getByRole('link', { name: 'Vérifier' }).first().click(); await checker.see('Tous ses articles en une fois'); }
await shot(checker, '03-verifier-52-m');
must(await accept(checker, first, dig, 'TRENCH'), 'accept 48 m');
must(await accept(checker, second, dig, 'TRENCH'), 'accept 52 m');
good('Conducteur', 'accepts 0 to 48 m, then 48 to 100 m', `${counted(dig)} m³`, same(counted(dig), +(HAND.trench1 + HAND.trench2).toFixed(2)));
await checker.go(`/avancement?chantier=${site}&vue=rocher`);
await checker.press('Mesurer'); await shot(checker, '04-mesurer-le-rocher');
await checker.press('Enregistrer la mesure'); await checker.quiet();
good('Conducteur', 'measures the rock with the chef de chantier', (await checker.text()).match(/Mesuré[^\n]*/)?.[0], /Mesuré/.test(await checker.text()));

// ── Monday 9 and Tuesday 10: a refusal, then a correction ──────────────────────────────────
await day(9, '16:00');
const dark = await sends({ step: 'Tranchée', fromPk: 100, toPk: 130 });
await day(10);
await checker.go(`/terrain/${dark}`);
await checker.press('Refuser…');
await checker.page.getByRole('button', { name: 'Photo illisible' }).click();
await shot(checker, '05-refuser', 'app-refusal');
await checker.press('Confirmer le refus'); await checker.quiet();
const back = await chief.mine(dark);
odd('Conducteur', 'the photo is too dark: refused, and the phone says why', `${back.state} ${back.reason}`, back.state === 'REFUSED' && back.reasonCode === 'PHOTO_UNCLEAR' && same(counted(dig), 96));
await day(10, '11:00');
const again = await sends({ step: 'Tranchée', fromPk: 100, toPk: 130 }, { correctsId: dark });
await day(10, '15:00');
await checker.go(`/avancement?chantier=${site}&vue=verifier`);
await checker.page.locator('.wait').getByRole('link', { name: 'Vérifier' }).first().click();
await checker.see('Tous ses articles en une fois');
await checker.press('Corriger l\'endroit');
await checker.page.getByLabel('Jusqu\'au point').selectOption('P3');
await checker.page.locator('#sc-tm').fill('26');
await checker.see('vous acceptez 26 m');
await checker.page.getByLabel('Motif pour continuer').fill('Mesuré avec le chef : 126 et non 130');
await checker.page.locator('[aria-busy=false]').waitFor();
await shot(checker, '06-corriger-126', '#cp-reason');
await checker.press(/^Accepter/); await checker.quiet();
odd('Conducteur', 'the new photo is good, but the trench stops at 126 m: corrected with a reason', `${counted(dig)} m³`, same(counted(dig), HAND.trench) && one(`select status from site_entry where id = '${again}'`) === 'ACCEPTED');

// ── Thursday 12: the client says yes ───────────────────────────────────────────────────────
await day(12);
await boss.go(`/avancement?chantier=${site}&vue=rocher`);
await boss.press('La réponse du client');
await boss.page.getByRole('radio', { name: 'Accepté' }).click();
await boss.page.locator('#ra-agent').fill('Agent du client');
await boss.page.locator('input[type=file]').last().setInputFiles({ name: 'page-signee.jpg', mimeType: 'image/jpeg', buffer: await jpeg('Page signée') });
await shot(boss, '07-reponse-du-client');
await boss.press('Enregistrer la réponse'); await boss.see('par Agent du client'); await boss.go(`/avancement?chantier=${site}&vue=rocher`);
good('Gérante', 'writes the answer of the client, with the page he signed', (await boss.text()).match(/Agent du client[^\n]*/)?.[0], (await boss.text()).includes('Agent du client'));

// ── Tuesday 17 to Friday 20: the pipe ──────────────────────────────────────────────────────
await day(17, '16:00');
const laid = await sends({ step: 'Pose', fromPk: 0, toPk: 70 });
await day(20, '16:00');
const rest = await sends({ step: 'Pose', fromPk: 70, toPk: 126 });
await day(21);
for (const e of [laid, rest]) must(await accept(checker, e, pipe, 'PIPE'), 'accept the pipe');
good('Conducteur', 'accepts the pipe: 70 m, then 56 m', `${counted(pipe)} m`, same(counted(pipe), HAND.pipe));
await checker.go(`/avancement?chantier=${site}&vue=lignes`); await shot(checker, '08-avancement');

// ── Monday 30: the two papers, prepared together ───────────────────────────────────────────
await day(30);
await project.go(`/papiers-du-mois?chantier=${site}&au=${now}`);
let says = (await project.text()).replace(/\s+/g, ' ');
good('Chef de projet', '« Papiers du mois »: both papers with their amounts', `${fr(HAND.his.works)} and ${fr(HAND.bill.works)}`, says.includes(fr(HAND.his.works)) && says.includes(fr(HAND.bill.works)));
await shot(project, '09-papiers-du-mois');
await project.press(/Préparer les \d+ brouillons/); await project.see('2 brouillons préparés');
await shot(project, '10-brouillons', 'text=Ouvrir le brouillon');
const attach = one(`select id from sub_attachment where contract_id = '${contract}'`), bill = one(`select id from mkt_decompte where market_id = '${market}'`);
const state = () => `${one(`select status from sub_attachment where id = '${attach}'`)} ${one(`select status from mkt_decompte where id = '${bill}'`)}`;
good('HYDRA', 'nothing is validated and nothing is issued alone', state(), state() === 'DRAFT DRAFT');
// T412: the chantier, the papers and the money, weighed.
const weigh = async () => must(await project.get(`/api/month-equal?projectId=${site}&end=${now}`)), differs = async () => (await weigh()).rows.filter(r => r.state === 'DIFFERENT');
let gaps = await differs();
odd('HYDRA', '« Égal ou pas ? » before the papers: six lines accepted, on no paper yet', gaps.map(r => `${r.name} ${r.label} ${r.gap}`).join(', '), (await weigh()).verdict === 'DIFFERENT' && gaps.length === 6 && gaps.every(r => r.why.includes('le brouillon n°1 attend')));
const sign = async (table, path, button, name) => {
  await project.go(path);
  await project.press(/Reprendre le brouillon|Ouvrir le brouillon/); await project.quiet();
  const reason = project.page.getByLabel(/Motif/);
  if (await reason.count()) await reason.first().fill('Mesuré ensemble sur le chantier');
  await shot(project, name);
  await project.press(button);
  for (let n = 0; n < 40 && one(`select count(*) from ${table} where status = 'DRAFT'`) !== '0'; n++) await wait(250);
  await project.quiet();
};
await sign('sub_attachment', `/sous-traitants/${contract}?onglet=attachements`, 'Enregistrer et valider', '11-attachement');
await sign('mkt_decompte', `/marches/${market}?onglet=decomptes`, 'Enregistrer et émettre', '12-decompte');
good('Chef de projet', 'validates the attachement and issues the décompte', state(), state() === 'VALIDATED ISSUED');
await read(project, '12b-egal', `/egal?chantier=${site}&au=${now}`, null, 'Égal', 'Chaque travail accepté est sur un papier', fr(HAND.his.net), fr(HAND.bill.net));
good('HYDRA', '« Égal ou pas ? » after the papers', (await weigh()).verdict, (await weigh()).verdict === 'EQUAL');

const account = async () => must(await project.get(`/api/subcontracts/${contract}`)), deal = async () => must(await project.get(`/api/markets/${market}`));
let k = (await account()).account, m = (await deal()).account;
const lines = (await account()).lines.map(l => `${l.designation} ${l.done}`).join(', ');
good('HYDRA', 'the quantities of the subcontractor', lines, (await account()).lines.every(l => same(l.done, { Conduite: HAND.pipe, Fouille: HAND.trench, 'Supplément rocher': HAND.rock }[l.designation])));
good('HYDRA', 'the quantities of the client', (await deal()).lines.map(l => `${l.designation} ${l.done}`).join(', '), (await deal()).lines.filter(l => num(l.done)).every(l => same(l.done, { 'Conduite posée DN 160': HAND.pipe, 'Fouille en tranchée': HAND.clientDig, 'Fouille en rocher': HAND.rock }[l.designation])) && (await deal()).lines.filter(l => num(l.done)).length === 3);
good('HYDRA', 'the account of the subcontractor: works, TVA, TTC, retention, left', `${k.works} ${k.vat} ${k.worksTtc} ${k.retention} ${k.left}`, same(k.works, HAND.his.works) && same(k.vat, HAND.his.vat) && same(k.worksTtc, HAND.his.ttc) && same(k.retention, HAND.his.kept) && same(k.left, HAND.his.net));
good('HYDRA', 'the account of the client: works, left', `${m.worksHt} ${m.left}`, same(m.worksHt, HAND.bill.works) && same(m.left, HAND.bill.net));
await read(project, '13-compte-sous-traitant', `/sous-traitants/${contract}`, null, fr(HAND.his.works), fr(HAND.his.vat), fr(HAND.his.kept), fr(HAND.his.net));
await read(project, '14-compte-client', `/marches/${market}`, null, fr(HAND.bill.works), fr(HAND.bill.net));
await read(project, '15-calcul-du-decompte', `/marches/${market}?onglet=decomptes`, null, fr(HAND.bill.works), fr(HAND.bill.vat), fr(HAND.bill.ttc), fr(HAND.bill.kept), fr(HAND.bill.net));
const paper = await project.context.request.get(`/api/subcontracts/attachments/${attach}/paper.pdf`);
good('Chef de projet', 'prints the attachement to sign', `${paper.status()}`, paper.status() === 200 && (await paper.body()).subarray(0, 4).toString() === '%PDF');
await read(project, '15b-preuves-du-decompte', `/dossier/decompte/${bill}`, null, '126 ML', fr(HAND.clientDig, 2));

// ── December: the money ────────────────────────────────────────────────────────────────────
await day(3, '09:00', 12);
await finance.go(`/sous-traitants/${contract}`); await shot(finance, '16-a-payer');
const pay = must(await finance.post('/api/cash/operations', { key: id(), kind: 'OUT', send: true, amount: HAND.his.net, date: today(), fromPotId: co.bank, projectId: site, partyId: co.st1, label: 'Situation de novembre', moneyKind: null, paymentMode: 'VIREMENT', paymentRef: 'V-1', noInvoiceReason: 'Document à venir' }), 'payment').id;
await boss.go(`/tresorerie/operations/${pay}`); await shot(boss, '17-demande-de-paiement');
await approveAll(pay, 'CASH_MOVEMENT', project, finance, boss);
await day(15, '09:00', 12);
const got = must(await finance.post('/api/cash/operations', { key: id(), kind: 'IN', send: false, amount: HAND.bill.net, date: today(), toPotId: co.bank, projectId: site, partyId: client, label: 'Décompte 1', moneyKind: null, paymentMode: 'VIREMENT', paymentRef: 'V-2' }), 'receipt').id;
must(await boss.post(`/api/cash/movements/${got}/post`), 'receipt posted');
k = (await account()).account; m = (await deal()).account;
good('Finance', 'the subcontractor is paid, the client paid', `reste ${k.left} et ${m.left}`, same(k.paid, HAND.his.net) && same(k.left, 0) && same(m.left, 0));
const pot = must(await finance.get(`/api/cash/pots/${co.bank}/balance`)).balance, dash = must(await boss.get(`/api/cash/insight/dashboard/projects/${site}`));
good('HYDRA', 'the bank', pot, same(pot, HAND.bank));
good('HYDRA', 'the page of the chantier: cost, in, out, margin', `${dash.cost} ${dash.in} ${dash.out} ${dash.account.margin.amount}`, same(dash.cost, HAND.his.works) && same(dash.in, HAND.bill.net) && same(dash.out, HAND.his.net) && same(dash.account.margin.amount, HAND.margin));
await read(boss, '18-chantier', `/projects/${site}/tableau`, null, fr(HAND.his.works, 0));
await read(boss, '19-sous-traitant-paye', `/sous-traitants/${contract}`, null, fr(HAND.his.net));
await read(boss, '20-client-paye', `/marches/${market}`, null, fr(HAND.bill.works));

// ── One wrong line, found and named (T412) ─────────────────────────────────────────────────
good('HYDRA', '« Égal ou pas ? » once everybody is paid: only the retentions wait', (await weigh()).rows.filter(r => r.state === 'WAITS').map(r => `${r.label} ${r.left}`).join(', '),
  (await weigh()).verdict === 'EQUAL' && (await weigh()).rows.filter(r => r.state === 'WAITS').every(r => r.part === 'RETENTION') && (await weigh()).rows.some(r => same(r.left, HAND.his.kept)) && (await weigh()).rows.some(r => same(r.left, HAND.bill.kept)));
const wrongLine = (await account()).lines.find(l => l.designation === 'Conduite').id;
const extra = must(await project.post(`/api/subcontracts/${contract}/attachments`, { periodEnd: today(), lines: [{ contractLineId: wrongLine, quantity: HAND.tooMuch }] }), 'a wrong attachement').id;
must(await project.post(`/api/subcontracts/attachments/${extra}/validate?version=0`, { reason: 'Écrit de mémoire' }), 'validated');
gaps = await differs();
odd('HYDRA', '10 m typed by memory on a second attachement: « pas égal », the line and its price', gaps.map(r => `${r.name}, ${r.label} : ${r.gap} ${r.unit}, ${r.amount} TND. ${r.why}`).join(' | '),
  gaps.length === 1 && gaps[0].label.includes('Conduite') && same(gaps[0].gap, -HAND.tooMuch) && same(gaps[0].amount, -HAND.tooMuchPrice));
await read(project, '21-pas-egal', `/egal?chantier=${site}&au=${now}`, null, 'Pas égal', `${HAND.tooMuch} ${gaps[0]?.unit} de plus sur les papiers`, fr(HAND.tooMuchPrice));

if (t.end(boss, checker, project, finance)) process.exitCode = 1;
await done();
