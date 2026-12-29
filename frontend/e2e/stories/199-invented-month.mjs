/**
 * T199, T202: one invented month, from the first sign-in to « Valider le mois ». One company, two chantiers, eight roles, November 2026. docs/product/INVENTED-MONTH.md
 *   OWNER_PASSWORD=… e2e/stories/clock.sh start, then with the same variables: node e2e/stories/199-invented-month.mjs   (UNTIL=<day of the month> stops earlier)
 * The clock of the server and of its database moves with the story (clock.sh). Beside HYDRA, an office person writes the same money in an Excel, with the figures of the real papers,
 * never read in HYDRA: `money` below. month/excel.py makes that Excel; tools/controle/convert.py and analyse.py read it; every total must be the same to the millime.
 */
import { execFileSync } from 'node:child_process';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { OUT, Person, Table, approveAll, company, done, id, must, sql, voice } from './lib.mjs';

const HERE = dirname(fileURLToPath(import.meta.url)), ROOT = join(HERE, '../../..'), UNTIL = Number(process.env.UNTIL ?? 99), SHOTS = process.env.SHOTS !== 'no';
const t = new Table('199-un-mois'), D = n => `2026-11-${String(n).padStart(2, '0')}`, fr = d => d.split('-').reverse().join('/');
const num = v => Number(v ?? 0), answer = r => `${r.status} ${r.says || r.text.slice(0, 160)}`;
const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
const paper = name => ({ name: `${name}.png`, mimeType: 'image/png', buffer: png });
let now = D(1), mistakes = 0;

// ── The Excel of the office: what really happened, with the figure of the paper ─────────────
const money = { bank: [], boxes: { Alpha: [], Beta: [] }, sub: { 'ST Ali Alpha': [], 'ST Sami Beta': [] } };
const wrote = (where, row) => { (where === 'bank' ? money.bank : money.boxes[where]).push({ date: now, in: 0, out: 0, mode: 'Virement', bon: '', facture: '', cat: '', ...row }); };

// ── People. Twelve hours end a session, so each day everybody signs in again, as in life ─────
const P = {};
class Worker extends Person {
  async call(method, path, body, headers) {
    let r = await super.call(method, path, body, headers);
    for (let again = 0; r.status === 401 && again < 3; again++) { if (again) await new Promise(ok => setTimeout(ok, 1100)); await this.enter(); r = await super.call(method, path, body, headers); }   // a thread of the server may still read the hour before
    return r;
  }
  async enter() {
    await super.call('GET', '/api/auth/password-policy');
    must(await super.call('POST', '/api/auth/login', { email: this.who.email, password: this.who.password }), `sign-in ${this.who.name}`);
  }
  async go(path) { if ((await super.call('GET', '/api/auth/me')).status === 401) await this.enter(); return super.go(path); }
}
const SMALL = { width: 390, height: 844 };
async function arrives(who, size) {
  const { open, URL_ } = await import('./lib.mjs');
  const p = new Worker();
  p.who = who; p.errors = [];
  p.context = await (await open()).newContext({ viewport: size ?? { width: 1280, height: 900 }, deviceScaleFactor: 2, locale: 'fr-FR', timezoneId: 'Africa/Tunis', baseURL: URL_, permissions: ['microphone', 'camera', 'geolocation'], geolocation: { latitude: 36.8, longitude: 10.2 } });
  p.page = await p.context.newPage();
  p.page.on('pageerror', e => p.errors.push(`navigateur: ${e.message}`));
  p.page.on('response', r => { if (r.url().includes('/api/') && r.status() >= 500) p.errors.push(`${now} ${r.status()} ${r.url()}`); });
  await p.context.clock.setSystemTime(new Date(`${now}T09:00:00+01:00`));
  return p;
}
class Stop extends Error {}
async function day(n, hour = '08:30', month = 11) {
  if (n > UNTIL && month === 11) throw new Stop();
  now = `2026-${month}-${String(n).padStart(2, '0')}`;
  execFileSync(join(HERE, 'clock.sh'), ['set', now, hour]);
  for (const p of Object.values(P)) await p.context.clock.setSystemTime(new Date(`${now}T${hour}:00+01:00`));
  console.log(`\n── ${new Date(`${now}T12:00Z`).toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long' })} ${hour}`);
}
const good = (who, did, hydra, right) => t.add('good', who, `${fr(now).slice(0, 5)} ${did}`, hydra, right);
const mistake = (who, did, hydra, right) => { mistakes++; t.add('mistake', who, `${fr(now).slice(0, 5)} ${did}`, hydra, right); };
const wrong = (who, did, hydra, right) => t.add('technical', who, `${fr(now).slice(0, 5)} ${did}`, hydra, right);
const shot = async (p, name, near) => { if (SHOTS) await p.shot(`199-${name}`, [1280, 390], near); };
const at = async () => { const b = async pot => num((await gerant.get(`/api/cash/pots/${pot}/balance`)).json?.balance); return { bank: await b(co.bank), Alpha: await b(co.boxA), Beta: await b(co.boxB) }; };
const same = (a, b) => Math.abs(a - b) < 0.0005;
const co = {};
let gerant, bureau, achat, magasin, chefA, chefB, chefProjet, metreur, finance;

// ── Each part keeps a copy of the database: FROM=week3 plays only from there (while one works on this file) ──
const PARTS = { november: month, week1, contracts, orders, week2, week3, week4, truth, statement30, december, leaving }, FROM = process.env.FROM ?? 'november', KEEP = join(OUT, 'keep');
const psqlFile = f => execFileSync('psql', ['-d', process.env.PGDATABASE ?? 'hydra_live', '-q', '-v', 'ON_ERROR_STOP=1', '-f', f], { stdio: 'pipe', maxBuffer: 1 << 28 });
function keep(part) {
  mkdirSync(KEEP, { recursive: true });
  execFileSync('pg_dump', ['-d', process.env.PGDATABASE ?? 'hydra_live', '--data-only', '--disable-triggers', '-T', 'flyway_schema_history', '-f', join(KEEP, `${part}.sql`)], { stdio: 'pipe' });
  writeFileSync(join(KEEP, `${part}.json`), JSON.stringify({ co, money, now, mistakes, rows: t.rows, people: Object.fromEntries(Object.entries(P).map(([k, p]) => [k, { ...p.who, small: k.length === 5 && k.startsWith('chef') }])) }));
}
async function back(part) {
  const s = JSON.parse(readFileSync(join(KEEP, `${part}.json`), 'utf8'));
  writeFileSync(join(KEEP, 'empty.sql'), `set session_replication_role = replica; do $$ begin execute (select 'truncate ' || string_agg(format('%I', tablename), ', ') || ' cascade' from pg_tables where schemaname = 'public' and tablename <> 'flyway_schema_history'); end $$;`);
  psqlFile(join(KEEP, 'empty.sql')); psqlFile(join(KEEP, `${part}.sql`));
  Object.assign(co, s.co); Object.assign(money, s.money); mistakes = s.mistakes; t.rows = s.rows; now = s.now;
  execFileSync(join(HERE, 'clock.sh'), ['set', now, '18:00']);
  for (const [k, who] of Object.entries(s.people)) { P[k] = await arrives(who, who.small ? SMALL : undefined); await P[k].enter(); }
  ({ gerant, bureau, achat, magasin, chefA, chefB, chefProjet, metreur, finance } = P);
}
async function play() {
  const names = Object.keys(PARTS), first = names.indexOf(FROM);
  if (first > 0) await back(FROM);
  for (const [i, part] of names.entries()) if (i >= first) { if (i > first) keep(part); await PARTS[part](); }
}
try { await play(); } catch (e) { if (!(e instanceof Stop)) { console.error(e); process.exitCode = 1; } }
console.log(`${mistakes} mistakes played`);
writeFileSync(join(OUT, 'argent-du-bureau.json'), JSON.stringify(money, null, 1));
writeFileSync(join(OUT, 'societe.json'), JSON.stringify({ ...co, people: Object.fromEntries(Object.entries(P).map(([k, p]) => [k, { email: p.who.email, password: p.who.password }])) }));
if (t.end(...Object.values(P))) process.exitCode = 1;
await done();

async function month() {
  // ── Sunday 1: the first sign-in ────────────────────────────────────────────────────────────
  await day(1, '09:00');
  P.gerant = gerant = await arrives({ key: 'gerant', name: 'Gérante Un', email: process.env.OWNER_EMAIL ?? 'gerant@essai.test', password: process.env.OWNER_PASSWORD });
  await gerant.page.goto('/login');
  await gerant.page.locator('#email').fill(gerant.who.email);
  await gerant.page.locator('#password').fill('Essai-Premier-2062');
  await gerant.press('Se connecter');
  await gerant.see(/incorrect/);
  mistake('Gérante', 'types two digits of the password the wrong way round', 'Email ou mot de passe incorrect', true);
  await gerant.page.locator('#password').fill(gerant.who.password);
  await gerant.press('Se connecter');
  await gerant.page.waitForURL(u => !u.pathname.startsWith('/login'));
  await gerant.quiet();
  const me = (await gerant.get('/api/auth/me')).json;
  if (me.mustChangePassword) {
    const next = `${gerant.who.password}-b`;
    must(await gerant.post('/api/auth/change-password', { oldPassword: gerant.who.password, newPassword: next }), 'password'); gerant.who.password = next;
  }
  await gerant.go('/');
  await shot(gerant, '01-premier-accueil');
  must(await gerant.put('/api/company', { pays: 'TN', raisonSociale: 'SOC-A Travaux', formeJuridique: 'SARL', matriculeFiscal: null, adresse: 'Rue inventée 1', ville: 'Ville A', telephone: '20000000', assujettiTva: true, version: (await gerant.get('/api/company')).json.version }), 'company');
  must(await gerant.put('/api/company-start/size', { size: 'MOYENNE' }), 'size');
  for (const [key, name, role, small] of [['bureau', 'Bureau Un', 'BUREAU'], ['achat', 'Achat Un', 'ACHAT'], ['magasin', 'Magasin Un', 'MAGASIN'], ['chefA', 'Chef Alpha', 'CHEF_CHANTIER', true], ['chefB', 'Chef Beta', 'CHEF_CHANTIER', true],
    ['chefProjet', 'Chef Projet Un', 'CHEF_PROJET'], ['metreur', 'Métreur Un', 'METREUR'], ['finance', 'Finance Un', 'FINANCE']]) {
    const who = { key, name, email: `${key.toLowerCase()}@essai.test`, password: `Essai-${id()}` };
    who.id = must(await gerant.post('/api/users', { fullName: name, email: who.email, password: who.password, roleCodes: [role] }), name).id;
    P[key] = await arrives(who, small ? SMALL : undefined);
  }
  ({ bureau, achat, magasin, chefA, chefB, chefProjet, metreur, finance } = P);
  let r = await gerant.post('/api/users', { fullName: 'Finance Un', email: 'finance@essai.test', password: `Essai-${id()}`, roleCodes: ['FINANCE'] });
  mistake('Gérante', 'creates the same person twice', answer(r), r.status >= 400 && r.status < 500);
  for (const p of Object.values(P).slice(1)) {
    await p.enter();
    if ((await p.get('/api/auth/me')).json.mustChangePassword) {
      const next = `Essai-${id()}`;
      must(await p.post('/api/auth/change-password', { oldPassword: p.who.password, newPassword: next }), 'first password'); p.who.password = next; await p.enter();
    }
  }
  const start = (await gerant.get('/api/company-start')).json;
  good('Gérante', 'first sign-in: the company, its size and its eight people', `« Mise en route » : ${start.done} sur ${start.lines.length}`, start.lines.find(l => l.code === 'PEOPLE').state === 'DONE');
  await gerant.go('/mise-en-route');
  await shot(gerant, '02-mise-en-route');
}

