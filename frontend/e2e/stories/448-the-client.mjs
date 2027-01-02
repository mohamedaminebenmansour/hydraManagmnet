/**
 * T448 (ROAD-16 step 8): the money of a client, from the site to the bank. The attachement signed by him, two décomptes, a late payment, a letter, less money than asked, the retention and the guarantee, and beside it what we owe on the same chantier.
 *   eval "$(e2e/stories/stack.sh env 4)"; node e2e/stories/448-the-client.mjs       Invented people and amounts. « By hand » was written before the first run.
 */
import { Person, Table, approveAll, company, done, id, must, open, sql, today } from './lib.mjs';
import { fr, same } from './days.mjs';

// ── By hand ─────────────────────────────────────────────────────────────────────────────────
const H = {
  one: { works: 19500.000, vat: 3705.000, ttc: 23205.000, kept: 2320.500, net: 20884.500 },      // 200 ML × 97,500 ; 19 % ; 10 % kept on TTC
  two: { works: 11700.000, vat: 2223.000, ttc: 13923.000, kept: 1392.300, net: 12530.700 },      // 320 − 200 = 120 ML
  paid: 19384.500, left1: 1500.000,                                                              // he keeps 1 500 as a penalty and says it in a letter
  left: 14030.700, kept: 3712.800,                                                               // 1 500 + 12 530,700 ; 2 320,500 + 1 392,300
  bank: 73097.300,                                                                               // 50 000 + 19 384,500 + 3 712,800 (the retention, back against a guarantee)
  owe: 4760.000,                                                                                 // one invoice of a supplier on the same chantier: 4 000 + 760
};
const t = new Table('448-the-client'), say = r => `${r.status} ${r.code} ${r.says}`.trim(), ok = r => r.status < 300;
const line = (kind, who, did, says, right) => t.add(kind, who, did, says, right), money = (who, where, by, v) => line('same', who, `${where}: ${fr(by)} by hand`, v === null || v === undefined ? 'HYDRA says nothing' : fr(Number(v)), same(v, by));
await open(); const co = company('SOC-E Travaux'), P = co.people, one = q => sql(q).split('\n')[0], big = { width: 1440, height: 900 };
const [gerant, finance, chefProjet, metreur, chef] = await Promise.all([P.gerant, P.finance, P.chefProjet, P.metreur, P.chefChantier].map(p => Person.signIn(p, big)));
const paper = async words => { const p = await gerant.context.newPage(); await p.setContent(`<body style="margin:0;background:#e9e4d8;font:700 28px sans-serif"><div style="margin:24px;padding:24px;background:#fff;height:270px;white-space:pre-line">${words}`); const buffer = await p.screenshot({ type: 'jpeg', quality: 70, clip: { x: 0, y: 0, width: 640, height: 360 } }); await p.close(); return { name: 'papier.jpg', mimeType: 'image/jpeg', buffer }; };
const shot = async (p, name, path, words = [], near) => { await p.go(path); const text = (await p.text()).replace(/\s+/g, ' '), no = words.filter(x => !text.includes(x)); line('page', p.who.name, `reads ${path.split('?')[0].replace(/[0-9a-f-]{36}/g, '…')}`, no.length ? `absent: ${no.join(' ; ')}` : words.join(' ; ') || 'open', !no.length); if (process.env.SHOTS !== 'no') await p.shot(name, [1440, 390], near); };
const version = one(`insert into bordereau_version (org_id, project_id, version_no, label, status, created_by) values ('${co.org}', '${co.siteA}', 1, 'V1', 'ACTIVE', '${P.gerant.id}') returning id`);
const pipe = one(`insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values ('${co.org}', '${version}', '1', 1, 'Conduite DN 200', 'ML', 900, 97.5) returning article_id`);
const client = one(`insert into party (org_id, type, name) values ('${co.org}', 'OTHER', 'Client Un') returning id`);
const market = must(await gerant.post('/api/markets', { projectId: co.siteA, partyId: client, reference: 'M-E1', signedOn: today(-150), vatRate: 19, retentionRate: 10, retentionBase: 'TTC', rsRate: 0, vatWithholdingRate: 0, advanceAmount: 0, advanceRecoveryRate: 0 }), 'market').id;
const read = async (p = finance) => must(await p.get(`/api/markets/${market}`));

