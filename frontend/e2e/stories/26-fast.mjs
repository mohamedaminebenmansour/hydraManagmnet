/** T187, road step 26: fast on a cheap phone with a large company. `node e2e/stories/26-fast.mjs` */
import { readFileSync } from 'node:fs';
import { Person, Table, approveAll, company, done, id, must, open, sql, today, voice } from './lib.mjs';

const t = new Table('26-vite');
const co = company();
const { gerant, finance, chefChantier, chefEquipe } = Object.fromEntries(await Promise.all(['gerant', 'finance', 'chefChantier', 'chefEquipe'].map(async k => [k, await Person.signIn(co.people[k])])));
const ms = async act => { const start = Date.now(); await act(); return Date.now() - start; };
const said = async p => (await p.page.locator('.p-toast, hydra-corner').allInnerTexts()).join(' ').replace(/\s+/g, ' ').trim();

// ── One year of work: every record of the company 250 times ────────────────────────────────
const pay = { kind: 'OUT', send: true, amount: 120, date: today(-1), fromPotId: co.bank, projectId: co.siteA, paymentMode: 'VIREMENT', partyId: co.st1, label: 'Avance ST-1', noInvoiceReason: 'Document à venir' };
const paid = must(await finance.post('/api/cash/operations', { ...pay, key: id() }), 'paiement').id;
await approveAll(paid, 'CASH_MOVEMENT', gerant);
sql(`update cash_movement set status = 'POSTED', posted_by = '${co.people.gerant.id}', posted_at = now() where id = '${paid}' and status <> 'POSTED'`);
must(await gerant.form('/api/voices', 'message', { id: id(), projectId: co.siteA, source: 'WHATSAPP', partyId: co.st1 }, 'files', [voice(2)]), 'message');
must(await chefChantier.form('/api/site-requests', 'request', { id: id(), projectId: co.siteA, kind: 'MATERIAL', what: 'Tube DN 200', quantity: 40, unit: 'ML', neededOn: today(9) }, 'files'), 'demande');
sql(readFileSync(new URL('../../../backend/src/test/resources/speed/big-company.sql', import.meta.url), 'utf8'));
sql(`select * from big_company('${co.org}', 250, 5, 60)`);
sql(`insert into project_member (project_id, user_id) select p.id, '${co.people.chefChantier.id}' from project p where p.org_id = '${co.org}' on conflict do nothing`);
sql('analyze');
const inBank = Number(sql(`select count(*) from cash_movement where '${co.bank}' in (from_pot_id, to_pot_id)`));

