/**
 * T197: « Dire » is the main door, a voice still needed is never deleted, a sound that cannot move, « L'essai » by door. `node e2e/stories/197-voice-first.mjs` (about 6 minutes)
 * FILES: the folder of the server, whose storage must last. HYDRA_V0: the folder of the phone app; its real outbox and its own pages are played too.
 */
import { execFileSync } from 'node:child_process';
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, renameSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { Person, Phone, SECRET, Table, URL_, company, done, id, must, sql, today, voice } from './lib.mjs';

const t = new Table('197-la-voix-d-abord'), FILES = process.env.FILES, APP = process.env.HYDRA_V0;
const co = company(), other = company('SOC-Z Concurrent'), broken = company('SOC-B Stockage');
sql(`update project_member set can_upload = true where project_id in ('${co.siteA}', '${co.siteB}', '${broken.siteA}')`);
const answer = r => `${r.status} ${r.says}`, wait = ms => new Promise(ok => setTimeout(ok, ms)), clean = s => s.replace(/\s+/g, ' ').trim();
const until = async (what, seconds) => { const from = Date.now(); while (Date.now() - from < seconds * 1000) { if (await what()) return Math.round((Date.now() - from) / 1000); await wait(1000); } return null; };
const ago = months => `now() - interval '${months} months'`;
let tone = 400;
const sound = () => voice(1, tone += 7);
const count = q => Number(sql(`select count(*) from ${q}`)), messages = () => count(`site_message where org_id = '${co.org}'`);

// ── The storage of another company breaks: it takes three minutes, so it starts first ────────
const boss = await Person.signIn(broken.people.gerant), itsOffice = await Person.signIn(broken.people.bureau), folder = join(FILES, 'org', broken.org, 'voix');
mkdirSync(join(FILES, 'org', broken.org), { recursive: true });
if (existsSync(folder)) renameSync(folder, `${folder}.aside`);
writeFileSync(folder, 'not a folder');
const stuckVoice = sound(), stuckMessage = id();
must(await itsOffice.form('/api/voices', 'message', { id: stuckMessage, projectId: broken.siteA, source: 'WHATSAPP', saidHow: 'PERSON', saidAt: new Date().toISOString(), partyId: broken.st1, senderName: 'Le chef' }, 'files', [stuckVoice]), 'voice');
const stuckPart = sql(`select id from site_message_part where message_id = '${stuckMessage}' and sha256 is not null`);
const tries = () => sql(`select move_tries || ' ' || (stuck_at is not null) || ' ' || coalesce(round(extract(epoch from move_next - now()) / 3600)::text, 'soon') from site_message_part where id = '${stuckPart}'`);
const begun = Date.now(), early = clean((await boss.get('/api/home')).text).includes('SOUND_STUCK');

const P = {};
for (const k of ['gerant', 'bureau', 'chefEquipe', 'chefChantier', 'magasin', 'autreChantier']) P[k] = await Person.signIn(co.people[k]);
const { gerant, bureau, chefEquipe, chefChantier, magasin, autreChantier } = P, stranger = await Person.signIn(other.people.gerant);
await chefEquipe.page.setViewportSize({ width: 390, height: 844 });
const dialog = p => p.page.locator('dialog[open]').last(), send = p => dialog(p).getByRole('button', { name: 'Envoyer' });

// ── « L'essai » before the first word: zero is written, and is not a bad mark ────────────────
const doors = async p => clean(await p.page.locator('app-trial .doors').innerText());
await gerant.go(`/essai?projectId=${co.siteA}`);
await gerant.see('Par où le chantier parle');
t.add('good', 'Gérante', "opens « L'essai » before anybody spoke", await doors(gerant), /« Dire » 0 .*WhatsApp 0 .*notés 0/.test(await doors(gerant)));

