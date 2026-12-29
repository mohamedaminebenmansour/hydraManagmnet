/**
 * T367: the whole chain of the metres, from the photo of the chef de chantier to the décompte of the client, with what really happens: the same metres said twice, a hole, a correction after the signature,
 * money given back. Each page is then read, and each must say the same quantity and the same amount. docs/core/SCREEN-TESTS.md
 *   node e2e/stories/367-the-chain.mjs   (settings: top of lib.mjs; SHOTS=no takes no picture). About one minute. It ends with 1 when two pages differ.
 */
import { Person, Phone, Table, approveAll, company, done, id, must, print, sql, today } from './lib.mjs';

const t = new Table('367-la-chaine'), SHOTS = process.env.SHOTS !== 'no';
const num = v => Number(v ?? 0), same = (a, b) => Math.abs(num(a) - b) < 0.0005, fr = (n, d) => n.toLocaleString('fr-FR', { minimumFractionDigits: d, maximumFractionDigits: d }).replace(/\s/g, ' ');

// ── The figures, calculated here and never read in HYDRA ───────────────────────────────────
const HIS = 120, CLIENT = 150, VAT = 1.19, KEPT = 0.9;          // his price, the price of the client (HT), 19 %, 10 % kept
const FIRST = 140 + 40 + 60, TRUE = FIRST - 10;                 // 0→140, then 100→180 counts 40, a hole, then 200→260; the last one was 50, not 60
const paidFirst = +(FIRST * HIS * VAT * KEPT).toFixed(3), back = +(10 * HIS * VAT * KEPT).toFixed(3);

const co = company('SOC-A'), { people } = co, line = id();
const v = sql(`insert into bordereau_version (org_id, project_id, version_no, label, status) values ('${co.org}', '${co.siteA}', 1, 'V1', 'ACTIVE') returning id`).split('\n')[0];
sql(`insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values ('${co.org}', '${v}', '1', 1, 'Conduite posée', 'ML', 1000, ${CLIENT})`);
const pipe = sql(`select article_id from bordereau_line where version_id = '${v}'`), contract = co.contracts.st1;
sql(`update sub_contract_line set article_id = '${pipe}', quantity = 1000 where contract_id = '${contract}'`);
const his = sql(`select id from sub_contract_line where contract_id = '${contract}'`);
const client = sql(`insert into party (org_id, type, name) values ('${co.org}', 'OTHER', 'MO-A') returning id`).split('\n')[0];

const boss = await Person.signIn(people.gerant), checker = await Person.signIn(people.conducteur), chief = await Phone.signIn(people.chefChantier), project = await Person.signIn(people.chefProjet), finance = await Person.signIn(people.finance);
must(await boss.put('/api/places/lines', { id: line, projectId: co.siteA, name: 'T1', text: 'P1;0\nP2;100\nP3;200\nP4;300', version: null }), 'line');

// ── 1. The photo and the metres, from the phone ────────────────────────────────────────────
/** A true JPEG, drawn by the browser: a trench, a pipe, and the stretch. */
const drawn = async words => {
  const p = await boss.context.newPage();
  await p.setContent(`<body style="margin:0;background:#a9845b;font:700 40px sans-serif;color:#fff"><div style="margin:120px 0;height:90px;background:#1f3a5f;padding:20px">${words}</div>`);
  const jpeg = await p.screenshot({ type: 'jpeg', quality: 60, clip: { x: 0, y: 0, width: 640, height: 360 } });
  await p.close();
  return jpeg;
};
const say = async (from, to, more = {}) => {
  const e = { id: id(), projectId: co.siteA, kind: 'WORK', capturedAt: new Date().toISOString(), files: 1, place: { lineId: line, step: 'Pose', fromPk: from, toPk: to, pictured: true }, ...more };
  must(await chief.send(e), 'send');
  const jpeg = await drawn(`T1, ${from} à ${to} m`);
  must(await chief.file(e.id, { buffer: jpeg }, id(), print(jpeg), 'PHOTO'), 'photo');
  return e.id;
};
const a = await say(0, 140), b = await say(100, 180), c = await say(200, 260);
const ok = (page, says, right) => t.add('same', 'HYDRA', page, says, right), step = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const pose = async () => must(await checker.get(`/api/places?projectId=${co.siteA}`)).lines.find(l => l.id === line).steps.find(x => x.label === 'Pose');
let p = await pose();
step('Chef de chantier', 'three photos: 0 to 140, 100 to 180, 200 to 260', `vu ${p.seen} m`, same(p.seen, FIRST));
odd('Chef de chantier', 'the hole: nobody measured from 180 to 200', JSON.stringify(p.holes.map(h => [h.from, h.to])), p.holes.length === 1 && same(p.holes[0].from, 180) && same(p.holes[0].to, 200));
if (SHOTS) { await checker.go(`/avancement?chantier=${co.siteA}`); await checker.shot('367-1-avancement', [390, 1440]); }