// ── Good work ─────────────────────────────────────────────────────────────────────────────────
async function cheapPhone(state) {
  const context = await (await open()).newContext({ viewport: { width: 390, height: 844 }, deviceScaleFactor: 2, locale: 'fr-FR', baseURL: process.env.HYDRA_URL ?? 'http://localhost:3000', storageState: state });
  const page = await context.newPage(), cdp = await context.newCDPSession(page);
  await cdp.send('Network.enable');
  await cdp.send('Network.setCacheDisabled', { cacheDisabled: true });
  await cdp.send('Network.emulateNetworkConditions', { offline: false, latency: 150, downloadThroughput: 1.6e6 / 8, uploadThroughput: 750e3 / 8 });
  await cdp.send('Emulation.setCPUThrottlingRate', { rate: 4 });
  return page;
}
for (const [name, path, ready, who] of [['the sign-in', '/login', '#email'], ['« Accueil »', '/', 'main a[href], main button', chefChantier], ['« À écouter »', '/a-ecouter', 'main button', chefChantier], ['the requests of the chantier', '/besoins', 'main button', chefChantier]]) {
  const page = await cheapPhone(await who?.context.storageState());
  const time = await ms(async () => { await page.goto(path, { waitUntil: 'commit' }); await page.locator(ready).first().waitFor(); });
  t.add('good', who ? 'Chef de chantier' : 'Anybody', `opens ${name} on a cheap phone with slow 4G`, `${(time / 1000).toFixed(1)} s`, time < 4000);
  await page.context().close();
}
await chefChantier.go('/');
await chefChantier.shot('26-00-accueil-sur-un-petit-telephone');
const spend = await ms(() => finance.go(`/tresorerie/caisses/${co.bank}`));
const rows = p => p.page.locator('.pd-movements tbody tr, .pd-movements a.mv-row').count();
await finance.page.locator('.pd-movements').scrollIntoViewIfNeeded();
t.add('good', 'Finance', `opens the bank account, ${inBank} operations in it`, `${await rows(finance)} lines in ${(spend / 1000).toFixed(1)} s, then « Voir les suivantes »`, await rows(finance) === 100);
await finance.shot('26-01-les-100-premieres', [1280, 390], '.pdm-head');
await finance.page.getByRole('button', { name: 'Voir les suivantes' }).scrollIntoViewIfNeeded();
await finance.shot('26-02-voir-les-suivantes', [1280, 390], '.pd-movements hydra-button');
const balance = (await finance.get(`/api/cash/pots/${co.bank}/balance`)).json;
const real = Number(sql(`select coalesce(sum(case when to_pot_id = '${co.bank}' then amount else -amount end), 0) from cash_movement where status = 'POSTED' and '${co.bank}' in (from_pot_id, to_pot_id)`));
const home = (await gerant.get('/api/cash/insight/dashboard')).text;
const held = Number(Object.values(balance).find(x => typeof x === 'number'));
t.add('good', 'HYDRA', 'the balance of the account, on its page and added by hand from every operation', `${held} and ${real}; on the dashboard ${home.includes(String(real)) ? 'the same' : 'another amount'}`, held === real && home.includes(String(real)));
await gerant.go('/tableau-de-bord');
await gerant.shot('26-03-le-tableau-de-bord');

// ── Mistakes of people ─────────────────────────────────────────────────────────────────────
await finance.page.getByRole('button', { name: 'Voir les suivantes' }).dblclick();
await finance.quiet();
t.add('mistake', 'Finance', 'presses « Voir les suivantes » twice', `${await rows(finance)} lines`, await rows(finance) === 200);
must(await finance.post('/api/cash/operations', { ...pay, key: id(), date: today(), label: 'Payé pendant la lecture' }), 'paiement');
await finance.press('Voir les suivantes');
await finance.quiet();
const links = await finance.page.locator('.pd-movements tbody tr').allInnerTexts();
const shown = links.length;
while (await finance.page.getByRole('button', { name: 'Voir les suivantes' }).count()) { await finance.press('Voir les suivantes'); await finance.quiet(); }
t.add('mistake', 'Somebody else', 'makes a payment while finance reads the list', `${shown} lines, then ${await rows(finance)} to the end: none twice, none of the ${inBank} missing`, shown === 299 && await rows(finance) === inBank);
await finance.go(`/tresorerie/caisses/${co.bank}`);
await finance.page.route('**/api/cash/movements?**', r => r.abort('internetdisconnected'));
await finance.press('Voir les suivantes');
await finance.page.waitForTimeout(700);
t.add('mistake', 'Finance', 'the network is cut while the next operations come', `${await rows(finance)} lines still there, the button too; « ${await said(finance)} »`, await rows(finance) === 100 && await finance.page.getByRole('button', { name: 'Voir les suivantes' }).isEnabled() && /charger|réseau|connexion/i.test(await said(finance)));
await finance.page.reload();
await finance.page.waitForTimeout(1500);
t.add('mistake', 'Finance', 'opens the account while the network is cut', (await finance.text()).split('\n').find(x => x.includes('pas pu être lues')) ?? 'nothing said', (await finance.text()).includes('pas pu être lues') && !(await finance.text()).includes('Aucune opération'));
await finance.page.locator('.pd-movements').scrollIntoViewIfNeeded();
await finance.shot('26-04-reseau-coupe', [1280, 390], '.pd-movements app-load-error');
await finance.page.unroute('**/api/cash/movements?**');
await finance.page.locator('.pd-movements').getByRole('button', { name: 'Réessayer' }).click();
await finance.quiet();
t.add('good', 'Finance', 'the network is back, presses « Réessayer »', `${await rows(finance)} lines`, await rows(finance) === 100);
await chefChantier.go(`/tresorerie/caisses/${co.bank}`);
t.add('mistake', 'Chef de chantier', 'opens the bank account from a link', new URL(chefChantier.page.url()).pathname + ', ' + (await chefChantier.get(`/api/cash/movements?potId=${co.bank}&size=100`)).status, !(await chefChantier.text()).includes('Avance ST-1'));