async function week1() {
  // ── Sunday 1, afternoon: accounts, chantiers, bordereau, market, contracts ─────────────────
  const add = async (p, path, body) => must(await p.post(path, body), path).id;
  co.bank = await add(gerant, '/api/cash/pots/bank', { bankName: 'Banque X', name: 'Banque 1', rib: null });
  const site = async (name, client, chef) => {
    const project = await add(gerant, '/api/projects', { name, code: name.toUpperCase(), clientName: client, startDate: '2026-10-05', endDate: '2027-06-30', projectType: 'CHANTIER' });
    for (const p of [chef, chefProjet, metreur, magasin]) must(await gerant.post(`/api/projects/${project}/members`, { userId: p.who.id, projectRole: 'ENGINEER', canUpload: true }), 'member');
    const box = await add(gerant, `/api/cash/pots/ensure-project/${project}`, {});
    must(await gerant.put(`/api/cash/pots/${box}/holder`, { userId: chef.who.id }), 'holder');
    must(await gerant.put(`/api/cash/pots/${box}/box`, { floatAmount: null, countEveryDays: 31 }), 'box');
    return [project, box];
  };
  [co.siteA, co.boxA] = await site('Alpha', 'MO-A', chefA);
  [co.siteB, co.boxB] = await site('Beta', 'MO-B', chefB);
  const priced = async (project, section, lines) => {
    const v = must(await bureau.post(`/api/projects/${project}/bordereau/hand/add`, { versionId: null, section: [section], reason: 'FORGOTTEN', provisional: false, lines: lines.map(([articleNo, designation, unit, quantity, unitPrice]) => ({ articleNo, designation, unit, quantity, unitPrice })) }), 'bordereau').versionId;
    must(await bureau.post(`/api/projects/${project}/bordereau/versions/${v}/activate`), 'activate');
  };
  await priced(co.siteA, 'Lot 1', [['101', 'Conduite DN 200', 'ML', 1000, 100.5], ['102', 'Tranchée', 'M3', 800, 20]]);
  await priced(co.siteB, 'Lot 1', [['201', 'Béton de propreté', 'M3', 300, 250], ['202', 'Regard de visite', 'U', 40, 600]]);
  const articles = async (project, p) => Object.fromEntries((await p.get(`/api/site-days/start?projectId=${project}&day=${now}`)).json.articles.map(a => [a.label.slice(0, 3), a.key]));
  co.a = { ...await articles(co.siteA, chefA), ...await articles(co.siteB, chefB) };
  co.client = await add(gerant, '/api/parties', { name: 'MO-A', type: 'OTHER' });
  co.ali = await add(gerant, '/api/parties', { name: 'ST Ali', type: 'SUB' });
  co.sami = await add(gerant, '/api/parties', { name: 'ST Sami', type: 'SUB' });
  co.tubes = await add(achat, '/api/parties', { name: 'Ets Fournisseur Un', type: 'SUPPLIER' });
  let r = await achat.post('/api/parties', { name: 'Établissement Fournisseur Un', type: 'SUPPLIER' });
  mistake('Achat', 'creates the same supplier spelled another way', answer(r), r.status >= 400 && /existe|même|déjà/i.test(r.says));
  co.cement = await add(achat, '/api/parties', { name: 'Fournisseur Deux', type: 'SUPPLIER' });
  co.market = await add(chefProjet, '/api/markets', { projectId: co.siteA, partyId: co.client, reference: 'M-1', signedOn: '2026-09-20', vatRate: 19, retentionRate: 10, retentionBase: 'TTC', rsRate: 1.5, vatWithholdingRate: 25, advanceAmount: 0, advanceRecoveryRate: 0 });
  const contract = (project, party, ref, article, code, designation, unit, quantity, unitPrice) => add(metreur, '/api/subcontracts', { reference: ref, title: designation, projectId: project, partyId: party, signedOn: '2026-10-20', priceBasis: 'HT', vatRate: 19, retentionRate: 10, advanceCapRate: 20, supplyRule: 'DEDUCT',
    lines: [{ code, designation, unit, quantity, unitPrice, articleId: article }] });
  co.ctAli = await contract(co.siteA, co.ali, 'CT-1', co.a[101], '101', 'Pose de conduite DN 200', 'ML', 500, 25.75);
  co.ctSami = await contract(co.siteB, co.sami, 'CT-2', co.a[201], '201', 'Coulage du béton de propreté', 'M3', 100, 42.3);
  co.lineAli = (await metreur.get(`/api/subcontracts/${co.ctAli}`)).json.lines[0].id;
  co.lineSami = (await metreur.get(`/api/subcontracts/${co.ctSami}`)).json.lines[0].id;
  co.tube = await add(achat, '/api/stock/items', { code: 'T200', name: 'Tube DN 200', uom: 'ML' });
  co.bags = await add(achat, '/api/stock/items', { code: 'CIM', name: 'Ciment sac 50 kg', uom: 'U' });
  good('Bureau, Achat, Métreur, Chef de projet', 'two chantiers, their bordereaux, one market, two contracts, two suppliers', `${Object.keys(co.a).length} articles`, Object.keys(co.a).length === 4);
  await chefA.go('/');
  await shot(chefA, '03-accueil-chef-alpha');

  // ── Monday 2: the bank statement of October gives the starting balance; money for the two boxes ──
  await day(2);
  r = must(await statement(finance, [['30/10/2026', 'COMMISSION OCTOBRE', '5,000', '', '80000,000']]), 'statement');
  await finance.go('/tresorerie/a-expliquer');
  await shot(finance, '04-releve-octobre');
  must(await gerant.post(`/api/bank/accounts/${co.bank}/opening`), 'opening');
  const old = sql(`select id from bank_line where pot_id = '${co.bank}'`);
  must(await finance.post(`/api/bank/lines/${old}/create-movement`, { nature: 'DIVERS', label: 'Commission d’octobre' }), 'commission');
  money.bank.push({ date: '2026-10-30', in: 0, out: 5, mode: 'Prélèvement', bon: '', facture: '', cat: '', dest: 'SOC-A', what: 'Commission d’octobre' });
  money.bank.unshift({ date: '2026-10-29', in: 80005, out: 0, mode: 'Virement', bon: '', facture: '', cat: '', dest: 'SOC-A', what: 'Solde de départ' });
  let b = await at();
  good('Finance, then gérant', 'imports the statement of October; HYDRA proposes the starting balance', `Banque 1 : ${b.bank}`, same(b.bank, 80000));
  const envelope = async (box, amount) => {
    const o = must(await finance.post('/api/cash/operations', { key: id(), kind: 'TRANSFER', send: false, amount, date: now, fromPotId: co.bank, toPotId: box, label: 'Alimentation de la caisse' }), 'envelope');
    must(await gerant.post(`/api/cash/movements/${o.id}/post`), 'envelope checked');
    return o.id;
  };
  const eA = await envelope(co.boxA, 3000), eB = await envelope(co.boxB, 1500);
  await chefA.go('/ma-caisse'); await shot(chefA, '05-ma-caisse-arrivee');
  must(await chefA.post(`/api/my-cash-boxes/${co.boxA}/arrivals/${eA}/receive`, { receivedAmount: 3000, note: null }), 'receive A');
  must(await chefB.post(`/api/my-cash-boxes/${co.boxB}/arrivals/${eB}/receive`, { receivedAmount: 1450, note: 'Il manque 50 dans l’enveloppe' }), 'receive B');
  b = await at();
  const gap = sql(`select id from cash_gap where pot_id = '${co.boxB}' and status = 'OPEN'`);
  mistake('Finance', 'puts 1 450 in the envelope written 1 500', `the box of Beta has ${b.Beta}; one gap to decide`, same(b.Beta, 1450) && !!gap);
  await gerant.go('/tresorerie/ecarts'); await shot(gerant, '06-ecart-enveloppe');
  must(await gerant.post(`/api/cash/gaps/${gap}/decide`, { decision: 'RETURNED', note: 'Les 50 étaient restés au bureau, remis à la banque' }), 'returned');
  wrote('bank', { out: 3000, mode: 'Espèces', cat: 'Caisse chantier', dest: 'Alpha', what: 'Alimentation caisse Alpha' });
  wrote('Alpha', { in: 3000, mode: 'Espèces', what: 'Alimentation caisse Alpha' });
  wrote('bank', { out: 1500, mode: 'Espèces', cat: 'Caisse chantier', dest: 'Beta', what: 'Alimentation caisse Beta' });
  wrote('Beta', { in: 1450, mode: 'Espèces', what: 'Alimentation caisse Beta' });
  wrote('bank', { in: 50, mode: 'Espèces', cat: 'Caisse chantier', dest: 'Beta', what: 'Retour de 50 oubliés' });
  await agree('after the two envelopes');

}

/** T202: what is missing before the work (T42) and the text of the contract (T179), on the page of ST Ali. */
async function contracts() {
  await day(2, '15:00');
  const url = `/api/subcontracts/${co.ctAli}`, lacks = async () => (await chefProjet.get(`${url}/proofs/ready`)).json.missing, texts = async () => (await chefProjet.get(`${url}/text`)).json;
  await chefProjet.go(`/sous-traitants/${co.ctAli}?onglet=contrat`); await chefProjet.see('Texte du contrat'); await shot(chefProjet, '25-avant-les-travaux');
  let gone = await lacks(), model = (await texts()).choices.find(x => x.label.startsWith('Pose'));
  good('Chef de projet', 'opens the contract of ST Ali, two weeks before the work', gone.map(m => m.text).join(' '), gone.length >= 3);
  const make = more => chefProjet.post(`${url}/text`, { id: id(), modelId: model.id, lang: 'FR', counts: 'FR', extra: null, last: 0, reason: null, ...more });
  let r = await make({});
  mistake('Chef de projet', 'makes the text of the contract before the answers', `${r.status}; ${model.holes.length} places are written « à compléter », the page names each one`, r.status < 300 && model.holes.length > 5);
  const yes = (kind, more) => ({ kind, answer: 'VALUE', ...more });
  must(await chefProjet.put(`${url}/facts`, { rev: null, facts: [yes('PRICE', { choice: ['YES'] }), yes('START', { choice: ['DAY'], day: D(16) }), yes('DAYS', { number: 45 }), yes('DAYS_OFF', { choice: ['WEATHER', 'OUR_LATE'] }),
    yes('LATE', { choice: ['DAY_AMOUNT'], number: 50 }), yes('LATE_CAP', { number: 5 }), yes('NOTICE', { number: 3 }), yes('OUR_LATE', { choice: ['DAYS'] }), yes('PAY', { choice: ['ATTACHMENT'], number: 30 }),
    yes('ACCEPTS', { choice: ['US'] }), yes('PAPERS', { choice: ['CNSS', 'WORKERS'] }), { kind: 'LOSSES', answer: 'NOTHING' }, yes('MEASURES', { choice: ['BOTH'] })] }), 'facts');
  const supply = `/api/subcontracts/supply?contractId=${co.ctAli}`, term = (kind, who) => ({ kind, itemId: null, who, price: null, unit: null });
  must(await chefProjet.put(supply, { rev: (await chefProjet.get(supply)).json.rev, terms: [term('MATERIAL', 'FREE'), term('MACHINE', 'DEDUCT'), term('FUEL', 'HE')] }), 'supply');
  must(await chefProjet.put(`${url}/papers/guarantee`, { answer: 'NOT_NEEDED', amount: null, until: null, version: 0 }), 'guarantee');
  r = await make({ lang: 'BOTH', last: (await texts()).made[0].number });
  const t2 = await texts(), pdf = await chefProjet.page.request.get(new URL(`${url}/text/${t2.made[0].id}/pdf`, chefProjet.page.url()).href);
  writeFileSync(join(OUT, 'contrat-projet.pdf'), await pdf.body());
  good('Chef de projet', 'answers the questions and makes the text in French and Arabic', `${r.status}; ${t2.made[0].says} « Projet » on every page: ${t2.draft}`, r.status < 300 && t2.draft && t2.made.length === 2);
  await chefProjet.go(`/sous-traitants/${co.ctAli}?onglet=contrat`); await shot(chefProjet, '26-texte-du-contrat', 'app-contract-text');
  gone = await lacks();
  good('Chef de projet', 'what is still missing', gone.map(m => m.text).join(' ') || 'nothing', gone.length < 3);
}