// ── 2. The check: the same metres never count twice ────────────────────────────────────────
const accept = (e, quantity) => checker.post(`/api/field-entries/${e}/accept`, { work: { articleKey: pipe, quantity, contractId: contract } });
must(await accept(a, 140), 'accept 140');
let r = await accept(b, 80);
odd('Conducteur', 'accepts 80 m, 40 of them are already counted', `${r.status} ${r.says}`, r.status === 409 && r.code === 'STRETCH_PART');
if (SHOTS) { await checker.go(`/terrain/${b}`); await checker.shot('367-2-deja-compte', [390, 1440], 'app-field-decision'); }
must(await accept(b, 40), 'accept 40');
must(await accept(c, 60), 'accept 60');

// ── 3. The attachement, then the payment ───────────────────────────────────────────────────
const account = async () => must(await project.get(`/api/subcontracts/${contract}`));
const wanted = async quantity => must(await project.post(`/api/subcontracts/${contract}/attachments/preview?end=${today()}`, [{ contractLineId: his, quantity }]), 'preview').lines[0];
const attachement = async (quantity, reason) => {
  const l = await wanted(quantity), one = must(await project.post(`/api/subcontracts/${contract}/attachments`, { periodEnd: today(), lines: [{ contractLineId: his, quantity }], note: null }), 'attachement').id;
  const waits = must(await boss.get('/api/my-actions?type=SUB_ATTACHMENT')).items.map(x => x.subjectLabel);
  must(await project.post(`/api/subcontracts/attachments/${one}/validate?version=0`, { reason }), 'validate');
  return { one, l, waits };
};
const first = await attachement(FIRST, 'Mesuré avec lui');
step('Chef de projet', 'attachement n°1', `le chantier dit ${first.l.onSite}, prouvé ${first.l.proved}, en attente : ${first.waits}`, same(first.l.onSite, FIRST) && same(first.l.proved, FIRST) && first.waits.length === 1);
let k = (await account()).account;
step('HYDRA', 'what is left to pay to him', k.left, same(k.left, paidFirst));
const pay = must(await finance.post('/api/cash/operations', { key: id(), kind: 'OUT', send: true, amount: paidFirst, date: today(), fromPotId: co.bank, projectId: co.siteA, partyId: co.st1, label: 'Situation 1', moneyKind: null, paymentMode: 'VIREMENT', paymentRef: 'V-1', noInvoiceReason: 'Document à venir' }), 'payment').id;
const told = [boss, project, finance].map(async who => must(await who.get('/api/my-actions/decisions')).items.find(x => x.subjectId === pay)?.work).map(x => x.catch(() => null));
const work = (await Promise.all(told)).find(Boolean) ?? '';
step('Who approves', 'reads the metres that the payment pays', work, work.includes(`Attachement n°1 : ${FIRST} ML`));
await approveAll(pay, 'CASH_MOVEMENT', project, finance, boss);
k = (await account()).account;
step('Finance', 'the payment is made', `payé ${k.paid}, reste ${k.left}`, same(k.paid, paidFirst) && same(k.left, 0));

// ── 4. The correction after the signature, and the money given back ────────────────────────
const c2 = await say(200, 250, { correctsId: c });
const choice = must(await checker.get(`/api/field-entries/${c2}/options`));
odd('Chef de chantier', 'the last stretch was 50 m, not 60: he corrects it', `${choice.place.metres} m, ${choice.place.words}`, same(choice.place.metres, 50) && choice.corrected?.articleKey === pipe && choice.corrected?.contractId === contract);
must(await accept(c2, 50), 'accept 50');
p = await pose();
ok('« Avancement »: the metres accepted', `${p.accepted} m, trou ${JSON.stringify(p.holes.map(h => [h.from, h.to]))}`, same(p.accepted, TRUE) && p.holes.length === 1);
const second = await attachement(-10, 'Corrigé : 50 et non 60');
step('Chef de projet', 'attachement n°2 takes the 10 m back', `le chantier dit ${second.l.onSite}, avant ${second.l.before}`, same(second.l.onSite, TRUE) && same(second.l.before, FIRST) && same(second.l.proved, -10));
k = (await account()).account;
odd('HYDRA', 'he was paid for 10 m too many', `reste ${k.left}`, same(k.left, -back));
const given = must(await finance.post('/api/cash/operations', { key: id(), kind: 'IN', send: false, amount: back, date: today(), toPotId: co.bank, projectId: co.siteA, partyId: co.st1, label: 'Rendu', moneyKind: null, paymentMode: 'VIREMENT', paymentRef: 'V-2' }), 'refund').id;
must(await boss.post(`/api/cash/movements/${given}/post`), 'refund posted');

// ── 5. The décompte of the client ──────────────────────────────────────────────────────────
const market = must(await boss.post('/api/markets', { projectId: co.siteA, partyId: client, reference: 'M-1', signedOn: today(-60), vatRate: 19, retentionRate: 10, retentionBase: 'TTC', rsRate: 0, vatWithholdingRate: 0, advanceAmount: 0, advanceRecoveryRate: 0 }), 'market').id;
const bill = must(await project.post(`/api/markets/${market}/decomptes`, { periodEnd: today(), lines: [{ key: pipe, quantity: TRUE }] }), 'décompte').id;
must(await project.post(`/api/markets/decomptes/${bill}/issue`, { version: 0, reason: 'Mesuré avec le client' }), 'issue');

