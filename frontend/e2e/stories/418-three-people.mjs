/**
 * T418 (docs/product/TEST-THREE-PEOPLE.md): the five tasks of the office, played as the page to print asks them, and the code of the subcontractor shown by the gérant.
 * On the company of the test (docs/DEMO.md, HYDRA_DEMO_TEST), just made new. The ten tasks on the phone: hydra_v0 `testing/live/play.dart` with the two files beside this one.
 *   STORY_PASSWORD=<HYDRA_DEMO_PASSWORD> node e2e/stories/418-three-people.mjs      It writes the code in $OUT/code.txt and ends with 1 when something is not as written.
 */
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { OUT, Person, Table, done, today } from './lib.mjs';

const t = new Table('418-three-people'), SIZES = [1440, 390];
const good = (did, says, right) => t.add('good', 'Bureau', did, says, right);
const at = name => ({ email: `${name}.essai@demo.hydra.tn`, name });
const office = await Person.signIn(at('bureau'), { width: 1440, height: 900 }), page = office.page;
let presses = 0, began = Date.now();
const press = async (name, role = 'button') => { presses++; await page.getByRole(role, { name, exact: typeof name === 'string' }).first().click(); await office.quiet(); };
const end = (did, says, right) => { good(`${did}: ${presses} presses, ${Math.round((Date.now() - began) / 1000)} s for the machine`, says, right); presses = 0; began = Date.now(); };

const words = async part => (await office.text()).match(part)?.[0] ?? '';

// ── 1. Accept the trench of yesterday ─────────────────────────────────────────────────────
await office.go('/');
await office.shot('bureau-0-accueil', SIZES);
began = Date.now();
await press(/Saisies de terrain à vérifier/, 'link');
await office.shot('bureau-1a-a-verifier', SIZES);
presses++; await page.getByText(/Tranchée de P5 à P6/).first().click(); await office.quiet();
await office.see('Fait par');
await page.locator('[aria-busy=false]').waitFor();
await office.shot('bureau-1b-tranchee', SIZES);
await press('Accepter');
await office.see('Morceau accepté');
end('1. accepts the trench', await words(/Morceau accepté[^\n]*/), true);

// ── 2. Refuse the photo that shows nothing: HYDRA gives the next one by itself ────────────
await office.see('Pose, 60 m');
await office.shot('bureau-2a-photo-noire', SIZES);
await press('Refuser…');
await press('Photo illisible');
await office.shot('bureau-2b-pourquoi', SIZES, 'text=Confirmer le refus');
await press('Confirmer le refus');
await office.go('/terrain');
end('2. refuses the black photo', await words(/Refusée : [^\n]*illisible[^\n]*/), (await office.text()).includes('Photo illisible'));

// ── 3. How far is the work ────────────────────────────────────────────────────────────────
await press('Avancement', 'link');
await office.see('Conduite principale');
await office.shot('bureau-3-avancement', SIZES);
end('3. how far is the trench', await words(/environ 300 m[^\n]*/), (await office.text()).includes('environ 300 m sur 900 m'));

// ── 4. The paper of the month of the subcontractor: a draft, nothing counts yet ───────────
await office.go('/sous-traitants');
await press('Papiers du mois', 'link');
// « Jusqu'au » is the last day of the month before: in the first days of a month the work of yesterday is after it. The guide says to write the date of today.
await page.getByLabel("Jusqu'au").first().fill(today().split('-').reverse().join('/')); await page.keyboard.press('Tab'); await office.quiet();
await office.see('À préparer');
await office.shot('bureau-4a-papiers', SIZES);
await press('Préparer le brouillon');
await office.see('Ouvrir le brouillon');
await office.shot('bureau-4b-brouillon', SIZES);
end('4. prepares the attachement', await words(/\+ 108 M3/), (await office.text()).includes('+ 108 M3'));

// ── 5. What is left to pay him ────────────────────────────────────────────────────────────
await office.go('/sous-traitants');
await office.shot('bureau-5-reste-a-payer', SIZES);
end('5. what is left to pay', await words(/1 470,040/), (await office.text()).includes('1 470,040'));

// ── Before the third person: the gérant shows the code, good for 15 minutes ───────────────
const boss = await Person.signIn(at('gerant'), { width: 1440, height: 900 });
await boss.go('/sous-traitants');
await boss.press('Accès au téléphone');
await boss.press('Nouveau code');
await boss.see('Bon une seule fois');
await boss.shot('gerant-code', SIZES, '.code');
writeFileSync(join(OUT, 'code.txt'), (await boss.page.locator('.code').innerText()).replace(/\D/g, ''));
const faults = t.end(office, boss);
await done();
process.exit(faults ? 1 : 0);
