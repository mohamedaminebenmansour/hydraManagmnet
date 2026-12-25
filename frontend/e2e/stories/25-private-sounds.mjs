/**
 * T186, road step 25: the sounds in files, « Message privé », how long. `node e2e/stories/25-private-sounds.mjs`
 * RESTART: a command that stops the server and starts it again; it reads LASTS (HYDRA_STORAGE_PERSISTENT). FILES: the folder of the server.
 * Start the server with a storage that does not last: the story begins before T186.
 */
import { execSync } from 'node:child_process';
import { existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { Person, Phone, Table, company, done, id, must, sql, today, voice } from './lib.mjs';

const t = new Table('25-sons-gardes'), FILES = process.env.FILES;
const co = company(), other = company('SOC-Z Concurrent');
const P = {};
for (const k of ['gerant', 'bureau', 'bureau2', 'chefEquipe', 'chefProjet', 'autreChantier']) P[k] = await Person.signIn(co.people[k]);
const { gerant, bureau, bureau2, chefEquipe, chefProjet, autreChantier } = P, stranger = await Person.signIn(other.people.gerant);
const wa = v => ({ name: v.name, mimeType: v.mimeType, buffer: v.buffer }), wait = ms => new Promise(ok => setTimeout(ok, ms));
const restart = lasts => execSync(process.env.RESTART, { stdio: 'ignore', timeout: 100_000, env: { ...process.env, LASTS: String(lasts) } });
let tone = 700;
const add = async (who = { partyId: co.st1, senderName: 'Le chef' }, v = voice(1, tone += 9)) => {
  const m = id(), r = await bureau.form('/api/voices', 'message', { id: m, projectId: co.siteA, source: 'WHATSAPP', saidHow: 'PERSON', saidAt: new Date().toISOString(), ...who }, 'files', [wa(v)]);
  return { m, v, r, part: sql(`select id from site_message_part where message_id = '${m}' and sha256 is not null`) };
};
const place = x => sql(`select case when erased_at is not null then 'deleted' when content is not null then 'database' else 'file' end from site_message_part where id = '${x.part}'`);
const path = x => `/api/voices/${x.m}/parts/${x.part}`, disk = x => join(FILES, sql(`select coalesce(storage_key, 'none') from site_message_part where id = '${x.part}'`));
const same = async (x, who = bureau) => { const r = await who.context.request.fetch(path(x)); return r.status() === 200 && Buffer.compare(await r.body(), x.v.buffer) === 0; };
const until = async (what, seconds) => { const from = Date.now(); while (Date.now() - from < seconds * 1000) { if (await what()) return Math.round((Date.now() - from) / 1000); await wait(1000); } return null; };
const answer = r => `${r.status} ${r.says}`;
const openIt = async (who, x) => { await who.go(`/a-ecouter?message=${x.m}`); await who.page.locator('dialog[open] .talk').first().waitFor({ timeout: 10_000 }); await who.quiet(); };

// ── Before T186: the sounds are in the database; the server says « Stockage temporaire » ──
const old = [await add(), await add(), await add()];
t.add('technical', 'HYDRA', 'has a storage that does not last', `3 voices kept in the: ${old.map(place).join(', ')}`, old.every(x => place(x) === 'database'));
restart(true);
execSync('sleep 28');
restart(true);                                                                       // stopped while it moves, or just before
const moved = await until(() => old.every(x => place(x) === 'file'), 130);
t.add('technical', 'HYDRA', 'moves the old sounds to files; the server is stopped in the middle and started again', `all in files ${moved} s after the start; the same bytes: ${(await Promise.all(old.map(x => same(x)))).join(', ')}`, moved !== null && (await Promise.all(old.map(x => same(x)))).every(Boolean));
let r = (await add({ senderName: 'Un autre' }, old[0].v)).r;
t.add('mistake', 'Bureau', 'adds a voice of before a second time, after the move', `known: ${r.json.already}, the same message: ${r.json.id === old[0].m}`, r.json.already && r.json.id === old[0].m);

// ── « Message privé » ──
const secret = await add(), kept = await add({ partyId: co.st2 });
const need = id();
must(await bureau.post(`/api/voices/${secret.m}/needs?finish=true`, { id: need, projectId: co.siteA, kind: 'MATERIAL', itemId: co.tube, quantity: 4, partyId: co.st1 }));
t.add('good', 'HYDRA', 'receives a new voice', `kept as a ${place(secret)}, ${existsSync(disk(secret)) ? 'on the disk' : 'NOT on the disk'}`, place(secret) === 'file' && existsSync(disk(secret)));
await openIt(bureau, secret);
await bureau.shot('25-01-sous-le-son');
await bureau.press('Message privé', bureau.page.locator('dialog[open]'));
await bureau.shot('25-02-pourquoi');
await bureau.press("C'est privé", bureau.page.locator('dialog[open]'));
await bureau.page.locator('app-voice-private .line').first().waitFor();
await bureau.quiet();
await bureau.shot('25-03-masque');
t.add('good', 'Bureau', 'hears family words: « Message privé », « C\'est privé »: two presses', (await bureau.page.locator('app-voice-private .line').first().innerText()).replace(/\n/g, ' '), await bureau.page.locator('dialog[open] audio').count() === 0);
r = [await bureau.get(path(secret)), await gerant.get(path(secret)), await chefProjet.get(path(secret))];
t.add('good', 'Bureau, gérante, chef de projet', 'try the address of the hidden sound', r.map(answer).join(' ; '), r.every(x => x.status === 404));
await bureau.go(`/besoins?demande=${need}`);
await bureau.page.locator('dialog[open]').first().waitFor();
await bureau.quiet();
r = await bureau.get(`/api/voices/of/${need}`);
t.add('good', 'Bureau', 'opens the request made from it: « Dit par… »', `« ${(await bureau.page.locator('app-voice-origin').first().innerText()).trim()} », ${await bureau.page.locator('dialog[open] audio').count()} sound to play`, r.json.length === 1 && r.json[0].sound === null && await bureau.page.locator('dialog[open] audio').count() === 0);
await bureau.shot('25-04-dit-par-sans-le-son');
r = await gerant.get(`/api/dossiers/NEED/${need}`);
t.add('good', 'Gérante', 'opens the dossier of this request', r.text.includes(secret.part) ? 'the sound is there' : 'the step is there, the sound is not', r.status === 200 && !r.text.includes(secret.part) && r.text.includes('Le chef'));
r = (await add({ senderName: 'Un autre' }, secret.v)).r;
t.add('mistake', 'Bureau', 'adds the hidden voice again', `known: ${r.json.already}; still hidden: ${(await bureau.get(path(secret))).status}`, r.json.already && (await bureau.get(path(secret))).status === 404);
r = await bureau.post(`${path(secret)}/show`);
t.add('mistake', 'Bureau', 'hid it by mistake and wants it back', answer(r), r.status === 409);
await openIt(gerant, secret);
await gerant.shot('25-05-la-gerante');
await gerant.press('Remettre');
await gerant.page.locator('dialog[open] audio').first().waitFor();
t.add('mistake', 'Gérante', 'puts it back', `heard again: ${await same(secret)}`, await same(secret));

// Two people, the same second; a press twice; no reason
r = await Promise.all([bureau, bureau2, bureau].map((p, i) => p.post(`${path(secret)}/hide`, { text: `Raison ${i + 1}` })));
t.add('mistake', 'Bureau and Bureau 2', 'hide the same sound at the same second, one presses twice', `${r.map(x => x.status).join(', ')}; ${sql(`select count(*) from event_log where entity_id = '${secret.m}' and action = 'VOICE_HIDDEN'`)} lines in the history for two acts`,
  r.every(x => x.status === 204) && sql(`select count(*) from event_log where entity_id = '${secret.m}' and action = 'VOICE_HIDDEN'`) === '2');
r = await bureau.post(`${path(kept)}/hide`, { text: '  ' });
t.add('mistake', 'Bureau', 'gives no reason', answer(r), r.status === 400);

// Deleted for ever: hidden first
r = [await gerant.post(`${path(kept)}/erase`), await bureau.post(`${path(secret)}/erase`)];
t.add('mistake', 'Gérante; bureau', 'deletes a sound that is not hidden; deletes without being the gérante', r.map(answer).join(' ; '), r.every(x => x.status === 409));
await openIt(gerant, secret);
await gerant.press('Supprimer pour toujours');
await gerant.page.locator('dialog[open]').last().waitFor();
await gerant.shot('25-06-supprimer');
await gerant.press('Annuler', gerant.page.locator('dialog[open]').last());
t.add('mistake', 'Gérante', 'presses « Supprimer pour toujours », then « Annuler »', `the sound is ${place(secret)}`, place(secret) === 'file');
await gerant.press('Supprimer pour toujours');
await gerant.press('Supprimer', gerant.page.locator('dialog[open]').last());
await gerant.page.getByText('Son supprimé').first().waitFor();
await gerant.quiet();
await gerant.press('Qui a écouté ?');
await gerant.page.getByRole('heading', { name: 'Qui a écouté' }).waitFor();
const file = disk(secret), now = place(secret);
await gerant.shot('25-07-supprime', [1280, 390], 'app-voice-heard');
sql(`alter table site_message_part disable trigger sound_guard; update site_message_part set erased_at = now() - interval '3 hours' where id = '${secret.part}'; alter table site_message_part enable trigger sound_guard`);
const gone = await until(() => !existsSync(file), 90);
t.add('good', 'Gérante', 'deletes it for ever', `${now} at once; two hours later (moved by hand) its file leaves the disk in ${gone} s; the line and the request stay`, now === 'deleted' && gone !== null && (await gerant.get(`/api/voices/${secret.m}`)).json.links.length === 1);
r = await gerant.post(`${path(secret)}/show`);
t.add('mistake', 'Gérante', 'wants a deleted sound back', answer(r), r.status === 409);
const people = (await gerant.get(`/api/voices/${secret.m}/heard`)).json.map(x => x.name);
t.add('good', 'Gérante', 'presses « Qui a écouté ? »', `${people.join(', ')}: one line each, although some heard it several times`, new Set(people).size === people.length && people.length > 0);

// The question of the office on the phone
const phone = await Phone.signIn(co.people.chefEquipe), said = phone.say(co.siteA, [], { note: 'Il manque des coudes' });
must(await phone.send(said));
must(await bureau.form(`/api/voices/${said.id}/ask`, 'words', { text: null }, 'files', [wa(voice(1, 1300))]));
const ask = sql(`select id from site_message_part where message_id = '${said.id}' and way = 'ASK'`), before = (await phone.call('GET', `/api/mobile/answers/${ask}/voice`)).status;
must(await bureau.post(`/api/voices/${said.id}/parts/${ask}/hide`, { text: 'Envoyé par erreur' }));
r = await phone.call('GET', `/api/mobile/answers/${ask}/voice`);
t.add('mistake', 'Bureau', 'sent the wrong question by voice, and hides it', `the phone app: ${before} before, ${r.status} after; the question still waits: « ${(await bureau.get(`/api/voices/${said.id}`)).json.row.where} »`, before === 200 && r.status === 404);

// The wrong persons
r = [await stranger.post(`${path(kept)}/hide`, { text: 'Curieux' }), await chefEquipe.post(`${path(kept)}/hide`, { text: 'Curieux' }), await autreChantier.get(path(kept)), await bureau.get(`/api/voices/${kept.m}/heard`), await chefProjet.put('/api/voices/keep', { months: 1 })];
t.add('technical', 'Another company; a chef d\'équipe; the chef of another chantier; the office; the chef de projet', 'hide a sound; hide; hear; read who heard; choose a delay', r.map(x => x.status).join(', '), r.map(x => x.status).join() === '404,403,404,409,409');

// ── How long ──
const months = (x, n) => sql(`update site_message set ended_at = now() - interval '${n} months' where id = '${x.m}'`);
const finished = async (x, n) => { must(await bureau.post(`/api/voices/${x.m}/close`, { text: 'Déjà réglé' })); months(x, n); };
const oldDone = await add(), young = await add(), oldOpen = await add({ partyId: co.st2 }), contested = await add({ partyId: co.st2 });
await finished(oldDone, 14); await finished(young, 2);
must(await bureau.post(`/api/voices/${oldOpen.m}/needs?finish=true`, { id: id(), projectId: co.siteA, kind: 'OTHER', what: '2 vannes' })); months(oldOpen, 14);
await finished(contested, 14);
sql(`insert into sub_dispute (id, org_id, contract_id, kind, line_text, reason, created_by) values ('${id()}', '${co.org}', '${co.contracts.st2}', 'OTHER', 'Retenue', 'Pas d''accord', '${co.people.bureau.id}')`);
await gerant.go('/a-ecouter');
await gerant.press('Qui écoute ?');
await gerant.page.locator('#erase-months').waitFor();
await gerant.shot('25-08-jamais', [1280, 390], '#erase-months');
await gerant.page.locator('#erase-months').fill('1');
await gerant.page.getByText(/commencera sept jours/).waitFor();
const one = (await gerant.page.locator('app-voice-keep .hint').first().innerText()).trim();
await gerant.press('Enregistrer');
await gerant.see('Enregistré');
const at1 = sql(`select erase_months || ' from ' || erase_from from voice_setting where org_id = '${co.org}' and project_id is null`);
execSync('sleep 62');
t.add('mistake', 'Gérante', 'types 1 month for 12 and saves', `before saving: « ${one.slice(0, 70)}… »; saved ${at1}; a minute later nothing is deleted: ${[oldDone, young].map(place).join(', ')}`, at1 === `1 from ${today(7)}` && place(young) === 'file' && place(oldDone) === 'file');
await gerant.press('Qui écoute ?');
await gerant.page.locator('#erase-months').fill('12');
await gerant.page.getByText(/commencera sept jours/).waitFor();
await gerant.shot('25-09-douze-mois', [1280, 390], '#erase-months');
await gerant.press('Enregistrer');
await wait(800);
r = [await gerant.put('/api/voices/keep', { months: 0 }), await gerant.put('/api/voices/keep', { months: 500 })];
t.add('mistake', 'Gérante', 'corrects it to 12; tries 0 and 500', `kept: ${(await gerant.get('/api/voices/keep')).json.months}; ${r.map(answer).join(' ; ')}`, (await gerant.get('/api/voices/keep')).json.months === 12 && r.every(x => x.status === 400));
sql(`update voice_setting set erase_from = current_date where org_id = '${co.org}' and project_id is null`);
const went = await until(() => place(oldDone) === 'deleted', 90);
await wait(1500);
t.add('good', 'HYDRA', 'seven days later (moved by hand): deletes the sounds finished more than 12 months ago', `the old one ${place(oldDone)} after ${went} s; the young one: ${place(young)}; its request is open: ${place(oldOpen)}; contested: ${place(contested)}; never finished: ${place(kept)}`,
  went !== null && [young, oldOpen, contested, kept].every(x => place(x) === 'file'));
await openIt(bureau, oldDone);
await bureau.shot('25-10-supprime-par-le-delai');

// ── The disk ──
const good = readFileSync(disk(kept));
writeFileSync(disk(kept), Buffer.from('OggS une autre voix'));
r = await bureau.get(path(kept));
await openIt(bureau, kept);
await bureau.page.locator('dialog[open] audio').first().evaluate(a => a.play().catch(() => {}));
await bureau.see('perdu ou abîmé');
await bureau.shot('25-11-fichier-abime');
t.add('technical', 'Somebody', 'changed the file on the server', `never played: ${answer(r)}`, r.status === 409);
writeFileSync(disk(kept), good);
t.add('technical', 'HYDRA', 'the file comes back from the backup', `heard again: ${await same(kept)}`, await same(kept));
const folder = join(FILES, 'org', co.org, 'voix');
renameSync(folder, folder + '.aside'); writeFileSync(folder, 'not a folder');
const full = await add(), where = place(full);
execSync(`rm -f '${folder}'`); renameSync(folder + '.aside', folder);
const later = await until(() => place(full) === 'file', 90);
t.add('technical', 'The disk', 'refuses to write while a voice arrives', `the voice is received: ${full.r.status}, kept in the ${where}; the disk works again: a ${place(full)} after ${later} s, the same bytes: ${await same(full)}`, full.r.status === 200 && where === 'database' && later !== null && await same(full));

t.end(gerant, bureau, bureau2, chefEquipe, chefProjet, autreChantier);
await done();