async function orders() {
  let r;
  // ── Tuesday 3: the voice of the chef of Alpha becomes a request ────────────────────────────
  await day(3);
  const said = must(await chefA.form('/api/voices', 'message', { id: id(), projectId: co.siteA, source: 'SAID' }, 'files', [voice(4)]), 'voice').id;
  await bureau.go(`/a-ecouter?message=${said}`); await shot(bureau, '07-voix-de-alpha');
  must(await bureau.post(`/api/voices/${said}/take`), 'take');
  const big = id();
  must(await bureau.post(`/api/voices/${said}/needs?finish=true`, { id: big, projectId: co.siteA, kind: 'MATERIAL', itemId: co.tube, quantity: 1200, neededOn: D(6) }), 'need 1200');
  await bureau.go(`/besoins?demande=${big}`); await shot(bureau, '08-demande-1200');
  r = await bureau.post(`/api/site-requests/${big}/cancel`);
  co.need = id(); must(await bureau.post(`/api/voices/${said}/reopen`), 'reopen');
  const again = await bureau.post(`/api/voices/${said}/needs?finish=true`, { id: co.need, projectId: co.siteA, kind: 'MATERIAL', itemId: co.tube, quantity: 120, neededOn: D(6) });
  mistake('Bureau', 'hears 120 tubes, types 1200, takes it back, reopens the voice and makes it again', `${answer(r)} then ${answer(again)}`, r.status < 300 && again.status < 300);

  // ── Wednesday 4: approved by two people in the same second, then ordered ───────────────────
  await day(4);
  let step;
  for (const p of [gerant, chefProjet]) step ??= must(await p.get('/api/my-actions?size=100&type=SITE_REQUEST'), 'my actions').items.find(x => x.subjectId === co.need);
  const both = await Promise.all([chefProjet, gerant].map(p => p.post(`/api/processes/${step.instanceId}/steps/${step.stepInstanceId}/complete`)));
  mistake('Chef de projet and gérante', 'approve the same request in the same second', both.map(answer).join(' ; '), both.filter(x => x.status < 300).length === 1 && both.every(x => x.status < 500));
  await approveAll(co.need, 'SITE_REQUEST', chefProjet, gerant);
  r = must(await achat.post(`/api/site-requests/${co.need}/order`, { key: id(), itemId: co.tube, quantity: 120 }), 'order from the request');
  co.order = r.orderId ?? r.id ?? sql(`select id from bon_commande where project_id = '${co.siteA}'`);
  let o = (await achat.get(`/api/purchase-orders/${co.order}`)).json;
  must(await achat.put(`/api/purchase-orders/${co.order}/draft`, { updatedAt: o.updatedAt, supplierPartyId: co.tubes, orderedAt: now, expectedAt: D(6), lines: [{ id: o.lines[0].id, itemId: co.tube, qtyOrdered: 120, uom: 'ML', unitPrice: 45.5 }] }), 'draft');
  must(await achat.post(`/api/purchase-orders/${co.order}/confirm`), 'confirm');
  await approveAll(co.order, 'PURCHASE_ORDER', finance, chefProjet, gerant);
  o = (await achat.get(`/api/purchase-orders/${co.order}`)).json; co.orderLine = o.lines[0].id;
  good('Achat, then approvals', 'orders 120 ml at 45,500', o.status, o.status === 'CONFIRMED');
  await achat.go(`/stock/commandes/${co.order}`); await shot(achat, '09-commande');

  // ── Thursday 5: cement arrives at Beta and nobody ordered it ───────────────────────────────
  await day(5);
  const bl = id();
  must(await chefB.form('/api/field-entries', 'entry', { id: bl, projectId: co.siteB, kind: 'RECEPTION', capturedAt: `${now}T08:00:00+01:00`, note: '30 sacs de ciment, pas de commande', partyName: 'Fournisseur Deux', paperRef: 'BL-701' }, 'files', [paper('bl-701')]), 'delivery without order');
  await chefProjet.go(`/terrain/${bl}`); await shot(chefProjet, '10-livraison-sans-commande');
  const place = (await chefProjet.get(`/api/field-entries/${bl}/options`)).json.locations?.[0]?.id ?? null;          // null: the store is made with this first delivery (T200)
  r = await chefProjet.post(`/api/field-entries/${bl}/accept`, { reception: { locationId: place, partyId: co.cement, reference: 'BL-701', lines: [{ itemId: co.bags, quantity: 30, uom: 'U' }] } });
  co.blB = r.json?.entry?.blId;
  mistake('Fournisseur Deux', 'delivers 30 bags of cement that nobody ordered', `${r.status} the chef photographs the paper, the chef de projet makes it a delivery: ${r.json?.entry?.resultStatus ?? r.says}`, r.status < 300 && !!co.blB);

  // ── Friday 6: 120 on the paper, 110 on the ground ──────────────────────────────────────────
  await day(6);
  const slip = { id: id(), projectId: co.siteA, bcId: co.order, day: now, reference: 'BL-55', signer: 'US', lines: [{ bcLineId: co.orderLine, itemId: co.tube, onPaper: 120, counted: 110, refused: 0, reason: null }] }, arrives_ = () => chefA.form('/api/receptions', 'delivery', slip, 'paper', [paper('bl-55')]);
  await chefA.go(`/stock/receptions/new?bcId=${co.order}`); await shot(chefA, '10a-premiere-livraison');
  r = await arrives_();
  wrong('Chef Alpha', 'receives the first delivery of a new chantier: nobody said where its store is', answer(r), r.status < 300);
  if (r.status > 299) { must(await gerant.post('/api/stock/locations', { type: 'SITE', projectId: co.siteA, code: 'DEP-A', name: 'Dépôt Alpha' }), 'store'); await chefA.go(`/stock/receptions/new?bcId=${co.order}`); }
  const store = sql(`select id from stock_location where project_id = '${co.siteA}' and type = 'SITE' limit 1`);
  const receive = () => chefA.form('/api/receptions', 'delivery', { ...slip, locationId: store || null }, 'paper', [paper('bl-55')]);
  co.blA = must(await receive(), 'delivery').id; r = await receive();
  mistake('Chef Alpha', 'presses « Recevoir » twice', `${sql(`select count(*) from bon_livraison where project_id = '${co.siteA}'`)} delivery`, r.status < 300 && sql(`select count(*) from bon_livraison where project_id = '${co.siteA}'`) === '1');
  const gaps = (await achat.get('/api/receptions?todo=GAP')).json;
  mistake('Ets Fournisseur Un', 'writes 120 on the paper, 110 are there', `in the list of the buyer, to claim: ${gaps.total}`, gaps.total === 1);
  await achat.go('/stock/receptions'); await shot(achat, '10b-ecart-livraison');
}