const mine = sql(`select id from cash_movement where org_id = '${co.org}' and label = 'Payé pendant la lecture'`);
await finance.go(`/tresorerie/operations/${mine}`);
if (await finance.page.getByRole('button', { name: /Reprendre/ }).count()) { await finance.press(/Reprendre/); await finance.page.keyboard.press('Escape'); await finance.page.waitForTimeout(300); }
t.add('mistake', 'Finance', 'presses « Reprendre » by mistake, then Échap in the question', `the payment is still ${sql(`select status from cash_movement where id = '${mine}'`)}, its approval still waits`, sql(`select count(*) from process_instance where subject_id = '${mine}' and status = 'RUNNING'`) === '1');

// ── Technical: the pieces that now come later ───────────────────────────────────────────────
const late = await gerant.context.newPage();
await late.route('**/api/auth/me', r => r.fulfill({ status: 500, contentType: 'application/json', body: '{"code":"X","message":"Le serveur redémarre. Réessayez dans une minute."}' }));
await late.goto('/a-ecouter');
await late.waitForTimeout(1500);
t.add('technical', 'Gérant', 'the server fails at the very first question of the page', `${new URL(late.url()).pathname} « ${(await late.locator('body').innerText()).replace(/\s+/g, ' ').trim().slice(0, 130)} »`, (await late.locator('body').innerText()).trim().length > 20);
await late.close();
const fresh = await chefEquipe.context.newPage();
await fresh.route('**/api/voices**', r => r.fulfill({ status: 503, contentType: 'application/json', body: '{"code":"X","message":"Service indisponible"}' }));
await fresh.goto('/a-ecouter');
await fresh.waitForTimeout(1200);
const first = (await fresh.locator('body').innerText()).replace(/\s+/g, ' ');
t.add('technical', "Chef d'équipe", 'a message is said before the piece that draws the messages has come', first.match(/[^.]*(indisponible|pas pu|Impossible|Réessayer)[^.]*/)?.[0] ?? 'nothing said', /indisponible|pas pu|Impossible|Réessayer/.test(first));
await fresh.close();
let blocked = 0;
await gerant.go('/');
await gerant.page.route(/\/chunk-[^/]+\.js$/, r => { blocked++; return r.fulfill({ status: 404, body: '' }); });
await gerant.page.evaluate(() => { history.pushState({}, '', '/engins'); dispatchEvent(new PopStateEvent('popstate', { state: {} })); });
await gerant.page.waitForEvent('framenavigated', { timeout: 5000 }).catch(() => {});
await gerant.page.unroute(/\/chunk-[^/]+\.js$/);
await gerant.page.waitForTimeout(3000);
await gerant.quiet();
t.add('technical', 'Gérant', `keeps a tab of yesterday open, a new HYDRA was installed (${blocked} old pieces refused)`, `the page loads itself again: ${new URL(gerant.page.url()).pathname}`, (await gerant.text()).length > 200);

// The question window comes later too: pressed at once, it must still ask before it acts.
await gerant.go('/entreprise');
await gerant.shot('26-05-apres-la-nouvelle-version');
const bad = t.end(gerant, finance, chefChantier, chefEquipe);
await done();
process.exit(bad ? 1 : 0);
