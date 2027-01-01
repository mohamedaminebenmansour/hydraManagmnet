/**
 * T413 (docs/modules/cost/cout-a-la-fin.md): the cost at the end in four parts, each opens its papers; what nobody said is « pas dit »; a signed order is in the 13 weeks until its invoice comes.
 *   node e2e/stories/413-final-cost.mjs   (settings: top of lib.mjs). Invented people and amounts only. It ends with 1 when something is not as written.
 */
import { Person, Table, company, done, must, sql, today } from './lib.mjs';

const t = new Table('413-cout-a-la-fin'), SIZES = [390, 1440];
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const co = company('SOC-A'), by = co.people.gerant.id, one = q => sql(q + ' returning id').split('\n')[0];
// A market of 40 000, an order of 24 000 with an invoice of 8 000, a signed contract of 12 000 (lib.mjs) and a work in addition of 2 000.
const version = one(`insert into bordereau_version (org_id, project_id, version_no, label, status) values ('${co.org}', '${co.siteA}', 1, 'V1', 'ACTIVE')`);
const article = one(`insert into project_article (org_id, project_id) values ('${co.org}', '${co.siteA}')`);
sql(`insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price, article_id) values ('${co.org}', '${version}', array['Lot 1'], '101', 1, 'Pose', 'ML', 'ML', 400, 100, '${article}')`);
const client = one(`insert into party (org_id, type, name) values ('${co.org}', 'OTHER', 'Client A')`);
one(`insert into mkt_market (org_id, project_id, party_id, reference, signed_on, created_by) values ('${co.org}', '${co.siteA}', '${client}', 'M-413', current_date - 60, '${by}')`);
const order = one(`insert into purchase_order (org_id, project_id, supplier_party_id, reference, ordered_at, expected_at, created_by) values ('${co.org}', '${co.siteA}', '${co.supplier}', 'BC-413', '${today(-12)}', '${today(6)}', '${by}')`);
sql(`insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values ('${co.org}', '${order}', '${co.tube}', 240, 'ML', 100, '${by}')`);
for (const s of ['PENDING_APPROVAL', 'CONFIRMED']) sql(`update purchase_order set status = '${s}' where id = '${order}'`);
const invoice = ht => sql(`insert into facture (org_id, project_id, supplier_party_id, bc_id, status, reference, invoice_date, due_date, amount_ht, amount_tva, amount_ttc, created_by) values ('${co.org}', '${co.siteA}', '${co.supplier}', '${order}', 'VALIDATED', 'FA-${ht}', '${today(-3)}', '${today(20)}', ${ht}, ${ht * 0.19}, ${ht * 1.19}, '${by}')`);
invoice(8000);
const cause = one(`insert into company_list_item (org_id, list, label, created_by) values ('${co.org}', 'EXTRA_CAUSE', 'Demande du client', '${by}')`);
sql(`insert into extra_work (id, org_id, project_id, day, cause_id, what, quantity, unit, price, created_by) values (gen_random_uuid(), '${co.org}', '${co.siteA}', '${today(-2)}', '${cause}', 'Casser un regard', 2, 'U', 1000, '${by}')`);

const chef = await Person.signIn(co.people.chefProjet), address = `/couts/a-la-fin?projectId=${co.siteA}`;
await chef.go(`/projects/${co.siteA}`);
await chef.page.getByRole('link', { name: 'Coût à la fin, en quatre parts' }).click();
await chef.see('Au moins');
good('Chef Projet Un', 'opens the page: nobody said what is left, so no margin', '', (await chef.text()).includes('pas dit'));
await chef.shot('413-pas-dit', SIZES);
await chef.page.locator('#fc-amount').fill('5000');
await chef.page.locator('#fc-note').fill('Sable, gasoil et salaires');
await chef.page.getByRole('button', { name: 'Enregistrer' }).click();
await chef.see('une perte de');
const page = must(await chef.get(`/api/projects/${co.siteA}/final-cost`));
good('Chef Projet Un', 'says 5 000: 8 000 + 28 000 + 5 000 + 2 000 = 43 000 for 40 000 of works', `${page.total} / ${page.margin}`, page.total === 43000 && page.margin === -3000 && page.spent === 8000 && page.ordered === 28000 && page.extra === 2000);
await chef.shot('413-quatre-parts', SIZES);
await chef.shot('413-papiers', SIZES, '#fc-papers');
await chef.page.locator('#fc-papers').getByText('BC-413').first().click();
await chef.page.waitForURL('**/stock/commandes/**');
good('Chef Projet Un', 'opens the order behind the figure', chef.page.url().split('/').slice(3, 5).join('/'), chef.page.url().includes('/stock/commandes/' + order));

const finance = await Person.signIn(co.people.gerant);
await finance.go('/tresorerie/prevision');
await finance.see('commande signée sans facture');
const lines = async () => must(await finance.get('/api/cash/insight/forecast')).plan.lines.filter(l => l.source === 'ORDER');
good('Gérante', 'the order is in the 13 weeks, with its TVA', (await lines()).map(l => `${l.out} le ${l.date}`).join(), (await lines())[0]?.out === 19040);
await finance.shot('413-prevision', SIZES);
invoice(16000);
good('Gérante', 'its invoice came: the order leaves, nothing twice', '', (await lines()).length === 0);
await chef.go(address);
const after = must(await chef.get(`/api/projects/${co.siteA}/final-cost`));
good('Chef Projet Un', 'the cost at the end did not move: the money changed part', `${after.spent} + ${after.ordered}`, after.total === 43000 && after.spent === 24000);
const other = await Person.signIn(co.people.chefChantier);
odd('Chef Chantier Un', 'is refused', '', (await other.get(`/api/projects/${co.siteA}/final-cost`)).status === 403);
const faults = t.end(finance);
await done();
process.exit(faults ? 1 : 0);