// ── « Dire » on the web ───────────────────────────────────────────────────────────────────────
await bureau.go('/a-ecouter');
const looks = await bureau.page.locator('hydra-page header button, hydra-page .actions button').evaluateAll(b => b.map(x => `${x.innerText.trim()}:${getComputedStyle(x).backgroundColor}`));
await bureau.shot('197-01-dire-pour-tous');
t.add('good', 'Bureau, who listens', 'opens « À écouter »: « Dire » is the main button, the two others stay plain', looks.map(x => x.split(':')[0]).join(', '), looks[0]?.startsWith('Dire:') && looks.some(x => x.startsWith('Ajouter une voix WhatsApp')) && looks.some(x => x.startsWith('Noter un appel')) && looks.filter(x => x.split(':')[1] === looks[0].split(':')[1]).length === 1);
await chefEquipe.go('/a-ecouter');
await chefEquipe.press('Dire');
await dialog(chefEquipe).getByRole('button', { name: 'Dire avec la voix' }).click();
await chefEquipe.page.waitForTimeout(1500);
// He closes the form while he speaks.
await dialog(chefEquipe).getByRole('button', { name: 'Fermer', exact: true }).click();
await chefEquipe.page.waitForTimeout(300);
const asks = await chefEquipe.page.getByText('Fermer sans enregistrer ?').count();
await chefEquipe.shot('197-02-ferme-en-parlant', [390]);
t.add('mistake', "Chef d'équipe", 'closes the form while he speaks (web, 390 px)', asks ? '« Fermer sans enregistrer ? » : nothing is lost without a word' : 'the form closed, his voice is lost without a word', asks === 1);
if (asks) await dialog(chefEquipe).getByRole('button', { name: 'Continuer à écrire' }).click();
await send(chefEquipe).dblclick();
await until(() => messages() === 1, 15);
await chefEquipe.quiet();
t.add('mistake', "Chef d'équipe", '« Dire », speaks, « Envoyer » pressed twice: three touches', `${messages()} message`, messages() === 1);
await chefEquipe.shot('197-03-envoye', [390]);

// ── The phone: a day without network, then it comes back ─────────────────────────────────────
const phone = await Phone.signIn(co.people.chefEquipe), chief = await Phone.signIn(co.people.chefChantier);
const early1 = sound(), trench = phone.say(co.siteA, [early1], { capturedAt: new Date(Date.now() - 3 * 3600_000).toISOString() }), before = messages();
const twice = await Promise.all([phone.send(trench), phone.send(trench)]);
const media = id();
await Promise.all([phone.file(trench.id, early1, media), phone.file(trench.id, early1, media)]);
t.add('mistake', "Chef d'équipe", 'spoke in a trench three hours ago; the network comes back, « Envoyer » leaves twice at the same second', `${twice.map(r => r.json.results[0].state).join(' and ')}; ${messages() - before} message, ${sql(`select count(*) from site_message_part where message_id = '${trench.id}' and sha256 is not null`)} sound`, messages() - before === 1 && sql(`select count(*) from site_message_part where message_id = '${trench.id}' and sha256 is not null`) === '1');
const sentOnly = (await phone.mine(trench.id)).message;
await bureau.go(`/a-ecouter?message=${trench.id}`);
await dialog(bureau).waitFor();
must(await bureau.post(`/api/voices/${trench.id}/take`));
const heard = (await phone.mine(trench.id)).message;
must(await bureau.form(`/api/voices/${trench.id}/ask`, 'words', { text: 'Quel diamètre ?' }, 'files', [sound()]), 'ask');
const asked = (await phone.mine(trench.id)).message.asked, reply = sound(), said = phone.say(co.siteA, [reply], { repliesTo: trench.id });
must(await phone.send(said), 'reply'); await phone.file(said.id, reply);
const open = (await bureau.get(`/api/voices/${trench.id}`)).json;
must(await bureau.post(`/api/voices/${trench.id}/needs?finish=true`, { id: id(), projectId: co.siteA, kind: 'MATERIAL', itemId: co.tube, quantity: 12 }), 'need');
const became = (await phone.mine(trench.id)).message;
t.add('good', "Chef d'équipe", 'looks at « Mes envois »: Envoyé, Écouté par, the question, what it became', `heard ${sentOnly.heard}; heard by ${heard.heardBy}; « ${asked.words} »; ${became.became[0]?.title}`, !sentOnly.heard && heard.heardBy === 'Bureau Un' && asked.words === 'Quel diamètre ?' && !!became.became[0]?.title.includes('Tube DN 200'));
t.add('good', "Chef d'équipe", 'answers the question of the office with his voice', `the office reads: ${open.row.state}, ${sql(`select count(*) from site_message_part where message_id = '${trench.id}' and sha256 is not null`)} sounds in one message`, open.row.state === 'OPEN' && count(`site_message where org_id = '${co.org}'`) === 2);
await bureau.go(`/a-ecouter?message=${trench.id}`);
await dialog(bureau).waitFor(); await bureau.quiet();
await bureau.shot('197-04-question-et-reponse');

