/**
 * T385 (docs/modules/platform/trois-alertes.md): what will stop a chantier soon, on « Accueil »: each warning with its reason, one press to what settles it, « Pas utile » counted for the company.
 *   node e2e/stories/385-three-warnings.mjs   (settings: top of lib.mjs). Invented people and things only. It ends with 1 when something is not as written.
 */
import { Person, Table, company, done, must, sql, today } from './lib.mjs';

const t = new Table('385-trois-alertes'), SIZES = [390, 1440];
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const co = company('SOC-A'), by = co.people.gerant.id;
// Three exits in ten days, a machine that burns more than usual, two machines that nobody writes any more.
const store = sql(`select id from stock_location where project_id = '${co.siteA}' and type = 'SITE' limit 1`) || sql(`insert into stock_location (org_id, type, project_id, name, created_by) values ('${co.org}', 'SITE', '${co.siteA}', 'Dépôt PRJ-A', '${by}') returning id`).split('\n')[0];
const move = (type, qty, ago) => sql(`insert into stock_move (org_id, move_type, qty, uom, move_date, ${type === 'IN' ? 'to' : 'from'}_location_id, item_id, project_id, created_by) values ('${co.org}', '${type}', ${qty}, 'ML', '${today(-ago)}', '${store}', '${co.tube}', '${co.siteA}', '${by}')`);
move('IN', 100, 20); for (const ago of [9, 5, 1]) move('OUT', 30, ago);
const machine = name => sql(`insert into site_resource (org_id, kind, name, created_by) values ('${co.org}', 'MACHINE', '${name}', '${by}') returning id`).split('\n')[0];
const sheet = (day, m, hours, litres = 'null') => {
  const d = sql(`select id from site_day where project_id = '${co.siteA}' and day = '${day}'`) || sql(`insert into site_day (id, org_id, project_id, day, created_by) values (gen_random_uuid(), '${co.org}', '${co.siteA}', '${day}', '${by}') returning id`).split('\n')[0];
  sql(`insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours, fuel_litres) values ('${co.org}', '${d}', (select count(*) + 1 from site_day_line where day_id = '${d}'), '${m}', 1, ${hours}, ${litres})`);
};
const digger = machine('Pelle 1'), truck = machine('Camion 1'), roller = machine('Compacteur 1');
const first = Number(today().slice(8)) > 7 ? today().slice(0, 8) + '01' : sql(`select (date_trunc('month', date '${today()}') - interval '1 month')::date`);
sheet(sql(`select (date '${first}' - interval '1 month')::date`), digger, 10, 120);
sheet(first, digger, 20, 340);
sheet(today(-12), truck, 8); sheet(today(-9), roller, 8);
const grader = machine('Niveleuse 1'); for (const ago of [2, 1]) sheet(today(-ago), grader, 8);

const works = await Person.signIn(co.people.conducteur);
await works.go('/'); await works.see('Avant que ça bloque');
const page = must(await works.get('/api/warnings'));
good('Conducteur', 'reads three warnings, each with its reason', page.items.map(w => `${w.what} : ${w.reason}`).join(' / '), page.items.map(w => w.kind).join() === 'STOCK_LOW,FUEL_GAP,MACHINE_SILENT' && page.more > 0 && page.items[0].reason.startsWith('Reste 10 ML : un jour environ'));
await works.shot('385-accueil', SIZES, 'app-home-warnings');
await works.page.locator('app-home-warnings').getByText('Demander', { exact: true }).click();
await works.see('Tube DN 200');
await works.shot('385-demander', SIZES);
good('Conducteur', 'one press: the request is open, its article chosen', '', true);
await works.go('/');
const gone = page.items[2].what, silent = works.page.locator('app-home-warnings li', { hasText: gone + ' : sans nouvelle' });
await silent.getByRole('button', { name: 'Pas utile' }).click(); await works.see('Mise de côté');
await works.shot('385-pas-utile', SIZES, 'app-home-warnings');
await works.go('/'); await works.see('Avant que ça bloque');
good('Conducteur', '« Pas utile »: the one behind takes its place', '', await silent.count() === 0 && must(await works.get('/api/warnings')).items.length === 3);
const boss = await Person.signIn(co.people.gerant);
const count = must(await boss.get('/api/controls')).controls?.find(c => c.code === 'MACHINE_SILENT')?.useless;
good('Gérante', 'reads how many times it was not useful', String(count), count === 1);
const other = await Person.signIn(co.people.autreChantier);
odd('Chef chantier de PRJ-B', 'reads nothing of PRJ-A', '', must(await other.get('/api/warnings')).items.length === 0);
const faults = t.end(boss);
await done();
process.exit(faults ? 1 : 0);
