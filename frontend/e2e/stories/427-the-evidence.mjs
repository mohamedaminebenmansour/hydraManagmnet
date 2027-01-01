/**
 * T427 (ROAD-15 step 7): for each line of his account and each payment: the amount, the paper or the photo behind it, the clicks to open it, who and when, what is missing. Then the road from a payment to the photo of the chantier, and back.
 *   node e2e/stories/427-the-evidence.mjs      (settings: top of lib.mjs). It writes evidence.json for the report. It ends with 1 while a line has no road of 2 clicks to its paper and does not say that there is none.
 */
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { OUT, Table, done } from './lib.mjs';
import { EXPECTED as X, QTY, flat, fr, must, settled, world } from './finance-world.mjs';

const t = new Table('427-the-evidence'), w = await settled(await world()), { gerant, finance } = w, page = gerant.page, lines = [];
const PROOF = /preuve|papier|photo|facture|contrat signé/i, NONE = /pas de (papier|preuve)|aucune preuve|sans papier/i;

/** As a person does: his account, the tab, then what the line offers. A paper is open when its picture or its file is on the screen. */
async function road(what, amount, tab, words, not = 'no line says this') {
  await gerant.go(`/sous-traitants/${w.contract}`); await gerant.see('Reste à payer'); await gerant.quiet();
  let clicks = 0;
  if (tab) { await page.getByRole('tab', { name: tab }).click(); await gerant.quiet(); clicks++; }
  const row = page.locator('table.account tr, ul.charges > li, tbody tr, .grid-row, [role=row]').filter({ hasText: words }).filter({ hasNotText: not }).first(), line = { what, amount, tab: tab ?? 'Compte', clicks: null, paper: null, who: null, missing: null };
  lines.push(line);
  if (!await row.count()) { line.missing = 'the line is not on the page'; t.add('line', what, 'is read on his account', 'not there', false); return line; }
  const said = flat(await row.innerText()), door = row.getByRole('button', { name: PROOF }).or(row.getByRole('link', { name: PROOF })).first();
  if (await door.count()) {
    await door.click(); clicks++; await gerant.quiet();
    const panel = page.getByRole('dialog').last(), box = await panel.count() ? panel : page.locator('main');
    const read = flat(await box.innerText()), pictures = await box.locator('img, a[target=_blank], iframe').count();
    if (pictures) { line.clicks = clicks; line.paper = `${pictures} picture(s) or file(s)`; line.who = read.slice(0, 260); } else line.missing = NONE.test(read) ? read.match(/[^.]*(?:pas de|aucune|sans)[^.]*/i)?.[0].trim().slice(0, 160) ?? 'said' : 'the door opens nothing';
    await gerant.shot(`427-${String(lines.length).padStart(2, '0')}-${tab ?? 'Compte'}-${lines.length}`.normalize('NFD').replace(/[^\w-]/g, '').toLowerCase(), [1440, 390]);
    t.add('line', what, `${fr(amount)}: opens its paper`, line.clicks ? `${clicks} clicks, ${line.paper}: ${line.who}` : `no paper: ${line.missing}`, line.clicks ? clicks <= 2 : NONE.test(line.missing));
  } else { line.missing = NONE.test(said) ? 'said on the line' : 'no road from the account'; t.add('line', what, `${fr(amount)}: opens its paper`, line.missing, NONE.test(said)); }
  return line;
}
await road('Pipe laid, 108 ML', X.pipe, 'Travaux', 'Conduite DN 200');
await road('2 manholes', X.manhole, 'Travaux', 'Regard de visite');
await road('Trench, 97,2 m3', X.trench, 'Travaux', 'Fouille en tranchée');
await road('Tax on his work', X.vat, null, /^.{0,3}TVA/);
await road('Kept as guarantee', X.kept, null, /Retenue de garantie/);
await road(`Pipe given, ${QTY.given} ML`, X.tube, 'Déductions', 'Tube DN 200', 'rendu');
await road(`Pipe returned, ${QTY.back} ML`, -X.tubeBack, 'Déductions', 'rendu');
await road('Our digger, 5 h', X.digger, 'Déductions', 'Pelle 1', 'Carburant');
await road('Our fuel, 60 L', X.fuel, 'Déductions', 'Carburant');
await road('The pump paid in his place', X.forHim, 'Déductions', 'Location de pompe');
await road('Late, 4 days', X.late, 'Déductions', 'retard');
await road('The advance', X.advance, 'Paiements', 'Avance CT-F1');
await road('The payment of the paper', X.left, 'Paiements', 'Situation 1');

// ── From the payment to the photo of the chantier, and back ─────────────────────────────────
await gerant.go(`/sous-traitants/${w.contract}?onglet=attachements`);
const file = must(await finance.get(`/api/dossiers/PAYMENT/${w.bon}`)), kinds = file.steps.map(s => s.kind), photos = must(await finance.get(`/api/dossiers/ATTACHMENT/${w.paper}/proofs`)).lines.flatMap(l => l.proofs.flatMap(p => p.photos));
await finance.go(`/dossier/paiement/${w.bon}`); await finance.see('Le dossier'); await finance.quiet(); await finance.shot('427-20-dossier-du-paiement', [1440, 390]);
t.add('road', 'Finance', 'from the payment down to the photos of the chantier', `${kinds.join(' > ')}; ${photos.length} photos`, kinds.includes('ATTACHMENT') && kinds.includes('INVOICE') && photos.length === 5);
const words = flat(await finance.text());
t.add('road', 'Finance', `does « Le dossier » say how ${fr(X.ttc)} became ${fr(X.left)}?`, [X.kept, X.supplied, X.forHim, X.late].map(n => `${fr(n)} ${words.includes(fr(n))}`).join(' ; '), [X.kept, X.supplied, X.forHim, X.late].every(n => words.includes(fr(n))));
const back = await gerant.get(`/api/dossiers/ENTRY/${w.entries.pipe[0]}`), up = (back.json?.steps ?? []).map(s => s.kind);
t.add('road', 'Gérante', 'from the photo of the chantier up to the payment', up.join(' > ') || back.status, up.includes('PAYMENT') && up.includes('ATTACHMENT'));
const slip = must(await gerant.get(`/api/dossiers/DELIVERY/${w.delivery}`)).steps.map(s => s.kind);
t.add('road', 'Gérante', 'from the delivery note BL-71 to who used the pipe', slip.join(' > '), slip.includes('CONTRACT'));
for (const [who, name] of [[w.magasin, 'Magasinier'], [w.chief, 'Chef de chantier']]) { const r = await who.call('GET', `/api/subcontracts/${w.contract}`); t.add('never', name, 'opens his account', r.status, [401, 403].includes(r.status)); }
writeFileSync(join(OUT, 'evidence.json'), JSON.stringify(lines, null, 1));
const bad = t.end(gerant, finance);
await done();
process.exit(bad ? 1 : 0);
