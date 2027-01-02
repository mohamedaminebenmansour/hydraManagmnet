/**
 * T369 to T375 (docs/product/ROAD-12.md, part B): what the phone of the chantier sends, and what the office then sees. Invented people and things only.
 *   node e2e/stories/371-site-mode.mjs   (settings: top of lib.mjs; SHOTS=no takes no picture). It ends with 1 when something is not as written.
 */
import { Person, Phone, Table, company, done, id, must, print, sql, today } from './lib.mjs';

const t = new Table('371-mode-chantier'), SHOTS = process.env.SHOTS !== 'no', SIZES = [390, 1440];
const co = company('SOC-A'), { people } = co, line = id();
const boss = await Person.signIn(people.gerant), checker = await Person.signIn(people.conducteur), store = await Person.signIn(people.magasin), chief = await Phone.signIn(people.chefChantier);
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const shot = async (who, path, name, near) => { if (SHOTS) { await who.go(path); await who.shot(name, SIZES, near); } };
const drawn = async words => {
  const p = await boss.context.newPage();
  await p.setContent(`<body style="margin:0;background:#a9845b;font:700 40px sans-serif;color:#fff"><div style="margin:120px 0;height:90px;background:#1f3a5f;padding:20px">${words}</div>`);
  const jpeg = await p.screenshot({ type: 'jpeg', quality: 60, clip: { x: 0, y: 0, width: 640, height: 360 } });
  await p.close();
  return jpeg;
};
const entry = (kind, more = {}) => ({ id: id(), projectId: co.siteA, kind, capturedAt: new Date().toISOString(), files: 0, ...more });
const photo = async (e, words) => { const jpeg = await drawn(words); must(await chief.file(e.id, { buffer: jpeg }, id(), print(jpeg), 'PHOTO'), 'photo'); };
const send = async (...all) => must(await chief.send(...all), 'send').results.map(r => r.state).join(', ');

sql(`update app_user set created_at = now() where org_id = '${co.org}'`);
sql(`insert into project_member (project_id, user_id, can_upload) values ('${co.siteA}', '${people.chefChantier.id}', true) on conflict (project_id, user_id) do update set can_upload = true`);
const depot = sql(`insert into stock_location (org_id, type, project_id, name, created_by) values ('${co.org}', 'SITE', '${co.siteA}', 'Dépôt PRJ-A', '${people.gerant.id}') returning id`).split('\n')[0];
must(await boss.put('/api/places/lines', { id: line, projectId: co.siteA, name: 'T1', text: 'P1;0\nP2;100\nP3;200', version: null }), 'line');
must(await boss.post('/api/stock/moves', { moveType: 'IN', qty: 200, toLocationId: depot, itemId: co.tube, projectId: co.siteA, note: 'Début' }), 'stock');
const order = sql(`insert into purchase_order (org_id, project_id, supplier_party_id, status, reference, ordered_at, expected_at, created_by) values ('${co.org}', '${co.siteA}', '${co.supplier}', 'DRAFT', 'BC-1', '${today(-5)}', '${today()}', '${people.achat.id}') returning id`).split('\n')[0];
sql(`insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values ('${co.org}', '${order}', '${co.tube}', 60, 'ML', 45, '${people.achat.id}'), ('${co.org}', '${order}', '${co.valve}', 2, 'U', 300, '${people.achat.id}')`);
sql(`update purchase_order set status = 'CONFIRMED' where id = '${order}'`);

// ── The first minute (T375) ────────────────────────────────────────────────────────────────
let first = must(await boss.get('/api/home/first'));
good('Gérante', 'opens HYDRA for the first time', first?.kind, first?.kind === 'EVENING');
await shot(boss, '/', '375-gerant-premiere-minute');

