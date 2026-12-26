/**
 * T189 (docs/modules/trial/spec.md TR10): the pictures of the sheets, taken in the real application with invented data. A ring shows what to touch.
 * `node e2e/stories/28-role-sheets.mjs` writes PNG in OUT; `python3 e2e/stories/sheets-to-webp.py OUT` puts them, small, in public/fiches/.
 */
import { join } from 'node:path';
import { OUT, Person, approveAll, company, done, id, must, sql, today, voice } from './lib.mjs';

const co = company('SOC-A Travaux'), PHONE = { width: 390, height: 600 }, DESK = { width: 1000, height: 640 };
const P = {};
for (const k of ['chefEquipe', 'chefChantier', 'magasin']) P[k] = await Person.signIn(co.people[k], PHONE);
for (const k of ['bureau', 'chefProjet', 'finance', 'gerant', 'achat', 'conducteur']) P[k] = await Person.signIn(co.people[k], DESK);
for (const p of Object.values(P)) p.page.setDefaultTimeout(6000);
const { chefEquipe, chefChantier, magasin, bureau, chefProjet, finance, gerant, achat, conducteur } = P;

/** ring: what to touch. The page moves so that it is in the picture. */
async function take(p, name, ring, up = 0.5) {
  await p.quiet().catch(() => {});
  if (ring) {
    await ring.waitFor({ timeout: 5_000 });
    await ring.evaluate((e, u) => { e.scrollIntoView({ block: 'center' }); if (u > .8) for (let b = e; b; b = b.parentElement) if (b.scrollHeight > b.clientHeight + 4) b.scrollTop = b.scrollHeight; }, up);
    await p.page.waitForTimeout(250);
    const b = await ring.boundingBox(), modal = await p.page.evaluate(() => !!document.querySelector('dialog[open]'));
    await p.page.evaluate(({ b, modal }) => {
      const r = document.createElement('div');
      r.id = 'ring';
      r.style.cssText = `position:fixed;left:${b.x - 7}px;top:${b.y - 7}px;width:${b.width + 14}px;height:${b.height + 14}px;border:5px solid #d92d20;border-radius:14px;z-index:99999;pointer-events:none;box-sizing:border-box`;
      (modal ? [...document.querySelectorAll('dialog[open]')].at(-1) : document.body).append(r);
    }, { b, modal });
  }
  await p.page.screenshot({ path: join(OUT, `${name}.png`) });
  await p.page.evaluate(() => document.getElementById('ring')?.remove());
  console.log('OK', name);
}
const button = (p, name) => p.page.getByRole('button', { name }).last();
const only = process.argv[2];
const sheet = async (role, play) => { if (!only || only === role) try { await play(); } catch (e) { console.log('FAULT', role, e.message.split('\n')[0]); await P[Object.keys(P)[0]].page.waitForTimeout(1); process.exitCode = 1; } };