// ── The two other doors stay ─────────────────────────────────────────────────────────────────
await bureau.go('/a-ecouter');
await bureau.press('Ajouter une voix WhatsApp');
await dialog(bureau).locator('#voice-files').setInputFiles({ name: 'PTT-20261225-WA0007.opus', mimeType: 'audio/ogg', buffer: sound().buffer });
await dialog(bureau).locator('#voice-who').fill('ST-1');
await bureau.page.getByRole('option', { name: /ST-1/ }).first().click();
if (await dialog(bureau).locator('#voice-site').count()) await dialog(bureau).locator('#voice-site').selectOption({ label: 'PRJ-A Conduite nord' });
await dialog(bureau).getByRole('button', { name: 'Ajouter', exact: true }).click();
await until(() => count(`site_message where org_id = '${co.org}' and source = 'WHATSAPP'`) === 1, 15);
must(await bureau.form('/api/voices', 'message', { id: id(), projectId: co.siteA, source: 'CALL', saidHow: 'PERSON', saidAt: new Date().toISOString(), partyId: co.st2, note: 'Le camion arrive demain' }, 'files', []), 'call');
await gerant.go(`/essai?projectId=${co.siteA}`);
await gerant.see('Par où le chantier parle');
const now = await doors(gerant);
await gerant.shot('197-05-l-essai-par-porte', [1280, 390], 'app-trial .doors');
t.add('good', 'Gérante', "opens « L'essai » again: how many by each door", now, /« Dire » 2 .*WhatsApp 1 .*notés 1/.test(now));
const api = await gerant.get(`/api/trial?projectId=${co.siteA}&from=${today(-5)}&to=${today()}`);
t.add('good', 'HYDRA', 'the count holds three numbers: no person, no limit, no mark', JSON.stringify(api.json.doors), Object.keys(api.json.doors).sort().join() === 'calls,said,whatsapp' && !Object.values(co.people).some(p => api.text.includes(p.name)));

