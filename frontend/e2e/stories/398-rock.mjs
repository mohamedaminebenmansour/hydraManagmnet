/**
 * T398 to T400 (docs/product/ROAD-13.md, part 2): the rock, from the photo of the chantier to the signature of the client. Invented people and things only.
 *   node e2e/stories/398-rock.mjs   (settings: top of lib.mjs; SHOTS=no takes no picture; PHOTO=<file.jpg> to use your own picture). It ends with 1 when something is not as written.
 */
import { readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { OUT, Person, Phone, Table, company, done, id, must, print, sql, today } from './lib.mjs';

const t = new Table('398-rocher'), SHOTS = process.env.SHOTS !== 'no', SIZES = [390, 1440];
const co = company('SOC-A'), { people } = co, line = id();
const boss = await Person.signIn(people.gerant), checker = await Person.signIn(people.conducteur), chief = await Phone.signIn(people.chefChantier);
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const shot = async (who, path, name, near) => { if (SHOTS) { await who.go(path); await who.shot(name, SIZES, near); } };
const jpeg = process.env.PHOTO ? readFileSync(process.env.PHOTO) : await (async () => {
  const p = await boss.context.newPage();
  await p.setContent('<body style="margin:0;background:#a9845b"><div style="margin:120px 0;height:90px;background:#6b7280"></div>');
  const b = await p.screenshot({ type: 'jpeg', quality: 60, clip: { x: 0, y: 0, width: 640, height: 360 } });
  await p.close();
  return b;
})();
const work = place => ({ id: id(), projectId: co.siteA, kind: 'WORK', capturedAt: new Date().toISOString(), files: 1, place: { lineId: line, pictured: true, ...place } });
const send = async (...all) => {
  const says = must(await chief.send(...all), 'send').results.map(r => r.state).join(', ');
  for (const e of all) must(await chief.file(e.id, { buffer: jpeg }, id(), print(jpeg), 'PHOTO'), 'photo');
  return says;
};
const site = async () => (await chief.call('GET', '/api/mobile/places')).json.sites.find(s => s.id === co.siteA);
const rocks = `/avancement?chantier=${co.siteA}&vue=rocher`;

sql(`insert into project_member (project_id, user_id, can_upload) values ('${co.siteA}', '${people.chefChantier.id}', true) on conflict (project_id, user_id) do update set can_upload = true`);
must(await boss.put('/api/places/lines', { id: line, projectId: co.siteA, name: 'Conduite 1', text: 'P1;0;36,8000;10,1800\nP2;100;36,8009;10,1800\nP3;200;36,8018;10,1800', version: null }), 'line');

// ── The rock begins, and ends (T398) ───────────────────────────────────────────────────────
const dug = work({ step: 'Tranchée', fromPk: 0, toPk: 150 }), begins = work({ step: 'Tranchée', rock: 'BEGIN', toPk: 40 });
await send(dug, begins);
let here = await site();
good('Chef de chantier', '« Le rocher commence ici »: the phone keeps it open', JSON.stringify(here.rocks), here.rocks.length === 1);
const ends = work({ step: 'Tranchée', rock: 'END', rockId: begins.id, toPk: 62 });
await send(ends);
odd('Chef de chantier', 'the network cuts, the end is sent again', must(await chief.send(ends), 'send').results[0].state, true);
here = await site();
good('Chef de chantier', 'the rock is closed, 22 m wait for a measure', JSON.stringify(here.rockToMeasure), here.rocks.length === 0 && here.rockToMeasure.length === 1);
await checker.go(rocks);
good('Conducteur', 'the list says it is said, not measured', (await checker.text()).match(/[^\n]*22[^\n]*/)?.[0], /22/.test(await checker.text()));
await shot(checker, rocks, '398-rocher-dit');

// ── The pipe before the measure (T400) ─────────────────────────────────────────────────────
if (SHOTS) {
  await checker.go(`/avancement?chantier=${co.siteA}&vue=lignes`);
  await checker.press("Jusqu'où ?");
  await checker.page.locator('hydra-panel, dialog, [role=dialog]').getByText('Pose', { exact: true }).first().click();
  await checker.page.locator('#ls-to').selectOption('P2');
  await checker.see('Du rocher sera caché');
  odd('Conducteur', 'the same at the office: HYDRA asks why', 'Enregistrer', await checker.page.getByRole('button', { name: 'Enregistrer', exact: true }).isDisabled());
  await checker.shot('400-pose-sur-rocher', SIZES);
}
const pipe = work({ step: 'Pose', fromPk: 0, toPk: 50, why: 'NO_WAIT' });
odd('Chef de chantier', 'lays the pipe over a rock that nobody measured: not stopped, one picture says why', await send(pipe), true);

// ── The office measures, the client signs (T399) ───────────────────────────────────────────
await checker.go(rocks);
await checker.press('Mesurer');
if (SHOTS) await checker.shot('399-mesurer', SIZES);
await checker.press('Enregistrer la mesure');
await checker.quiet();
let page = await checker.text();
good('Conducteur', 'measures the 22 m', page.match(/Mesuré[^\n]*/)?.[0], /Mesuré/.test(page));
await shot(checker, rocks, '399-rocher-mesure');
await boss.go('/ce-soir');
page = await boss.text();
good('Gérante', '« Ce soir » says that the rock must be signed', page.match(/Rocher[^\n]*/)?.[0], page.includes('Rocher à faire signer'));
await shot(boss, '/ce-soir', '400-ce-soir');
const paper = await checker.context.request.get(`/api/places/rocks/page?projectId=${co.siteA}&day=${today()}`), pdf = await paper.body();
writeFileSync(join(OUT, '400-page-a-signer.pdf'), pdf);
good('Conducteur', 'prints the page to sign', `${paper.status()} ${paper.headers()['content-type']}`, pdf.subarray(0, 4).toString() === '%PDF');
const answer = async who => {
  await who.go(rocks);
  await who.press('La réponse du client');
  await who.page.getByRole('radio', { name: 'Accepté' }).click();
  await who.page.locator('#ra-agent').fill('Agent du client');
  await who.page.locator('input[type=file]').last().setInputFiles({ name: 'page-signee.jpg', mimeType: 'image/jpeg', buffer: jpeg });
};
await answer(checker);
await checker.press('Enregistrer la réponse');
page = await checker.text();
odd('Conducteur', 'measured it, and writes the answer of the client too: another person does it (T401)', page.match(/Vous avez mesuré[^\n]*/)?.[0], page.includes('une autre personne'));
if (SHOTS) await checker.shot('401-deux-personnes', SIZES);
await answer(boss);
if (SHOTS) await boss.shot('399-reponse-du-client', SIZES);
await boss.press('Enregistrer la réponse');
await boss.quiet();
page = await boss.text();
good('Gérante', 'writes the answer of the client, with the signed page', page.match(/Agent du client[^\n]*/)?.[0], page.includes('Agent du client'));
await shot(checker, rocks, '399-rocher-signe');
await shot(checker, `/avancement?chantier=${co.siteA}&vue=carte`, '399-carte');
await shot(checker, `/avancement?chantier=${co.siteA}&vue=lignes`, '399-lignes');
odd('Another chantier', 'a chef de chantier of PRJ-B asks the page', '', (await (await Person.signIn(people.autreChantier)).get(`/api/places/rocks/page?projectId=${co.siteA}&day=${today()}`)).status >= 400);

const bad = t.end(boss, checker);
await done();
process.exit(bad ? 1 : 0);