// ── The trench, earth and rock (T369) ──────────────────────────────────────────────────────
const dig = entry('WORK', { files: 1, place: { lineId: line, step: 'Tranchée', fromPk: 0, toPk: 100, pictured: true, grounds: [{ kind: 'EARTH', from: 0, to: 60 }, { kind: 'ROCK', from: 60, to: 100 }] } });
good('Chef de chantier', 'sends the trench: earth, then rock', await send(dig), true);
await photo(dig, 'T1, tranchée');
first = must(await checker.get('/api/home/first'));
good('Conducteur', 'his first minute is this photo', first?.kind, first?.kind === 'CHECK' && first.entryId === dig.id);
await shot(checker, '/', '375-conducteur-premiere-minute');
await shot(checker, `/avancement?chantier=${co.siteA}`, '369-terre-et-rocher');

// ── « Matériel » (T371) ────────────────────────────────────────────────────────────────────
const need = entry('NEED', { quantity: 40, need: { kind: 'MATERIAL', itemId: co.tube, words: 'Tube DN 200' } }), taken = entry('NEED', { quantity: 12, need: { kind: 'MATERIAL', itemId: co.tube, words: 'Tube DN 200', taken: true } });
await send(need, taken);
odd('Chef de chantier', 'the network cuts, the same two are sent again', await send(need, taken), sql(`select count(*) from site_request where org_id = '${co.org}'`) === '2');
good('Chef de chantier', 'reads where his requests are', (await chief.mine(taken.id)).stateLabel, (await chief.mine(taken.id)).stateLabel.startsWith('Déjà pris'));
await shot(store, '/besoins', '371-besoins-magasin');

// ── « C'est arrivé » (T372) ────────────────────────────────────────────────────────────────
const awaited = (await chief.call('GET', '/api/mobile/start')).json.sites.find(s => s.id === co.siteA).awaited;
good('Chef de chantier', 'sees the order awaited here, without a price', JSON.stringify(awaited), awaited.length === 1 && !JSON.stringify(awaited).replace(/[0-9a-f]{8}-[0-9a-f-]{27}/g, '').includes('45'));
const truck = entry('RECEPTION', { files: 1, orderId: order, arrived: 'ALL' }), broken = entry('RECEPTION', { orderId: order, arrived: 'DAMAGED' });
await send(truck, broken);
await photo(truck, 'BL 1042');
good('Chef de chantier', 'the stock has not moved', sql(`select count(*) from stock_move where org_id = '${co.org}'`), sql(`select count(*) from stock_move where org_id = '${co.org}'`) === '1');
await checker.go(`/terrain/${truck.id}`);
const page = await checker.text();
good('Conducteur', 'opens the truck: the order is chosen, the quantities are proposed', page.match(/Le chantier dit[^\n]*/)?.[0], page.includes('BC-1') && page.includes('Tout est là') && (await checker.page.locator('#fd-q0').inputValue()).startsWith('60'));
await shot(checker, `/terrain/${truck.id}`, '372-arrivee-tout-est-la', 'app-field-decision');
await shot(checker, `/terrain/${broken.id}`, '372-arrivee-abime', 'app-field-decision');

// ── « Fin de journée » (T374) ──────────────────────────────────────────────────────────────
const evening = async () => (await chief.call('GET', `/api/mobile/evening?projectId=${co.siteA}`)).json;
let day = await evening();
good('Chef de chantier', 'reads what is missing', JSON.stringify(day.missing), day.people === null && day.missing.includes('PEOPLE'));
await send(entry('TEAM', { team: [{ trade: 'Maçon', count: 3, hours: 8 }] }));
const close = entry('DAY', { day: today() });
await send(close);
odd('Chef de chantier', 'closes twice', await send(close), true);
day = await evening();
good('Chef de chantier', 'the day is closed, nothing is missing', `${day.closed?.by} ${JSON.stringify(day.missing)}`, day.closed && day.missing.length === 0);
await boss.go('/ce-soir');
good('Gérante', '« Ce soir » says who closed the day', (await boss.text()).match(/Journée fermée[^\n]*/)?.[0], (await boss.text()).includes('Journée fermée par Chef Chantier Un'));
await shot(boss, '/ce-soir', '374-ce-soir-journee-fermee');

const bad = t.end(boss, checker, store);
await done();
process.exit(bad ? 1 : 0);
