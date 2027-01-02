/**
 * T454 (ROAD-16 step 14): an empty company, alone in front of HYDRA, until its first payment left the bank. PEOPLE=3 (the small one) or 30.
 * Everything is done on the pages, by clicks: pages, clicks and typed words are counted. Nothing is written by the API. It takes the pictures.
 * The time is an estimate with one fixed rule, written here so that two versions can be compared: 20 s to read a new page, 4 s for a click, 3 s for a typed word.
 */
import { randomUUID } from 'node:crypto';
import { Person, SECRET, Table, done, sql } from './lib.mjs';

const N = Number(process.env.PEOPLE ?? 3), t = new Table(`454-the-first-day-${N}`), tag = randomUUID().slice(0, 8);
const org = sql(`insert into organization (name) values ('SOC-V Travaux') returning id`).split('\n')[0];
sql(`insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password) select '${randomUUID()}', '${org}', 'g.${tag}@essai.test', crypt('${SECRET}', gen_salt('bf', 10)), 'Gérant Un', true, true, false`);
const g = await Person.signIn({ email: `g.${tag}@essai.test`, name: 'Gérant Un' }, { width: 1440, height: 900 }); let page = g.page;

// ── The counter
const all = { pages: 0, clicks: 0, words: 0 }; let part = { ...all }, last = '';
const settle = async () => { await page.waitForLoadState("networkidle"); await page.waitForTimeout(250); const at = new URL(page.url()).pathname; if (at !== last) { last = at; part.pages++; } };
const click = async what => { const l = typeof what === 'string' || what instanceof RegExp ? page.getByRole('button', { name: what, exact: typeof what === 'string' }).or(page.getByRole('link', { name: what, exact: typeof what === 'string' })).filter({ visible: true }).first() : what.filter({ visible: true }).first();
  await l.click({ timeout: 8000 }); part.clicks++; await settle(); };
const type = async (box, words) => { await page.locator(box).filter({ visible: true }).first().fill(words); part.words += words.trim().split(/\s+/).length; await page.waitForTimeout(250); };
const minutes = c => Math.round((c.pages * 20 + c.clicks * 4 + c.words * 3) / 6) / 10;
const end = async (name, must = []) => { await page.waitForTimeout(300); const words = (await g.text()).replace(/\s+/g, ' '), miss = must.filter(m => !words.includes(m)); t.add('first day', `${N} people`, name, `${part.pages} pages, ${part.clicks} clicks, ${part.words} words, ${minutes(part)} min${miss.length ? ' ||| not read: ' + miss.join(' ; ') + ' ||| ' + words.slice(200, 900) : ''}`, !miss.length);
  await g.shot(`454-${N}-${String(++shots).padStart(2, '0')}`, [1440, 390]); for (const k of Object.keys(all)) all[k] += part[k]; part = { pages: 0, clicks: 0, words: 0 }; }; let shots = 0;