async function week2() {
  // ── Monday 9: the invoice says 120, then comes twice ───────────────────────────────────────
  await day(9);
  const bill = (ref, qty) => { const ht = +(qty * 45.5).toFixed(3), tva = +(ht * 0.19).toFixed(3); return { projectId: co.siteA, supplierPartyId: co.tubes, bcId: co.order, reference: ref, invoiceDate: now, dueDate: D(30), amountHt: ht, amountTva: tva, amountTtc: +(ht + tva).toFixed(3), lines: [{ itemId: co.tube, bcLineId: co.orderLine, description: 'Tube DN 200', qty, uom: 'ML', unitPrice: 45.5, lineHt: ht }] }; };
  const f0 = must(await achat.post('/api/factures', bill('FA-120', 120)), 'invoice').id;
  let r = await achat.post(`/api/factures/${f0}/validate`);
  mistake('Ets Fournisseur Un', 'invoices 120 ml, 110 were counted', answer(r), r.status === 409);
  await achat.go(`/stock/factures/${f0}`); await shot(achat, '11-facture-trop-haute');
  must(await achat.post(`/api/factures/${f0}/cancel`, { reason: 'Facture à refaire : 110 ml reçus' }), 'cancel');
  co.bill = must(await achat.post('/api/factures', bill('FA-121', 110)), 'invoice').id;
  r = await achat.post('/api/factures', bill('FA-121', 110));
  if (r.status < 300) { const twin = r.json.id; must(await achat.post(`/api/factures/${co.bill}/validate`), 'validate'); r = await achat.post(`/api/factures/${twin}/validate`); await achat.post(`/api/factures/${twin}/cancel`, { reason: 'Double' }); }
  else must(await achat.post(`/api/factures/${co.bill}/validate`), 'validate');
  mistake('Achat', 'types the invoice FA-121 twice', answer(r), r.status === 409);

  // ── Tuesday 10: the RIB ────────────────────────────────────────────────────────────────────
  await day(10);
  const rib = n => { const a = String(n).padStart(18, '0'), k = 97n - (BigInt(a) * 100n) % 97n; return a + String(k).padStart(2, '0'); };
  const right = rib(10006035183598478n), wrongRib = `${right.slice(0, 18)}${right.slice(18) === '11' ? '12' : '11'}`;
  r = await finance.post(`/api/parties/${co.tubes}/rib`, { rib: wrongRib, bankName: 'Banque Y', accountName: 'Ets Fournisseur Un' });
  const key = r.json?.waiting;
  mistake('Finance', 'copies the RIB with a wrong last figure', r.text.match(/La clé[^"]*/)?.[0] ?? 'nothing is said', /clé/i.test(r.text));
  must(await finance.post(`/api/party-ribs/${key.id}/cancel`), 'cancel the wrong RIB');
  const propose = async (party, value, who = finance, reason = null) => must(await who.post(`/api/parties/${party}/rib`, { rib: value, bankName: 'Banque Y', accountName: 'Titulaire', reason }), 'rib').waiting.id;
  const first = await propose(co.tubes, right);
  r = await finance.post(`/api/party-ribs/${first}/decide`, { approve: true, checkedHow: 'PHONE', note: 'Appelé' });
  mistake('Finance', 'validates the RIB they typed', answer(r), r.status === 403 || r.status === 409);
  must(await gerant.post(`/api/party-ribs/${first}/decide`, { approve: true, checkedHow: 'PHONE', note: 'Appelé le fournisseur' }), 'rib ok');
  for (const [who, n] of [[co.ali, 11006035183598478n], [co.sami, 12006035183598478n], [co.cement, 13006035183598478n]]) must(await gerant.post(`/api/party-ribs/${await propose(who, rib(n))}/decide`, { approve: true, checkedHow: 'PHONE', note: 'Appelé' }), 'rib');
  const fraud = await propose(co.tubes, rib(66006035183598478n), finance, 'Reçu par e-mail');
  await gerant.go(`/tresorerie/parties/${co.tubes}`); await shot(gerant, '12-rib-change');
  r = await gerant.post(`/api/party-ribs/${fraud}/decide`, { approve: false, checkedHow: 'PHONE', note: 'Le fournisseur dit : ce n’est pas nous' });
  mistake('Somebody outside', 'sends an e-mail « our RIB has changed »', `${answer(r)}: refused after a call; the old RIB stays`, r.status < 300 && sql(`select count(*) from party_rib where party_id = '${co.tubes}' and status = 'ACTIVE'`) === '1');

  // ── Wednesday 11: two payments ─────────────────────────────────────────────────────────────
  await day(11);
  const invoice = { amount: 5955.95, fromPotId: co.bank, projectId: co.siteA, paymentMode: 'VIREMENT', partyId: co.tubes, factureId: co.bill, label: 'Facture FA-121' };
  r = await ask(finance, { ...invoice, amount: 59559.5 });
  mistake('Finance', 'types 59 559,500 for 5 955,950', answer(r), r.status >= 400);
  await finance.go(`/tresorerie/operations/new?type=OUT&partyId=${co.tubes}&projectId=${co.siteA}&amount=59559.5`); await shot(finance, '13-payer-la-facture');
  await paid(finance, invoice);
  wrote('bank', { out: 5955.95, dest: 'Alpha', facture: 'FA-121', cat: 'Conduite', what: 'Règlement facture FA-121' });
  await paid(finance, { amount: 2000, fromPotId: co.bank, projectId: co.siteA, paymentMode: 'CHEQUE', paymentRef: '0001201', partyId: co.ali, label: 'Avance ST Ali', noInvoiceReason: 'Avance' });
  wrote('bank', { out: 2000, mode: 'Chèque', dest: 'Alpha', bon: '0001201', cat: 'ST Ali', what: 'Avance ST Ali' });
  money.sub['ST Ali Alpha'].push({ date: now, work: 0, paid: 2000, mode: 'Chèque', what: 'Avance' });
  await agree('after the first two payments');
  // T202: five days before the work of ST Ali, the scan of his contract is not there.
  const soon = async () => (await chefProjet.get('/api/home')).json.lines.find(l => l.code === 'SUB_START'), line = await soon();
  await chefProjet.go('/'); await shot(chefProjet, '27-accueil-contrat-bientot');
  mistake('Chef de projet', 'forgot the scan of the contract, ST Ali starts in 5 days', line ? `« Accueil » says it: ${line.count} contract, ${line.oldest}` : 'nothing is said', line?.target === co.ctAli);
  const proofs = async () => (await gerant.get(`/api/subcontracts/${co.ctAli}/proofs`)).json;
  must(await gerant.put(`/api/subcontracts/${co.ctAli}/proofs`, { approval: 'NOT_NEEDED', clauses: [], version: (await proofs()).version }), 'approval');
  must(await gerant.post(`/api/subcontracts/${co.ctAli}/proofs/sign`, { signedOn: '2026-10-20', version: (await proofs()).version, reason: null }), 'sign');
  must(await gerant.form(`/api/subcontracts/${co.ctAli}/proofs/file?paper=CONTRACT`, 'nothing', {}, 'file', [paper('contrat-signe')]), 'scan');
  // The answers that change money (late, its cap, the day of payment) count only once somebody read them beside this scan.
  const waits = (await gerant.get(`/api/subcontracts/${co.ctAli}/facts`)).json.facts.filter(x => x.waits).map(x => x.now.id);
  must(await gerant.post(`/api/subcontracts/${co.ctAli}/facts/read`, { ids: waits, rev: null }), 'facts read');
  const text = (await chefProjet.get(`/api/subcontracts/${co.ctAli}/text`)).json;
  good('Gérante', 'marks the contract signed, adds its scan and reads the three answers about money', `« Projet » on the text: ${text.draft}; « Accueil »: ${(await soon()) ? 'a line' : 'quiet'}`, !text.draft && !(await soon()));

  // ── Thursday 12: the cheque already written, 1500 typed for 150 ────────────────────────────
  await day(12);
  r = await finance.get(`/api/cash/operations/check?kind=OUT&amount=300&date=${now}&fromPotId=${co.bank}&projectId=${co.siteB}&partyId=${co.sami}&paymentMode=CHEQUE&paymentRef=0001201`);
  const said = [...r.json.points, ...r.json.lines].map(l => l.text ?? l.message ?? JSON.stringify(l)).find(x => /1201/.test(x));
  const second = await ask(finance, { amount: 300, fromPotId: co.bank, projectId: co.siteB, paymentMode: 'CHEQUE', paymentRef: '0001201', partyId: co.sami, label: 'Avance ST Sami', noInvoiceReason: 'Avance' });
  mistake('Finance', 'writes the number of a cheque already used', `before the press: ${said ? 'told' : 'nothing'}; ${answer(second)}`, !!said && second.status === 409);
  const ticket = async (chef, site, amount, note, party) => { const e = id(); must(await chef.form('/api/field-entries', 'entry', { id: e, projectId: site, kind: 'CASH', capturedAt: `${now}T08:00:00+01:00`, note, partyName: party, amount }, 'files', [paper(note.replace(/\W/g, ''))]), 'ticket'); return e; };
  co.fuel = await ticket(chefA, co.siteA, 150, 'Gasoil pelle', 'Station A');
  r = await finance.post(`/api/field-entries/${co.fuel}/accept`, { cash: { potId: co.boxA, amount: 1500, nature: 'CARBURANT', label: 'Gasoil pelle' } });
  mistake('Finance', 'reads 1 500 on the ticket of 150', answer(r), r.status >= 400);
  const spend = async (who, entry, box, amount, nature, label) => {
    must(await who.post(`/api/field-entries/${entry}/accept`, { cash: { potId: box, amount, nature, label } }), label);
    await approveAll(sql(`select movement_id from site_entry where id = '${entry}'`), 'CASH_MOVEMENT', finance, chefProjet, gerant);
  };
  await spend(finance, co.fuel, co.boxA, 150, 'CARBURANT', 'Gasoil pelle');
  wrote('Alpha', { out: 150, mode: 'Espèces', bon: 'T1', what: 'Gasoil pelle' });
  await spend(finance, await ticket(chefA, co.siteA, 48.5, 'Eau du chantier', 'Epicerie'), co.boxA, 48.5, 'DIVERS', 'Eau du chantier');
  wrote('Alpha', { out: 48.5, mode: 'Espèces', bon: 'T2', what: 'Eau du chantier' });
  await spend(finance, await ticket(chefB, co.siteB, 320.25, 'Sable de carrière', 'Carrière B'), co.boxB, 320.25, 'DIVERS', 'Sable');
  wrote('Beta', { out: 320.25, mode: 'Espèces', bon: 'T3', what: 'Sable de carrière' });
  const twice = await ticket(chefA, co.siteA, 150, 'Gasoil pelle', 'Station A');
  const warned = (await finance.get(`/api/field-entries/${twice}`)).json.entry.warnings;
  mistake('Chef Alpha', 'photographs the same fuel ticket a second time', `HYDRA says: ${warned.join(', ') || 'nothing'}`, warned.length > 0);
  await finance.go(`/terrain/${twice}`); await shot(finance, '14-ticket-deux-fois');
  must(await finance.post(`/api/field-entries/${twice}/refuse`, { reason: 'Ticket déjà payé le même jour' }), 'refuse');
  await agree('after the tickets');

  // ── Friday 13: the chef de projet is away ──────────────────────────────────────────────────
  await day(13);
  must(await gerant.put(`/api/users/${chefProjet.who.id}/absence`, { absentUntil: D(17) }), 'absence');
  const need = id();
  must(await chefB.form('/api/site-requests', 'request', { id: need, projectId: co.siteB, kind: 'MATERIAL', itemId: co.bags, quantity: 20, neededOn: D(16) }, 'files'), 'request');
  await approveAll(need, 'SITE_REQUEST', gerant);
  const state = (await chefB.get(`/api/site-requests/${need}`)).json.row;
  mistake('Chef de projet', 'is away until Tuesday while Beta needs 20 bags', `the gérante approves in his place: ${state.state} ${state.where ?? ''}`, !/PENDING|WAIT|ASKED/.test(state.state));
  await chefB.go(`/besoins?demande=${need}`); await shot(chefB, '15-demande-beta');
  must(await gerant.put(`/api/users/${chefProjet.who.id}/absence`, { absentUntil: null }), 'back');
}

async function week3() {
  // ── Monday 16 and Tuesday 17: the work, with and without network ────────────────────────────
  await day(16, '08:00');
  // T202: the pipes that ST Ali takes in the morning (T41). A followed pipe, one metre for one metre laid.
  const family = (await gerant.get('/api/item-settings/families')).json.find(f => f.prefix === 'TFO');
  must(await gerant.put(`/api/items/${co.tube}`, { familyId: family.id, traits: { [family.traits.find(x => x.mainSize).id]: '200' }, unit: 'ML', brand: null, brandReasonId: null, version: (await gerant.get(`/api/items/${co.tube}`)).json.version }), 'family');
  must(await gerant.post('/api/item-needs', { projectId: co.siteA, itemId: co.tube, articleId: co.a[101], perUnit: 1, quantity: null }), 'need');
  const depot = sql(`select id from stock_location where project_id = '${co.siteA}' and type = 'SITE' limit 1`), out = { id: id(), kind: 'WORK', locationId: depot, day: now, wholeSite: true, partyId: co.ali, receiver: null };
  let given = await magasin.form('/api/stock/exits', 'exit', { ...out, lines: [{ itemId: co.tube, quantity: 1100 }] });
  mistake('Magasinier', 'types 1 100 ml for ST Ali, 110 are in the store', answer(given), given.status >= 400);
  given = await magasin.form('/api/stock/exits', 'exit', { ...out, id: id(), lines: [{ itemId: co.tube, quantity: 110 }] });
  good('Magasinier', 'gives the 110 ml to ST Ali', answer(given), given.status < 300);

  await day(16, '17:30');
  const sheet = (chef, site, key, works, more = {}) => chef.form('/api/site-days', 'sheet', { id: key, projectId: site, day: now, lines: [{ kind: 'PEOPLE', name: 'Maçon', quantity: 4, hours: 8 }, ...(site === co.siteA ? [{ kind: 'MACHINE', name: 'Pelle 1', quantity: 1, hours: 8, fuel: 160 }] : [])], works: works.map(([wid, a, q]) => ({ id: wid, articleId: co.a[a], quantity: q })), ...more }, 'files', [paper('jour')]);
  const laid = id(), dug = id(), k = id();
  must(await sheet(chefA, co.siteA, k, [[laid, 101, 100], [dug, 102, 60]]), 'sheet');
  let r = await metreur.post(`/api/field-entries/${laid}/accept`, { work: { articleKey: co.a[101], quantity: 100, uom: 'ML' } });
  must(r, 'laid'); must(await metreur.post(`/api/field-entries/${dug}/accept`, { work: { articleKey: co.a[102], quantity: 60, uom: 'M3' } }), 'dug');
  const quantity = +sql(`select coalesce(sum(done_quantity), 0) from site_entry where project_id = '${co.siteA}' and status = 'ACCEPTED' and kind = 'WORK' and done_uom = 'ML'`);
  good('Chef Alpha, then métreur', 'the sheet of the day: 100 ml laid, 60 m3 dug', `${quantity} ml in the metre`, quantity === 100);
  await chefA.go(`/fiches/${co.siteA}/${now}`); await shot(chefA, '16-journal-alpha');

  await day(17, '17:30');
  await chefB.go('/saisie');
  await chefB.context.setOffline(true);
  const kb = id(), poured = id();
  const body = [[poured, 201, 20]];
  let failed = '';
  try { failed = await chefB.page.evaluate(async b => (await fetch('/api/site-days', { method: 'POST', body: b })).status, 'x'); } catch { failed = 'no network'; }
  await chefB.context.setOffline(false);
  must(await sheet(chefB, co.siteB, kb, body, { version: 0 }).then(async x => x.status < 300 ? x : sheet(chefB, co.siteB, kb, body)), 'sheet B');
  await sheet(chefB, co.siteB, kb, body);
  const sheets = sql(`select count(*) from site_entry where id = '${poured}'`), days = sql(`select count(*) from site_day where project_id = '${co.siteB}'`);
  mistake('Chef Beta', 'has no network at the end of the day and sends the same sheet three times', `first try: ${failed}; then ${days} sheet, ${sheets} quantity`, days === '1' && sheets === '1');
  const v = { id: id(), projectId: co.siteB, source: 'SAID' }, sound = voice(3);
  must(await chefB.form('/api/voices', 'message', v, 'files', [sound]), 'voice'); await chefB.form('/api/voices', 'message', v, 'files', [sound]);
  mistake('Chef Beta', 'sends the same voice twice', `${sql(`select count(*) from site_message where project_id = '${co.siteB}'`)} voice`, sql(`select count(*) from site_message where project_id = '${co.siteB}'`) === '1');
  must(await bureau.post(`/api/voices/${v.id}/take`), 'take'); must(await bureau.post(`/api/voices/${v.id}/close`, { text: 'Rien à faire' }), 'close voice');
  must(await metreur.post(`/api/field-entries/${poured}/accept`, { work: { articleKey: co.a[201], quantity: 20, uom: 'M3' } }), 'poured');

  // ── Wednesday 18: rain ─────────────────────────────────────────────────────────────────────
  await day(18, '08:00');
  const causes = (await chefA.get('/api/stops/options')).json.causes, rain = causes.find(c => /pluie|intemp/i.test(c.label)) ?? causes[0];
  const stop = on => ({ id: id(), projectId: co.siteA, causeId: rain.id, startedOn: on, endedOn: null, place: 'Tranchée', note: 'Pluie', version: 0 });
  r = await chefA.form('/api/stops', 'stop', stop(D(28)), 'files', [paper('pluie')]);
  mistake('Chef Alpha', 'declares the rain on 28 instead of 18', answer(r), r.status >= 400);
  const s = stop(now), st = must(await chefA.form('/api/stops', 'stop', s, 'files', [paper('pluie')]), 'stop');
  await day(19, '16:00');
  must(await chefA.put(`/api/stops/${s.id}`, { ...s, endedOn: now, version: st.version }), 'stop end');
  good('Chef Alpha', 'rain on 18 and 19: work stopped, with its photo', `${(await chefProjet.get(`/api/stops/${s.id}`)).json.days} days`, (await chefProjet.get(`/api/stops/${s.id}`)).json.days === 2);

  // ── Friday 20: the work of the two subcontractors ──────────────────────────────────────────
  await day(20);
  const attach = (ct, line, quantity, end = now) => metreur.post(`/api/subcontracts/${ct}/attachments`, { periodEnd: end, lines: [{ contractLineId: line, quantity }] });
  const big = must(await attach(co.ctAli, co.lineAli, 1000, D(19)), 'attachement 1000').id;
  await chefProjet.go(`/sous-traitants/${co.ctAli}?onglet=attachements`); await chefProjet.page.getByText('Reprendre le brouillon').first().click(); await chefProjet.quiet(); await shot(chefProjet, '17a-attachement-trop-haut', 'hydra-control-points');
  r = await chefProjet.post(`/api/subcontracts/attachments/${big}/validate?version=0`);
  mistake('Métreur, then chef de projet', 'write and validate 1 000 ml for ST Ali: his contract has 500, the site laid 100', answer(r), r.status === 409);
  const undo = r.status < 300;                              // validated: only the next one corrects it
  if (!undo) must(await metreur.call('DELETE', `/api/subcontracts/attachments/${big}?version=0`), 'drop the attachement');
  const ali = must(await attach(co.ctAli, co.lineAli, undo ? -900 : 100), 'attachement Ali').id;
  r = await attach(co.ctAli, co.lineAli, 100);
  mistake('Métreur', 'types the attachement of ST Ali a second time', answer(r), r.status === 409);
  r = await metreur.post(`/api/subcontracts/attachments/${ali}/validate?version=0`);
  mistake('Métreur', 'validates the work they typed', answer(r), r.status === 403);
  must(await chefProjet.post(`/api/subcontracts/attachments/${ali}/validate?version=0`), 'validate Ali');
  const sami = must(await attach(co.ctSami, co.lineSami, 20), 'attachement Sami').id;
  must(await chefProjet.post(`/api/subcontracts/attachments/${sami}/validate?version=0`), 'validate Sami');
  // 100 × 25,750 = 2 575 HT, 3 064,250 TTC, 10 % kept; 20 × 42,300 = 846 HT, 1 006,740 TTC, 10 % kept
  money.sub['ST Ali Alpha'].push({ date: now, work: 2757.825, paid: 0, mode: '', what: 'Attachement n°1' });
  money.sub['ST Sami Beta'].push({ date: now, work: 906.066, paid: 0, mode: '', what: 'Attachement n°1' });
  const left = async ct => num((await metreur.get(`/api/subcontracts/${ct}`)).json.account.left);
  const [la, ls] = [await left(co.ctAli), await left(co.ctSami)];
  good('Chef de projet', 'validates the work of the two', `left to pay: ST Ali ${la}, ST Sami ${ls}`, same(la, 757.825) && same(ls, 906.066));
  await metreur.go(`/sous-traitants/${co.ctAli}`); await shot(metreur, '17-compte-st-ali');

  // T202: given against laid, the fuel of the digger, and the 10 ml that never came ───────────
  const hands = (await magasin.get('/api/stock/holders')).json.items.find(x => x.party === 'ST Ali'), page = async () => (await magasin.get(`/api/stock/holders/${hands.holderId}`)).json.rows[0];
  let gap_ = await page();
  await magasin.go(`/stock/chez-qui/${hands.holderId}`); await shot(magasin, '28-donne-et-pose');
  good('Magasinier', '110 ml given to ST Ali, 100 laid', `${gap_.toExplain} ml « à expliquer » (${gap_.state})`, gap_.toExplain === 10 && gap_.laid === 100);
  must(await magasin.form(`/api/stock/holders/${hands.holderId}/acts`, 'act', { id: id(), itemId: co.tube, kind: 'RETURN', quantity: 10, day: now, toLocationId: sql(`select id from stock_location where project_id = '${co.siteA}' and type = 'SITE' limit 1`), reason: null }), 'return');
  gap_ = await page();
  good('Magasinier', 'ST Ali brings back 10 ml', `${gap_.toExplain} left to explain`, gap_.toExplain === 0);
  must(await chefA.form('/api/site-days', 'sheet', { id: id(), projectId: co.siteA, day: now, lines: [{ kind: 'MACHINE', name: 'Pelle 1', quantity: 1, hours: 8, fuel: 260 }], works: [] }, 'files', [paper('jour20')]), 'sheet 20');
  const digger = async () => (await gerant.get('/api/machines/fuel?month=2026-11-01')).json.items.find(x => x.machine === 'Pelle 1');
  let f = await digger();
  good('Gérante', 'a new machine: nobody knows yet what it burns', `${f.litres} L for ${f.hours} h: ${f.state}, nobody is suspected`, f.state === 'NO_REF');
  must(await gerant.put(`/api/machines/${f.machineId}/burns`, { litresPerHour: 20 }), 'burns'); f = await digger();
  await gerant.go('/engins/gasoil'); await shot(gerant, '29-gasoil');
  mistake('Chef Alpha', 'writes 260 L for 8 hours, the digger burns 20 L an hour', `${f.gap} L « à expliquer »`, f.gap === 100);
  const mine = { id: id(), projectId: co.siteA, machineId: f.machineId, month: '2026-11-01', litres: f.gap, after: null, reason: 'Terrain dur' };
  must(await chefA.post('/api/machines/fuel/words', mine), 'words');
  good('Chef Alpha', 'says why: « Terrain dur »', (await digger()).state, (await digger()).state === 'TOLD');
  const late = async () => (await achat.get(`/api/reminders?kind=SUPPLIER_ORDER&id=${co.order}`)).json, l0 = await late();
  await achat.go(`/stock/commandes/${co.order}`); await shot(achat, '30-relancer', 'app-remind');
  const letter = () => achat.post('/api/reminders', { id: id(), kind: 'SUPPLIER_ORDER', aboutId: co.order, lang: 'FR', subject: l0.texts.FR.subject, body: l0.texts.FR.body });
  good('Achat', '10 ml of the 120 never came: « Relancer »', l0.texts.FR.body.replace(/\s+/g, ' ').slice(0, 220), l0.late && /10(,000)? ML/.test(l0.texts.FR.body));
  must(await letter(), 'letter'); const twice = await letter();
  mistake('Achat', 'presses « Faire la lettre » a second time', answer(twice), twice.status === 409);
  await agree('after the pipes, the fuel and the letter');
}

async function week4() {
  // ── Monday 23: the box of Alpha is counted ─────────────────────────────────────────────────
  await day(23, '17:00');
  let r = must(await chefA.post(`/api/my-cash-boxes/${co.boxA}/counts`, { countedAmount: 2781.5, note: null }), 'count A');
  const gap = sql(`select id from cash_gap where pot_id = '${co.boxA}' and status = 'OPEN'`);
  mistake('Chef Alpha', 'counts 2 781,500: 20 are missing', `gap ${r.gap ?? r.difference ?? ''}, to explain`, !!gap);
  await chefA.go('/ma-caisse'); await shot(chefA, '18-caisse-courte');
  must(await chefA.post(`/api/my-cash-boxes/${co.boxA}/gaps/${gap}/explain`, { explanation: 'Pain des ouvriers, pas de ticket' }), 'explain');
  r = await chefA.post(`/api/cash/gaps/${gap}/decide`, { decision: 'COMPANY', note: 'x' });
  mistake('Chef Alpha', 'decides alone about his own gap', answer(r), r.status === 403);
  must(await gerant.post(`/api/cash/gaps/${gap}/decide`, { decision: 'COMPANY', note: 'Accepté une fois' }), 'decide');
  wrote('Alpha', { out: 20, mode: 'Espèces', what: 'Écart de caisse' });
  must(await chefB.post(`/api/my-cash-boxes/${co.boxB}/counts`, { countedAmount: 1129.75, note: null }), 'count B');
  await agree('after the two counts');

  // ── Tuesday 24: two people pay the same invoice ────────────────────────────────────────────
  await day(24);
  const f = must(await achat.post('/api/factures', { projectId: co.siteB, supplierPartyId: co.cement, blId: co.blB, reference: 'C-88', invoiceDate: now, dueDate: D(30), amountHt: 426, amountTva: 80.94, amountTtc: 506.94, lines: [{ itemId: co.bags, blLineId: (await achat.get(`/api/bons-livraison/${co.blB}`)).json.lines[0].id, description: 'Ciment', qty: 30, uom: 'U', unitPrice: 14.2, lineHt: 426 }] }), 'invoice C-88').id;
  r = await achat.post(`/api/factures/${f}/validate`);
  if (r.status > 299) { console.log('   first', answer(r)); must(await achat.post(`/api/factures/${f}/validate`, { reason: 'Livré sans commande, accepté par le chef de projet' }), 'validate C-88'); }
  const pay = { amount: 506.94, fromPotId: co.bank, projectId: co.siteB, paymentMode: 'VIREMENT', partyId: co.cement, factureId: f, label: 'Facture C-88' };
  const two = await Promise.all([ask(finance, pay), ask(gerant, pay)]);
  mistake('Finance and gérante', 'pay the same invoice in the same second', two.map(answer).join(' ; '), two.filter(x => x.status < 300).length === 1);
  for (const x of two) if (x.status < 300) await approveAll(x.json.id, 'CASH_MOVEMENT', chefProjet, finance, gerant);
  wrote('bank', { out: 506.94, dest: 'Beta', facture: 'C-88', cat: 'Ciment', what: 'Règlement facture C-88' });
  await agree('after the invoice paid by two people');

  // ── Wednesday 25: the décompte of the client ───────────────────────────────────────────────
  await day(25);
  const draft = async (q101, q102) => metreur.post(`/api/markets/${co.market}/decomptes`, { periodEnd: now, lines: [{ key: co.a[101], quantity: q101 }, { key: co.a[102], quantity: q102 }] });
  let d = must(await draft(1000, 60), 'décompte');
  await chefProjet.go(`/marches/${co.market}?onglet=decomptes`); await chefProjet.page.getByText('Reprendre le brouillon').first().click(); await chefProjet.quiet(); await shot(chefProjet, '19a-decompte-motif', 'hydra-control-points');
  r = await chefProjet.post(`/api/markets/decomptes/${d.id}/issue`, { version: 0 });
  mistake('Métreur', 'types 1 000 ml in the décompte, the site laid 100', answer(r), r.status === 409);
  await metreur.go(`/marches/${co.market}`); await shot(metreur, '19-decompte-trop-haut');
  let high = d.id;
  if (r.status < 300) high = must(await chefProjet.post(`/api/markets/decomptes/${high}/take-back`, { version: 1, reason: 'Erreur de saisie' }), 'take back').id;
  must(await metreur.call('DELETE', `/api/markets/decomptes/${high}?version=0`), 'abandon');
  d = must(await draft(100, 60), 'décompte 2');
  must(await chefProjet.post(`/api/markets/decomptes/${d.id}/issue`, { version: 0 }), 'issue');
  for (const kind of ['FILED', 'ACCEPTED']) must(await metreur.post(`/api/markets/decomptes/${d.id}/steps`, { kind, day: now }), kind);
  // 100 × 100,500 + 60 × 20 = 11 250 HT, 13 387,500 TTC; kept 1 338,750, withheld 200,813 and 534,375
  const owed = num((await metreur.get(`/api/markets/${co.market}`)).json.account.left);
  good('Métreur, then chef de projet', 'the décompte n°1: 11 250 HT', `the client owes ${owed}`, same(owed, 11313.562));
  await chefProjet.go(`/marches/${co.market}`); await shot(chefProjet, '20-decompte');

  // ── Thursday 26: the two subcontractors are paid ───────────────────────────────────────────
  await day(26);
  r = await ask(finance, { amount: 2757.825, fromPotId: co.bank, projectId: co.siteA, paymentMode: 'VIREMENT', partyId: co.ali, label: 'Situation 1 ST Ali', noInvoiceReason: 'Document à venir' });
  const said = (await finance.get(`/api/cash/operations/check?kind=OUT&amount=2757.825&date=${now}&fromPotId=${co.bank}&projectId=${co.siteA}&partyId=${co.ali}&paymentMode=VIREMENT`)).json.lines.filter(l => l.level !== 'INFO').map(l => l.text);
  mistake('Finance', 'forgets the advance and asks 2 757,825 for ST Ali, 757,825 are left', `${answer(r)} « ${said.join(' / ')} »`, r.status >= 400 || said.some(x => /757,825|reste|plus que/i.test(x)));
  if (r.status < 300) {
    const asked = r.json.id; let no;
    for (const p of [chefProjet, gerant]) for (const x of (await p.get('/api/my-actions?size=100&type=CASH_MOVEMENT')).json.items.filter(x => x.subjectId === asked && !no)) no = must(await p.post(`/api/processes/${x.instanceId}/steps/${x.stepInstanceId}/reject`, { comment: 'L’avance de 2 000 est oubliée', reason: 'L’avance de 2 000 est oubliée' }), 'refuse');
    must(await finance.post(`/api/cash/operations/${asked}/cancel`, { reason: 'Avance oubliée' }), 'cancel');
  }
  await paid(finance, { amount: 757.825, fromPotId: co.bank, projectId: co.siteA, paymentMode: 'VIREMENT', partyId: co.ali, label: 'Situation 1 ST Ali', noInvoiceReason: 'Document à venir' });
  wrote('bank', { out: 757.825, dest: 'Alpha', cat: 'ST Ali', what: 'Situation 1 ST Ali' });
  money.sub['ST Ali Alpha'].push({ date: now, work: 0, paid: 757.825, mode: 'Virement', what: 'Situation 1' });
  await paid(finance, { amount: 906.066, fromPotId: co.bank, projectId: co.siteB, paymentMode: 'CHEQUE', paymentRef: '0001202', partyId: co.sami, label: 'Situation 1 ST Sami', noInvoiceReason: 'Document à venir' });
  wrote('bank', { out: 906.066, mode: 'Chèque', bon: '0001202', dest: 'Beta', cat: 'ST Sami', what: 'Situation 1 ST Sami' });
  money.sub['ST Sami Beta'].push({ date: now, work: 0, paid: 906.066, mode: 'Chèque', what: 'Situation 1' });

  // ── Friday 27: the client pays ─────────────────────────────────────────────────────────────
  await day(27);
  const receipt = { kind: 'IN', fromPotId: undefined, toPotId: co.bank, projectId: co.siteA, partyId: co.client, label: 'Décompte 1', paymentMode: 'VIREMENT' };
  r = (await finance.get(`/api/cash/operations/check?kind=IN&amount=11331.562&date=${now}&toPotId=${co.bank}&projectId=${co.siteA}&partyId=${co.client}&paymentMode=VIREMENT`)).json;
  await finance.go(`/tresorerie/operations/new?type=IN&partyId=${co.client}&projectId=${co.siteA}&amount=11331.562`); await shot(finance, '20b-encaisser');
  mistake('Finance', 'types 11 331,562 for the 11 313,562 of the client', r.lines.map(l => `${l.level} ${l.text}`).join(' / ') || 'nothing is said', r.lines.some(l => l.level !== 'INFO' && /313,562|18,000|plus que|reste|doit/i.test(l.text)));
  r = await ask(finance, { ...receipt, amount: 11313.562 });
  const alone = answer(r);
  if (r.status > 299) r = await finance.post('/api/cash/operations', { ...receipt, key: id(), send: false, amount: 11313.562, date: now });
  must(await gerant.post(`/api/cash/movements/${must(r, 'receipt').id}/post`), 'post the receipt');
  good('Finance, then gérante', 'the money of the client; above the limit a second person looks', alone, /409/.test(alone));
  wrote('bank', { in: 11313.562, dest: 'Alpha', cat: '', what: 'Décompte 1 client' });
  await agree('after the money of the client');

  // ── Saturday 28: the wrong chantier ────────────────────────────────────────────────────────
  await day(28);
  const hire = { amount: 480, fromPotId: co.bank, paymentMode: 'VIREMENT', partyId: co.cement, label: 'Location bétonnière', noInvoiceReason: 'Document à venir' };
  const bad = await paid(finance, { ...hire, projectId: co.siteA });
  must(await gerant.post(`/api/cash/movements/${bad}/reverse`, { reason: 'Mauvais chantier : Beta' }), 'reverse');
  await paid(finance, { ...hire, projectId: co.siteB, redoes: bad });
  wrote('bank', { out: 480, dest: 'Beta', cat: 'Location', what: 'Location bétonnière' });
  const costs = await Promise.all([co.siteA, co.siteB].map(async p => num((await gerant.get(`/api/cash/insight/dashboard/projects/${p}`)).json.out)));
  mistake('Finance', 'pays the hire of Beta on Alpha; the gérante reverses it, it is written again', `out: Alpha ${costs[0]}, Beta ${costs[1]}`, same(costs[0], 8932.275) && same(costs[1], 2213.256));
  await agree('after the wrong chantier');

}

/** T351: the four rules of ROAD-10 and ROAD-11 in the same month: more than the order, a price that comes later, works after the acceptance, money given back. */
async function truth() {
  // ── Saturday 28, afternoon: 45 bags for an order of 40, and sand whose price nobody knows yet ─
  await day(28, '14:00');
  co.sand = must(await achat.post('/api/stock/items', { code: 'SAB', name: 'Sable de carrière', uom: 'M3' }), 'sand').id;
  co.orderB = must(await achat.post('/api/purchase-orders', { projectId: co.siteB, supplierPartyId: co.cement, reference: null, orderedAt: now, expectedAt: now, notes: null,
    lines: [{ itemId: co.bags, qtyOrdered: 40, uom: 'U', unitPrice: 14.2 }, { itemId: co.sand, qtyOrdered: 5, uom: 'M3', unitPrice: null }] }), 'order Beta').id;
  must(await achat.post(`/api/purchase-orders/${co.orderB}/confirm`, { reason: 'Le prix du sable vient lundi' }), 'confirm Beta');
  await approveAll(co.orderB, 'PURCHASE_ORDER', finance, chefProjet, gerant);
  const [bagsLine, sandLine] = (await achat.get(`/api/purchase-orders/${co.orderB}`)).json.lines.sort((a, b) => b.qtyOrdered - a.qtyOrdered).map(l => l.id);
  const truck = { id: id(), projectId: co.siteB, bcId: co.orderB, day: now, reference: 'BL-712', signer: 'US', lines: [{ bcLineId: bagsLine, itemId: co.bags, onPaper: 45, counted: 45, refused: 0, reason: null }, { bcLineId: sandLine, itemId: co.sand, onPaper: 5, counted: 5, refused: 0, reason: null }] };
  let r = await chefB.form('/api/receptions', 'delivery', truck, 'paper', [paper('bl-712')]);
  mistake('Fournisseur Deux', 'brings 45 bags, 40 are ordered', `${answer(r)}: the chef must say that he counted them`, r.status === 409);
  const inB = must(await chefB.form('/api/receptions', 'delivery', { ...truck, above: true }, 'paper', [paper('bl-712')]), 'delivery above').id;
  const lineOf = item => sql(`select id from bon_livraison_line where bon_livraison_id = '${inB}' and item_id = '${item}'`), extra = lineOf(co.bags);
  const home = (await achat.get('/api/home')).json.lines.find(l => l.code === 'DELIVERY_SURPLUS');
  await achat.go(`/stock/receptions/${inB}`); await shot(achat, '35-livre-en-trop');
  must(await achat.post(`/api/receptions/lines/${extra}/surplus`, { decision: 'KEEP', reason: null }), 'keep');
  await approveAll(co.orderB, 'PURCHASE_ORDER', finance, chefProjet, gerant);
  const stock = +sql(`select coalesce(sum(case when to_location_id is not null then qty else -qty end), 0) from stock_move where item_id = '${co.bags}' and move_type in ('IN', 'OUT') and project_id = '${co.siteB}'`);
  good('Chef Beta, then Achat', 'counts 45; the buyer finds the 5 bags on « Accueil » and keeps them', `${home ? 'on « Accueil »' : 'nothing on « Accueil »'}; ${stock} bags came in this month`, !!home && stock === 75);
  const wait = async () => (await achat.get('/api/purchase-orders/to-price?size=50')).json, waits = await wait();
  must(await achat.put(`/api/purchase-orders/to-price/${lineOf(co.sand)}`, { unitPrice: 38.5 }), 'price');
  await achat.go('/stock/a-valoriser'); await shot(achat, '36-prix-venu-apres');
  good('Achat', 'the supplier says the price of the sand on the phone: 38,500', `${(waits.items ?? waits).length} line(s) waited for a price`, JSON.stringify(waits).includes('Sable'));
  // 45 × 14,200 + 5 × 38,500 = 831,500 HT, VAT 157,985
  const lines = [{ itemId: co.bags, bcLineId: bagsLine, blLineId: extra, description: 'Ciment', qty: 45, uom: 'U', unitPrice: 14.2, lineHt: 639 }, { itemId: co.sand, bcLineId: sandLine, blLineId: lineOf(co.sand), description: 'Sable', qty: 5, uom: 'M3', unitPrice: 38.5, lineHt: 192.5 }];
  const f = must(await achat.post('/api/factures', { projectId: co.siteB, supplierPartyId: co.cement, bcId: co.orderB, reference: 'C-95', invoiceDate: now, dueDate: D(30), amountHt: 831.5, amountTva: 157.985, amountTtc: 989.485, lines }), 'invoice C-95').id;
  r = await achat.post(`/api/factures/${f}/validate`);
  const why = answer(r);
  if (r.status > 299) must(await achat.post(`/api/factures/${f}/validate`, { reason: 'Prix du sable dit au téléphone' }), 'validate C-95');
  good('Achat', 'the invoice of 45 bags and of the sand', why, r.status < 300);
  await paid(finance, { amount: 989.485, fromPotId: co.bank, projectId: co.siteB, paymentMode: 'VIREMENT', partyId: co.cement, factureId: f, label: 'Facture C-95' });
  wrote('bank', { out: 989.485, dest: 'Beta', facture: 'C-95', cat: 'Ciment', what: 'Règlement facture C-95' });
  await agree('after the invoice of 45 bags');

  // ── The acceptance of Alpha was on the 27th; 10 m3 are dug after it ─────────────────────────
  must(await chefProjet.put(`/api/markets/${co.market}/closing`, { provisionalOn: D(27) }), 'acceptance');
  const d = must(await metreur.post(`/api/markets/${co.market}/decomptes`, { periodEnd: now, lines: [{ key: co.a[102], quantity: 10 }] }), 'décompte 2').id;
  r = await chefProjet.post(`/api/markets/decomptes/${d}/issue`, { version: 0 });
  mistake('Métreur', 'bills 10 m3 dug after the acceptance of the 27th', answer(r), r.status === 409 && /réception provisoire/.test(r.says));
  must(await chefProjet.post(`/api/markets/decomptes/${d}/issue`, { version: 0, reason: 'Réserve levée : fouille reprise au regard 3' }), 'issue 2');
  for (const kind of ['FILED', 'ACCEPTED']) must(await metreur.post(`/api/markets/decomptes/${d}/steps`, { kind, day: now }), kind);
  // 10 × 20 = 200 HT, 238 TTC; kept 23,800, withheld 3,570 and 9,500
  const owes = async () => num((await metreur.get(`/api/markets/${co.market}`)).json.account.left);
  good('Chef de projet', 'gives the reason: 200 HT', `the client owes ${await owes()}`, same(await owes(), 201.13));

  // ── The client pays it twice; we give one back ─────────────────────────────────────────────
  const again = async label => must(await gerant.post(`/api/cash/movements/${must(await finance.post('/api/cash/operations', { key: id(), kind: 'IN', send: false, amount: 201.13, date: now, toPotId: co.bank, projectId: co.siteA, partyId: co.client, label, paymentMode: 'VIREMENT' }), label).id}/post`), label);
  await again('Décompte 2'); await again('Décompte 2, reçu deux fois');
  wrote('bank', { in: 201.13, dest: 'Alpha', what: 'Décompte 2 client' }); wrote('bank', { in: 201.13, dest: 'Alpha', what: 'Décompte 2 client, reçu deux fois' });
  mistake('MO-A', 'pays the décompte n°2 twice', `the client owes ${await owes()}`, same(await owes(), -201.13));
  await paid(finance, { amount: 201.13, fromPotId: co.bank, projectId: co.siteA, paymentMode: 'VIREMENT', partyId: co.client, label: 'Rendu : décompte 2 payé deux fois', noInvoiceReason: 'Trop reçu' });
  wrote('bank', { out: 201.13, dest: 'Alpha', what: 'Rendu au client' });
  await chefProjet.go(`/marches/${co.market}`); await shot(chefProjet, '37-rendu-au-client');
  good('Finance', 'gives the second one back', `the client owes ${await owes()}`, same(await owes(), 0));

  // ── ST Sami takes an advance of 300 and gives 120 back at the bank ─────────────────────────
  await paid(finance, { amount: 300, fromPotId: co.bank, projectId: co.siteB, paymentMode: 'CHEQUE', paymentRef: '0001203', partyId: co.sami, label: 'Avance ST Sami', noInvoiceReason: 'Avance' });
  wrote('bank', { out: 300, mode: 'Chèque', bon: '0001203', dest: 'Beta', cat: 'ST Sami', what: 'Avance ST Sami' });
  must(await gerant.post(`/api/cash/movements/${must(await finance.post('/api/cash/operations', { key: id(), kind: 'IN', send: false, amount: 120, date: now, toPotId: co.bank, projectId: co.siteB, partyId: co.sami, label: 'Avance rendue', paymentMode: 'VIREMENT' }), 'back').id}/post`), 'back');
  wrote('bank', { in: 120, dest: 'Beta', what: 'Avance rendue par ST Sami' });          // convert.py reads every entry of the box of a chantier as money of the office
  money.sub['ST Sami Beta'].push({ date: now, work: 0, paid: 300, mode: 'Chèque', what: 'Avance' }, { date: now, work: 0, paid: -120, mode: 'Virement', what: 'Avance rendue' });
  const a = (await metreur.get(`/api/subcontracts/${co.ctSami}`)).json.account;
  good('ST Sami', 'gives back 120 of the 300 he took', `paid ${a.paid}, left ${a.left}`, same(num(a.paid), 1086.066) && same(num(a.left), -180));
  await agree('after the money given back');
}

async function statement30() {
  let r;
  // ── Monday 30: the bank statement, and closing too early ───────────────────────────────────
  await day(30, '10:00');
  const rows = money.bank.filter(m => m.date > '2026-11').map(m => [m.date, m.mode === 'Chèque' ? `CHEQUE ${m.bon}` : m.in ? `VERSEMENT ${m.what}` : m.mode === 'Espèces' ? `RETRAIT ${m.what}` : `VIR ${m.what}`, m.out, m.in]);
  rows.push([now, 'FRAIS TENUE DE COMPTE', 12.5, 0]);
  let solde = 80000; const tn = v => v ? v.toFixed(3).replace('.', ',') : '';
  must(await statement(finance, rows.map(([d_, l, out, in_]) => { solde = +(solde - out + in_).toFixed(3); return [fr(d_), l.toUpperCase(), tn(out), tn(in_), tn(solde)]; })), 'statement of November');
  const lines = async () => (await finance.get(`/api/bank/accounts/${co.bank}/lines?size=100`)).json;
  const open = () => sql(`select id || '|' || label from bank_line where pot_id = '${co.bank}' and movement_id is null and op_date >= '2026-11-01' order by op_date`).split('\n').filter(Boolean).map(x => x.split('|'));
  console.log('   bank lines to explain:', open().map(x => x[1]).join(' ; '), (await lines())?.total ?? '');
  await finance.go('/tresorerie/a-expliquer'); await shot(finance, '21a-a-expliquer');
  for (const [lid, label] of open()) {
    if (/FRAIS TENUE/.test(label)) continue;
    r = await finance.post(`/api/bank/lines/${lid}/create-movement`, { partyId: null, notEntered: false });
    mistake('Finance', `presses « Créer l’opération » for « ${label} », already entered`, answer(r), r.status === 409);
    const found = (await finance.get(`/api/bank/lines/${lid}/proposals`)).json;
    r = found[0] ? await finance.post(`/api/bank/lines/${lid}/match`, { movementId: found[0].movementId }) : { status: 0, text: 'no proposal' };
    if (r.status > 299 || !found[0]) wrong('Finance', `links « ${label} » to its operation`, answer(r), false);
  }
  const fee = open().find(x => /FRAIS TENUE/.test(x[1]));
  must(await finance.post(`/api/bank/lines/${fee[0]}/create-movement`, { nature: 'DIVERS', label: 'Frais de tenue de compte', projectId: null }), 'fee');
  await approveAll(sql(`select movement_id from bank_line where id = '${fee[0]}'`) || id(), 'CASH_MOVEMENT', gerant, chefProjet);
  wrote('bank', { out: 12.5, mode: 'Prélèvement', dest: 'SOC-A', what: 'Frais de tenue de compte' });
  await finance.go('/tresorerie/non-vues'); await shot(finance, '21-releve-novembre');
  good('Finance', 'the statement of November: every line has its operation', `${open().length} line(s) left; the bank says ${solde}`, open().length === 0 && same(solde, (await at()).bank));
  await agree('at the end of the month');
  r = await gerant.post('/api/periods/close', { month: '2026-11', projectId: null });
  mistake('Gérante', 'wants to close November on the 30th', answer(r), r.status === 409);
}

async function december() {
  await day(1, '09:00', 12);
  const review = (await gerant.get('/api/periods/review?month=2026-11')).json;
  console.log('   review:', JSON.stringify(review.checks ?? review.blocking ?? review).slice(0, 900));
  await gerant.go('/clotures/2026-11'); await shot(gerant, '22-valider-le-mois');
  good('Gérante', 'reads what is missing before « Valider le mois »', review.warnings.map(w => w.message ?? w.code).join(' '), review.warnings.length > 0);
  // The totals of the Excel, written beside those of HYDRA.
  const page = (await gerant.get('/api/periods/compare?month=2026-11')).json, sum = (rows, k) => +rows.filter(x => x.date >= '2026-11').reduce((n, x) => n + x[k], 0).toFixed(3), all = rows => +rows.reduce((n, x) => n + x.in - x.out, 0).toFixed(3);
  const book = { [co.bank]: money.bank, [co.boxA]: money.boxes.Alpha, [co.boxB]: money.boxes.Beta };
  const out = (name, box) => +(money.bank.filter(x => x.dest === name && x.cat !== 'Caisse chantier' && x.date >= '2026-11').reduce((n, x) => n + x.out, 0) + box.reduce((n, x) => n + x.out, 0)).toFixed(3);
  const typed = page.lines.map(l => ({ kind: l.kind, refId: l.refId, cause: null, excel: l.kind === 'SITE_OUT' ? (l.refId === co.siteA ? out('Alpha', money.boxes.Alpha) : l.refId === co.siteB ? out('Beta', money.boxes.Beta) : null) : book[l.refId] ? { POT_IN: sum(book[l.refId], 'in'), POT_OUT: sum(book[l.refId], 'out'), POT_END: all(book[l.refId]) }[l.kind] : null })).filter(x => x.excel != null);
  let r = must(await gerant.put('/api/periods/compare', { month: '2026-11', lines: typed }), 'compare');
  const odd = r.lines.filter(l => l.excel != null && l.state !== 'SAME');
  good('Gérante', 'types the totals of the Excel beside those of HYDRA', odd.length ? odd.map(l => `${l.kind} ${l.name}: HYDRA ${l.hydra}, Excel ${l.excel}`).join(' ; ') : `${typed.length} totals, all the same`, odd.length === 0);
  await gerant.go('/clotures/2026-11'); await shot(gerant, '23-comparer-excel');
  r = await gerant.post('/api/periods/close', { month: '2026-11', projectId: null });
  good('Gérante', 'closes November', answer(r), r.status < 300);
  if (r.status > 299) must(await gerant.post('/api/periods/close', { month: '2026-11', projectId: null, forceReason: 'Essai' }), 'force close');
  await gerant.go('/clotures/2026-11'); await shot(gerant, '24-mois-valide');
  r = await finance.post('/api/cash/operations', { key: id(), kind: 'OUT', send: true, amount: 75, date: D(29), fromPotId: co.bank, projectId: co.siteA, paymentMode: 'VIREMENT', partyId: co.cement, label: 'Oubli', noInvoiceReason: 'Document à venir' });
  mistake('Finance', 'types a payment of 29 November after the close', answer(r), r.status === 409);
  r = await achat.post('/api/factures', { projectId: co.siteB, supplierPartyId: co.cement, reference: 'C-89', invoiceDate: D(27), amountHt: 100, amountTva: 19, amountTtc: 119, lines: [{ description: 'Sable', qty: 1, uom: 'U', unitPrice: 100, lineHt: 100 }] });
  const late = r.status < 300 ? await achat.post(`/api/factures/${r.json.id}/validate`) : r;
  mistake('Achat', 'finds an invoice of 27 November in the car after the close', `${answer(r)} ${answer(late)}`, late.status < 500);
  // What HYDRA says of the whole story, read on its pages, for month/compare.py.
  const accounts = {}, projects = {}, subs = {}, called = { [co.bank]: 'Banque 1', [co.boxA]: 'Caisse chantier Alpha', [co.boxB]: 'Caisse chantier Beta' };
  for (const m of ['2026-10', '2026-11']) for (const l of (await gerant.get(`/api/periods/compare?month=${m}`)).json.lines) if (called[l.refId]) { const a = accounts[called[l.refId]] ??= { in: 0, out: 0, end: 0 }; if (l.kind === 'POT_IN') a.in += l.hydra; if (l.kind === 'POT_OUT') a.out += l.hydra; if (l.kind === 'POT_END') a.end = l.hydra; }
  for (const [name, p] of [['Alpha', co.siteA], ['Beta', co.siteB]]) { const b = (await gerant.get(`/api/cash/insight/dashboard/projects/${p}`)).json; projects[name] = { in: b.in, out: b.out }; }
  for (const [name, ct] of [['ST Ali Alpha', co.ctAli], ['ST Sami Beta', co.ctSami]]) { const a = (await metreur.get(`/api/subcontracts/${ct}`)).json.account; subs[name] = { work: a.worksTtc - a.retention, paid: a.paid, left: a.left }; }
  // T202: the margin of each price of Alpha (T39) is the margin of the dashboard, line by line.
  const board = (await gerant.get(`/api/cash/insight/dashboard/projects/${co.siteA}`)).json.account.margin, prices = (await gerant.get(`/api/projects/${co.siteA}/margin`)).json, total = k => +prices.items.reduce((n, x) => n + num(x[k]), 0).toFixed(3);
  // By hand, without VAT: 11 250 and 200 sold, less 2 575 of ST Ali, 5 005 of pipes, 198,500 of tickets.
  await gerant.go(`/couts/marge?projectId=${co.siteA}`); await shot(gerant, '31-marge-par-prix');
  const margin = { sold: total('sold'), left: total('left'), board: num(board.amount) };
  good('Gérante', 'opens « Marge par prix » of Alpha', `sold ${margin.sold}, left ${margin.left}; the dashboard says ${margin.board}`, same(margin.sold, 11450) && same(margin.left, 11450 - 2575 - 5005 - 198.5) && same(margin.left, margin.board));
  writeFileSync(join(OUT, 'hydra-totaux.json'), JSON.stringify({ accounts, projects, subs }, null, 1));
  // Another chantier, another company.
  r = await chefB.get(`/api/projects/${co.siteA}`);
  mistake('Chef Beta', 'opens the address of the chantier Alpha', answer(r), r.status === 404 || r.status === 403);
  const other = company('SOC-Z'), stranger = await Person.signIn(other.people.gerant);
  const doors = [`/api/projects/${co.siteA}`, `/api/factures/${co.bill}`, `/api/cash/pots/${co.bank}/balance`, `/api/subcontracts/${co.ctAli}`, `/api/markets/${co.market}`, `/api/receptions/${co.blA}`];
  const codes = []; for (const x of doors) codes.push((await stranger.get(x)).status);
  mistake('Gérante of another company', 'tries six addresses of SOC-A', codes.join(', '), codes.every(x => x === 404 || x === 403));
}

/** T202: the company takes everything away (T201), then lets the support in for two hours. Nobody dates anything: the clock moves. */
async function leaving() {
  await day(1, '11:00', 12);
  const key = id();
  let r = await gerant.post('/api/company/takeout', { id: id(), password: 'pas-celui-la' });
  mistake('Gérante', 'types a wrong password before taking the data', answer(r), r.status >= 400);
  r = await finance.post('/api/company/takeout', { id: id(), password: finance.who.password });
  mistake('Finance', 'wants to take the data of the company', answer(r), r.status === 403);
  must(await gerant.post('/api/company/takeout', { id: key, password: gerant.who.password }), 'takeout');
  await gerant.go('/entreprise?onglet=donnees');
  const [zip] = await Promise.all([gerant.page.waitForEvent('download'), gerant.page.evaluate(u => { const a = document.createElement('a'); a.href = u; a.download = ''; a.click(); }, `/api/company/takeout/${key}/file`)]);
  await zip.saveAs(join(OUT, 'donnees.zip'));
  const [lines, files, missing] = sql(`select lines, files, missing from data_takeout where id = '${key}'`).split('|').map(Number);
  await gerant.go('/entreprise?onglet=donnees'); await shot(gerant, '32-mes-donnees');
  good('Gérante', 'takes everything: one file', `${zip.suggestedFilename()}, ${lines} lines, ${files} files, ${missing} missing; month/compare.py adds up its operations`, lines > 100 && missing === 0);
  const role = sql(`select id from role where code = 'FINANCE' and org_id is null`), door = must(await gerant.post('/api/company/support', { id: id(), reason: 'Un total ne me paraît pas juste', hours: 2, roleId: role, projectId: null }), 'support');
  const aid = await arrives({ key: 'aid', name: 'Support', email: '', password: '' });
  aid.go = Person.prototype.go; aid.call = Person.prototype.call;
  await aid.go('/support'); await aid.page.locator('#s-code').fill(door.code); await aid.page.locator('#s-name').fill('Aide Une'); await aid.press('Entrer'); await aid.see('Support : lecture seule');
  await shot(aid, '33-le-support-lit');
  good('Support', 'comes in with the code of the gérante', `reads the balance: ${(await aid.get(`/api/cash/pots/${co.bank}/balance`)).json.balance}`, true);
  r = await aid.post('/api/parties', { name: 'X', type: 'SUPPLIER' });
  mistake('Support', 'tries to write', answer(r), r.status === 403);
  await day(1, '13:05', 12);
  r = await aid.get(`/api/cash/pots/${co.bank}/balance`);
  good('Support', 'two hours and five minutes later, asks again', answer(r), r.status === 401 || r.status === 403);
  await gerant.go('/entreprise?onglet=support'); await gerant.see('Fermé tout seul'); await shot(gerant, '34-ferme-tout-seul', 'text=Les fois d\'avant');
  good('Gérante', 'finds the door closed, and who read what', 'Fermé tout seul', true);
}

/** One payment as Finance asks it. */
function ask(p, body) { return p.post('/api/cash/operations', { key: id(), kind: 'OUT', send: true, date: now, ...body }); }
/** Asked, approved by the others, paid. */
async function paid(p, body) {
  const o = must(await ask(p, body), body.label).id;
  await approveAll(o, 'CASH_MOVEMENT', chefProjet, finance, gerant);
  const state = (await gerant.get(`/api/cash/movements/${o}`)).json;
  if ((state.status ?? state.movement?.status) !== 'POSTED') throw new Error(`${body.label} is not paid: ${JSON.stringify(state).slice(0, 200)}`);
  return o;
}
/** The three balances of HYDRA beside the book of the office, at this moment. */
async function agree(when) {
  const b = await at(), end = rows => +rows.reduce((n, x) => n + x.in - x.out, 0).toFixed(3), e = { bank: end(money.bank), Alpha: end(money.boxes.Alpha), Beta: end(money.boxes.Beta) };
  good('HYDRA and the Excel', `the three balances ${when}`, Object.keys(e).map(k => `${k} ${b[k]} / ${e[k]}`).join(', '), Object.keys(e).every(k => same(b[k], e[k])));
}
/** A file of the bank, as its site gives it. */
function statement(p, lines) {
  const csv = `Date;Libellé;Débit;Crédit;Solde\n${lines.map(l => l.join(';')).join('\n')}\n`;
  return p.call('POST', `/api/bank/accounts/${co.bank}/import`, { multipart: { file: { name: 'releve.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) } } });
}
