/** T184, road step 23: « Prévenu tout de suite ». The server: HYDRA_PUSH_KEY=essai HYDRA_PUSH_INSTEAD=http://127.0.0.1:9911/ . RESTART: a command that stops the server and starts it again. */
import { execSync } from 'node:child_process';
import { Person, Phone, Table, company, done, id, must, sql, today, voice } from './lib.mjs';
import { PushService, shown, told } from './push.mjs';

const t = new Table('23-prevenu'), service = new PushService();
const co = company(), other = company('SOC-Z Concurrent');
const boss = await Person.signIn(co.people.gerant), bureau = await Person.signIn(co.people.bureau, { width: 390, height: 844 }), money = await Person.signIn(co.people.finance), stranger = await Person.signIn(other.people.bureau);
for (const p of [boss, bureau, money, stranger]) await service.give(p);
const chef = await Phone.signIn(co.people.chefEquipe), chefWeb = await Person.signIn(co.people.chefEquipe, { width: 390, height: 844 });
await service.give(chefWeb);
let tone = 500;
/** « Danger » from the phone app; « urgent » from the web page, the only one that asks it. */
const say = async (more = {}) => {
  const s = voice(1, tone += 7);
  if (more.urgent) { const m = id(); must(await chefWeb.form('/api/voices', 'message', { id: m, projectId: co.siteA, source: 'SAID', saidHow: 'PHONE', saidAt: new Date().toISOString(), ...more }, 'files', [s]), 'say'); return m; }
  const e = chef.say(co.siteA, [s], more);
  must(await chef.send(e), 'say'); await chef.file(e.id, s); return e.id;
};
const tenMinutes = () => sql(`update notice_sent set last_try = last_try - interval '11 minutes' where org_id = '${co.org}'`);
const answer = r => `${r.texts.map(x => `« ${x} »`).join(', ') || 'nothing'}${r.seconds === null ? '' : ` after ${r.seconds} s`}`;
const yes = async p => { await p.go('/mon-compte'); await p.press('Oui, me prévenir ici'); await p.see('Activé ici'); };
const NOBODY = 45;                                                                  // longer than two turns of the clock
const hours = async (from, to) => { must(await boss.put('/api/notices/push/settings', { on: true, from, to, sunday: true }), 'hours'); };

// ── The yes ──────────────────────────────────────────────────────────────────────────────
await boss.go('/entreprise');
await boss.press('E-mails et notifications');
await boss.see('Notifications sur les appareils');
await boss.shot('23-01-reglage-societe');
await boss.page.locator('#pu-from').selectOption('00:00');
await boss.page.locator('#pu-to').selectOption('23:59');
await boss.page.getByLabel('Aussi le dimanche').check();
await boss.press('Enregistrer', boss.page.locator('app-push-settings'));
await boss.see('Réglage des notifications enregistré');
const set = (await boss.get('/api/notices/push/settings')).json;
t.add('good', 'Gérante', 'chooses the hours of the company', `${set.from} to ${set.to}, Sunday ${set.sunday ? 'too' : 'no'}`, set.to === '23:59:00' && set.sunday);
await bureau.go('/mon-compte');
await bureau.see('Prévenu tout de suite');
await bureau.shot('23-02-avant-le-oui', [1280, 390], 'app-push-choice');
await yes(bureau);
t.add('good', 'Bureau', 'says yes on his phone', 'one press; « Activé ici » and the name of the device', /sur (Linux|Android|Windows)/.test(await bureau.text()));
let from = Date.now();
await bureau.press('Essayer maintenant');
let r = await told(bureau, from, 10);
await bureau.page.waitForTimeout(800);
const screen = await shown(bureau);
t.add('good', 'Bureau', 'presses « Essayer »', `${answer(r)}; the device shows « ${screen.join(' / ')} »`, r.texts.length === 1 && screen.length === 1);
await bureau.shot('23-03-active', [1280, 390], 'app-push-choice');
await yes(boss); await yes(money); await yes(stranger);