sql(`insert into company_profile (org_id, raison_sociale, version, updated_by) values ('${co.org}', 'SOC-A Travaux', 0, '${co.people.gerant.id}') on conflict (org_id) do nothing`);
must(await gerant.put('/api/company-start/size', { size: 'MOYENNE' }), 'taille');
// ── What must exist: a message, two requests, and the way of one payment from the voice to the bank ──
const store = sql(`insert into stock_location (org_id, type, project_id, name, created_by) values ('${co.org}', 'SITE', '${co.siteA}', 'Dépôt PRJ-A', '${co.people.gerant.id}') returning id`).split('\n')[0];
sql(`insert into stock_move (org_id, move_type, qty, uom, move_date, to_location_id, item_id, project_id, created_by) values ('${co.org}', 'IN', 40, 'U', '${today(-50)}', '${store}', '${co.valve}', '${co.siteA}', '${co.people.gerant.id}')`);
const said = async (words) => { const m = id(); must(await bureau.form('/api/voices', 'message', { id: m, projectId: co.siteA, source: 'WHATSAPP', saidHow: 'FILE', partyId: co.st1, saidAt: `${today(-1)}T09:10:00+01:00`, note: words }, 'files', [voice(3)]), 'voix'); return m; };
const need = async (from, more) => { const n = id(); must(await bureau.post(`/api/voices/${from}/needs?finish=true`, { id: n, projectId: co.siteA, kind: 'MATERIAL', partyId: co.st1, ...more }), 'demande'); return n; };
const toGive = await need(await said('Il me faut 3 vannes'), { itemId: co.valve, quantity: 3 });
await approveAll(toGive, 'SITE_REQUEST', chefChantier, chefProjet, gerant);
const tubes = await need(await said('Il nous faut 40 mètres de tube'), { itemId: co.tube, quantity: 40 });
await approveAll(tubes, 'SITE_REQUEST', chefChantier, chefProjet, gerant);
const order = must(await achat.post(`/api/site-requests/${tubes}/order`, { key: id() }), 'commande').orderId;
const o = (await achat.get(`/api/purchase-orders/${order}`)).json, line = o.lines[0].id;
must(await achat.put(`/api/purchase-orders/${order}/draft`, { updatedAt: o.updatedAt, supplierPartyId: co.supplier, orderedAt: today(), expectedAt: today(3), lines: [{ id: line, itemId: co.tube, qtyOrdered: 40, uom: 'ML', unitPrice: 500 }] }), 'brouillon');
must(await achat.post(`/api/purchase-orders/${order}/confirm`), 'envoi');
await approveAll(order, 'PURCHASE_ORDER', finance, chefProjet, gerant);
const d = must(await chefChantier.form('/api/receptions', 'delivery', { id: id(), projectId: co.siteA, bcId: order, partyId: co.st1, day: today(), reference: 'BL-12', signer: 'SUB', signerPartyId: co.st1, lines: [{ bcLineId: line, itemId: co.tube, onPaper: 40, counted: 40, refused: 0, reason: null }] }, 'paper'), 'livraison').id;
must(await conducteur.post(`/api/receptions/${d}/confirm`), 'confirmation');
const f = must(await achat.post('/api/factures', { projectId: co.siteA, supplierPartyId: co.supplier, bcId: order, reference: 'FA-11', invoiceDate: today(), amountHt: 20000, amountTva: 3800, amountTtc: 23800, lines: [{ itemId: co.tube, bcLineId: line, description: 'Tube DN 200', qty: 40, uom: 'ML', unitPrice: 500, lineHt: 20000 }] }), 'facture').id;
must(await achat.post(`/api/factures/${f}/validate`), 'validation');
await said('Il me faut des vannes');
const toDecide = await need(await said('Il nous faut 60 mètres de tube'), { itemId: co.tube, quantity: 60 });
await approveAll(toDecide, 'SITE_REQUEST', chefChantier, conducteur);
await need(await said('Encore 2 vannes'), { itemId: co.valve, quantity: 2 });
await said('La pelle est arrêtée');
for (const n of ['Poseur', 'Maçon']) sql(`insert into site_resource (org_id, kind, name, created_by) values ('${co.org}', 'PEOPLE', '${n}', '${co.people.gerant.id}')`);
const tile = (p, name) => p.page.locator('main a, main button').filter({ hasText: name }).first();

