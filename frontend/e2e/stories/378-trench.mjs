/**
 * T378 (docs/modules/line/quantites.md): the worked example of metre-tranchee.md §2 played on the page: 96,00 m³ dug, of which 19,30 in rock. Invented people and things only.
 *   node e2e/stories/378-trench.mjs   (settings: top of lib.mjs; SHOTS=no takes no picture). It ends with 1 when something is not as written.
 */
import { Person, Table, company, done, id, must, sql } from './lib.mjs';

const t = new Table('378-tranchee'), SHOTS = process.env.SHOTS !== 'no', SIZES = [390, 1440];
const co = company('SOC-A'), { people } = co, site = co.siteA, line = id();
const boss = await Person.signIn(people.gerant), checker = await Person.signIn(people.conducteur);
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
must(await boss.put('/api/places/lines', { id: line, projectId: site, name: 'Conduite 1', text: 'Point;PK;Profondeur;Diamètre\nP1;500;1,30;160\nP2;560;1,55;160\nP3;600;1,675;160', version: null }), 'line');
must(await boss.put('/api/places/lines', { id: id(), projectId: site, name: 'Conduite 2, sans profondeur', text: 'R1;0;36,8000;10,1800\nR2;100;36,8009;10,1800', version: null }), 'line 2');
must(await boss.post('/api/places/rocks/measures', { id: id(), lineId: line, piece: null, from: 540, to: 560 }), 'rock');
const party = sql(`insert into party (org_id, type, name) values ('${co.org}', 'SUB', 'ST Exemple') returning id`).split('\n')[0];
sql(`insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values ('${co.org}', 'CT-378', 'Pose', '${site}', '${party}', '${people.gerant.id}')`);

await checker.go(`/avancement?chantier=${site}&vue=tranchee`);
await checker.page.getByLabel('Quoi', { exact: true }).selectOption({ label: 'Ce que le bureau a accepté' });
await checker.see("Rien n'est encore accepté");
odd('Conducteur', 'nothing accepted yet: said, not « 0 m³ »', "Rien n'est encore accepté", !(await checker.text()).includes('0,00'));
await checker.page.getByLabel('Quoi', { exact: true }).selectOption({ label: 'Toute la ligne' });
await checker.see('Fouille en rocher');
let page = await checker.text();
good('Conducteur', 'the worked example', ['76,70', '19,30', '3,92', '90,07'].filter(x => page.includes(x)).join(' | '), ['76,70', '19,30', '3,92', '90,07', '2,01', '5,93'].every(x => page.includes(x)));
if (SHOTS) await checker.shot('378-tranchee', SIZES, 'text=Fouille en rocher');
await checker.page.getByText('Le détail, morceau par morceau').click();
good('Conducteur', 'each piece with its formula', '3 pieces', await checker.page.locator('details li').count() === 3);
if (SHOTS) await checker.shot('378-detail', SIZES);
await checker.page.getByLabel('Ligne', { exact: true }).selectOption({ label: 'Conduite 2, sans profondeur' });
await checker.see('Pas de m³ partout');
page = await checker.text();
odd('Conducteur', 'a line without depth: the metres only, and what is missing', page.match(/la profondeur[^\n]*|la largeur[^\n]*/)?.[0], page.includes('100 m de tranchée') && page.includes('pas connu'));
if (SHOTS) await checker.shot('378-sans-profondeur', SIZES);

await boss.go(`/avancement?chantier=${site}&vue=tranchee`);
await boss.page.getByLabel('Quoi', { exact: true }).selectOption({ label: 'Toute la ligne' });
await boss.see('Fouille en rocher');
await boss.page.getByLabel('Avec les dimensions de').selectOption({ label: 'ST Exemple, CT-378' });
await boss.press('Dimensions des tranchées');
await boss.page.getByLabel('Largeur la plus petite (m)').fill('0,70');
await boss.page.getByLabel('Rocher payé').selectOption({ label: 'Au m³' });
if (SHOTS) await boss.shot('378-dimensions', SIZES);
await boss.press('Enregistrer');
await boss.see('payé au m³');
page = await boss.text();
good('Gérante', 'this contract is 0,70 m wide', '89,48', page.includes('89,48'));
await boss.page.getByLabel('Avec les dimensions de').selectOption({ label: "Réglage de l'entreprise" });
await boss.see('76,70');
odd('Gérante', 'the company did not change with the contract', '76,70', (await boss.text()).includes('76,70'));

const bad = t.end(boss, checker);
await done();
process.exit(bad ? 1 : 0);