// ── What is told ─────────────────────────────────────────────────────────────────────────
for (const p of [bureau, boss, money]) p.seen = p.notices.length;
from = Date.now();
const urgent = await say({ kind: 'MATERIAL', urgent: true });
r = await told(bureau, from);
const letters = bureau.notices.map(n => n.text + n.page).join();
t.add('good', "Chef d'équipe", 'says something urgent; the office does not look at HYDRA', answer(r), r.texts[0] === 'Un message urgent attend.' && r.seconds < 60);
t.add('good', 'HYDRA', 'writes in the notice', `no name, no chantier, no amount: ${[...new Set(bureau.notices.map(n => n.text))].join(' ')}`, !/Équipe|PRJ|SOC|TND|\d{3}/.test(letters));
t.add('good', 'Bureau', 'touches the notice', `opens ${r.pages[0]}`, r.pages[0] === '/a-ecouter');
await bureau.go(r.pages[0]);
await bureau.shot('23-04-la-page-derriere');
from = Date.now();
await say({ urgent: true }); await say({ urgent: true }); await say();
r = await told(bureau, from, NOBODY);
const quiet = r.texts.length;
tenMinutes();
r = await told(bureau, from);
t.add('good', "Chef d'équipe", 'says three more things in the next minutes, two of them urgent', `${quiet} notices in the ten minutes, then one: ${answer(r)}`, quiet === 0 && r.texts.length === 1 && r.texts[0].startsWith('2 messages urgents'));
from = Date.now();
const danger = await say({ category: 'DANGER' });
r = await told(bureau, from);
t.add('good', "Chef d'équipe", 'signals a danger, two minutes after another notice', `${answer(r)}, not held by the ten minutes`, /danger/.test(r.texts[0]) && r.urgency[0] === 'high');
await yes(chefWeb);
must(await bureau.post(`/api/voices/${urgent}/take`), 'take');
from = Date.now();
must(await bureau.form(`/api/voices/${urgent}/ask`, 'words', { text: 'Quel diamètre ?' }, 'files', []), 'ask');
r = await told(chefWeb, from);
t.add('good', 'Bureau', 'asks a question to the person who spoke', `the chef: ${answer(r)}`, r.texts[0] === 'Une question vous attend.');
tenMinutes();
from = Date.now();
must(await chefWeb.form(`/api/voices/${urgent}/reply`, 'words', { text: 'Du 200' }, 'files', []), 'reply');
r = await told(bureau, from);
t.add('good', "Chef d'équipe", 'answers', `the office: ${answer(r)}`, r.texts[0] === 'Une réponse vous attend.');
tenMinutes();
for (const p of [boss, money]) p.seen = p.notices.length;
from = Date.now();
const paid = await money.post('/api/cash/movements/submit-payment', { movementType: 'OUT', fromPotId: co.bank, amount: 1250, movementDate: today(), projectId: co.siteA, partyId: co.supplier, label: 'Tubes', paymentMode: 'CHEQUE', paymentRef: '0001', noInvoiceReason: 'Avance' });
must(paid, 'payment');
const pay = sql(`select id from cash_movement where org_id = '${co.org}' and amount = 1250`);
await money.approve(pay, 'CASH_MOVEMENT');
r = await told(boss, from);
t.add('good', 'Finance', 'sends a payment to decide', `the gérante: ${answer(r)}; opens ${r.pages[0]}`, r.texts[0] === 'Un paiement attend votre décision.' && money.notices.length === money.seen);
await boss.go(r.pages[0]);
await boss.shot('23-05-paiement-a-decider');
const step = (await boss.get('/api/my-actions?size=100&type=CASH_MOVEMENT')).json.items.find(x => x.subjectId === pay);
from = Date.now();
must(await boss.post(`/api/processes/${step.instanceId}/steps/${step.stepInstanceId}/reject`, { comment: 'Pas ce mois-ci' }), 'reject');
r = await told(money, from);
t.add('good', 'Gérante', 'refuses it', `Finance: ${answer(r)}; the gérante is told nothing of her own act`, r.texts[0] === 'Une de vos demandes a été refusée.' && boss.notices.length === boss.seen);

