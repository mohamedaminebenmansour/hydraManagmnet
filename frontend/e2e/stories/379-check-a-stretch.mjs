/**
 * T379 (docs/modules/line/verifier.md): the foreman says a trench on his phone; the office accepts all its articles in two presses, or corrects the place with a reason. Invented people and things only.
 *   node e2e/stories/379-check-a-stretch.mjs   (settings: top of lib.mjs; SHOTS=no takes no picture; PHOTO=<file.jpg>). It ends with 1 when something is not as written.
 */
import { readFileSync } from 'node:fs';
import { Person, Phone, Table, company, done, id, must, print, sql } from './lib.mjs';

const t = new Table('379-morceau'), SHOTS = process.env.SHOTS !== 'no', SIZES = [390, 1440];
const co = company('SOC-A'), { people } = co, site = co.siteA, line = id();
const boss = await Person.signIn(people.gerant), checker = await Person.signIn(people.conducteur), chief = await Phone.signIn(people.chefChantier);
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const version = sql(`select id from bordereau_version where project_id = '${site}' and status = 'ACTIVE' limit 1`) || sql(`insert into bordereau_version (org_id, project_id, version_no, label, status) values ('${co.org}', '${site}', 1, 'Initial', 'ACTIVE') returning id`).split('\n')[0];
const article = (no, name, unit, quantity) => sql(`insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values ('${co.org}', '${version}', '${no}', 900 + ${quantity}, '${name}', '${unit}', ${quantity}, 10) returning article_id`).split('\n')[0];
const dig = article('3.1', 'Fouille en tranchée', 'm3', 900);
article('3.2', 'Plus-value rocher', 'm3', 200); article('3.3', 'Lit de sable', 'm3', 300);
sql(`insert into project_member (project_id, user_id, can_upload) values ('${site}', '${people.chefChantier.id}', true) on conflict (project_id, user_id) do update set can_upload = true`);
must(await boss.put('/api/places/lines', { id: line, projectId: site, name: 'Conduite 1', text: 'Point;PK;Profondeur;Diamètre\nP1;500;1,30;160\nP2;560;1,55;160\nP3;600;1,675;160', version: null }), 'line');
must(await boss.post('/api/places/rocks/measures', { id: id(), lineId: line, piece: null, from: 540, to: 560 }), 'rock');
const trench = (from, to, ago) => ({ id: id(), projectId: site, kind: 'WORK', capturedAt: new Date(Date.now() - ago).toISOString(), articleId: dig, files: 1, place: { lineId: line, step: 'Tranchée', fromPk: from, toPk: to, pictured: true } });
const all = [trench(500, 560, 180_000), trench(560, 590, 120_000), trench(590, 600, 60_000)];
must(await chief.send(...all), 'send');
for (const [i, e] of all.entries()) {
  let b;
  if (process.env.PHOTO) b = Buffer.concat([readFileSync(process.env.PHOTO), Buffer.from([i])]);
  else { const p = await boss.context.newPage(); await p.setContent(`<body style="margin:0;background:${['#a9845b', '#8f9e6b', '#c2a878'][i]}"><div style="margin:120px 0;height:90px;background:#4b6a88"></div>`); b = await p.screenshot({ type: 'jpeg', quality: 60, clip: { x: 0, y: 0, width: 640, height: 360 } }); await p.close(); }
  must(await chief.file(e.id, { buffer: b }, id(), print(b), 'PHOTO'), 'photo');
}
const counted = () => sql(`select string_agg(split_part(article_label, ' ', 1) || '=' || q, ' ' order by article_label) from (select article_label, trim_scale(sum(done_quantity)) q from site_work_done where project_id = '${site}' and article_label like '3._ —%' group by 1) x`);

// ── The first one: the articles are chosen once ───────────────────────────────────────────
await checker.go(`/avancement?chantier=${site}&vue=verifier`);
await checker.see('Tranchée, 60 m');
if (SHOTS) await checker.shot('379-liste', SIZES, 'text=Tranchée, 60 m');
await checker.page.locator('.wait').getByRole('link', { name: 'Vérifier' }).first().click();
await checker.see('Tous ses articles en une fois');
await checker.see('54,9');
good('Conducteur', 'the rock is said, no article pays it yet', (await checker.text()).match(/Rocher[^\n]*/)?.[0], (await checker.text()).includes('20 m') && (await checker.text()).includes('gardé à part'));
for (const name of ['Plus-value rocher', 'Lit de sable']) { await checker.page.getByLabel('Ajouter un article').fill(name); await checker.page.getByRole('option', { name }).click(); await checker.page.locator('article', { hasText: name }).waitFor(); }
await checker.page.locator('#sc-m-0').selectOption({ label: 'La fouille, sans le rocher' });
await checker.see('Accepter les 3 articles');
await checker.page.locator('[aria-busy=false]').waitFor();
if (SHOTS) await checker.shot('379-morceau', SIZES);
await checker.press('Accepter les 3 articles');
await checker.see('Voici le suivant');
good('Conducteur', 'three articles, one decision', counted(), counted() === '3.1=35.6 3.2=19.3 3.3=3.92');

// ── The second: nothing to choose ─────────────────────────────────────────────────────────
await checker.see('Tranchée, 30 m');
await checker.page.locator('[aria-busy=false]').waitFor();
await checker.press('Accepter');
await checker.see('Tranchée, 10 m');
good('Conducteur', 'the next one is one press: HYDRA knows the articles', counted(), counted().startsWith('3.1=66.'));

// ── The third: the foreman went too far ───────────────────────────────────────────────────
await checker.press('Corriger l\'endroit');
await checker.page.getByLabel('Jusqu\'au point').selectOption('P2');
await checker.page.locator('#sc-tm').fill('36');
await checker.see('vous acceptez 6 m');
odd('Conducteur', 'the place of the foreman is corrected: a reason is asked', (await checker.text()).match(/Le chantier a dit[^\n]*/)?.[0], (await checker.text()).includes('Le chantier a dit 10 m, vous acceptez 6 m'));
await checker.page.getByLabel('Motif pour continuer').fill('Mesuré avec le chef, il reste 4 m');
if (SHOTS) await checker.shot('379-corrige', SIZES, '#cp-reason');
await checker.press('Accepter');
await checker.see('Derniers morceaux vérifiés');
const page = await checker.text();
odd('Conducteur', 'both figures and the reason stay', page.match(/Le chantier avait dit[^\n]*/)?.[0], page.includes('Le chantier avait dit 10 m') && page.includes('il reste 4 m'));
if (SHOTS) await checker.shot('379-verifies', SIZES, 'text=Derniers morceaux vérifiés');
await checker.page.getByRole('button', { name: 'Annuler tout ce morceau' }).last().click();
await checker.page.getByLabel('Pourquoi').fill('Mauvaise ligne');
await checker.page.getByRole('dialog').getByRole('button', { name: 'Annuler ce morceau' }).click();
await checker.see('ne compte plus');
odd('Conducteur', 'a stretch accepted by mistake goes back with all its articles', counted(), !counted().includes('3.2'));

const bad = t.end(boss, checker);
await done();
process.exit(bad ? 1 : 0);
