/**
 * T401 (docs/modules/line/prix-du-rocher.md): what each contract says about the rock, then the two papers, each with its price. Invented people and things only.
 *   node e2e/stories/401-price-of-the-rock.mjs   (settings: top of lib.mjs; SHOTS=no takes no picture). It ends with 1 when something is not as written.
 */
import { Person, Phone, Table, company, done, id, must, sql, today } from './lib.mjs';

const t = new Table('401-prix-rocher'), SHOTS = process.env.SHOTS !== 'no', SIZES = [390, 1440];
const co = company('SOC-A'), { people } = co, site = co.siteA, line = id(), rock = id();
const boss = await Person.signIn(people.gerant), checker = await Person.signIn(people.conducteur), chief = await Phone.signIn(people.chefChantier);
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const one = text => sql(text).split('\n')[0];
const version = one(`select id from bordereau_version where project_id = '${site}' and status = 'ACTIVE' limit 1`) || one(`insert into bordereau_version (org_id, project_id, version_no, label, status) values ('${co.org}', '${site}', 1, 'Initial', 'ACTIVE') returning id`);
const article = (no, name, quantity, price) => one(`insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values ('${co.org}', '${version}', '${no}', 900 + ${quantity}, '${name}', 'm3', ${quantity}, ${price}) returning article_id`);
const dig = article('3.1', 'Fouille en tranchée', 900, 10), hard = article('3.2', 'Fouille en rocher', 200, 45.5);
const party = (type, name) => one(`insert into party (org_id, type, name) values ('${co.org}', '${type}', '${name}') returning id`);
const gerant = people.gerant.id;
const market = one(`insert into mkt_market (org_id, project_id, party_id, reference, signed_on, created_by) values ('${co.org}', '${site}', '${party('OTHER', 'Client A')}', 'M-ROC', current_date - 60, '${gerant}') returning id`);
const contract = one(`insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values ('${co.org}', 'CT-ROC', 'Tranchée', '${site}', '${party('SUB', 'Terrassier A')}', '${gerant}') returning id`);
const his = (n, name, price, a) => one(`insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, article_id, created_by) values ('${co.org}', '${contract}', ${n}, '${name}', 'm3', 900, ${price}, '${a}', '${gerant}') returning id`);
his(1, 'Fouille', 6, dig); his(2, 'Supplément rocher', 20.25, hard);
sql(`insert into project_member (project_id, user_id, can_upload) values ('${site}', '${people.chefChantier.id}', true) on conflict (project_id, user_id) do update set can_upload = true`);
must(await checker.put('/api/places/lines', { id: line, projectId: site, name: 'Conduite 1', text: 'Point;PK;Profondeur;Diamètre\nP1;500;1,30;160\nP2;560;1,55;160\nP3;600;1,675;160', version: null }), 'line');
must(await checker.post('/api/places/rocks/measures', { id: rock, lineId: line, piece: null, from: 540, to: 560 }), 'rock');
const trench = { id: id(), projectId: site, kind: 'WORK', capturedAt: new Date(Date.now() - 60_000).toISOString(), articleId: dig, files: 0, place: { lineId: line, step: 'Tranchée', fromPk: 500, toPk: 600 } };
must(await chief.send(trench), 'send');
must(await checker.post(`/api/places/stretches/${trench.id}/accept`, { team: contract, lines: [{ articleId: dig, measure: 'TRENCH', quantity: null }] }), 'accept');

// ── Nothing is said: nothing is calculated ────────────────────────────────────────────────
const rocks = `/avancement?chantier=${site}&vue=rocher`, his_ = `/sous-traitants/${contract}`;
await boss.go(rocks);
await boss.see('Prix du rocher');
good('Gérante', 'nothing is said yet: HYDRA calculates nothing and says it', (await boss.text()).match(/Le contrat ne dit rien[^\n]*/)?.[0], (await boss.text()).includes('HYDRA ne calcule pas le rocher'));
if (SHOTS) await boss.shot('401-rien-dit', SIZES, 'h2:has-text("Prix du rocher")');

