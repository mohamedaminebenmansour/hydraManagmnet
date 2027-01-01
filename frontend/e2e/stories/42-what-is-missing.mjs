/**
 * T42 (docs/modules/period/ce-qui-manque.md): what is missing before a subcontractor works, and before the month closes.
 * Played by the gérante, the chef de projet, the finance person and the chef de chantier. Invented data only.
 */
import { Person, Table, company, done, id, must, sql, today } from './lib.mjs';

const t = new Table('42-what-is-missing'), co = company('SOC-42 Travaux');
const P = co.people, boss = await Person.signIn(P.gerant), chef = await Person.signIn(P.chefProjet), finance = await Person.signIn(P.finance), site = await Person.signIn(P.chefChantier);
const both = (p, name, near) => p.shot(`42-${name}`, [1280, 390], near);
const ready = async (p, c) => (await p.get(`/api/subcontracts/${c}/proofs/ready`)).json;
const start = async p => (await p.get('/api/home')).json.lines.find(l => l.code === 'SUB_START');
const flat = s => s.replace(/\s+/g, ' ');

// ── Before the work of a subcontractor ──
const c = co.contracts.st1;
await chef.go(`/sous-traitants/${c}`);
await chef.see('Avant de commencer');
await both(chef, '1-avant-de-commencer');
let r = await ready(chef, c);
t.add('good', 'Chef de projet', 'opens the contract of ST-1 before the work', `${r.missing.length} things: ${r.missing.map(m => m.text).join(' ')}`, r.missing.length === 5 && !r.started);
t.add('good', 'Chef de projet', 'nobody said when he starts: is « Accueil » quiet?', (await start(chef)) ? 'a line' : 'no line', !(await start(chef)));
must(await chef.put(`/api/subcontracts/${c}/facts`, { facts: [{ kind: 'START', answer: 'VALUE', choice: ['DAY'], day: today(5) }], rev: null }), 'start');
const line = await start(chef);
t.add('good', 'Chef de projet', 'the contract says that he starts in 5 days', `« Accueil » : ${line?.count} contract, ${line?.oldest}`, line?.count === 1 && line.target === c);
await chef.go('/'); await chef.see('il manque des choses pour commencer');
await both(chef, '2-accueil', 'text=il manque des choses pour commencer');
await chef.page.getByText('il manque des choses pour commencer').first().click(); await chef.see('Avant de commencer'); await chef.quiet();
t.add('good', 'Chef de projet', 'one press on the line of « Accueil »', flat(await chef.text()).match(/Il commence [^.]*\./)?.[0] ?? 'not there', /Il commence le .*dans 5 jours\./.test(flat(await chef.text())));
const guarantee = chef.page.locator('app-contract-ready li', { hasText: 'garantie' });
await guarantee.getByRole('button').click(); await chef.page.waitForTimeout(1300);
await both(chef, '3-la-garantie');
t.add('good', 'Chef de projet', 'presses « Répondre » beside the guarantee', 'the part « Garantie » is on the screen', await chef.page.locator('#ct-guarantee').evaluate(e => e.getBoundingClientRect().top < innerHeight && e.getBoundingClientRect().bottom > 0));
must(await chef.put(`/api/subcontracts/${c}/papers/guarantee`, { answer: 'NOT_NEEDED', version: 0 }), 'guarantee');
r = await ready(chef, c);
t.add('good', 'Chef de projet', 'answers that no guarantee is needed', `${r.missing.length} things left, the guarantee left alone`, r.missing.length === 4 && !r.missing.some(m => m.code === 'GUARANTEE'));
t.add('good', 'Chef de chantier', 'is he asked something more?', `contract page ${(await site.get(`/api/subcontracts/${c}/proofs/ready`)).status}, « Accueil » ${(await start(site)) ? 'a line' : 'no line'}`, (await site.get(`/api/subcontracts/${c}/proofs/ready`)).status === 403 && !(await start(site)));

const lineId = (await chef.get(`/api/subcontracts/${c}`)).json.lines[0].id;
const first = must(await chef.post(`/api/subcontracts/${c}/attachments`, { periodEnd: today(), lines: [{ contractLineId: lineId, quantity: 10 }] }), 'attachement').id;
must(await boss.put('/api/controls/SUB_NOT_READY', { mode: 'REASON', fromAmount: 0, limit: 7 }), 'setting');
r = await boss.post(`/api/subcontracts/attachments/${first}/validate?version=0`);
t.add('mistake', 'Gérante', 'validates the first attachement although the contract was never signed (the company asks a reason)', `${r.status} ${r.says}`, r.code === 'CONTROL_REASON_NEEDED');
r = await boss.post(`/api/subcontracts/attachments/${first}/validate?version=0`, { reason: 'Le contrat signé arrive lundi' });
t.add('good', 'Gérante', 'writes why', `${r.status}; kept: ${sql(`select reason from control_pass where org_id = '${co.org}' and code = 'SUB_NOT_READY'`)}`, r.status === 200);
t.add('good', 'Chef de projet', 'the next morning, « Accueil »', (await start(chef)) ? 'a line' : 'quiet: it was said at the attachement', !(await start(chef)));
await chef.go(`/sous-traitants/${c}`); await chef.see('Il travaille déjà');
await both(chef, '4-il-travaille-deja');

