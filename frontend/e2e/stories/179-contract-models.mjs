/**
 * T179 (docs/modules/subcontract/modele-de-contrat.md): the text of a contract, filled from a model of the company, in French and in Arabic.
 * Played by the gérante, the chef de projet, another chef de projet, the finance person and the magasinier. Invented data only.
 */
import { writeFileSync } from 'node:fs';
import { OUT, Person, Table, company, done, id, must, sql, today } from './lib.mjs';

const t = new Table('179-contract-models'), co = company('SOC-179 Travaux');
const P = co.people, boss = await Person.signIn(P.gerant), chef = await Person.signIn(P.chefProjet), finance = await Person.signIn(P.finance), buyer = await Person.signIn(P.achat), store = await Person.signIn(P.magasin);
const both = (p, name, near) => p.shot(`179-${name}`, [1280, 390], near);
const flat = s => s.replace(/\s+/g, ' ');
const c = co.contracts.st1, url = `/api/subcontracts/${c}/text`, part = p => p.page.locator('app-contract-text');
const press = async (p, label) => { await part(p).getByRole('button', { name: label }).first().click(); await p.quiet(); };
const page = async p => (await p.get(url)).json;
const papers = async (p, name) => {
  const m = (await page(p)).made[0], r = await p.page.request.get(new URL(`${url}/${m.id}/pdf`, p.page.url()).href), b = await r.body();
  writeFileSync(`${OUT}/179-${name}.pdf`, b);
  return b.subarray(0, 4).toString() === '%PDF' ? `a PDF of ${Math.round(b.length / 1024)} Ko` : `status ${r.status()}`;
};
const open = async p => { await p.go(`/sous-traitants/${c}?onglet=contrat`); await p.see('Texte du contrat'); };

// ── The gérante looks at her models ──
await boss.go('/sous-traitants'); await boss.press('Modèles de contrat'); await boss.see('Main-d\'œuvre seule');
await both(boss, '1-les-modeles');
let models = (await boss.get('/api/contract-models')).json;
t.add('good', 'Gérante', 'opens « Modèles de contrat » for the first time', `${models.models.length} texts, ${models.models.filter(m => m.starting).length} say « À faire lire par votre avocat »`, models.models.length === 4 && models.models.every(m => m.starting));

// ── The chef de projet makes the text ──
await open(chef);
await both(chef, '2-ce-qui-manque', 'app-contract-text');
let p = await page(chef), pose = p.choices.find(x => x.label.startsWith('Pose'));
t.add('good', 'Chef de projet', 'opens the tab « Contrat » of ST-1: with which text?', `${pose.holes.length} answers are missing, each with the place to answer`, pose.holes.length > 5);
await press(chef, /Faire le texte/);
await chef.see('Ouvrir le PDF');
t.add('mistake', 'Chef de projet', 'makes it at once, with its blanks', `${await papers(chef, 'blancs')}; the blanks are read « à compléter » in the paper`, (await page(chef)).made.length === 1);
await boss.put('/api/controls/SUB_TEXT_HOLES', { mode: 'BLOCK', fromAmount: null, limit: null });
let r = await chef.post(url, { id: id(), modelId: pose.id, lang: 'FR', counts: 'FR', extra: null, last: 1, reason: null });
t.add('mistake', 'Gérante, Chef de projet', 'she refuses texts with blanks; the chef tries again', `${r.status} ${r.says.slice(0, 120)}…`, r.status === 409);

