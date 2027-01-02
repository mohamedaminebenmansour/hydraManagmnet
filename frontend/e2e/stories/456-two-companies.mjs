/**
 * T456 (ROAD-16 step 16): a small company and a large one on the same version. The settings of the step are typed on the pages; the parts, the ready set
 * of controls and the rights, already played by clicks in 411, 440 and 454, are sent to the same addresses. Then the same pages are read in both.
 */
import { writeFileSync } from 'node:fs';
import { crc32, deflateSync } from 'node:zlib';
import { OUT, Person, Table, company, done, must, sql } from './lib.mjs';

const t = new Table('456-two-companies');
/** A real small picture, blue and white: 120 x 40. */
function logo(r, g, b) {
  const row = y => Buffer.concat([Buffer.from([0]), ...Array.from({ length: 120 }, (_, x) => Buffer.from((x - 20) ** 2 + (y - 20) ** 2 < 200 || (x > 48 && x < 112 && y > 14 && y < 26) ? [r, g, b] : [255, 255, 255]))]);
  const part = (name, data) => { const n = Buffer.alloc(4), c = Buffer.alloc(4), body = Buffer.concat([Buffer.from(name), data]); n.writeUInt32BE(data.length); c.writeUInt32BE(crc32(body)); return Buffer.concat([n, body, c]); };
  const head = Buffer.alloc(13); head.writeUInt32BE(120, 0); head.writeUInt32BE(40, 4); head[8] = 8; head[9] = 2;
  return Buffer.concat([Buffer.from('89504e470d0a1a0a', 'hex'), part('IHDR', head), part('IDAT', deflateSync(Buffer.concat(Array.from({ length: 40 }, (_, y) => row(y))))), part('IEND', Buffer.alloc(0))]);
}
const SIDES = [
  { key: 'petite', colour: [0, 110, 170], name: 'SOC-P Petite', set: 'PETITE', off: ['LETTER', 'QUALITY', 'MACHINE', 'COST'], usual: { basis: 'TTC', retention: '0', cap: '30', days: '', supply: 'OFFERED', market: '10', base: 'TTC' }, op: '{NUMERO}/{ANNEE}', trade: 'Casse du camion' },
  { key: 'grande', colour: [190, 60, 20], name: 'SOC-G Grands Travaux', set: 'GRANDE', off: [], usual: { basis: 'HT', retention: '10', cap: '10', days: '365', supply: 'DEDUCT', market: '7,5', base: 'HT' }, op: 'FIN-{ANNEE}-{NUMERO}', trade: 'Casse pendant le levage' },
];
for (const s of SIDES) {
  const co = company(s.name), g = await Person.signIn(co.people.gerant, { width: 1440, height: 900 }), page = g.page, u = s.usual;
  const ok = (what, seen, wanted) => t.add('two companies', s.name, what, seen === wanted ? seen : `${seen} ||| expected ${wanted}`, seen === wanted);
  sql(`insert into company_profile (org_id, raison_sociale, matricule_fiscal, adresse, ville) values ('${co.org}', '${s.name}', '1234567/A/B/M/000', '12 rue des Essais', 'Ville Un') on conflict (org_id) do nothing`);
  for (const c of s.off) must(await g.put(`/api/modules/${c}`, { enabled: false }), c);
  must(await g.post(`/api/controls/sets/${s.set}`), 'set');

  await g.go('/entreprise?onglet=taux');
  await page.locator('#ps-basis').selectOption(u.basis); await page.locator('#ps-retention').fill(u.retention); await page.locator('#ps-cap').fill(u.cap); await page.locator('#ps-days').fill(u.days);
  await page.locator('#ps-supply').selectOption(u.supply); await page.locator('#ps-market').fill(u.market); await page.locator('#ps-base').selectOption(u.base);
  await page.locator('app-usual-conditions').getByRole('button', { name: 'Enregistrer' }).click(); await g.see('Conditions habituelles enregistrées');
  await g.shot(`456-${s.key}-1-conditions`, [1440, 390], '#ps-usual');
  await g.go('/entreprise?onglet=logo'); await page.locator('input[type=file]').setInputFiles({ name: 'logo.png', mimeType: 'image/png', buffer: logo(...s.colour) }); await g.quiet();
  await page.locator('#ps-n-OP').fill(s.op); await page.locator('#ps-n-OP').blur(); await g.quiet(); await g.shot(`456-${s.key}-2-numbers`, [1440, 390], '#ps-numbers');
  await g.go('/entreprise?onglet=controles'); const word = page.locator('.line').filter({ has: page.getByLabel('Ajouter une cause', { exact: true }) }).first(); await word.locator('input').fill(s.trade); await word.getByRole('button', { name: 'Ajouter', exact: true }).click(); await g.quiet();

  // ── The same day in both
  await g.go('/engins'); await g.shot(`456-${s.key}-3-machines`, [1440, 390]);
  ok('the page of the machines', new URL(page.url()).pathname === '/engins' && !/n'utilise pas|pas utilisé|n'est pas ouvert/i.test(await g.text()) ? 'open' : 'closed', s.off.includes('MACHINE') ? 'closed' : 'open');
  await g.go('/sous-traitants'); await g.press('Nouveau contrat'); await page.locator('#sc-rule').waitFor(); await page.waitForTimeout(500);
  ok('a new contract: what we provide', await page.locator('#sc-rule').inputValue(), u.supply);
  const boxes = (await page.locator('app-contract-form input').evaluateAll(all => all.map(i => `${i.id}=${i.value}`))).join(' ');
  for (const v of [u.retention, u.cap, u.days].filter(Boolean)) t.add('two companies', s.name, `a new contract proposes ${v}`, boxes.includes(`=${v}`) ? 'read' : boxes, boxes.includes(`=${v}`));
  await g.shot(`456-${s.key}-4-contract`, [1440, 390], '#sc-rule');
  must(await g.post('/api/imports/cash', { fileName: 'soldes.xlsx', lines: [{ line: 2, values: { name: 'Compte principal', amount: '60000' } }] }), 'a movement');
  const number = sql(`select number from cash_movement where org_id = '${co.org}' and number is not null order by created_at desc limit 1`), year = new Date().getFullYear();
  ok('the number of an operation', number, s.op.replace('{ANNEE}', year).replace('{NUMERO}', '0001'));
  ok('over the contract: who is asked', must(await g.get('/api/controls')).controls.find(c => c.code === 'SUB_OVER').mode, s.set === 'PETITE' ? 'REASON' : 'SECOND');
  const pdf = await g.context.request.get(`/api/subcontracts/${co.contracts.st1}/statement.pdf`); writeFileSync(`${OUT}/456-${s.key}-releve.pdf`, await pdf.body());
  ok('the statement of a subcontractor', String(pdf.status()), '200');
  s.person = g;
}
const bad = t.end(...SIDES.map(s => s.person)); await done(); process.exit(bad ? 1 : 0);
