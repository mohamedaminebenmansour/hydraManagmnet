/**
 * T440 (ROAD-15 step 20): the hour of docs/product/TRY-BY-HAND.md, played word for word by the gérant on the company of the test (docs/DEMO.md, HYDRA_DEMO_TEST), just made new. It takes the pictures of the guide.
 *   STORY_PASSWORD=<HYDRA_DEMO_PASSWORD> node e2e/stories/440-one-hour.mjs      Each amount is written here by hand before the page is opened. It ends with 1 when the guide lies.
 */
import { Person, Table, done, today } from './lib.mjs';

const t = new Table('440-one-hour'), SIZES = [1440, 390];
const g = await Person.signIn({ email: 'gerant.essai@demo.hydra.tn', name: 'Gérant' }, { width: 1440, height: 900 }), page = g.page;
const press = async (name, role = 'button') => { await page.getByRole(role, { name, exact: typeof name === 'string' }).first().click(); await g.quiet(); };
const step = async (n, name, must, near) => {
  await page.waitForTimeout(500); const words = (await g.text()).replace(/\s+/g, ' '), miss = must.filter(m => !words.includes(m));
  t.add('good', `step ${n}`, name, miss.length ? `not read: ${miss.join(' ; ')} ||| ${words.slice(150, 1500)}` : must.join(' ; '), !miss.length);
  await g.shot(`440-${String(n).padStart(2, '0')}`, SIZES, near);
};

const until = async box => { await page.locator(box).fill(today().split('-').reverse().join('/')); await page.keyboard.press('Tab'); await g.quiet(); };      // « Jusqu'au »: today, in place of the last day of the month before

await g.go('/');
await step(1, 'Accueil says what waits', ['Saisies de terrain à vérifier', '1 470,040']);

await press(/Saisies de terrain à vérifier/, 'link');
await page.getByText(/Tranchée de P5 à P6/).first().click(); await g.quiet(); await g.see('Fait par'); await page.locator('[aria-busy=false]').waitFor();
await step(2, 'the trench of yesterday, its photo and its metres', ['Fait par', 'Terrassement Essai', 'Accepter']);
await press('Accepter'); await g.see('Morceau accepté');

await g.go('/sous-traitants'); await press(/Égal ou pas/, 'link'); await until('#eq-end');
await step(3, 'two pieces of work are on no paper: 54 + 54 = 108 m3, 2 160,000', ['Pas égal', '108 M3', '2 160,000']);

await g.go('/sous-traitants'); await press('Papiers du mois', 'link'); await until('#mp-end'); await g.see('À préparer');
await step(4, 'the paper of the month is ready to make', ['+ 108 M3', '2 160,000', 'Préparer le brouillon']);
await press('Préparer le brouillon'); await g.see('Ouvrir le brouillon'); await press('Ouvrir le brouillon', 'link');
await step(5, 'the draft', ['108']);
await press('Reprendre le brouillon'); await g.see('Cette période');
await step(6, 'the draft says where each metre comes from', ['accepté sur le chantier 270', '2 160,000']);
await press('Enregistrer et valider'); await g.see('Attachement enregistré');
// 2 160,000 + 19 % = 2 570,400, less the guarantee 10 % = 2 313,360; with the 1 470,040 of before = 3 783,400
await step(7, 'his account: 1 470,040 + 2 313,360 = 3 783,400', ['3 783,400', '6 426,000']);
const contract = page.url().split('?')[0];
await page.getByText('Travaux (3)').first().click(); await page.getByText('Voir la preuve').first().click(); await g.see('La preuve : Fouille en tranchée');
await step(8, 'the evidence: two papers, three days of the site, who and when', ['Attachement n° 2 : 108 M3', '162 M3 sur le chantier', 'accepté par']);