// ── Décompte 1: measured, signed, issued, filed, accepted
const bill = async (quantity, end, filed, accepted, H1, n, signed) => {
  const d = must(await metreur.post(`/api/markets/${market}/decomptes`, { periodEnd: end, lines: [{ key: pipe, quantity }] }), 'décompte').id;
  let r = await chefProjet.post(`/api/markets/decomptes/${d}/issue`, { version: 0 }); if (n === 1) line('warn', 'Chef Projet Un', 'issues a décompte that the client did not sign', say(r) + ', kept in the history: ' + sql(`select string_agg(mode || ' ' || code, ', ') from control_pass where subject_id = '${d}'`), sql(`select count(*) from control_pass where subject_id = '${d}' and code = 'ATTACHMENT_UNSIGNED'`) === '1');
  const s = await metreur.post(`/api/markets/decomptes/${d}/signed`, { signedOn: end, signatory: 'Ingénieur du client', inNameOf: 'Client Un', reference: `ATT-${n}`, lines: [{ key: pipe, quantity: signed }] }); line('good', 'Métreur Un', `the attachement ${n} signed by the client`, say(s), ok(s));
  if (ok(s)) { const f = await metreur.form(`/api/markets/signed/${s.json.id}/file`, 'nothing', {}, 'file', [await paper(`Attachement ${n}\n${quantity} ML\nsigné : Client Un`)]); line('good', 'Métreur Un', 'its photo', say(f), ok(f)); }
  if (!ok(r)) r = await chefProjet.post(`/api/markets/decomptes/${d}/issue`, { version: 0, reason: 'Mesuré avec le client' }); line('good', 'Chef Projet Un', `issues the décompte ${n}`, say(r), ok(r));
  const g = (await read()).decomptes.find(x => x.id === d).figures; money('Chef Projet Un', `décompte ${n}, works of the period`, H1.works, g.periodHt); money('Chef Projet Un', `décompte ${n}, TTC`, H1.ttc, g.periodTtc); money('Chef Projet Un', `décompte ${n}, kept`, H1.kept, g.retention); money('Chef Projet Un', `décompte ${n}, to receive`, H1.net, g.net);
  for (const [kind, day] of [['FILED', filed], ['ACCEPTED', accepted]]) must(await metreur.post(`/api/markets/decomptes/${d}/steps`, { kind, day }), kind);
  return d;
};
const d1 = await bill(200, today(-95), today(-90), today(-85), H.one, 1, 200), d2 = await bill(120, today(-35), today(-30), today(-25), H.two, 2, 320);
await shot(chefProjet, '448-01-decompte', `/marches/${market}?onglet=decomptes`, ['20 884,500']);

// ── Late: who is told, the letter
const home = must(await finance.get('/api/home')).lines.map(l => l.code); console.log('home finance', home.join(' '));
const late = (await read()).life.bills.find(b => b.id === d1); line('good', 'Finance Un', 'the décompte 1 is 40 days late (85 days since it was accepted, 45 allowed)', JSON.stringify(late).slice(0, 210), /40/.test(JSON.stringify(late)));
const rem = await chefProjet.get(`/api/reminders?kind=CLIENT_BILL&id=${d1}`), txt = rem.json?.texts?.FR; line('good', 'Chef Projet Un', 'opens « Relancer »', `${rem.status} ${rem.json?.says ?? rem.says} — ${txt?.body?.slice(0, 160)}`, ok(rem) && /20[ \u202f\u00a0]884,500/.test(txt?.body ?? ''));
if (ok(rem)) { const w = await chefProjet.post('/api/reminders', { id: id(), kind: 'CLIENT_BILL', aboutId: d1, lang: 'FR', subject: txt.subject, body: txt.body, partyAddress: 'Avenue Exemple' }); line('good', 'Chef Projet Un', 'writes the letter', say(w), ok(w)); }
await shot(chefProjet, '448-02-relance', `/marches/${market}?onglet=decomptes`, []);