// ── 6. Every page: the same quantity, the same amount ──────────────────────────────────────
const worksHis = TRUE * HIS, worksClient = TRUE * CLIENT, due = +(worksHis * VAT * KEPT).toFixed(3);
const full = await account(), m = must(await project.get(`/api/markets/${market}`)), q = must(await boss.get(`/api/projects/${co.siteA}/quantities`)).rows[0], art = must(await boss.get(`/api/projects/${co.siteA}/articles/${pipe}`)), dash = must(await boss.get(`/api/cash/insight/dashboard/projects/${co.siteA}`));
const sheet = async (kind, one) => must(await boss.get(`/api/dossiers/${kind}/${one}/proofs`)).lines[0], s1 = await sheet('ATTACHMENT', first.one), s2 = await sheet('ATTACHMENT', second.one), sb = await sheet('BILL', bill);
ok('the contract', `${full.lines[0].done} ML, travaux ${full.account.works}, dû ${full.account.due}, payé ${full.account.paid}, reste ${full.account.left}`,
  same(full.lines[0].done, TRUE) && same(full.account.works, worksHis) && same(full.account.due, due) && same(full.account.paid, due) && same(full.account.left, 0));
ok('the proofs of the two attachements', `${s1.proved} + ${s2.proved}`, same(s1.proved + s2.proved, TRUE) && s1.without === null && s2.without === null);
ok('the proofs of the décompte', `${sb.proved}, ${sb.proofs.map(x => x.place)}`, same(sb.proved, TRUE) && sb.without === null && sb.proofs.every(x => x.photos.length === 1));
ok('« Quantités » of the chantier', `posé ${q.done}, dû ${q.due}, décompté ${q.billed}`, [q.done, q.due, q.billed].every(x => same(x, TRUE)) && same(q.dueAmount, worksHis) && same(q.billedAmount, worksClient) && q.gaps.length === 0);
ok('the page of the article', `posé ${art.laid.quantity}, décompté ${art.billed.quantity}, coût ${art.cost.cost}`, same(art.laid.quantity, TRUE) && same(art.billed.quantity, TRUE) && same(art.cost.cost, worksHis) && same(art.contracts[0].done, TRUE) && same(art.result.margin, worksClient - worksHis));
ok('the market', `${m.lines[0].done} ML, ${m.account.worksHt} HT, à recevoir ${m.account.left}`, same(m.lines[0].done, TRUE) && same(m.account.worksHt, worksClient) && same(m.account.left, +(worksClient * VAT * KEPT).toFixed(3)));
ok('the page of the chantier', `coût ${dash.cost}, sorti ${dash.out}, entré ${dash.in}, avance ${dash.advanced}`, same(dash.cost, worksHis) && same(dash.out - dash.in, due) && same(dash.advanced, 0) && same(dash.account.margin.amount, worksClient - worksHis));
const paid = must(await boss.get(`/api/cash/movements/${pay}/work`));
ok('the payment', `attachement n°${paid[0]?.number}, ${paid[0]?.lines[0].quantity} ML`, paid.length === 1 && paid[0].number === 1 && same(paid[0].lines[0].quantity, FIRST));
const paper = await boss.context.request.get(`/api/subcontracts/attachments/${second.one}/paper.pdf`);
ok('the paper to sign', `${paper.status()} ${paper.headers()['content-type']}`, paper.status() === 200 && (await paper.body()).subarray(0, 4).toString() === '%PDF');

// What a person reads, not only what the server answers
const read = async (name, path, ...words) => {
  await boss.go(path);
  const text = (await boss.text()).replace(/\s+/g, ' '), missing = words.filter(x => !text.includes(x));
  ok(`read on the screen: ${name}`, missing.length ? `absent : ${missing.join(' ; ')}` : words.join(' ; '), missing.length === 0);
  if (SHOTS) await boss.shot(`367-${name}`, [390, 1440]);
};
await read('3-contrat', `/sous-traitants/${contract}`, `${fr(worksHis, 3)}`, 'Reste à payer');
await read('4-travaux', `/sous-traitants/${contract}?onglet=travaux`, `${TRUE} ML`);
await read('5-dossier', `/dossier/attachement/${second.one}`, '−60 ML', '50 ML', 'T1 : de P3 à P3 + 50 m');
await read('6-marche', `/marches/${market}`, fr(worksClient, 3));
await read('7-article', `/projects/${co.siteA}/articles/${pipe}`, `${TRUE} ML`, 'ST-1 Terrassement');
await read('8-chantier', `/projects/${co.siteA}/tableau`, fr(worksHis, 0));
if (t.end(boss, checker, project, finance)) process.exitCode = 1;
await done();