await page.keyboard.press('Escape'); await press('Réglages', 'link'); await press('Entreprise', 'link'); await press(/^Contrôles/, 'link'); await page.getByText('Entreprise moyenne').first().click(); await g.see('Sur les 30 derniers jours');
await step(9, 'the three ready sets: what the middle one would have done', ['HYDRA aurait demandé un motif', 'Paiement qui ressemble à un autre']);
await press('Choisir ce réglage'); await g.see("C'est votre réglage.");

const pick = async (box, words) => { await page.locator(box).click(); await page.locator(box).fill(words); await page.getByRole('option', { name: new RegExp(words) }).first().click(); await g.quiet(); };
const send = async () => { await page.getByRole('button', { name: /^Envoyer/ }).first().click(); await g.quiet(); };
await g.go(contract); await page.getByText('Demander le paiement').first().click(); await pick('#op-from', 'Compte courant');
await step(10, 'the payment is filled: what is left, and what will happen', ['Reste dû à ce sous-traitant : 3 783,400 TND, puis 0,000 TND', '58 000,000 TND, puis 54 216,600 TND']);
await send(); await g.see('Paiement envoyé. Il attend sa validation.');
await g.go('/tresorerie/operations/new?type=OUT'); await pick('#op-who', 'Terrassement Essai'); await page.locator('#op-amount').fill('3783,4'); await pick('#op-from', 'Compte courant'); await pick('#op-site', 'Conduite'); await g.see('Motif demandé');
await step(11, 'the same payment again: HYDRA asks why', ['Même bénéficiaire et même montant', "Rien n'est dû à ce sous-traitant aujourd'hui", 'Motif pour continuer'], 'text=Motif pour continuer');

await g.go('/'); await g.see('3 783,400');
await step(12, 'the payment waits for its visas', ['Terrassement Essai 3 783,400 TND', 'Sans justificatif']);
for (const what of ['Envoyer', 'Valider', 'Exécuter']) { await page.getByRole('button', { name: what, exact: true }).first().click(); await g.quiet(); await page.waitForTimeout(600); }
await g.see('Dire que ce paiement est fait');
await step(13, 'the last visa says that the money leaves the account', ['Dire que ce paiement est fait ?', '3 783,400 TND']);
await press('Oui, il est fait'); await g.see('La même personne a demandé, approuvé et payé');
await step(14, 'one person did everything: HYDRA asks for a word', ['La même personne a demandé, approuvé et payé', 'Valider avec ce motif']);
await page.getByRole('textbox', { name: /Motif pour valider/ }).first().fill('Essai, une seule personne'); await press('Valider avec ce motif'); await g.see(/Validé|fait|Exécuté/); await page.waitForTimeout(800);

await g.go(`${contract}?onglet=paiements`); await g.see('BP-').catch(() => {});
await step(15, 'he is paid: nothing is left, and the two payments have their evidence', ['Reste à payer 0,000', '3 783,400', '5 783,400'], 'text=Situation n°2');
await g.go('/tresorerie/bons'); await page.getByText('BP-2027-0001').or(page.getByText(/BP-\d{4}-0001/)).first().click(); await g.see('Comment ce montant est calculé'); await page.getByText('Comment ce montant est calculé').first().click();
await step(16, 'the bon says how 3 783,400 was calculated', ['6 426,000', '642,600', '2 000,000', '3 783,400'], 'text=Comment ce montant est calculé');
await g.go('/egal'); await until('#eq-end');
await step(17, 'the site, the papers and the money say the same', ['Égal Chaque travail accepté est sur un papier', 'Chantier 270 M3', 'Papiers 270 M3']);
await g.go('/tresorerie/bons'); await press('Modes et modèle du bon', 'link'); await page.getByText('Nous écrivons notre bon').click();
await step(18, 'the bon by hand is a choice of the company', ["c'est le n° du bon partout"]);
await g.go('/sous-traitants'); await press('Accès au téléphone'); await press('Nouveau code'); await g.see('Bon une seule fois');
await step(19, 'the code of his phone', ['Bon une seule fois']);
const faults = t.end(g);
await done();
process.exit(faults ? 1 : 0);
