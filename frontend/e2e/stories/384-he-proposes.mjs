/**
 * T384 (docs/modules/subcontract/compte-du-sous-traitant.md CS14 to CS20): a subcontractor says his team and a problem from his phone; the chef de chantier answers on « Fiches du jour ». Nothing counts before.
 *   node e2e/stories/384-he-proposes.mjs   (settings: top of lib.mjs). Invented people and things only. It ends with 1 when something is not as written.
 */
import { URL_, Person, Table, company, done, id, must, sql } from './lib.mjs';

const t = new Table('384-il-propose'), SIZES = [390, 1440];
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const co = company('SOC-A'), boss = await Person.signIn(co.people.gerant), chef = await Person.signIn(co.people.chefChantier);
const his = async (path, token, body) => { const r = await fetch(URL_ + '/api' + path, { method: body ? 'POST' : 'GET', headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) }, body: body && JSON.stringify(body) }); return { status: r.status, said: await r.json().catch(() => null) }; };

must(await boss.put('/api/sub-accounts/door', { open: true }));
const made = must(await boss.post('/api/sub-accounts', { partyId: co.st1, name: 'Chef de pose' }));
const token = (await his('/sub/sign-in', null, { code: made.code ?? made.shown?.code, phoneName: 'Téléphone exemple' })).said.token;
const start = (await his('/sub/start', token)).said, contract = start.contracts[0], trade = start.words.trades[0].name, trouble = start.words.problems[0];
good('Chef de pose', 'reads the lists of the company', `${start.words.trades.length} métiers, ${start.words.machines.length} engins`, start.words.trades.length > 3);

const say = async more => { const one = { id: id(), contractId: contract.id, capturedAt: new Date(Date.now() - 60_000).toISOString(), ...more }; const r = await his('/sub/entries', token, { sentAt: new Date().toISOString(), entries: [one] }); return { id: one.id, ...(r.said.results?.[0] ?? { state: String(r.status) }) }; };
const team = (count, name = trade) => ({ kind: 'TEAM', team: [{ trade: name, count, hours: 8 }], machines: [] });
const named = await say(team(1, 'Untel Exemple'));
odd('Chef de pose', 'writes the name of a person as a trade', `${named.state} ${named.message ?? ''}`, named.state === 'rejected');
await say(team(9)); const right = await say(team(3)), problem = await say({ kind: 'PROBLEM', category: trouble.code, note: 'Accès bloqué' });
const sheet = () => Number(sql(`select count(*) from site_day where project_id = '${co.siteA}'`)) + Number(sql(`select count(*) from ticket where project_id = '${co.siteA}'`));
good('Chef de pose', 'says 9, corrects it to 3, and a problem: nothing counts yet', `${right.state}, ${problem.state}`, sheet() === 0);

await chef.go(`/fiches`);
await chef.see("attendent votre oui");
good('Chef chantier', 'reads only the corrected one', '', (await chef.text()).includes(`3 ${trade}`) && !(await chef.text()).includes(`9 ${trade}`));
await chef.shot('384-attend', SIZES);
await chef.page.getByRole('button', { name: 'Non', exact: true }).last().click();
await chef.see("Pas vu sur le chantier"); await chef.shot('384-pourquoi-non', SIZES);
await chef.press('Déjà dit au bureau'); await chef.see('Un sous-traitant attend votre oui');
await chef.press("Oui, c'est juste"); await chef.page.getByText('attend votre oui').waitFor({ state: 'hidden' });
good('Chef chantier', 'one press: 3 people on the sheet, in the name of this firm', '', sql(`select string_agg(trim_scale(l.quantity) || ' ' || r.name, ',') from site_day_line l join site_day d on d.id = l.day_id join site_resource r on r.id = l.resource_id where d.project_id = '${co.siteA}' and l.contract_id = '${co.contracts.st1}'`) === `3 ${trade}`);
await chef.shot('384-compte', SIZES);
const mine = (await his('/sub/entries', token)).said.items, state = i => mine.find(x => x.id === i);
good('Chef de pose', 'reads the answers', `${state(right.id).state}, ${state(problem.id).state} ${state(problem.id).reason}`, state(right.id).state === 'ACCEPTED' && state(problem.id).reasonCode === 'KNOWN');
const faults = t.end(boss);
await done();
process.exit(faults ? 1 : 0);
