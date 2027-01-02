/**
 * T340, T359: a robot opens every form of the menu, those of a contract, a market and an order, and every import of an Excel file; it fills each one as a person who reads the labels would, and saves it.
 * Run as docs/core/SCREEN-TESTS.md says; ONLY=/users,/tickets plays these pages; ONLY=imports or ONLY=records plays only these (records/marches: one kind). It writes OUT/forms.json and prints one line per form:
 *   SAVED   the server wrote it
 *   ASKED   not saved, and the screen says in words what is missing or refused
 *   GONE    the button went away after another form of the same record was saved
 *   FAULT   an error of the browser or of the server (500), a refusal that nobody sees, or a button that does nothing and says nothing
 * It ends with 1 when there is a FAULT.
 */
import { readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { Person, company, done, must, OUT, sheetOf, sql, today, id, xlsx } from './lib.mjs';

const APP = new URL('../../src/app/features', import.meta.url).pathname;
const manifests = dir => readdirSync(dir).flatMap(f => statSync(join(dir, f)).isDirectory() ? manifests(join(dir, f)) : f.endsWith('.manifest.ts') ? [join(dir, f)] : []);
const PAGES = [...new Set(manifests(APP).flatMap(f => [...readFileSync(f, 'utf8').matchAll(/\bpath: '(\/[^':]*)'/g)].map(m => m[1])))]
  .filter(p => !process.env.ONLY || process.env.ONLY.split(',').includes(p)).sort();
/** What opens a form. The buttons that only act (« Valider », « Exporter »…) are not forms. */
const OPENS = /^(Nouve|Ajouter|Créer|Signaler|Noter|Modifier|J'ai besoin|Demander|Demandes d'argent|Envoyer|Importer|Compter|Mesurer|Tâche|Fiche|Saisir|Écrire|Donner|Inviter|Changer|Métiers|Règles|Réglages|Les limites|Dire)/;
const SAVES = /^(Enregistrer|Créer|Ajouter|Envoyer|Signaler|Suivant|Continuer|Importer|Valider|Réceptionner|Oui|Vérifier|Compter|Donner|Demander|Transférer|Ajuster|Sortir|Confier|Payer|Inviter|Recevoir|Terminer)/;
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAoAAAAKCAYAAACNMs+9AAAAFUlEQVR42mNk+M9Qz0AEYBxVSF+FABJADveWkH6oAAAAAElFTkSuQmCC', 'base64');

const co = company('SOC-A Travaux');
const boss = await Person.signIn(co.people.gerant), page = boss.page;
page.setDefaultTimeout(5000);
// What the forms choose from: a bordereau on each chantier, one order sent and not received.
for (const site of [co.siteA, co.siteB]) {
  const version = sql(`insert into bordereau_version (org_id, project_id, version_no, label, status) values ('${co.org}', '${site}', 1, 'Initial', 'ACTIVE') returning id`).split('\n')[0];
  sql(`insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values ('${co.org}', '${version}', '101', 1, 'Pose de conduite DN 200', 'ML', 1000, 100)`);
}
const order = must(await boss.post('/api/purchase-orders', { projectId: co.siteA, supplierPartyId: co.supplier, orderedAt: today(-3), expectedAt: today(5), lines: [{ itemId: co.tube, qtyOrdered: 30, uom: 'ML', unitPrice: 148.5 }] }), 'commande');
must(await boss.post(`/api/purchase-orders/${order.id}/confirm`, { reason: 'Essai' }), 'envoi de la commande');
let writes = [], crashed = [], number = 0;
page.on('pageerror', e => crashed.push(`navigateur : ${e.message.split('\n')[0]}`));
page.on('console', m => { if (m.type() === 'error' && !/Failed to load resource/.test(m.text())) crashed.push(`console : ${m.text().split('\n')[0].slice(0, 200)}`); });
page.on('response', async r => {
  const q = r.request();
  if (!r.url().includes('/api/') || /\/api\/(push|notices\/push)/.test(r.url())) return;
  if (r.status() >= 500) crashed.push(`${r.status()} ${q.method()} ${new URL(r.url()).pathname}`);
  if (q.method() !== 'GET' && q.method() !== 'HEAD') writes.push({ status: r.status(), what: `${q.method()} ${new URL(r.url()).pathname}`, says: r.status() >= 400 ? (await r.json().catch(() => ({}))).message ?? '' : '' });
});

/** The window on top, else the page. */
const scope = async () => {
  for (const css of ['dialog[open]', '.p-dialog:visible']) if (await page.locator(css).count()) return page.locator(css).last();
  return page.locator('main').first();
};
const asked = async e => (await e.evaluate(b => [b.labels?.[0]?.innerText, b.getAttribute('aria-label'), b.placeholder, b.id, b.name, b.closest('hydra-field, .field, label')?.innerText].filter(Boolean).join(' '))).slice(0, 200);
const answer = (words, mode, type) => {
  if (type === 'date') return today();
  if (type === 'month') return today().slice(0, 7);
  if (type === 'time') return '08:00';
  if (/jj\/mm|date|échéance/i.test(words) && mode === 'numeric') return today().split('-').reverse().join('/');
  if (/e-?mail|courriel/i.test(words)) return `robot${++number}@essai.test`;
  if (/t[ée]l[ée]phone|\btél|whatsapp/i.test(words)) return '20123456';
  if (/matricule/i.test(words)) return `${1000000 + ++number}A/P/M/000`;
  if (/\brib\b/i.test(words)) return '08006012345678901292';
  if (/mot de passe/i.test(words)) return `Robot-${id().slice(0, 12)}`;
  if (type === 'number' || mode === 'decimal' || mode === 'numeric' || /quantit|montant|prix|nombre|\bheures?\b|\bjours\b|longueur|taux/i.test(words)) return '2';
  return `Essai ${++number}`;
};

async function fill() {
  for (let round = 0; round < 4; round++) {
    let did = 0;
    const s = await scope();
    for (const f of await s.locator('input[type=file]').all()) {
      if (await f.evaluate(x => x.dataset.robot)) continue;
      await f.evaluate(x => { x.dataset.robot = '1'; });
      const takes = await f.getAttribute('accept') ?? '';
      if (/xls|csv/.test(takes)) continue;                                    // an Excel file is a story of its own
      await f.setInputFiles(/image|png|jpe?g|^$/.test(takes) ? { name: 'papier.png', mimeType: 'image/png', buffer: PNG } : { name: 'papier.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.4\n%%EOF') }).catch(() => 0);
      did++;
      break;
    }
    for (const g of await s.locator('fieldset:visible:has(input[type=radio])').all()) if (!await g.locator('input[type=radio]:checked').count()) { await g.locator('label').first().click().catch(() => 0); did++; }
    // Answers that are buttons: the kind of a report, « Quel problème », the things of « J'ai besoin de… ».
    for (const g of await s.locator('fieldset:visible, [role=group]:visible, .kinds:visible, .types:visible, .quick:visible').all()) {
      if (await g.locator('[aria-pressed=true], input').count() || /quick/.test(await g.getAttribute('class').catch(() => '') ?? '')) continue;
      const b = g.locator('button:visible').first();
      if (await b.count() && !await g.evaluate(e => e.dataset.robot)) { await g.evaluate(e => { e.dataset.robot = '1'; }); await b.click().catch(() => 0); did++; await page.waitForTimeout(200); }
    }
    for (const x of await s.locator('p-checkbox:visible, input[type=checkbox]:visible').all().then(l => l.slice(0, 1))) if (!await s.locator('input[type=checkbox]:checked').count()) { await x.click().catch(() => 0); did++; }
    for (const x of await s.locator('select:visible').all()) {
      if (await x.isDisabled().catch(() => true) || await x.inputValue().catch(() => 'x')) continue;
      const first = await x.locator('option').evaluateAll(l => l.find(o => o.value && !o.disabled)?.value).catch(() => null);
      if (first) { await x.selectOption(first).catch(() => 0); did++; }
    }
    for (const x of await s.locator('p-select:visible').all()) {
      if (!await x.locator('.p-select-label.p-placeholder').count()) continue;
      await x.click().catch(() => 0);
      const o = page.locator('.p-select-option').first();
      if (await o.waitFor({ timeout: 1200 }).then(() => true, () => false)) { await o.click().catch(() => 0); did++; } else await page.keyboard.press('Escape');
    }
    for (const x of await s.locator('input:visible, textarea:visible').all()) {
      const a = await x.evaluate(e => ({ type: e.type, mode: e.inputMode, pick: e.getAttribute('role') === 'combobox', off: e.disabled || e.readOnly, value: e.value, seen: e.dataset.robot })).catch(() => null);
      if (!a || a.off || a.value.trim() && a.value !== '0' && a.value !== '0,000' || /file|search|checkbox|radio|hidden|submit/.test(a.type) || a.seen) continue;
      await x.evaluate(e => { e.dataset.robot = '1'; });
      const words = await asked(x);
      if (/chercher|filtrer|rechercher/i.test(words)) { if (!a.pick) continue; }
      if (a.pick) {
        await x.click().catch(() => 0);
        const o = s.locator('[role=option]:visible').first();
        if (!await o.waitFor({ timeout: 900 }).then(() => true, () => false)) { await x.fill('a').catch(() => 0); await o.waitFor({ timeout: 1200 }).catch(() => 0); }
        if (await o.count()) await o.click().catch(() => 0); else await x.press('Escape').catch(() => 0);
      } else { await x.fill(answer(words, a.mode, a.type)).catch(() => 0); await x.press('Tab').catch(() => 0); }
      did++;
    }
    await page.waitForTimeout(350);
    if (!did) break;
  }
}

const TABS = 'main [role=tab]:visible, main hydra-tabs a:visible, main .tabs button:visible';
/** What a person reads now, about what goes wrong. */
const said = async () => (await page.locator('[role=alert]:visible, .p-toast-message:visible, hydra-button small:visible, [aria-invalid=true]:visible, small.err:visible, .err:visible, .error:visible').evaluateAll(l => l.map(e => (e.innerText || e.getAttribute('aria-label') || 'case en rouge').trim().replace(/\s+/g, ' ')))).filter(t => t && !/Stockage temporaire/.test(t));

async function play(path, label, tab) {
  writes = []; crashed = [];
  const out = { page: path, form: label, state: '', why: '' }, end = (state, why = '') => Object.assign(out, { state, why });
  if (tab) { await page.locator(TABS).filter({ hasText: tab }).first().click(); await page.waitForTimeout(500); }
  if (label) {
    const button = page.getByRole('button', { name: label, exact: true }).first();
    if (tab !== undefined && !await button.count()) return end('GONE', 'une action jouée avant a changé la fiche');
    await button.click(); await page.waitForTimeout(600);
  }
  await page.waitForLoadState('networkidle').catch(() => 0);
  const opened = page.url(), s0 = await scope();
  if (writes.some(w => w.status >= 400) && !(await said()).length) return end('FAULT', `refus que personne ne voit : ${writes.find(w => w.status >= 400).what}`);
  const box = await s0.evaluate(e => e.matches('dialog, .p-dialog')) && await s0.locator('.btn.main:visible, .btn.danger:visible').count(); // « Annuler cette commande ? » is a question, played too
  if (!box && !await s0.locator('input:visible, textarea:visible, select:visible, p-select:visible, input[type=file], .types button:visible').count()) return end(crashed.length ? 'FAULT' : 'NO FORM', crashed[0]);
  for (let step = 0; step < 6; step++) {
    await fill();
    const s = await scope(), before = writes.length, text = await s.innerText();
    const mains = s.locator('.btn.main:visible, .btn.danger:visible');
    let go = mains.last();
    if (!await mains.count()) { const b = s.getByRole('button', { name: SAVES }); if (!await b.count()) return end(crashed.length ? 'FAULT' : 'NO FORM', crashed[0]); go = b.last(); }
    if (await go.isDisabled()) { const w = await said(); return w.length ? end('ASKED', w.join(' | ').slice(0, 260)) : end('FAULT', `bouton gris sans raison : ${(await go.innerText()).trim()}`); }
    const name = (await go.innerText()).trim();
    await go.click().catch(() => 0);
    await page.waitForTimeout(900);
    await page.waitForLoadState('networkidle').catch(() => 0);
    if (crashed.length) return end('FAULT', crashed.join(' | ').slice(0, 260));
    const sent = writes.slice(before), bad = sent.filter(w => w.status >= 400), good = sent.filter(w => w.status < 400 && !/preview|check|try|search|impact|look/.test(w.what));
    const words = await said();
    if (bad.length) return words.length ? end('ASKED', `${bad[0].what} ${bad[0].status} : ${words.join(' | ')}`.slice(0, 260)) : end('FAULT', `refus que personne ne voit : ${bad[0].what} ${bad[0].status} ${bad[0].says}`);
    if (good.length) return end('SAVED', (good.findLast(w => !/upload|documents/.test(w.what)) ?? good[0]).what);
    if (page.url() === opened && await (await scope()).innerText().catch(() => '') === text) return words.length ? end('ASKED', words.join(' | ').slice(0, 260)) : end('FAULT', `« ${name} » ne fait rien et ne dit rien`);
    if (words.length && step > 3) return end('ASKED', words.join(' | ').slice(0, 260));
  }
  const w = await said();
  return w.length ? end('ASKED', w.join(' | ').slice(0, 260)) : end('FAULT', 'six pages et rien de gardé');
}

for (const s of [co.siteA, co.siteB]) await boss.post(`/api/projects/${s}/ensure-folders`, {}); // these sites are written in the database, without the folders that HYDRA makes
const all = [];
const keep = async r => { all.push(r); console.log(r.state.padEnd(8), r.page, '«', r.form, '»', r.why ?? ''); if (!['SAVED', 'GONE'].includes(r.state)) await page.screenshot({ path: join(OUT, `form-${all.length}.png`) }); };
const failed = (path, form) => e => ({ page: path, form, state: 'ROBOT', why: e.message.split('\n')[0] });
const fresh = async path => { await page.goto('about:blank'); await page.goto(path); await page.waitForLoadState('networkidle').catch(() => 0); await page.waitForTimeout(500); };
const buttons = async () => [...new Set((await page.locator('main').getByRole('button').evaluateAll(l => l.filter(b => b.offsetParent && !b.disabled && !b.closest('[role=tablist], .tabs, hydra-tabs')).map(b => b.innerText.trim().replace(/\s+/g, ' ')))))];
for (const path of PAGES) {
  await fresh(path);
  const labels = (await buttons()).filter(t => OPENS.test(t)).slice(0, 8);
  const links = [...new Set(await page.locator('main a.btn').evaluateAll(l => l.map(a => a.getAttribute('href')).filter(h => h && /\/(new|nouveau|importer)\b/.test(h))))];
  for (const label of labels) { await fresh(path); await keep(await play(path, label).catch(failed(path, label))); }
  for (const href of links) { await fresh(href); await keep(await play(href, '').catch(failed(href, ''))); }
}

/** T359: what opens from a record, tab after tab. What ends the record (« Annuler », « Clôturer »…) is played last. */
const DOES = /^(Nouve|Ajouter|Modifier|Changer|Saisir|Libérer|Marquer|Il (est|conteste)|Recopier|Dire|Réceptionner|Recevoir|Envoyer|Valider|Établir|Émettre|Enregistrer|Écrire|Demander|Joindre|Relier|Fixer|Corriger|Déclarer|Arrêter|Reprendre|Payer|Facture|Dépôt|Retour |Imputer|Confirmer)/, ENDS = /^(Annuler|Clôturer|Solder|Archiver|Supprimer|Terminer|Abandonner|Retirer)/;
const rank = l => /situation de départ/.test(l) ? 0 : ENDS.test(l) ? 2 : 1; // the starting position goes away with the first work
if (!process.env.ONLY || process.env.ONLY.startsWith('records')) {
  const client = sql(`insert into party (org_id, type, name) values ('${co.org}', 'OTHER', 'Client Un') returning id`).split('\n')[0];
  // The robot may have made the market of this site itself, with « Nouveau marché »: a site has one.
  const made = sql(`select id from mkt_market where org_id = '${co.org}' and project_id = '${co.siteA}' and archived_at is null`).split('\n')[0];
  const market = made || must(await boss.post('/api/markets', { projectId: co.siteA, partyId: client, reference: 'M-1', signedOn: today(-60), vatRate: 19, retentionRate: 10, retentionBase: 'TTC', rsRate: 1.5, vatWithholdingRate: 25, advanceAmount: 0, advanceRecoveryRate: 0 }), 'marché').id;
  const draft = must(await boss.post('/api/purchase-orders', { projectId: co.siteA, supplierPartyId: co.supplier, orderedAt: today(), expectedAt: today(5), lines: [{ itemId: co.valve, qtyOrdered: 2, uom: 'U', unitPrice: 300 }] }), 'brouillon').id;
  for (const path of [`/sous-traitants/${co.contracts.st1}`, `/marches/${market}`, `/stock/commandes/${order.id}`, `/stock/commandes/${draft}`].filter(p => p.startsWith((process.env.ONLY ?? '').replace('records', '')))) {
    await fresh(path);
    const tabs = [...new Set(await page.locator(TABS).evaluateAll(l => l.map(e => e.innerText.trim().split('\n')[0])))], name = path.replace(/[0-9a-f-]{36}/, '…');
    const forms = [];
    for (const tab of tabs.length ? tabs : ['']) {
      await fresh(path);
      if (tab) { await page.locator(TABS).filter({ hasText: tab }).first().click(); await page.waitForTimeout(600); }
      for (const label of await buttons()) if ((DOES.test(label) || ENDS.test(label)) && !forms.some(f => f.label === label)) forms.push({ tab, label });
    }
    for (const f of forms.sort((a, b) => rank(a.label) - rank(b.label))) {
      await fresh(path);
      const r = await play(path, f.label, f.tab).catch(failed(path, f.label));
      await keep({ ...r, page: name + (f.tab ? ` [${f.tab}]` : '') });
    }
  }
}

/** T359: each import, with a good file (it must be saved) and with a file that is not a table (the screen must say so in words). */
if (!process.env.ONLY || process.env.ONLY === 'imports') {
  const IMPORTS = [
    { path: '/tresorerie/parties/importer', rows: [['Nom', 'Type'], ['Fournisseur Robot', 'fournisseur']] },
    { path: '/stock/articles/importer', rows: [['Désignation', 'Unité'], ['Bride pleine DN 350', 'U']] },
    { path: `/projects/${co.siteB}`, tab: 'Bordereau', rows: [['N° prix', 'Désignation', 'Unité', 'Quantité', 'Prix unitaire'], ['1.1', 'Fouille en tranchée', 'M3', '20', '15'], ['1.2', 'Lit de sable', 'M3', '10', '30']] },
    { path: `/tresorerie/caisses/${co.bank}`, open: /^Importer/, rows: [['Date', 'Libellé', 'Débit', 'Crédit', 'Solde'], [today(-2).split('-').reverse().join('/'), 'VIR RECU CLIENT A', '', '1000', '51000'], [today(-1).split('-').reverse().join('/'), 'FRAIS', '10', '', '50990']] },
    { path: '/controle/import', rows: [['Date', 'Désignation', 'Crédit', 'Débit'], ['01/12/2026', 'Essai', '10', '']], asks: true },
  ];
  for (const i of IMPORTS) for (const good of [true, false]) {
    const file = xlsx(good ? 'liste.xlsx' : 'abime.xlsx', good ? sheetOf(i.rows) : Buffer.from('ceci n\'est pas un tableau'));
    await fresh(i.path);
    const r = await load(i, file).catch(failed(i.path, ''));
    if (r.state === 'ASKED' && good && !i.asks) r.state = 'FAULT';
    if (r.state === 'SAVED' && !good) { r.state = 'FAULT'; r.why = 'un fichier abîmé est accepté'; }
    await keep({ ...r, page: i.path.replace(/[0-9a-f-]{36}/, '…'), form: good ? 'import' : 'import d\'un fichier abîmé' });
  }
}
async function load(i, file) {
  writes = []; crashed = [];
  if (i.tab) { await page.locator(TABS).or(page.getByRole('link', { name: i.tab })).or(page.getByRole('button', { name: i.tab })).filter({ hasText: i.tab }).first().click(); await page.waitForTimeout(800); }
  if (i.open) { await page.locator('main').getByRole('button', { name: i.open }).first().click(); await page.waitForTimeout(500); }
  await page.locator('input[type=file][accept*=xls]').last().setInputFiles([file]);
  for (let step = 0; step < 6; step++) {
    await page.waitForTimeout(900);
    await page.waitForLoadState('networkidle').catch(() => 0);
    const words = await said(), bad = writes.find(w => w.status >= 400), good = writes.find(w => w.status < 400 && !/preview/.test(w.what));
    if (crashed.length) return { state: 'FAULT', why: crashed.join(' | ').slice(0, 260) };
    if (bad) return words.length ? { state: 'ASKED', why: words.join(' | ').slice(0, 260) } : { state: 'FAULT', why: `refus que personne ne voit : ${bad.what} ${bad.status} ${bad.says}` };
    if (good) return { state: 'SAVED', why: good.what };
    const s = await scope(), mains = s.locator('.btn.main:visible'), go = await mains.count() ? mains.last() : s.getByRole('button', { name: SAVES }).last();
    if (!words.length && (!await go.count() || await go.isDisabled()) && step < 5) continue; // still reading the file
    if (!await go.count() || await go.isDisabled()) return words.length ? { state: 'ASKED', why: words.join(' | ').slice(0, 260) } : { state: 'FAULT', why: 'rien à presser et rien n\'est dit' };
    await go.click().catch(() => 0);
  }
  return { state: 'FAULT', why: 'six pages et rien de gardé' };
}
writeFileSync(join(OUT, 'forms.json'), JSON.stringify(all, null, 1));
const count = s => all.filter(r => r.state === s).length;
console.log(`\n${all.length} formulaires : ${count('SAVED')} enregistrés, ${count('ASKED')} qui disent ce qui manque, ${count('NO FORM')} boutons sans formulaire, ${count('FAULT')} fautes, ${count('GONE')} partis, ${count('ROBOT')} non joués.`);
await done();
process.exit(count('FAULT') ? 1 : 0);