await sheet('chef-equipe', async () => {
  const p = chefEquipe;
  await p.go('/');
  await take(p, 'chef-equipe-1', p.page.locator('main a').filter({ has: p.page.getByText('Dire', { exact: true }) }).first());
  await p.page.getByText('Dire', { exact: true }).first().click(); await p.quiet();
  await take(p, 'chef-equipe-2', button(p, 'Dire avec la voix'));
  await p.press('Dire avec la voix'); await p.page.waitForTimeout(3200);
  await p.page.getByRole('button', { name: /Arrêter/ }).click(); await p.page.waitForTimeout(500);
  await take(p, 'chef-equipe-3', button(p, 'Envoyer'));
  await p.press('Envoyer'); await p.page.waitForTimeout(900);
  await p.go('/a-ecouter');
  await take(p, 'chef-equipe-4', p.page.locator('main').getByText('Chef Équipe Un').first(), .5);
});
await sheet('chef-chantier', async () => {
  const p = chefChantier;
  await p.go('/');
  await take(p, 'chef-chantier-1', tile(p, 'Fiche du jour'));
  await p.go('/fiches?nouveau=1');
  await take(p, 'chef-chantier-2', button(p, 'Ajouter un métier'));
  await p.press('Ajouter un métier');
  await p.page.getByPlaceholder('Maçon, manœuvre…').fill('Poseur');
  for (let n = 0; n < 4; n++) await p.page.getByRole('button', { name: 'Un de plus' }).first().click();
  await take(p, 'chef-chantier-3', p.page.getByPlaceholder('Maçon, manœuvre…').locator('xpath=ancestor::*[self::li or self::div][1]'));
  await take(p, 'chef-chantier-4', button(p, 'Enregistrer la fiche'));
});
await sheet('magasinier', async () => {
  const p = magasin;
  await p.go('/');
  await take(p, 'magasinier-1', tile(p, 'à servir'));
  await tile(p, 'à servir').click(); await p.quiet();
  await p.page.waitForTimeout(800);
  await take(p, 'magasinier-2', p.page.locator('main').getByText('3 U Vanne DN 200').locator('visible=true').first());
  await p.go('/besoins?demande=' + toGive);
  await take(p, 'magasinier-3', button(p, 'Donner'));
  await p.press('Donner'); await p.page.waitForTimeout(1000); await p.go('/besoins?demande=' + toGive);
  await take(p, 'magasinier-4');
});
await sheet('bureau', async () => {
  const p = bureau;
  await p.go('/');
  await take(p, 'bureau-1', tile(p, 'à écouter'));
  await tile(p, 'à écouter').click(); await p.quiet();
  await take(p, 'bureau-2', p.page.locator('main tbody tr').first());
  await p.page.locator('main tbody tr').first().click(); await p.quiet(); await p.page.waitForTimeout(500);
  await take(p, 'bureau-3', p.page.locator('dialog audio').first());
  await p.press('Créer une demande').catch(() => {}); await p.page.waitForTimeout(400);
  await p.page.locator('.kinds button', { hasText: 'Matériel' }).last().click();
  await p.page.locator('#need-what').click(); await p.page.locator('#need-what').fill('Vanne DN 200'); await p.page.locator('#need-what-list [role=option]').first().click();
  await p.page.locator('#need-count').fill('5');
  await take(p, 'bureau-4', p.page.getByRole('button', { name: 'Créer la demande' }).last());
});
await sheet('chef-projet', async () => {
  const p = chefProjet;
  await p.go('/');
  await take(p, 'chef-projet-1', tile(p, 'à décider'));
  await tile(p, 'à décider').click(); await p.quiet();
  await take(p, 'chef-projet-2', p.page.locator('dialog h2').first());
  await take(p, 'chef-projet-3', button(p, 'Accepter'));
  await p.press('Accepter'); await p.page.waitForTimeout(1200);
  await take(p, 'chef-projet-4');
});
await sheet('finance', async () => {
  const p = finance;
  await p.go('/tresorerie/a-payer');
  await take(p, 'finance-1', p.page.locator('main tbody tr').first());
  await p.page.locator('main tbody tr').first().getByText('Fournisseur Alpha').click(); await p.quiet();
  await take(p, 'finance-2', p.page.locator('dialog').getByText('Payé depuis').locator('xpath=..').first());
  await p.page.locator('#op-from').click(); await p.page.locator('#op-from-list [role=option]', { hasText: 'Compte principal' }).first().click();
  await p.page.waitForTimeout(500); await take(p, 'finance-3', button(p, /Envoyer/), 1);
  await p.page.getByRole('button', { name: /Envoyer/ }).last().click(); await p.page.waitForTimeout(1500);
  await take(p, 'finance-4');
});
await sheet('gerant', async () => {
  const p = gerant;
  const payment = sql(`select id from cash_movement where org_id = '${co.org}' and movement_type = 'OUT' limit 1`);
  await approveAll(payment, 'CASH_MOVEMENT', conducteur, chefChantier, finance, chefProjet);
  await p.go('/');
  await take(p, 'gerant-1', tile(p, 'Décider'));
  await p.go('/mes-actions');
  const open = p.page.getByRole('link', { name: 'Voir' }).last();
  await take(p, 'gerant-2', open);
  await open.click(); await p.quiet();
  await take(p, 'gerant-3', p.page.getByText('À payer', { exact: true }).first().locator('xpath=..'));
  await take(p, 'gerant-4', button(p, 'Approuver'), 1);
});
await done();