// ── He pays less than asked
const receive = async (amount, ref, label) => { const r = must(await finance.post('/api/cash/operations', { key: id(), kind: 'IN', send: false, amount, date: today(), toPotId: co.bank, projectId: co.siteA, partyId: client, label, paymentMode: 'VIREMENT', paymentRef: ref }), ref); must(await gerant.post(`/api/cash/movements/${r.id}/post`), 'post'); return r; };
const check = must(await finance.get('/api/cash/operations/check?' + new URLSearchParams({ kind: 'IN', amount: H.paid, toPotId: co.bank, projectId: co.siteA, partyId: client, date: today(), paymentMode: 'VIREMENT' }))), says = [...check.points, ...check.lines].map(x => x.text);
line('warn', 'Finance Un', 'types 19 384,500 for a décompte of 20 884,500: HYDRA says what stays', says.join(' | ').slice(0, 210), says.some(x => /1[ \u202f\u00a0]500,000/.test(x)));
await receive(H.paid, 'VC-1', 'Décompte 1, pénalité retenue 1 500');
let m = await read(); money('Finance Un', 'left on the décompte 1', H.left1, m.life.bills.find(b => b.id === d1).left); money('Finance Un', 'left to receive on the market', H.left, m.account.left); money('Finance Un', 'the retention he keeps', H.kept, m.account.retentionKept);
await finance.go(`/marches/${market}?onglet=decomptes&voir=${d1}`); await finance.press('Dire pourquoi il manque'); await finance.page.fill('#bill-note', 'Pénalité de retard, lettre du client'); await finance.press('Enregistrer la raison'); await finance.quiet();
line('good', 'Finance Un', 'writes why 1 500 is missing (a penalty of the client)', 'said on the décompte, kept in its steps', (await finance.text()).includes('Pénalité de retard, lettre du client')); await finance.shot('448-06-pourquoi-il-manque', [1440, 390], 'text=Pénalité de retard');
await shot(finance, '448-03-encaissement', `/marches/${market}?onglet=encaissements`, ['19 384,500']);

// ── The retention comes back against a guarantee
const caution = await gerant.post(`/api/markets/${market}/cautions`, { kind: 'RETENTION', bank: 'Banque X', reference: 'CAU-1', amount: H.kept, blocked: 0, issuedOn: today(-5), expectedOn: today(300), releasedOn: null, note: null, version: null }); line('good', 'Gérante Un', 'writes the guarantee of the bank', say(caution), ok(caution));
const back = await receive(H.kept, 'VC-2', 'Retenue rendue contre caution'), mark = await finance.put(`/api/markets/${market}/receipts/${back.id}/retention`, { yes: true }); line('good', 'Finance Un', 'says: this money is the retention', say(mark), ok(mark));
m = await read(); money('Finance Un', 'left to receive, the retention does not pay a décompte', H.left, m.account.left); const coming = must(await finance.get(`/api/markets/${market}/coming`)); money('Finance Un', 'the retention that is still with him', 0, coming.retention?.left ?? 0);
money('Gérante Un', 'the bank', H.bank, must(await gerant.get(`/api/cash/pots/${co.bank}/balance`)).balance); await shot(finance, '448-04-compte-du-client', `/marches/${market}?onglet=compte`, [fr(H.left)]);

// ── Beside it: what we owe on the same chantier
const f = must(await finance.post('/api/factures', { projectId: co.siteA, supplierPartyId: co.supplier, reference: 'FA-9', invoiceDate: today(-20), dueDate: today(10), amountHt: 4000, amountTva: 760, amountTtc: 4760, notes: null, lines: [{ description: 'Sable', qty: 1, uom: 'F', unitPrice: 4000, lineHt: 4000 }] }), 'invoice').id; must(await finance.post(`/api/factures/${f}/validate`, { reason: 'Livré au chantier' }), 'validate');
const dash = must(await gerant.get(`/api/cash/insight/dashboard/projects/${co.siteA}`));
line('good', 'Gérante Un', 'one page says: the client owes 14 030,700 and we owe 4 760,000 here', dash.sentence.join(' '), /doit encore 14.030,700/.test(dash.sentence.join(' ')) && /devez 4.760,000/.test(dash.sentence.join(' ')));
await shot(gerant, '448-05-le-chantier', `/projects/${co.siteA}`, [], 'text=à vos fournisseurs'); await shot(gerant, '448-06-on-nous-doit', '/tresorerie/a-payer/on-nous-doit', [fr(H.left1), fr(H.two.net)]); await shot(gerant, '448-07-a-payer', '/tresorerie/a-payer', [fr(H.owe)]);
let r = await chef.get(`/api/markets/${market}`); line('mistake', 'Chef Chantier Un', 'opens the market', say(r), r.status === 403);
const x = await finance.get('/api/markets/owed'); money('Finance Un', '« On nous doit », total', H.left, x.json?.totalAmount);
const bad = t.end(gerant, finance, chefProjet, metreur, chef); await done(); process.exit(bad ? 1 : 0);
