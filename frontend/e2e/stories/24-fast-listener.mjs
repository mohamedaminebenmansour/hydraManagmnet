/** T185, road step 24: ten voices in ten minutes. `node e2e/stories/24-fast-listener.mjs`; RESTART: a command that stops the server and starts it again. */
import { execSync } from 'node:child_process';
import { Person, Table, company, done, id, must, sql, voice } from './lib.mjs';

const t = new Table('24-dix-voix');
const co = company(), other = company('SOC-Z Concurrent');
const P = {};
for (const k of ['gerant', 'bureau', 'bureau2', 'chefEquipe', 'chefChantier', 'chefProjet', 'autreChantier']) P[k] = await Person.signIn(co.people[k]);
const { gerant, bureau, bureau2, chefEquipe, chefChantier, chefProjet, autreChantier } = P;
const stranger = await Person.signIn(other.people.gerant);
const count = q => Number(sql(`select count(*) from ${q}`));
const wa = v => ({ name: v.name, mimeType: v.mimeType, buffer: v.buffer });
const pickIn = async (page, input, text) => { await page.locator('#' + input).click(); await page.locator('#' + input).fill(text); await page.locator(`#${input}-list [role=option]`, { hasText: text }).first().click(); };
let tone = 300;
/** A voice that came on WhatsApp, added by the office. The word stands for what is heard: HYDRA itself does not listen. */
const add = async (who, note, more = {}) => {
  const m = id();
  must(await bureau.form('/api/voices', 'message', { id: m, projectId: co.siteA, source: 'WHATSAPP', saidHow: 'PERSON', saidAt: new Date().toISOString(), note, ...who, ...more }, 'files', [wa(voice(1, tone += 11))]), 'voice');
  return m;
};
const chef = { partyId: co.st1, senderName: 'Le chef' }, st2 = { partyId: co.st2 }, driver = { senderName: 'Le chauffeur' };
const state = async m => (await bureau.get(`/api/voices/${m}`)).json;
const page = bureau.page;
// WhatsApp is never opened: the address that would be opened is written down.
await bureau.context.addInitScript(() => { window.open = url => { window.asked = String(url); return null; }; });
const opened = () => page.evaluate(() => window.asked);
const heading = async () => (await page.locator('dialog[open] h2').first().innerText()).trim();
const waitNote = note => page.locator('dialog[open] .words', { hasText: note }).first().waitFor({ timeout: 15_000 });

// ── Before: this person asked something two days ago ──────────────────────────────────────
const old = await add(chef, 'Il me faut 6 tubes');
must(await bureau.post(`/api/voices/${old}/needs?finish=true`, { id: id(), projectId: co.siteA, kind: 'MATERIAL', itemId: co.tube, quantity: 6, partyId: co.st1 }), 'old');