// ── Mistakes of people ───────────────────────────────────────────────────────────────────
tenMinutes();
from = Date.now();
const heard = await say({ urgent: true });
must(await bureau.post(`/api/voices/${heard}/take`), 'take');
r = await told(bureau, from, NOBODY);
t.add('mistake', 'Bureau', 'was already listening when it arrived', answer(r), r.texts.length === 0);
from = Date.now();
const soon = await say({ urgent: true });
await hours('00:00', '00:30');
await say({ category: 'DANGER' });
r = await told(bureau, from);
t.add('mistake', "Chef d'équipe", 'signals a danger and an urgent need when the company is closed', `${answer(r)}: the rest waits for the opening`, r.texts.length === 1 && /danger/.test(r.texts[0]) && !/En tout/.test(r.texts[0]));
await hours('00:00', '23:59');
tenMinutes();
r = await told(bureau, Date.now());
t.add('good', 'HYDRA', 'at the opening', answer(r), r.texts.length === 1);
const wrong = await boss.put('/api/notices/push/settings', { on: true, from: '19:00', to: '07:00', sunday: false });
t.add('mistake', 'Gérante', 'types the end before the beginning', `${wrong.status} ${wrong.says}`, wrong.status === 400);
await Promise.all([bureau, bureau].map(p => p.page.evaluate(() => null)));
const endpoint = await bureau.page.evaluate(() => JSON.parse(localStorage.getItem('__push')));
const twice = await Promise.all([1, 2].map(() => bureau.post('/api/notices/push/devices', endpoint)));
t.add('mistake', 'Bureau', 'presses yes twice', `${twice.map(x => x.status).join(' and ')}; ${sql(`select count(*) from push_device where user_id = '${co.people.bureau.id}'`)} device`, sql(`select count(*) from push_device where user_id = '${co.people.bureau.id}'`) === '1');

// He signs out; somebody else takes the same phone; he comes back.
await bureau.go('/');
await bureau.page.evaluate(() => null);
await bureau.go('/mon-compte');
const logout = async p => { await p.page.locator('app-account-menu summary').click(); await p.press('Se déconnecter'); await p.page.waitForURL(/login/); };
await logout(bureau);
tenMinutes();
from = Date.now();
await say({ urgent: true });
r = await told(bureau, from, NOBODY);
t.add('mistake', 'Bureau', 'signs out and leaves the phone on the table', `${answer(r)}; ${sql(`select count(*) from push_device where user_id = '${co.people.bureau.id}'`)} device kept`, r.texts.length === 0 && sql(`select count(*) from push_device where user_id = '${co.people.bureau.id}'`) === '0');
const enter = async (p, who) => {
  const { SECRET } = await import('./lib.mjs');
  await p.page.locator('#email').fill(who.email); await p.page.locator('#password').fill(SECRET);
  await p.press('Se connecter'); await p.page.waitForURL(u => !u.pathname.startsWith('/login')); await p.quiet(); await p.page.waitForTimeout(800);
};
await enter(bureau, co.people.magasin);
const store = sql(`select count(*) from push_device where user_id = '${co.people.magasin.id}'`);
await bureau.go('/mon-compte');
t.add('mistake', 'Magasin', 'signs in on the same phone', `${store} device: nobody said yes for him; his page proposes it`, store === '0' && /Oui, me prévenir ici/.test(await bureau.text()));
await logout(bureau);
await enter(bureau, co.people.bureau);
tenMinutes();
from = Date.now();
await say({ urgent: true });
r = await told(bureau, from);
t.add('good', 'Bureau', 'comes back on his phone', `${answer(r)}, without a press`, r.texts.length === 1);