// ── « Un souci ? »: the delay passes, one is still open ──────────────────────────────────────
const trouble = async p => {
  await p.go('/');
  await p.page.getByRole('button', { name: /Un souci/ }).last().click();
  await p.page.locator('dialog[open] #trouble-words').waitFor();
  await p.press('Dire avec la voix'); await p.page.waitForTimeout(1300);
  await p.page.getByRole('button', { name: /Arrêter/ }).click(); await p.page.waitForTimeout(300);
  await send(p).click(); await p.see('Souci envoyé');
  return sql(`select id from trouble where created_by = '${p.who.id}' order by created_at desc limit 1`);
};
const openOne = await trouble(chefChantier), closed = await trouble(magasin), justClosed = await trouble(chefEquipe);
await gerant.go('/soucis');
for (const name of ['Magasin Un', 'Chef Équipe Un']) { await gerant.page.locator('article', { hasText: name }).getByRole('button', { name: 'Réglé' }).click(); await until(async () => await gerant.page.locator('article', { hasText: name }).count() === 0, 10); }
sql(`update trouble set created_at = ${ago(20)} where id in ('${openOne}', '${closed}', '${justClosed}'); update trouble set done_at = ${ago(14)} where id = '${closed}'`);
// Three refusals said with the voice: one is finished, one was sent again and waits for the office, one asks for a quantity that nobody sent.
// The day of a decision never changes: moved by hand here, with the guards of the table asleep.
const refuse = async (months, code, again) => {
  const e = { id: id(), projectId: co.siteA, kind: 'WORK', capturedAt: new Date().toISOString(), note: 'Tranchée entre R1 et R2', files: 0 };
  const got = must(await phone.send(e), 'entry').results[0];
  if (got.state !== 'created') throw new Error(JSON.stringify(got));
  must(await gerant.post(`/api/field-entries/${e.id}/refuse`, { code, reason: 'Voir la voix', voice: sound().buffer.toString('base64') }), 'refuse');
  if (again) must(await phone.send({ ...e, id: id(), correctsId: e.id }), 'again');
  sql(`set session_replication_role = replica; update site_entry set decided_at = ${ago(months)} where id = '${e.id}'`);
  return e.id;
};
const oldRefusal = await refuse(14, 'ALREADY_SENT'), discussed = await refuse(14, 'QUANTITY', true), unanswered = await refuse(14, 'QUANTITY');
const place = v => sql(`select case when erased_at is not null then 'deleted' else 'kept' end from answer_voice where id = '${v}'`), hears = (p, x) => p.get(`/api/troubles/${x}/voice`);
await gerant.go('/a-ecouter?reglage=1');
await gerant.page.locator('#erase-months').waitFor();
await gerant.page.locator('#erase-months').fill('12');
await gerant.page.getByText(/commencera sept jours/).waitFor();
const told = clean(await gerant.page.locator('app-voice-keep .hint').first().innerText());
await gerant.shot('197-06-avant-de-choisir', [1280, 390], '#erase-months');
await gerant.press('Enregistrer'); await gerant.see('Enregistré');
t.add('good', 'Gérante', 'types 12 months: the number counts also the voices of the soucis and of the refusals', told, /\b2 /.test(told));
sql(`update voice_setting set erase_from = current_date where org_id = '${co.org}' and project_id is null`);
const went = await until(() => place(closed) === 'deleted' && place(oldRefusal) === 'deleted', 100);
await wait(1500);
t.add('mistake', 'Gérante', 'the delay passes and a souci of 20 months is still open', `${place(openOne)}, heard: ${(await hears(gerant, openOne)).status}; the one closed 14 months ago: ${place(closed)} (${went} s); closed today: ${place(justClosed)}`, went !== null && place(openOne) === 'kept' && (await hears(gerant, openOne)).status === 200 && place(justClosed) === 'kept');
t.add('good', 'HYDRA', 'the voices of three old refusals', `« Déjà envoyé », finished: ${place(oldRefusal)}; sent again and not decided: ${place(discussed)}; never corrected: ${place(unanswered)}`, place(oldRefusal) === 'deleted' && place(discussed) === 'kept' && place(unanswered) === 'kept');
await gerant.go('/soucis?state=DONE');
await gerant.see('Son supprimé');
const players = await gerant.page.locator('article', { hasText: 'Magasin Un' }).locator('audio').count();
await gerant.shot('197-07-souci-son-supprime');
// The phone lists three months: this one is brought back to one month, as with a delay of one month.
sql(`set session_replication_role = replica; update site_entry set decided_at = ${ago(1)} where id = '${oldRefusal}'`);
let r = [await hears(gerant, closed), await phone.call('GET', `/api/mobile/answers/${oldRefusal}/voice`)];
const line = await phone.mine(oldRefusal);
t.add('good', 'Gérante; chef d\'équipe', 'open the souci and the refusal whose sound was deleted', `« Son supprimé », ${players} play button; the phone says it too: ${line.reasonVoiceErased}; by the address: ${r.map(answer).join(' ; ')}`, players === 0 && line.reasonVoiceErased === true && line.reasonVoice === false && r.every(x => x.status === 409));
await gerant.go(`/terrain/${oldRefusal}`);
await gerant.see('Son supprimé');
await gerant.shot('197-08-refus-son-supprime');

// ── The wrong person, the other company ──────────────────────────────────────────────────────
const far = await Phone.signIn(co.people.autreChantier), abroad = await Phone.signIn(other.people.chefEquipe), first = x => x.json?.results?.[0] ?? {};
r = [await hears(bureau, openOne), await hears(stranger, openOne), await autreChantier.get(`/api/voices/${trench.id}`), await stranger.get(`/api/voices/${trench.id}`), await stranger.get(`/api/trial?projectId=${co.siteA}&from=${today(-5)}&to=${today()}`), await chefChantier.post('/api/voices/keep/stuck-seen')];
t.add('technical', 'A colleague; another company; another chantier', "hear a souci; open the message; count « L'essai »; read the breakdown of the gérant", r.map(x => x.status).join(', '), r.every(x => [403, 404, 409].includes(x.status)));
const intruders = [await far.send(far.say(co.siteA, [sound()])), await abroad.send(abroad.say(co.siteA, [sound()])), await far.send(far.say(co.siteB, [sound()], { repliesTo: trench.id })), await abroad.send(abroad.say(other.siteA, [sound()], { repliesTo: trench.id }))];
t.add('technical', 'The same, with the phone app', 'speak on this chantier, answer the question of another', intruders.map(x => first(x).code ?? first(x).state ?? x.status).join(', '), intruders.every(x => first(x).state === 'rejected') && messages() === 4);