// ── The ten ───────────────────────────────────────────────────────────────────────────────
const ten = [
  await add(chef, 'Et mes 6 tubes ?'), await add(chef, 'Il manque 4 tubes'), await add(st2, 'Deux manoeuvres pour demain'), await add(driver, 'La pelle ne démarre plus'), await add(st2, 'On coule à quelle heure ?'),
  await add(chef, '3 tubes, et la route est coupée'), await add(driver, 'Une cabane, et le grillage est tombé'), await add(st2, 'Une bâche'), await add(driver, 'Bzzz... le truc... bzzz'), await add(st2, 'Rappelle-moi pour mon crédit'),
];
await bureau.go('/a-ecouter');
await bureau.shot('24-01-dix-messages');
const began = Date.now();
await page.getByText('Le chef (ST-1').first().click();
await waitNote('Et mes 6 tubes ?');
await bureau.see('Peut-être déjà demandé');
await bureau.shot('24-02-peut-etre-deja-demande');
// 1. the same request
await bureau.press("C'est la même");
await waitNote('Il manque 4 tubes');
t.add('good', 'Bureau', '1. « et mes 6 tubes ? »: presses « C\'est la même »', `${count(`site_request where org_id = '${co.org}'`)} request; the next message is open`, count(`site_request where org_id = '${co.org}'`) === 1 && (await state(ten[0])).links.length === 1);
// 2. by the keyboard: space, 1, what he asked before, the quantity
await page.waitForTimeout(400);
await page.keyboard.press('Space');
await page.waitForTimeout(400);
t.add('good', 'Bureau', 'the next sound does not play alone; the space bar plays it', (await state(ten[1])).row.where, (await state(ten[1])).row.where.startsWith('Écouté'));
await page.keyboard.press('Digit1');
await page.locator('.before button').first().waitFor();
await bureau.shot('24-03-ce-qu-il-a-deja-demande');
await page.locator('.before button').first().click();
t.add('good', 'Bureau', 'presses what he asked before', `thing « ${await page.locator('#need-what').inputValue()} », quantity « ${await page.locator('#need-count').inputValue()} »: it is typed again`, await page.locator('#need-count').inputValue() === '');
await page.locator('#need-count').fill('4');
await page.waitForTimeout(600);
t.add('good', 'HYDRA', 'the same thing was asked before', (await page.locator('app-need-ask .said').innerText()).split('\n')[0], /Déjà demandé par/.test(await page.locator('app-need-ask .said').innerText()));
await page.getByRole('button', { name: 'Créer la demande' }).last().click();
await waitNote('Deux manoeuvres');
// 3. people
await page.keyboard.press('Space'); await page.waitForTimeout(300); await page.keyboard.press('Digit1');
await page.locator('.kinds button', { hasText: 'Personnes' }).last().click();
await page.locator('#need-what').fill('Manoeuvre');
if (await page.locator('#need-what-list [role=option]').count()) await page.locator('#need-what-list [role=option]').first().click();
await page.locator('#need-count').fill('2');
await page.getByRole('button', { name: 'Créer la demande' }).last().click();
await waitNote('La pelle');
// 4. a problem
await page.keyboard.press('Space'); await page.waitForTimeout(300); await page.keyboard.press('Digit2');
await page.locator('.chips button', { hasText: /engin/i }).first().click();
await bureau.press('Créer le problème');
await waitNote('On coule');
// 5. an answer on WhatsApp
await page.keyboard.press('Space'); await page.waitForTimeout(300); await page.keyboard.press('Digit3');
await page.locator('#voice-say').fill('Demain à 7 h, le béton arrive à 8 h');
await page.locator('#voice-phone').fill('2012');
t.add('mistake', 'Bureau', 'types half of the number', (await page.locator('app-voice-say .bad').innerText()).trim(), await page.getByRole('button', { name: 'Répondre sur WhatsApp' }).isDisabled());
await page.locator('#voice-phone').fill('20 999 111');
await bureau.shot('24-04-repondre-sur-whatsapp');
await bureau.press('Répondre sur WhatsApp');
t.add('good', 'Bureau', '5. answers on WhatsApp', decodeURIComponent((await opened()) ?? 'nothing opened'), ((await opened()) ?? '').startsWith('https://wa.me/21620999111?text='));
await waitNote('3 tubes');
// 6. and 7. two things in one voice
for (const [note, next, first] of [['3 tubes', 'Une cabane', async () => { await page.locator('.before button').first().click(); await page.locator('#need-count').fill('3'); }], ['Une cabane', 'Une bâche', async () => { await page.locator('.kinds button', { hasText: 'Autre' }).last().click(); await page.locator('#need-what').fill('Une cabane'); }]]) {
  await waitNote(note);
  await page.keyboard.press('Space'); await page.waitForTimeout(300);
  await page.getByLabel('Ce message parle de plusieurs choses').check();
  await page.keyboard.press('Digit1');
  await page.locator('dialog[open]', { hasText: 'Créer la demande' }).last().waitFor();
  await page.waitForTimeout(400);
  await first();
  await page.getByRole('button', { name: 'Créer la demande' }).last().click();
  await bureau.see('Autre chose dans ce message ?');
  await page.waitForTimeout(400);
  await page.keyboard.press('Digit2');
  await page.locator('.chips button').last().click();
  await bureau.press('Créer le problème');
  await page.getByRole('button', { name: "C'est tout" }).waitFor();
  await bureau.press("C'est tout");
  await waitNote(next);
}
const two = [await state(ten[5]), await state(ten[6])];
t.add('good', 'Bureau', '6. and 7. one voice, two things: a request and a problem', two.map(d => d.row.became).join(' | '), two.every(d => d.links.length === 2 && d.row.state === 'DONE'));
// 8. simple
await page.keyboard.press('Space'); await page.waitForTimeout(300); await page.keyboard.press('Digit1');
await page.locator('.kinds button', { hasText: 'Autre' }).last().click();
await page.locator('#need-what').fill('Une bâche');
await page.getByRole('button', { name: 'Créer la demande' }).last().click();
await waitNote('Bzzz');
// 9. not clear: a question on WhatsApp, without a number
await page.keyboard.press('Space'); await page.waitForTimeout(300);
await bureau.press("Je n'ai pas compris");
await page.locator('#voice-say').fill('Je n\'ai pas compris, tu parles de quoi ?');
await bureau.press('Poser la question sur WhatsApp');
t.add('good', 'Bureau', '9. cannot understand: asks on WhatsApp, without a number', ((await opened()) ?? 'nothing opened').slice(0, 40), ((await opened()) ?? '').startsWith('https://wa.me/?text='));
await waitNote('Rappelle-moi');
// 10. private: nothing is made of it
await page.keyboard.press('Space'); await page.waitForTimeout(300);
await bureau.press('Fermer sans suite');
await page.locator('#voice-close').fill('Message personnel, je le rappelle');
await page.locator('dialog[open]').getByRole('button', { name: /Fermer|Confirmer/ }).last().click();
await bureau.see('Plus rien à écouter.');
const seconds = Math.round((Date.now() - began) / 1000);
await bureau.shot('24-05-plus-rien-a-ecouter');
const states = []; for (const m of ten) states.push((await state(m)).row.state);
t.add('good', 'Bureau', 'ten messages, without going back to the list', `${seconds} s for the machine, pictures included; ${states.join(' ')}`, states.join(' ') === 'DONE DONE DONE DONE ANSWERED DONE DONE DONE ASKED CLOSED');
t.add('good', 'HYDRA', 'counts what was made', `${count(`site_request where org_id = '${co.org}'`)} requests, ${count(`ticket where org_id = '${co.org}'`)} problems`, count(`site_request where org_id = '${co.org}'`) === 6 && count(`ticket where org_id = '${co.org}'`) === 3);