// ── The client: the whole price. The subcontractor: a supplement ──────────────────────────
const say = async (name, way, pay, ordinary) => {
  await boss.page.locator('hydra-rock-price li', { hasText: name }).getByRole('button', { name: 'Dire le prix' }).click();
  await boss.page.getByRole('radio', { name: way }).click();
  await boss.page.locator('#rp-rock').selectOption({ label: pay });
  if (ordinary) await boss.page.locator('#rp-dig').selectOption({ label: ordinary });
  if (SHOTS && ordinary) await boss.shot('401-dire-le-prix', SIZES);
  await boss.press('Enregistrer');
  await boss.quiet();
};
await say('marché M-ROC', 'Prix entier', '3.2 — Fouille en rocher (au m³)', '3.1 — Fouille en tranchée (au m³)');
await say('Terrassier A', 'Supplément', 'Supplément rocher (au m³)');
good('Gérante', 'two prices that never meet', sql(`select string_agg(way, ' ' order by way) from lin_rock_price where org_id = '${co.org}'`), (await boss.text()).includes('enlevés de « 3.1'));
if (SHOTS) await boss.shot('401-deux-prix', SIZES, 'h2:has-text("Prix du rocher")');

// ── The décompte before and after the answer ──────────────────────────────────────────────
const bill = async () => { await boss.go(`/marches/${market}`); await boss.press('Nouveau décompte'); await boss.see('Prendre les quantités du chantier'); return boss.text(); };
let says = await bill();
odd('Gérante', 'the client did not answer yet: the rock is in no article', says.match(/[^\n]*attend[^\n]*/)?.[0], says.includes('76,7') && says.includes('attendent la réponse du client'));
if (SHOTS) await boss.shot('401-decompte-attend', SIZES);
must(await boss.form('/api/places/rocks/answers', 'answer', { projectId: site, ids: [rock], accepted: true, agent: 'Agent du client', reason: null, self: null }, 'paper'), 'answer');
says = await bill();
await boss.press('Prendre les quantités du chantier');
await boss.see('1 645,150');
good('Gérante', 'the décompte: 76,70 × 10,000 + 19,30 × 45,500', '1 645,150 TND', true);
if (SHOTS) await boss.shot('401-decompte', SIZES);
await boss.go(his_);
await boss.press('Nouvel attachement');
await boss.press('Prendre les quantités du chantier');
await boss.see('966,825');
good('Gérante', 'the attachement: 96,00 × 6,000 + 19,30 × 20,250', '966,825 TND', true);
if (SHOTS) await boss.shot('401-attachement', SIZES);
// ── The same two papers, prepared together (T380) ─────────────────────────────────────────
await boss.go('/marches');
await boss.page.getByRole('link', { name: 'Papiers du mois' }).or(boss.page.getByRole('button', { name: 'Papiers du mois' })).first().click();
await boss.quiet();
await boss.go(`/papiers-du-mois?chantier=${site}&au=${today()}`);
says = await boss.text();
good('Gérante', '« Papiers du mois »: each contract with its next paper', says.match(/[^\n]*966,825[^\n]*/)?.[0], says.includes('966,825') && says.includes('1 645,150'));
if (SHOTS) await boss.shot('380-papiers-du-mois', SIZES);
await boss.press(/Préparer les \d+ brouillons/);
await boss.see('2 brouillons préparés');
good('Gérante', 'two drafts in one press, nothing issued', sql(`select string_agg(status, ' ') from (select status from mkt_decompte where market_id = '${market}' union all select status from sub_attachment where contract_id = '${contract}') x`), sql(`select count(*) from mkt_decompte where market_id = '${market}' and status = 'DRAFT'`) === '1');
if (SHOTS) await boss.shot('380-brouillons', SIZES, 'text=Ouvrir le brouillon');
await boss.go(his_); await boss.page.getByRole('tab', { name: 'Travaux' }).click(); await boss.see('Prix du rocher');
if (SHOTS) await boss.shot('401-contrat', SIZES, 'h2:has-text("Prix du rocher")');

const bad = t.end(boss, checker);
await done();
process.exit(bad ? 1 : 0);