// ── The answers ──
sql(`update party set tax_id = '0000179X/A/M/000', address = 'Rue des Essais', city = 'Ville A' where id = (select party_id from sub_contract where id = '${c}')`);
sql(`insert into company_profile (org_id, raison_sociale, matricule_fiscal, adresse, ville) values ('${co.org}', 'SOC-179 Travaux', '0000001A/B/C/000', 'Avenue des Essais', 'Ville A') on conflict (org_id) do update set matricule_fiscal = excluded.matricule_fiscal, adresse = excluded.adresse, ville = excluded.ville`);
const yes = (kind, more) => ({ kind, answer: 'VALUE', ...more }), no = kind => ({ kind, answer: 'NOTHING' });
must(await chef.put(`/api/subcontracts/${c}/facts`, { rev: null, facts: [yes('PRICE', { choice: ['YES'] }), yes('START', { choice: ['ORDER'] }), yes('DAYS', { number: 45 }), yes('DAYS_OFF', { choice: ['WEATHER', 'OUR_LATE'] }),
  yes('LATE', { choice: ['DAY_AMOUNT'], number: 50 }), yes('LATE_CAP', { number: 5 }), yes('NOTICE', { number: 3 }), yes('OUR_LATE', { choice: ['DAYS'] }), yes('PAY', { choice: ['ATTACHMENT'], number: 30 }),
  yes('ACCEPTS', { choice: ['US'] }), yes('PAPERS', { choice: ['CNSS', 'WORKERS'] }), no('LOSSES'), yes('MEASURES', { choice: ['BOTH'] })] }), 'facts');
const term = (kind, who) => ({ kind, itemId: null, who, price: null, unit: null });
must(await chef.put(`/api/subcontracts/supply?contractId=${c}`, { rev: (await chef.get(`/api/subcontracts/supply?contractId=${c}`)).json.rev, terms: [term('MATERIAL', 'FREE'), term('MACHINE', 'DEDUCT'), term('FUEL', 'HE')] }), 'supply');
must(await chef.put(`/api/subcontracts/${c}/papers/guarantee`, { answer: 'NOT_NEEDED', amount: null, until: null, version: 0 }), 'guarantee');
await open(chef);
p = await page(chef);
t.add('good', 'Chef de projet', 'answers the questions, comes back', `${p.changed ? 'the page says that the text is old' : 'nothing is said'}; missing now: ${p.choices.find(x => x.id === pose.id).holes.join(', ') || 'nothing'}`, p.changed && !p.choices.find(x => x.id === pose.id).holes.length);
await both(chef, '3-a-refaire', 'app-contract-text');
await press(chef, 'Refaire le texte');
await press(chef, 'Les deux');
await part(chef).locator('#tx-extra').fill('Le sous-traitant garde le chantier la nuit.');
await both(chef, '4-les-deux-langues', 'app-contract-text');
await press(chef, 'Faire le texte à imprimer');
await chef.see('2');
p = await page(chef);
t.add('good', 'Chef de projet', 'makes it again in both languages, with one special condition', `${p.made.length} texts, the last: ${p.made[0].says} ${await papers(chef, 'les-deux')}`, p.made.length === 2 && p.made[0].lang === 'BOTH' && !p.changed);
const total = sql(`select prices->'total'->>'ttc' from sub_contract_text where contract_id = '${c}' order by number desc limit 1`), shown = (await chef.get(`/api/subcontracts/${c}`)).json;
const lines = shown.lines.reduce((n, l) => n + l.amount, 0) * (shown.contract.priceBasis === 'HT' ? 1 + shown.contract.vatRate / 100 : 1);
t.add('good', 'Finance', 'compares the paper with the contract page', `paper ${total} TND TTC, page ${lines.toFixed(3)} TND TTC`, Math.abs(Number(total) - lines) < 0.0005);