// ── « Confier à… » ────────────────────────────────────────────────────────────────────────
const g = await add(chef, 'Le regard 12 est plus profond que le plan'), after = await add(st2, 'Des gants');
await bureau.go('/a-ecouter?message=' + g);
await waitNote('Le regard 12');
await bureau.press('Confier à…');
await page.locator('#voice-give').selectOption(co.people.chefChantier.id);
await page.locator('#voice-word').fill('Tu étais là quand on l\'a creusé');
await bureau.shot('24-06-confier');
await bureau.press('Confier');
await waitNote('Des gants');
await chefChantier.go('/a-ecouter?message=' + g);
await chefChantier.see('Confié à vous');
await chefChantier.shot('24-07-confie-a-vous');
const todo = async p => (await p.get('/api/my-actions?type=VOICE&size=50')).json.items.filter(x => x.subjectId === g).length;
t.add('good', 'Chef de chantier', 'receives the message that the office gave him, with the word', (await chefChantier.page.locator('.gift').innerText()), await todo(chefChantier) === 1 && await todo(bureau) === 0);
sql(`update app_user set absent_until = current_date + 2 where id = '${co.people.chefChantier.id}'`);
t.add('mistake', 'Bureau', 'gave it to somebody who is away since this morning', `waits for the chef de chantier: ${await todo(chefChantier)}, for the office: ${await todo(bureau)}`, await todo(chefChantier) === 0 && await todo(bureau) === 1);
sql(`update app_user set absent_until = null where id = '${co.people.chefChantier.id}'`);

// ── Mistakes of people ────────────────────────────────────────────────────────────────────
const wrong = await add(st2, '10 coudes');
await bureau.go('/a-ecouter?message=' + wrong);
await waitNote('10 coudes');
await bureau.press('Corriger');
await pickIn(page, 'voice-by', 'Le chef');
await bureau.shot('24-08-corriger-qui-a-parle');
await bureau.press('Enregistrer');
await page.waitForTimeout(500);
t.add('mistake', 'Bureau', 'the wrong subcontractor was chosen: « Corriger »', await heading(), (await heading()).startsWith('Le chef (ST-1'));
let h = (await bureau.get(`/api/history/SITE_MESSAGE?id=${wrong}`)).text;
t.add('mistake', 'HYDRA', 'keeps who was written first', /ST-2/.test(h) ? 'the history shows ST-2, then Le chef' : h.slice(0, 200), /ST-2/.test(h));
// Two people at the same moment, and the next message of the other is passed over.
must(await bureau2.post(`/api/voices/${after}/take`), 'take');
await bureau.go('/a-ecouter');
await page.getByText('10 coudes').first().click();
await waitNote('10 coudes');
const foot = (await page.locator('dialog[open] .foot').count()) ? await page.locator('dialog[open] .foot').innerText() : 'no next message';
t.add('mistake', 'Bureau', 'a colleague has the next message in hand', foot.replace(/\n/g, ' '), !foot.includes('('));
// Double press on « Confier ».
const both = await Promise.all([1, 2].map(() => bureau.post(`/api/voices/${wrong}/give`, { personId: co.people.chefProjet.id, word: 'Pour toi' })));
t.add('mistake', 'Bureau', 'presses « Confier » twice', `${both.map(r => r.status).join(', ')}; written ${count(`event_log where entity_id = '${wrong}' and action = 'VOICE_GIVEN'`)} time`, both.every(r => r.status === 204) && count(`event_log where entity_id = '${wrong}' and action = 'VOICE_GIVEN'`) === 1);
const back = await bureau.post(`/api/voices/${wrong}/needs`, { id: id(), projectId: co.siteA, kind: 'OTHER', what: '10 coudes' });
t.add('mistake', 'Bureau', 'makes the request after giving the message away', `${back.status} ${back.says}`, back.status === 409);
const toLead = await chefProjet.post(`/api/voices/${wrong}/give`, { personId: co.people.chefEquipe.id });
t.add('mistake', 'Chef de projet', 'gives it to a person who may not listen', `${toLead.status} ${toLead.says}`, toLead.status === 400);

