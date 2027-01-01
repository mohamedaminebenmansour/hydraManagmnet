/**
 * T402 (docs/modules/line/cout-du-rocher.md): what the rock took, in days, metres, machine hours and fuel, beside the earth; each figure opens its days; what nobody said is « pas dit ».
 *   node e2e/stories/402-what-the-rock-took.mjs   (settings: top of lib.mjs). Invented people and things only. It ends with 1 when something is not as written.
 */
import { Person, Table, company, done, id, must, sql, today } from './lib.mjs';

const t = new Table('402-what-the-rock-took'), SIZES = [390, 1440];
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const co = company('SOC-A'), line = id(), chief = co.people.chefChantier.id, page = `/avancement?chantier=${co.siteA}&vue=rocher`;
const one = q => sql(q + ' returning id').split('\n')[0], machine = n => one(`insert into site_resource (org_id, kind, name, created_by) values ('${co.org}', 'MACHINE', '${n}', '${co.people.gerant.id}')`);
const digger = machine('Pelle 20 t'), breaker = machine('Brise-roche');
const boss = await Person.signIn(co.people.conducteur);
must(await boss.put('/api/places/lines', { id: line, projectId: co.siteA, name: 'Conduite 1', text: 'P1;0;36,8000;10,1800\nP2;100;36,8009;10,1800\nP3;200;36,8018;10,1800', version: null }), 'line');
// What the chief said in the days before: [days ago, from, to, ground].
for (const [ago, from, to, ground] of [[7, 0, 45, 'EARTH'], [6, 45, 82, 'EARTH'], [5, 82, 88, 'ROCK'], [4, 88, 95, 'ROCK'], [3, 95, 100, 'ROCK'], [2, 100, 104, 'ROCK'], [2, 104, 130, 'EARTH']]) {
  const s = id();
  sql(`insert into lin_seen (id, org_id, project_id, line_id, step, from_pk, to_pk, seen_on, created_by) values ('${s}', '${co.org}', '${co.siteA}', '${line}', 'Tranchée', ${from}, ${to}, '${today(-ago)}', '${chief}');
    insert into lin_ground (org_id, seen_id, kind, from_pk, to_pk) values ('${co.org}', '${s}', '${ground}', ${from}, ${to})`);
}
const sheet = (ago, ...lines) => {
  const d = id();
  sql(`insert into site_day (id, org_id, project_id, day, created_by, updated_by) values ('${d}', '${co.org}', '${co.siteA}', '${today(-ago)}', '${chief}', '${chief}')`);
  lines.forEach(([m, hours, fuel], i) => sql(`insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours, fuel_litres) values ('${co.org}', '${d}', ${i + 1}, '${m}', 1, ${hours}, ${fuel ?? 'null'})`));
};
sheet(7, [digger, 8, 90]);
sheet(5, [digger, 8, 80], [breaker, 8, 70]);
sheet(4, [digger, 6, 60], [breaker, 8, null]);
sheet(2, [digger, 8, 85]);

const read = async () => must(await boss.get(`/api/places/rocks/cost?projectId=${co.siteA}`)), side = (p, k) => p.sides.find(s => s.kind === k);
let p = await read(), rock = side(p, 'ROCK'), earth = side(p, 'EARTH');
good('Conducteur', 'rock: 3 days for 18 m, 30 h said on 2 days of 3', JSON.stringify(rock), rock.days === 3 && rock.metres === 18 && rock.perDay === 6 && rock.hours === 30 && rock.hoursDays === 2 && rock.hoursPerMetre === 2.31);
good('Conducteur', 'earth: 2 days for 82 m, 8 h said on 1 day of 2', JSON.stringify(earth), earth.days === 2 && earth.metres === 82 && earth.perDay === 41 && earth.hours === 8 && earth.fuel === 90);
odd('Chef de chantier', 'did not say the fuel of the breaker: « au moins », no litre for one metre from that day', `${rock.fuel} / ${rock.fuelDays}`, rock.fuel === 210 && rock.fuelDays === 1 && rock.litresPerMetre === 25);
good('Conducteur', 'the day with both is apart', '', side(p, 'MIXED').days === 1 && side(p, 'MIXED').metres === 30);
await boss.go(page);
await boss.see('Un jour de rocher avance de 6 m, un jour de terre de 41 m.');
await boss.shot('402-rocher-et-terre', SIZES, 'app-rock-cost');
await boss.page.getByRole('button', { name: /^Heures d'engins : 30 h/ }).click();
const panel = boss.page.locator('app-rock-cost dialog');
await panel.getByText('Pas de fiche du jour.').waitFor();
const words = await panel.innerText(), values = [...words.matchAll(/^(\d+) h$/gm)].map(m => +m[1]);
good('Conducteur', 'the figure opens its days, and their sum is the figure', values.join(' + '), values.reduce((a, b) => a + b, 0) === 30 && values.length === 2);
odd('Conducteur', 'the day without a sheet is « pas dit », not 0', '', words.includes('pas dit') && !/^0 h$/m.test(words));
await boss.shot('402-les-jours', SIZES);
await panel.getByRole('link').first().click();
await boss.page.waitForURL('**/fiches/**');
good('Conducteur', 'from the day to its page', boss.page.url().split('/').pop(), boss.page.url().endsWith(today(-3)));
const file = await boss.context.request.get(`/api/places/rocks/cost/export?projectId=${co.siteA}`);
good('Conducteur', '« Exporter Excel »', `${file.status()}`, file.status() === 200 && (await file.body()).subarray(0, 2).toString() === 'PK');
const faults = t.end(boss);
await done();
process.exit(faults ? 1 : 0);
