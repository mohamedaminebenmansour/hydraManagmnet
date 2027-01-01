/**
 * T381 (docs/modules/subcontract/compte-du-sous-traitant.md): the company opens the door, gives a code to one person of a subcontractor; he reads his contracts and nothing else; the office closes it.
 *   node e2e/stories/381-his-account.mjs   (settings: top of lib.mjs). Invented people and things only. It ends with 1 when something is not as written.
 */
import { URL_, Person, Table, company, done, must } from './lib.mjs';

const t = new Table('381-acces-sous-traitant'), SIZES = [390, 1440];
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const co = company('SOC-A'), boss = await Person.signIn(co.people.gerant);
const his = async (path, token, body) => { const r = await fetch(URL_ + '/api' + path, { method: body ? 'POST' : 'GET', headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) }, body: body && JSON.stringify(body) }); return { status: r.status, said: await r.json().catch(() => null) }; };

must(await boss.put('/api/sub-accounts/door', { open: false }));
await boss.go('/sous-traitants');
await boss.press('Accès au téléphone'); await boss.see('Ouvrir aux sous-traitants');
good('Gérante', 'the door is closed by default', '', !(await boss.text()).includes('Donner un accès'));
await boss.shot('381-1-ferme', SIZES);
await boss.press('Ouvrir aux sous-traitants'); await boss.see('Donner un accès');
const firm = must(await boss.get('/api/sub-accounts')).firms.find(f => f.id === co.st1);
await boss.page.locator('#sa-firm').fill(firm.name); await boss.page.getByRole('option', { name: firm.name }).first().click();
const name = 'Chef ' + Date.now().toString().slice(-5);
await boss.page.locator('#sa-name').fill(name);
await boss.press('Afficher son code'); await boss.see('Bon une seule fois');
await boss.shot('381-2-code', SIZES);
const code = (await boss.page.locator('.code').innerText()).trim();
const entered = await his('/sub/sign-in', null, { code, phoneName: 'Téléphone exemple' });
good('Chef de pose', 'enters with ten digits, no e-mail', entered.said.firm, entered.status === 200 && entered.said.firm === firm.name);
odd('Somebody', 'uses the same code again', String((await his('/sub/sign-in', null, { code, phoneName: 'X' })).status), (await his('/sub/sign-in', null, { code, phoneName: 'X' })).status === 401);
const token = entered.said.token, page = await his('/sub/start', token);
good('Chef de pose', 'reads his contracts', page.said.contracts.map(c => c.reference).join(', '), page.said.contracts.length === firm.contracts);
const shut = await Promise.all(['/projects', '/subcontracts', '/mobile/start', '/parties'].map(p => his(p, token)));
odd('Chef de pose', 'tries the pages of the office', shut.map(s => s.status).join(', '), shut.every(s => s.status === 401));
await boss.press("C'est fait"); await boss.see('Connecté');
await boss.shot('381-3-acces', SIZES);
await boss.page.locator('li', { hasText: name }).getByRole('button', { name: "Fermer l'accès" }).click();
await boss.press('Oui, fermer'); await boss.see('Accès fermé');
odd('Gérante', 'closes: true at his next call', '', (await his('/sub/start', token)).status === 401);
const faults = t.end(boss);
await done();
process.exit(faults ? 1 : 0);