// Removed from another device: a lost phone.
const computer = await Person.signIn(co.people.bureau);
await service.give(computer);
await yes(computer);
await computer.shot('23-06-deux-appareils', [1280, 390], 'app-push-choice');
const lost = computer.page.locator('app-push-choice .devices li').filter({ hasNotText: 'celui-ci' });
await lost.getByRole('button', { name: 'Retirer' }).click();
await computer.see('Cet appareil ne sera plus prévenu');
tenMinutes();
from = Date.now();
await say({ urgent: true });
r = await told(computer, from);
const silent = await told(bureau, from, 5);
await bureau.go('/mon-compte');
t.add('mistake', 'Bureau', 'lost his phone and removes it from the computer', `the computer: ${answer(r)}; the phone: ${answer(silent)}; opened again, it proposes the yes and does not take it back alone`, r.texts.length === 1 && silent.texts.length === 0 && /Oui, me prévenir ici/.test(await bureau.text()));

// ── Technical mistakes ───────────────────────────────────────────────────────────────────
tenMinutes();
service.answer = 503;
const kept = await say({ urgent: true });
for (let i = 0; i < 6; i++) { await new Promise(x => setTimeout(x, 21_000)); sql(`update notice_sent set last_try = last_try - interval '5 minutes' where org_id = '${co.org}' and state = 'FAILED'`); }
const tries = +sql(`select max(tries) from notice_sent where item like '%${kept}%'`);
service.answer = 201;
t.add('technical', 'The service of notices', 'is down', `${tries} tries, then given up; the message is there: ${(await computer.get(`/api/voices/${kept}`)).status}`, tries === 3 && (await computer.get(`/api/voices/${kept}`)).status === 200);
if (process.env.RESTART) {
  tenMinutes();
  await say({ urgent: true });
  execSync(process.env.RESTART, { stdio: 'ignore', timeout: 100_000 });
  r = await told(computer, Date.now(), 90);
  const more = await told(computer, Date.now(), NOBODY);
  t.add('technical', 'HYDRA', 'restarts between the message and the notice', `${answer(r)}, once: ${more.texts.length} more; `, r.texts.length === 1 && more.texts.length === 0);
}
const bad = [];
for (const e of ['http://fcm.googleapis.com/fcm/send/abcdefgh', 'https://127.0.0.1:5432/abcdefghijk', 'https://example.test/abcdefghijkl']) bad.push(await computer.post('/api/notices/push/devices', { ...endpoint, endpoint: e }));
t.add('technical', 'Somebody', 'gives a false address, to make the server call it', bad.map(x => `${x.status} ${x.says}`)[0], bad.every(x => x.status === 400));
const mine = (await computer.get('/api/notices/push')).json.devices[0].id;
const gone = await stranger.call('DELETE', `/api/notices/push/devices/${mine}`), open = await chefWeb.get('/api/notices/push/settings');
t.add('technical', 'A person of another company; a chef', 'removes my device; reads the setting of the company', `${gone.status}, ${open.status}`, gone.status === 404 && open.status === 403);
t.add('technical', 'A person of another company', 'said yes and waits', `${stranger.notices.length} notices of all this`, stranger.notices.length === 0);
must(await boss.put('/api/notices/push/settings', { on: false, from: '07:00', to: '19:00', sunday: false }), 'off');
tenMinutes();
from = Date.now();
await say({ category: 'DANGER' });
r = await told(computer, from, NOBODY);
await computer.go('/mon-compte');
await computer.shot('23-07-societe-dit-non', [1280, 390], 'app-push-choice');
t.add('mistake', 'Gérante', 'stops the notices of the company', `${answer(r)}, even for a danger; « Mon compte » says why`, r.texts.length === 0 && /arrêté les notifications/.test(await computer.text()));
const double = sql(`select count(*) from (select user_id, item from notice_sent where org_id = '${co.org}' and item is not null group by 1, 2 having count(*) > 1) x`);
t.add('good', 'HYDRA', 'at the end', `${sql(`select count(*) from notice_sent where org_id = '${co.org}' and state = 'SENT'`)} things told, ${double} told twice`, double === '0');
void [danger, soon, id];
service.stop();
await done();
process.exitCode = t.end(boss, bureau, money, chefWeb, computer) ? 1 : 0;