// ── A model changes: the contract does not ──
const before = sql(`select md5(string_agg(body || coalesce(body_ar, ''), '' order by number)) from sub_contract_text where contract_id = '${c}'`);
await boss.go('/sous-traitants'); await boss.press('Modèles de contrat');
await boss.page.locator('app-contract-models li').filter({ hasText: 'Pose, avec notre matériel' }).getByRole('button', { name: 'Ouvrir' }).click();
await boss.see('Texte de départ HYDRA');
await both(boss, '5-un-modele');
const area = boss.page.locator('#cm-body');
await area.fill((await area.inputValue()) + '\n\nArticle {n}. Sécurité\nChaque ouvrier porte son casque. Une retenue de 10 % est possible. {prix du jour}');
await boss.press(/Enregistrer la version 2/); await boss.see('HYDRA ne connaît pas');
t.add('mistake', 'Gérante', 'writes a word that HYDRA does not know', flat(await boss.text()).match(/HYDRA ne connaît pas[^.]*\./)?.[0] ?? 'nothing said', true);
await area.fill((await area.inputValue()).replace(' {prix du jour}', ''));
await boss.press(/Enregistrer la version 2/); await boss.see('Version 2');
await boss.page.locator('app-contract-models li').filter({ hasText: 'Pose, avec notre matériel' }).getByRole('button', { name: 'Ouvrir' }).click();
await boss.see('Un nombre est écrit');
await both(boss, '6-version-2');
const after = sql(`select md5(string_agg(body || coalesce(body_ar, ''), '' order by number)) from sub_contract_text where contract_id = '${c}'`);
t.add('good', 'Gérante', 'adds an article: version 2, « Un nombre est écrit : 10 % »', before === after && !(await page(chef)).changed ? 'the 2 texts already made are the same, letter for letter' : 'an old text changed', before === after);
await boss.page.locator('#cm-law').fill(today().split('-').reverse().join('/')); await boss.page.locator('#cm-law').press('Tab');
await boss.press('Il a lu la version 2'); await boss.see('Lu par votre avocat');
models = (await boss.get('/api/contract-models')).json;
t.add('good', 'Gérante', 'says that the lawyer read version 2', models.models.filter(m => m.starting).length + ' texts still say « à faire lire »', models.models.filter(m => m.starting).length === 3);

// ── Mistakes and other people ──
const same = who => who.post(url, { id: id(), modelId: pose.id, lang: 'FR', counts: 'FR', extra: null, last: 2, reason: null });
const two = await Promise.all([same(chef), same(boss)]);
t.add('mistake', 'Chef de projet, Gérante', 'make a text at the same second', `${two.map(x => x.status).sort().join(' and ')}: ${two.find(x => x.status !== 200)?.says}`, two.map(x => x.status).sort().join() === '200,409');
r = await store.get(url);
t.add('mistake', 'Magasinier', 'asks for the text and its prices', `${r.status}`, r.status === 403);
r = await finance.post(url, { id: id(), modelId: pose.id, lang: 'FR', counts: 'FR', extra: null, last: 3, reason: null });
const paperRight = await finance.get(url);
t.add('good', 'Finance', 'reads the text; may finance make one?', `reads: ${paperRight.status}; makes: ${r.status}`, paperRight.status === 200);

// ── The signature ──
const signed = today();
must(await boss.post(`/api/subcontracts/${c}/proofs/sign`, { signedOn: signed, version: (await boss.get(`/api/subcontracts/${c}/proofs`)).json.version, reason: 'Essai' }), 'sign');
await open(chef); p = await page(chef);
t.add('mistake', 'Gérante', 'marks it signed without the scan', p.draft ? '« Projet » stays on every page, and the page asks for the scan' : 'no more « Projet »', p.draft);
const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
must(await boss.form(`/api/subcontracts/${c}/proofs/file?paper=CONTRACT`, 'nothing', {}, 'file', [{ name: 'signe.png', mimeType: 'image/png', buffer: png }]), 'scan');
await open(chef); p = await page(chef);
await both(chef, '7-signe', 'app-contract-text');
r = await same(chef);
t.add('good', 'Chef de projet', 'the scan is there; he tries to make another text', `« Copie », ${await papers(chef, 'copie')}; another text: ${r.status} ${r.says}`, !p.draft && r.status === 409);

t.end(boss, chef, finance, buyer, store);
await done();