// ── The phone app itself ─────────────────────────────────────────────────────────────────────
if (APP) {
  const flutter = (args, env = {}) => { try { return execFileSync('flutter', ['test', '--no-pub', '-r', 'expanded', ...args], { cwd: APP, encoding: 'utf8', timeout: 180_000, env: { ...process.env, ...env } }); } catch (e) { return `FAILED ${String(e.stdout ?? e).slice(-1200)}`; } };
  const sounds = mkdtempSync(join(tmpdir(), 'sons-')), had = messages();
  for (let i = 0; i < 20; i++) copyFileSync(sound().path, join(sounds, `${i}.opus`));
  const out = flutter(['testing/live/say_live.dart'], { HYDRA_URL: URL_, EMAIL: co.people.chefEquipe.email, SECRET, SOUNDS: sounds });
  rmSync(sounds, { recursive: true });
  t.add('good', 'The app itself (hydra_v0)', 'its real outbox keeps 20 voices without network, then sends them to this server', `${messages() - had} messages more`, messages() - had === 20 && out.includes('All tests passed'));
  for (const [kind, who, did, name] of [
    ['good', "Chef d'équipe (pages of the app)", 'opens, speaks, sends without network: 3 touches', 'Dire: 3 touches'], ['mistake', "Chef d'équipe (pages of the app)", 'closes the app while he speaks', 'the app is closed while somebody speaks'],
    ['good', 'Chef de chantier (pages of the app)', '« Partager » is off; a shared voice already waited', '« Partager » off']]) {
    const said = flutter(['test/features/say_test.dart', '--name', name]);
    t.add(kind, who, did, said.includes('All tests passed') ? { good: 'as expected', mistake: 'what he said is kept, and is there when he comes back' }[kind] : said.slice(-200), said.includes('All tests passed'));
  }
}

// ── The storage that broke at the beginning ──────────────────────────────────────────────────
await until(() => tries().startsWith('3 '), 240);
const third = tries();
await wait(70_000);
t.add('technical', 'The disk of SOC-B', 'refuses the sounds', `told before the third time: ${early}; after ${Math.round((Date.now() - begun) / 1000)} s: ${third.split(' ')[0]} tries, one minute later still ${tries().split(' ')[0]}; next in ${tries().split(' ')[2]} hours`, !early && third.startsWith('3 true') && tries().startsWith('3 true 24'));
const play = await itsOffice.context.request.fetch(`/api/voices/${stuckMessage}/parts/${stuckPart}`);
t.add('good', 'Bureau of SOC-B', 'plays this voice during the breakdown', `${play.status()}, the same bytes: ${Buffer.compare(await play.body(), stuckVoice.buffer) === 0}`, play.status() === 200 && Buffer.compare(await play.body(), stuckVoice.buffer) === 0);
await boss.go('/');
const todo = boss.page.getByText(/ne va pas dans le stockage/).first();
await todo.waitFor();
await boss.shot('197-09-a-faire');
await todo.click();
await boss.page.getByRole('button', { name: "J'ai compris" }).waitFor();
await boss.quiet();
await boss.shot('197-10-le-stockage', [1280, 390], 'app-voice-keep');
await boss.press("J'ai compris"); await boss.page.waitForTimeout(500);
await boss.go('/');
const again = await boss.page.getByText(/dans le stockage/).count();
t.add('good', 'Gérante of SOC-B', '« À faire » tells her once; one press opens the explanation, « J\'ai compris »', `the line is ${again ? 'still there' : 'gone'}; the setting still says it: ${(await boss.get('/api/voices/keep')).json.stuck.count} voice`, again === 0 && (await boss.get('/api/voices/keep')).json.stuck.count === 1);
rmSync(folder);
if (existsSync(`${folder}.aside`)) renameSync(`${folder}.aside`, folder);
sql(`update site_message_part set move_next = now() where id = '${stuckPart}'`);
const back = await until(() => sql(`select content is null and storage_key is not null from site_message_part where id = '${stuckPart}'`) === 't', 90);
t.add('technical', 'The disk of SOC-B', 'works again; the next day (moved by hand)', `in a file after ${back} s; voices that wait: ${(await boss.get('/api/voices/keep')).json.stuck.count}`, back !== null && (await boss.get('/api/voices/keep')).json.stuck.count === 0);

process.exitCode = t.end(gerant, bureau, chefEquipe, chefChantier, magasin, autreChantier, boss, itsOffice, stranger) ? 1 : 0;
await done();
