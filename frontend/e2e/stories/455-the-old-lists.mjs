/**
 * T455 (ROAD-16 step 15): the gérant brings five Excel lists that the company already has: suppliers, articles, subcontractors with what was paid,
 * stock on hand, cash. Each file has faults on purpose: they are read line by line before saving. Then an unused import is taken back, and a used one is refused.
 */
import { Person, Table, company, done, sheetOf, sql, xlsx } from './lib.mjs';

const t = new Table('455-the-old-lists'), co = company('SOC-L Travaux'), g = await Person.signIn(co.people.gerant, { width: 1440, height: 900 }), page = g.page;
sql(`insert into cash_pot (org_id, type, name) values ('${co.org}', 'COMPANY', 'Caisse bureau')`);
const ok = (what, seen, wanted) => t.add('the old lists', 'Gérant', what, `${seen}${wanted === undefined || String(seen) === String(wanted) ? '' : ' ||| expected ' + wanted}`, wanted === undefined ? !!seen : String(seen) === String(wanted));
const words = async () => (await g.text()).replace(/\s+/g, ' ');
const has = async (what, ...must) => { const w = await words(), miss = must.filter(m => !w.includes(m)); ok(what, miss.length ? `not read: ${miss.join(' ; ')} ||| ${w.slice(150, 1500)}` : 'read', 'read'); };
async function read(list, rows, name) {
  await page.goto(`/importer/${list}`); await page.locator('#im-file').setInputFiles(xlsx(name, sheetOf(rows)));
  await page.getByText('Lu dans votre fichier').waitFor(); await page.waitForTimeout(400); await g.shot(`455-${list}-1-before`, [1440, 390]);
}
async function run(list) { await page.getByRole('button', { name: /^Créer / }).last().click(); await page.getByRole('button', { name: 'Annuler cet import' }).waitFor({ timeout: 15_000 }).catch(async () => ok(`${list}: created`, (await words()).slice(0, 1500), '')); await g.shot(`455-${list}-2-done`, [1440, 390]); }
async function undo(list, shot) { await page.getByRole('button', { name: 'Annuler cet import' }).first().click(); await page.waitForTimeout(400); if (shot) await g.shot(`455-${list}-${shot}`, [1440, 390]);
  await page.getByRole('dialog').or(page.getByRole('alertdialog')).getByRole('button', { name: "Oui, annuler l'import" }).last().click(); await page.waitForTimeout(900); }

await page.goto('/mise-en-route'); await page.waitForLoadState('networkidle'); await has('the first page offers the five lists', 'Vous avez déjà des listes Excel'); await g.shot('455-start', [1440, 390]);

await read('parties', [['Raison sociale', 'Type', 'Tél'], ['Fournisseur Béta', 'Fournisseur', '71 000 001'], ['ST-9 Forage', 'Sous-traitant', ''], ['', 'Fournisseur', '71 000 002'], ['Fournisseur Alpha', 'Fournisseur', '']], 'tiers.xlsx');
await run('parties'); ok('two parties made, one fault, one already there', sql(`select count(*) from party where org_id = '${co.org}' and name in ('Fournisseur Béta', 'ST-9 Forage')`), 2);

await read('subs', [['Sous-traitant', 'Chantier', 'Montant HT', 'Travaux faits HT', 'Payé TTC', 'TVA', 'Retenue'], ['ST-9 Forage', 'PRJ-A Conduite nord', 100000, 40000, 30000, 19, 10], ['ST-3 Béton', 'PRJ-A Conduite nord', 50000, 60000, 0, 19, 10], ['ST Inconnu', 'PRJ-A Conduite nord', 1000, 0, 0, '', ''], ['ST-2 Pose', 'Chantier Lune', 1000, 0, 0, '', ''], ['ST-2 Pose', 'PRJ-B Réservoir', 'mille', 0, 0, '', '']], 'sous-traitants.xlsx');
await has('subcontractors: each wrong line says why', 'Ligne', 'ST Inconnu'); await run('subs');
// by hand: 40 000 HT, 19 % = 47 600 TTC, retention 10 % = 4 760, paid 30 000: 12 840 left
await page.goto(`/sous-traitants/${sql(`select c.id from sub_contract c join party p on p.id = c.party_id where c.org_id = '${co.org}' and p.name = 'ST-9 Forage'`)}`); await page.waitForLoadState('networkidle'); await has('ST-9: 40 000 HT, left to pay 12 840 TTC', '12 840,000');

await read('stock', [['Désignation', 'Qté', 'Dépôt', 'Unité'], ['Tube DN 200', 120.5, '', 'ML'], ['Vanne DN 200', 4, 'PRJ-A Conduite nord', 'U'], ['Vanne DN 200', 4, '', 'ML'], ['Coude inconnu', 2, '', '']], 'stock.xlsx');
await has('stock: an unknown article and a wrong unit are said', 'Coude inconnu'); await run('stock'); ok('two quantities on hand', sql(`select string_agg(qty::numeric(18,1)::text, ' ' order by qty) from stock_move where org_id = '${co.org}' and move_type = 'ADJUST'`), '4.0 120.5');

await read('cash', [['Compte', 'Solde'], ['Caisse bureau', '1 250,500'], ['Compte principal', 48000], ['Coffre', 10]], 'caisse.xlsx');
await has('cash: the account that HYDRA knows with another amount', 'Coffre', '50 000,000'); await run('cash');
ok('the box holds what was typed', sql(`select sum(l.signed_amount)::numeric(18,3) from cash_pot_leg l join cash_pot p on p.id = l.pot_id where p.org_id = '${co.org}' and p.name = 'Caisse bureau'`), '1250.500');

// ── Taken back: nobody used it
await undo('cash', '3-ask'); await g.shot('455-cash-4-undone', [1440, 390]);
ok('the cash import is taken back', sql(`select sum(l.signed_amount)::numeric(18,3) from cash_pot_leg l join cash_pot p on p.id = l.pot_id where p.org_id = '${co.org}' and p.name = 'Caisse bureau'`), '0.000');
// ── Refused: the parties are used by the contract that came after
await page.goto('/importer/parties'); await page.getByRole('button', { name: 'Voir ce qui est déjà importé' }).click(); await page.waitForTimeout(600); await undo('parties'); await g.shot('455-parties-3-refused', [1440, 390]);
await has('an import that is used stays, and says why', 'ST-9 Forage'); ok('nothing was taken away', sql(`select count(*) from party where org_id = '${co.org}' and name in ('Fournisseur Béta', 'ST-9 Forage')`), 2);
const bad = t.end(g); await done(); process.exit(bad ? 1 : 0);
