/**
 * T340: a robot opens every form of the menu, fills it as a person who reads the labels would, and saves it.
 * Run as docs/core/SCREEN-TESTS.md says; ONLY=/users,/tickets plays these pages. It writes OUT/forms.json and prints one line per form:
 *   SAVED   the server wrote it
 *   ASKED   not saved, and the screen says in words what is missing or refused
 *   FAULT   an error of the browser or of the server (500), a refusal that nobody sees, or a button that does nothing and says nothing
 * It ends with 1 when there is a FAULT.
 */
import { readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { Person, company, done, must, OUT, sql, today, id } from './lib.mjs';

const APP = new URL('../../src/app/features', import.meta.url).pathname;
const manifests = dir => readdirSync(dir).flatMap(f => statSync(join(dir, f)).isDirectory() ? manifests(join(dir, f)) : f.endsWith('.manifest.ts') ? [join(dir, f)] : []);
const PAGES = [...new Set(manifests(APP).flatMap(f => [...readFileSync(f, 'utf8').matchAll(/\bpath: '(\/[^':]*)'/g)].map(m => m[1])))]
  .filter(p => !process.env.ONLY || process.env.ONLY.split(',').includes(p)).sort();
/** What opens a form. The buttons that only act (« Valider », « Exporter »…) are not forms. */
const OPENS = /^(Nouve|Ajouter|Créer|Signaler|Noter|Modifier|J'ai besoin|Demander|Demandes d'argent|Envoyer|Importer|Compter|Mesurer|Tâche|Fiche|Saisir|Écrire|Donner|Inviter|Changer|Métiers|Règles|Réglages|Les limites|Dire)/;
const SAVES = /^(Enregistrer|Créer|Ajouter|Envoyer|Signaler|Suivant|Continuer|Valider|Réceptionner|Oui|Vérifier|Compter|Donner|Demander|Transférer|Ajuster|Sortir|Confier|Payer|Inviter|Recevoir|Terminer)/;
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

/** What a person reads now, about what goes wrong. */
const said = async () => (await page.locator('[role=alert]:visible, .p-toast-message:visible, hydra-button small:visible, [aria-invalid=true]:visible, small.err:visible, .err:visible, .error:visible').evaluateAll(l => l.map(e => (e.innerText || e.getAttribute('aria-label') || 'case en rouge').trim().replace(/\s+/g, ' ')))).filter(t => t && !/Stockage temporaire/.test(t));

async function play(path, label) {
  writes = []; crashed = [];
  const out = { page: path, form: label, state: '', why: '' }, end = (state, why = '') => Object.assign(out, { state, why });
  if (label) { await page.getByRole('button', { name: label, exact: true }).first().click(); await page.waitForTimeout(600); }
  await page.waitForLoadState('networkidle').catch(() => 0);
  const opened = page.url(), s0 = await scope();
  if (!await s0.locator('input:visible, textarea:visible, select:visible, p-select:visible, input[type=file], .types button:visible').count()) return end(crashed.length ? 'FAULT' : 'NO FORM', crashed[0]);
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

const all = [];
const fresh = async path => { await page.goto('about:blank'); await page.goto(path); await page.waitForLoadState('networkidle').catch(() => 0); await page.waitForTimeout(500); };
for (const path of PAGES) {
  await fresh(path);
  const labels = [...new Set((await page.locator('main').getByRole('button').evaluateAll(l => l.filter(b => b.offsetParent && !b.disabled).map(b => b.innerText.trim().replace(/\s+/g, ' ')))).filter(t => OPENS.test(t)))].slice(0, 8);
  const links = [...new Set(await page.locator('main a.btn').evaluateAll(l => l.map(a => a.getAttribute('href')).filter(h => h && /\/(new|nouveau|importer)\b/.test(h))))];
  for (const label of labels) {
    await fresh(path);
    const r = await play(path, label).catch(e => ({ page: path, form: label, state: 'ROBOT', why: e.message.split('\n')[0] }));
    all.push(r); console.log(r.state.padEnd(8), r.page, '«', r.form, '»', r.why ?? '');
    if (r.state !== 'SAVED') await page.screenshot({ path: join(OUT, `form-${all.length}.png`) });
  }
  for (const href of links) {
    await fresh(href);
    const r = await play(href, '').catch(e => ({ page: href, form: '', state: 'ROBOT', why: e.message.split('\n')[0] }));
    all.push(r); console.log(r.state.padEnd(8), r.page, r.why ?? '');
    if (r.state !== 'SAVED') await page.screenshot({ path: join(OUT, `form-${all.length}.png`) });
  }
}
writeFileSync(join(OUT, 'forms.json'), JSON.stringify(all, null, 1));
const count = s => all.filter(r => r.state === s).length;
console.log(`\n${PAGES.length} pages, ${all.length} formulaires : ${count('SAVED')} enregistrés, ${count('ASKED')} qui disent ce qui manque, ${count('NO FORM')} boutons sans formulaire, ${count('FAULT')} fautes, ${count('ROBOT')} non joués.`);
await done();
process.exit(count('FAULT') ? 1 : 0);