const B = 'a[href="/mise-en-route"]', photo = { name: 'facture.png', mimeType: 'image/png', buffer: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64') };

// ── 1. « Mise en route »: the card, the size, the people and the account, on one page
await settle(); await click(/Mise en route/);
for (const [box, words] of [['raisonSociale', 'SOC-V Travaux'], ['matriculeFiscal', '1234567/A/B/M/000'], ['adresse', '12 rue des Essais'], ['ville', 'Ville Un'], ['telephone', '71000000'], ['rib', '08006000111122223392']]) await type('#cs-' + box, words);
await click('Enregistrer la fiche'); await end('the card of the company', ['Fiche enregistrée']);

await click(page.getByText(N > 5 ? 'Moyenne' : 'Petite', { exact: true })); await click(/Mettre en place/); await click('Ajouter les personnes');
const mail = i => `p${i}.${tag}@essai.test`, row = i => page.locator('app-people-add .row').nth(i);
const roles = await page.locator('app-people-add select').evaluateAll(all => all.map(s => s.selectedOptions[0].textContent.trim()));
if (N <= 5) for (let i = 0; i < roles.length; i++) { await type(`#pa-name-${i}`, `Personne ${i + 2}`); await row(i).locator('input[type=email]').fill(mail(i + 2)); part.words++; }
else {          // a list that exists in Excel: copied and pasted, two gestures
  const list = Array.from({ length: N - 1 }, (_, i) => [`Personne ${i + 2}`, mail(i + 2), roles[i] ?? 'Chef de chantier'].join('\t')).join('\n');
  await page.locator('#pa-name-0').evaluate((e, text) => { const d = new DataTransfer(); d.setData('text', text); e.dispatchEvent(new ClipboardEvent('paste', { clipboardData: d, bubbles: true, cancelable: true })); }, list); part.clicks += 2;
}
await g.shot(`454-${N}-team`, [1440, 390]);
await click(/^Ajouter \d+ personnes/); await page.getByText(`${N - 1} personnes ajoutées`).waitFor({ timeout: 40_000 });
const code = [mail(2 + roles.indexOf('Finance')), (await page.locator('app-people-add tr').filter({ hasText: mail(2 + roles.indexOf('Finance')) }).locator('code').innerText()).trim()];
await g.shot(`454-${N}-codes`, [1440, 390]); await click('Mots de passe transmis'); await end(`the size and ${N - 1} people`, ['rôles tenus']);

await click(/Ajouter le compte bancaire/); await type('#bpd-bank', 'Banque X'); await type('#bpd-name', 'Compte principal'); await type('#bpd-balance', '20000'); await g.shot(`454-${N}-account`, [1440, 390]);
await click(page.getByRole('button', { name: 'Ajouter', exact: true })); await end('the bank account and its balance', ['Compte avec son solde']);

// ── 2. The chantier: its name is enough
await click(/Créer le premier chantier/); await type('#sf-name', 'Chantier Un'); await click('Créer maintenant'); await page.waitForURL(/projects\/./); await end('the first chantier', ['Chantier Un']);

// ── 3. The payment: the supplier is created on the way, the only account is chosen
await click(page.locator('header button, header a').filter({ hasText: 'Opération' })); await type('#op-who', 'Fournisseur Alpha'); await click(page.getByRole('option', { name: /Nouveau tiers/ })); await click(page.locator('app-party-create').getByRole('button', { name: 'Créer', exact: true }));
await type('#op-amount', '350'); await click(page.locator('#op-site')); await click(page.getByRole('option', { name: /Chantier Un/ })); await type('#op-label', 'Ciment'); await type('#op-why', 'Facture à recevoir');
await page.locator('#op-file').setInputFiles(photo); part.clicks += 2; await page.waitForTimeout(900); await click(/Envoyer 350/); await end('the supplier and the payment, sent', ['attend sa validation']);

// ── 4. The second person signs in for the first time and pays
const secret = `Essai ${randomUUID()}`, own = await page.context().browser().newContext({ viewport: { width: 1440, height: 900 }, locale: 'fr-FR', timezoneId: 'Africa/Tunis', baseURL: new URL(page.url()).origin });
page = g.page = await own.newPage(); await page.goto('/login'); await settle(); await type('#email', code[0]); await type('#password', code[1]); await click('Se connecter'); await page.waitForURL(/premiere/); await settle();
const pw = page.locator('input[type=password]'); await pw.nth(0).fill(code[1]); await pw.nth(1).fill(secret); await pw.nth(2).fill(secret); part.words += 3; await click('Enregistrer'); await page.waitForURL(u => !u.pathname.includes('premiere')); await settle();
await click(page.getByText('1 à faire')); await click('Exécuter'); await page.waitForTimeout(700); await end('finance signs in for the first time and pays');

const paid = sql(`select string_agg(status || ' ' || amount, ', ') from cash_movement where org_id = '${org}' and movement_type = 'OUT'`), left = sql(`select sum(signed_amount) from cash_pot_leg l join cash_pot p on p.id = l.pot_id where p.org_id = '${org}' and p.type = 'BANK'`);
t.add('money', 'finance', 'the payment left the bank: 350,000 by hand', paid, paid === 'POSTED 350.000'); t.add('money', 'finance', 'the bank: 20 000,000 - 350,000 = 19 650,000 by hand', left, left === '19650.000');
const limit = N > 5 ? 60 : 30;
t.add('first day', `${N} people`, 'all of it', `${all.pages} pages, ${all.clicks} clicks, ${all.words} words, ${minutes(all)} min`, minutes(all) < limit);
await done(); process.exitCode = t.end(g) ? 1 : 0;