// ── Technical mistakes ────────────────────────────────────────────────────────────────────
const cut = await add(chef, '5 tubes pour lundi');
await bureau.go('/a-ecouter?message=' + cut);
await waitNote('5 tubes pour lundi');
await bureau.press('Créer une demande');
await page.locator('.before button').first().click();
await page.locator('#need-count').fill('5');
const before = count(`site_request where org_id = '${co.org}'`);
if (process.env.RESTART) {
  execSync(process.env.STOP ?? 'pkill -f "hydra-live[.]jar" || true');          // STOP: a command that stops this server only
  await page.getByRole('button', { name: 'Créer la demande' }).last().click();
  await bureau.see(/Pas envoyé/);
  await bureau.shot('24-09-serveur-arrete', [1280, 390], '.bad');
  const said = (await page.locator('app-need-ask .bad').innerText()).trim();
  execSync(process.env.RESTART, { stdio: 'ignore', timeout: 100_000 });
  t.add('technical', 'Bureau', 'the server stops while the request leaves', `« ${said} »; what is typed is still there: ${await page.locator('#need-count').inputValue()}`, await page.locator('#need-count').inputValue() === '5');
  await page.getByRole('button', { name: 'Créer la demande' }).last().click();
} else { await bureau.context.setOffline(true); await page.getByRole('button', { name: 'Créer la demande' }).last().click(); await bureau.see(/Pas envoyé/); await bureau.context.setOffline(false); await page.getByRole('button', { name: 'Créer la demande' }).last().click(); }
for (let i = 0; i < 20 && count(`site_request where org_id = '${co.org}'`) === before; i++) await page.waitForTimeout(500);   // a server that has just started answers slowly
await page.waitForTimeout(1500);
t.add('technical', 'Bureau', 'presses again when the server is back, still signed in', `${count(`site_request where org_id = '${co.org}'`) - before} request`, count(`site_request where org_id = '${co.org}'`) - before === 1);
bureau.errors = bureau.errors.filter(e => !/50[0-9] /.test(e));   // the server was stopped on purpose

// ── The number, and the wrong person ──────────────────────────────────────────────────────
const h2 = (await chefChantier.get(`/api/voices/${ten[4]}/help`)).json;
t.add('good', 'Chef de chantier', 'listens to the same person: the number is proposed', h2.phone, h2.phone === '21620999111');
const tries = { "chef d'équipe": await chefEquipe.get(`/api/voices/${ten[4]}/help`), 'another chantier': await autreChantier.get(`/api/voices/${ten[4]}/help`), 'another company': await stranger.get(`/api/voices/${ten[4]}/help`),
  'another company, gives it': await stranger.post(`/api/voices/${ten[4]}/give`, { personId: co.people.bureau.id }), 'another chantier, writes the number': await autreChantier.put(`/api/voices/${ten[4]}/phone`, { phone: '20111222' }) };
t.add('technical', 'Four wrong people', 'try the addresses of the number directly', Object.entries(tries).map(([k, r]) => `${k} ${r.status}`).join(', '), Object.values(tries).every(r => r.status === 403 || r.status === 404));
const everywhere = [await bureau.get('/api/voices?size=200'), await bureau.get('/api/voices/start'), await bureau.get(`/api/voices/${ten[4]}`), await bureau.get(`/api/history/SITE_MESSAGE?id=${ten[4]}`)].map(r => r.text).join('') + sql(`select string_agg(c::text, ' ') from change_log c where org_id = '${co.org}'`) + sql(`select string_agg(e::text, ' ') from event_log e where org_id = '${co.org}'`);
t.add('technical', 'HYDRA', 'the number is looked for in the list, the message, the history and the audit', /20999111/.test(everywhere) ? 'found' : 'nowhere', !/20999111/.test(everywhere));

await gerant.go('/a-ecouter');
await gerant.press('Qui écoute ?');
await gerant.see('Peut-être déjà demandé');
await gerant.shot('24-10-reglage');
t.end(...Object.values(P), stranger);
await done();