// ── Before the month closes ──
const now = today(), last = (d => { d.setUTCDate(0); return d.toISOString().slice(0, 10); })(new Date(now + 'T12:00:00Z')), month = last.slice(0, 7);
const codes = async () => (await boss.get(`/api/periods/review?month=${month}`)).json.warnings.map(w => w.code);
const slip = { id: id(), projectId: co.siteA, day: last, reference: 'BL-77', signer: 'US', supplierPartyId: co.supplier, lines: [{ itemId: co.tube, uom: 'ML', onPaper: 40, counted: 40 }] };
must(await site.form('/api/receptions', 'delivery', slip, 'paper', [{ name: 'bl.png', mimeType: 'image/png', buffer: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64') }]), 'delivery');
sql(`insert into site_message (id, org_id, project_id, source, sender_id, said_at, said_how, added_by) values ('${id()}', '${co.org}', '${co.siteA}', 'SAID', '${P.chefChantier.id}', '${last} 09:00+01', 'PHONE', '${P.chefChantier.id}')`);
must(await boss.put('/api/periods/compare', { month, lines: [{ kind: 'POT_END', refId: co.bank, excel: 49000, cause: null }] }), 'excel');
const seen = await codes();
t.add('mistake', 'Gérante', 'opens « Valider le mois »: a delivery has no invoice, a message is not finished, the Excel says 49 000', seen.filter(x => x.startsWith('MONTH_')).join(', '), ['MONTH_DELIVERY', 'MONTH_MESSAGE', 'MONTH_EXCEL'].every(x => seen.includes(x)));
await boss.go(`/clotures/${month}`); await boss.see('livraison sans facture');
await both(boss, '5-valider-le-mois');
await boss.page.getByText('Voir la livraison').click(); await boss.quiet();
t.add('good', 'Gérante', 'one press on « Voir la livraison »', new URL(boss.page.url()).pathname.replace(/[0-9a-f-]{36}/, '…'), boss.page.url().includes('/stock/receptions/') && (await boss.text()).includes('BL-77'));

must(await boss.put('/api/controls/MONTH_DELIVERY', { mode: 'REASON', fromAmount: 0, limit: null }), 'setting');
await boss.go('/entreprise?onglet=controles'); await boss.see('Avant de clôturer le mois');
await both(boss, '6-reglage', 'text=Avant de clôturer le mois');
t.add('good', 'Gérante', 'sets « Livraison sans facture » to « Demander un motif »', 'the lines of the month are among the controls', (await boss.get('/api/controls')).json.controls.filter(s => s.group === 'MONTH').length >= 4);
r = await finance.get(`/api/periods/review?month=${month}`);
t.add('good', 'Finance', 'looks at the month', `${r.status}`, [200, 403].includes(r.status));
await boss.go(`/clotures/${month}`); await boss.see('Motif demandé');
const button = boss.page.getByRole('button', { name: /Valider et clôturer/ });
t.add('mistake', 'Gérante', 'wants to close without writing anything', (await button.isDisabled()) ? 'the button waits for the reason' : 'the button works', await button.isDisabled());
r = await boss.post('/api/periods/close', { month, projectId: null });
t.add('mistake', 'Gérante', 'the same, by the server', `${r.status} ${r.code}`, r.code === 'CONTROL_REASON_NEEDED');
await boss.page.locator('#mr-why').fill('La facture arrive lundi');
await both(boss, '7-le-motif', '#mr-why');
const two = boss.post('/api/periods/close', { month, projectId: null, forceReason: 'La facture arrive lundi' });
await button.click(); r = await two; await boss.quiet();
t.add('mistake', 'Gérante', 'closes from two tabs at the same second', `closed ${sql(`select count(*) from period_close where org_id = '${co.org}'`)} time`, sql(`select count(*) from period_close where org_id = '${co.org}'`) === '1');
await boss.go(`/clotures/${month}`); await boss.see('Ce qui manquait à la clôture');
await both(boss, '8-mois-cloture');
r = (await boss.get(`/api/periods/review?month=${month}`)).json.missing;
t.add('good', 'Gérante', 'opens the closed month', `« ${r.reason} » : ${r.lines.join(' ')}`, r.reason === 'La facture arrive lundi' && r.lines.length >= 3);

t.end(boss, chef, finance, site);
await done();
