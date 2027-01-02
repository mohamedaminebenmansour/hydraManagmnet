/**
 * T410 (docs/modules/letter/papiers.md DP9, DP10): the insurance of a subcontractor ended. HYDRA says it before he is paid; the payment goes all the same. Then the company asks for a reason, and the paper is renewed.
 *   node e2e/stories/410-ended-paper.mjs   (settings: top of lib.mjs). Invented people and things only. It ends with 1 when something is not as written.
 */
import { Person, Table, company, done, must, today } from './lib.mjs';

const t = new Table('410-papier-fini'), SIZES = [390, 1440];
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const co = company('SOC-A'), { people } = co, [boss, finance] = await Promise.all([Person.signIn(people.gerant), Person.signIn(people.finance)]);
const fr = d => d.split('-').reverse().join('/');

await boss.go('/papiers');
await boss.press('Ajouter un papier');
await boss.page.locator('#dp-kind').selectOption('INSURANCE');
const names = await boss.page.locator('#dp-names option').evaluateAll(o => o.map(x => x.value)), his = must(await boss.get('/api/parties')).find(p => p.id === co.st1).name;
good('Gérante', '« De qui » proposes the suppliers and the subcontractors', names.join(', '), names.includes(his));
await boss.page.locator('#dp-who').fill(his);
await boss.page.locator('#dp-end').fill(fr(today(-4))); await boss.page.locator('#dp-end').press('Tab');
await boss.shot('410-1-papier', SIZES);
await boss.press('Enregistrer'); await boss.see('Fini depuis 4 jours');

const form = `/tresorerie/operations/new?type=OUT&partyId=${co.st1}&projectId=${co.siteA}&amount=100`, line = `Papier fini à renouveler : son assurance (fin le ${fr(today(-4))}).`;
await finance.go(form); await finance.unfold(); await finance.see('Papier fini');
odd('Finance', 'pays him: HYDRA says it before, without a block', line, (await finance.text()).includes(line) && !(await finance.text()).includes('Écrivez le motif'));
await finance.shot('410-2-payer', SIZES, 'text=Papier fini');

await boss.go('/entreprise?onglet=controles'); await boss.see('Papier fini');
const box = boss.page.locator('li, tr, article, section').filter({ hasText: 'Papier fini' }).last();
const ways = (await box.innerText()).replace(/\s+/g, ' ');
good('Gérante', 'chooses in « Contrôles »: nothing, a warning or a reason, never a block', ways, !/Bloquer/.test(ways));
await boss.shot('410-3-controle', SIZES, 'text=Papier fini');
must(await boss.put('/api/controls/PAY_ENDED_PAPER', { mode: 'REASON', fromAmount: 0 }), 'a reason');
await finance.go(form); await finance.unfold(); await finance.see('Papier fini');
await finance.shot('410-4-motif', SIZES, 'text=Papier fini');
good('Finance', 'the company asks for a reason now', '', (await finance.text()).includes('otif'));

await boss.go('/papiers'); await boss.page.getByText(his).first().click();
await boss.page.locator('#dp-end').fill(fr(today(365))); await boss.page.locator('#dp-end').press('Tab');
await boss.press('Enregistrer'); await boss.see('Papier renouvelé');
await finance.go(form); await finance.unfold(); await finance.page.waitForTimeout(800);
good('Finance', 'the paper is renewed: nothing is said', '', !(await finance.text()).includes('Papier fini'));
const faults = t.end(boss, finance);
await done();
process.exit(faults ? 1 : 0);
