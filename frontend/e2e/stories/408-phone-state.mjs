/**
 * T408 (docs/modules/user/connexion-telephone.md, TP12): a phone whose entries do not leave is seen at the office without calling. Invented people only.
 *   node e2e/stories/408-phone-state.mjs   (settings: top of lib.mjs). It ends with 1 when something is not as written.
 */
import { Person, Phone, Table, company, done, must } from './lib.mjs';

const t = new Table('408-telephone'), SIZES = [390, 1440], HOUR = 3_600_000;
const co = company('SOC-A'), { people } = co;
const boss = await Person.signIn(people.gerant), chief = await Phone.signIn(people.chefChantier), lead = await Phone.signIn(people.chefEquipe), buyer = await Phone.signIn(people.achat);
const ago = h => new Date(Date.now() - h * HOUR).toISOString();
const say = (phone, more) => phone.call('PUT', '/api/mobile/state', { sentAt: ago(0), byPerson: false, version: '2.0.0+20', model: 'Modèle A', system: 'Android 11', freeMb: 9800, camera: true, place: true, microphone: true, entries: 0, files: 0, stopped: 0, failures: [], ...more });
const list = '/entreprise?onglet=connexion';

must(await say(lead, { entries: 2, files: 1, since: ago(3), byPerson: true }), 'state');
await boss.go('/');
t.add('good', 'Gérante', 'two entries wait since this morning: nothing to do', '', !(await boss.text()).includes('des saisies ne partent pas'));

must(await say(chief, { entries: 4, files: 6, since: ago(52), freeMb: 210, place: false, failures: [{ what: 'PHOTO', why: 'REFUSED', at: ago(1) }, { what: 'ENTRY', why: 'NETWORK', at: ago(20) }] }), 'state');
await boss.go('/');
const home = await boss.text();
t.add('good', 'Gérante', '« À faire » says that a phone does not send', home.match(/[^\n]*ne partent pas[^\n]*/)?.[0], home.includes('Téléphone de chantier où des saisies ne partent pas'));
await boss.go(list);
await boss.see('Saisies bloquées');
const page = await boss.text();
t.add('good', 'Gérante', 'the list says which one, since when and why', page.match(/À envoyer : 4[^\n]*/)?.[0], /4 saisies et 6 photos ou voix, depuis le/.test(page) && page.includes('une photo, refusé par HYDRA') && page.includes('non autorisé : position') && page.includes('210 Mo libres'));
await boss.shot('408-telephones', SIZES, 'text=Saisies bloquées');
await boss.go('/');
await boss.shot('408-accueil', SIZES, 'text=des saisies ne partent pas');

must(await say(chief, {}), 'state');
await boss.go('/');
t.add('good', 'Gérante', 'all has left: the line goes away alone', '', !(await boss.text()).includes('des saisies ne partent pas'));
t.add('mistake', 'Achat', 'a phone sends a text and an amount in its state: they do not enter', String((await say(buyer, { note: 'un texte', amount: 12.5 })).status), !JSON.stringify((await boss.get('/api/phones')).json).includes('un texte'));

const bad = t.end(boss);
await done();
process.exit(bad ? 1 : 0);
