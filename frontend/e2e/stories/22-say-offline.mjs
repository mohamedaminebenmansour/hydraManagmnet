/** T183, road step 22: « Dire » in the phone app, without network. `node e2e/stories/22-say-offline.mjs`; RESTART: a command that stops the server and starts it again; HYDRA_V0: the folder of the phone app, whose real outbox then sends too. */
import { execSync } from 'node:child_process';
import { copyFileSync, mkdirSync, mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { Person, Phone, SECRET, Table, URL_, company, done, id, must, sql, voice } from './lib.mjs';

const t = new Table('22-dire-telephone');
const co = company(), other = company('SOC-Z Concurrent');
sql(`update project_member set can_upload = true where project_id in ('${co.siteA}', '${co.siteB}', '${other.siteA}')`);
const bureau = await Person.signIn(co.people.bureau), bureau2 = await Person.signIn(co.people.bureau2);
const chef = await Phone.signIn(co.people.chefEquipe), chantier = await Phone.signIn(co.people.chefChantier), far = await Phone.signIn(co.people.autreChantier), stranger = await Phone.signIn(other.people.chefEquipe);
const count = q => Number(sql(`select count(*) from ${q}`));
const messages = () => count(`site_message where org_id = '${co.org}'`);
const state = async m => (await bureau.get(`/api/voices/${m}`)).json;
const words = text => ({ text });
let tone = 300;
const sound = () => voice(1, tone += 7);
const first = r => r.json?.results?.[0] ?? {};
const said = r => `${first(r).state ?? r.status} ${first(r).message ?? r.says ?? ''}`.trim();

// ── Twenty in a trench ────────────────────────────────────────────────────────────────────
const start = must(await chef.call('GET', '/api/mobile/start'), 'start');
t.add('good', "Chef d'équipe", 'opens the app where there is internet', `knows ${start.sites.map(s => s.name).join(', ')} and ${start.sites[0].speakers.length} people who may speak there`, start.sites.length === 1 && start.sites[0].speakers.some(s => s.name === 'ST-1 Terrassement'));
const trench = Array.from({ length: 20 }, (_, i) => { const s = sound(); return { s, e: chef.say(co.siteA, [s], { capturedAt: new Date(Date.now() - (60 - i) * 60_000).toISOString(), ...(i === 7 ? { category: 'DANGER' } : i === 3 ? { category: 'MATERIAL', note: 'Pour demain matin' } : {}) }) }; });
// The network comes back and cuts: the phone does not know if it was received, so it sends again, twice at the same moment.
const two = await Promise.all([chef.send(...trench.map(x => x.e)), chef.send(...trench.map(x => x.e))]);
const states = two.flatMap(r => r.json.results.map(x => x.state));
t.add('good', "Chef d'équipe", 'says 20 messages without network; the answer is lost and the phone sends the 20 again', `${states.filter(s => s === 'created').length} received, ${states.filter(s => s === 'duplicate').length} already known; ${messages()} messages`, messages() === 20);
await bureau.go('/a-ecouter');
await bureau.see('La voix est encore sur le téléphone de');
await bureau.shot('22-01-la-voix-arrive');
t.add('good', 'Bureau', 'sees them before the sounds', (await state(trench[0].e.id)).row.where, /encore sur le téléphone/.test((await state(trench[0].e.id)).row.where));
t.add('good', 'HYDRA', 'puts « Danger » before the others', 'urgent', (await bureau.get('/api/voices?size=20')).json.items[0].id === trench[7].e.id);
for (const x of trench) { const media = id(); x.a = (await chef.file(x.e.id, x.s, media)).status; x.b = (await chef.file(x.e.id, x.s, media)).status; }
t.add('mistake', "Chef d'équipe", 'each sound leaves twice, the network is bad', `${trench.map(x => `${x.a}/${x.b}`).filter((v, i, a) => a.indexOf(v) === i).join(', ')}; ${count(`site_message_part p join site_message m on m.id = p.message_id where m.org_id = '${co.org}' and p.sha256 is not null`)} sounds`, count(`site_message_part p join site_message m on m.id = p.message_id where m.org_id = '${co.org}' and p.sha256 is not null`) === 20);
await bureau.go('/a-ecouter');
await bureau.shot('22-02-les-voix-sont-la');

// ── A question, its answer by voice, and what it became ───────────────────────────────────
const need = trench[3].e.id;
await bureau.go('/a-ecouter?message=' + need);
await bureau.page.locator('dialog[open]').first().waitFor();
await bureau.shot('22-03-un-message-du-telephone');
t.add('good', "Chef d'équipe", 'looks at « Mes envois »', (await chef.mine(need)).message.heard ? 'heard' : 'not heard yet', (await chef.mine(need)).message.heard === false);
must(await bureau.post(`/api/voices/${need}/take`), 'take');
const heard = (await chef.mine(need)).message.heard;
must(await bureau.form(`/api/voices/${need}/ask`, 'words', words('Quel diamètre ?'), 'files', [sound()]), 'ask');
const asked = (await chef.mine(need)).message.asked;
const question = await chef.call('GET', `/api/mobile/answers/${asked.voice}/voice`);
t.add('good', "Chef d'équipe", 'hears the question of the office on his phone', `heard: ${heard}; « ${asked.words} » and its sound (${question.status})`, heard && question.status === 200 && asked.words === 'Quel diamètre ?');
const answerSound = sound(), answer = chef.say(co.siteA, [answerSound], { repliesTo: need });
t.add('good', "Chef d'équipe", 'answers with his voice', `${said(await chef.send(answer))}, ${(await chef.file(answer.id, answerSound)).status}`, (await state(need)).row.state === 'OPEN');
must(await bureau.post(`/api/voices/${need}/needs?finish=true`, { id: id(), projectId: co.siteA, kind: 'MATERIAL', itemId: co.tube, quantity: 12 }), 'need');
must(await bureau.post(`/api/voices/${trench[7].e.id}/take`), 'take');
const mine = await chef.mine(need);
t.add('good', "Chef d'équipe", 'sees what his voice became, and no amount', `${mine.message.became.map(b => b.title).join(', ')}; ${mine.state}`, mine.message.became[0]?.title.includes('Tube DN 200') && !/amount":[0-9]|price/i.test(JSON.stringify(mine)));
await bureau.go('/a-ecouter?message=' + need);
await bureau.page.locator('dialog[open]').first().waitFor();
await bureau.shot('22-04-la-reponse-par-la-voix');

// ── A voice of WhatsApp ───────────────────────────────────────────────────────────────────
const wa = sound(), stSays = { source: 'WHATSAPP', saidFrom: 'FILE', speaker: { partyId: co.st1, name: 'Le chef' }, capturedAt: '2026-12-20T11:00:00Z' };
const one = chantier.say(co.siteA, [wa], stSays), same = chef.say(co.siteA, [wa], { ...stSays, speaker: { name: 'Un voisin' } });
const before = messages();
await chantier.send(one);
await chef.send(same);
const third = must(await bureau.form('/api/voices', 'message', { id: id(), projectId: co.siteA, source: 'WHATSAPP', saidHow: 'PERSON', saidAt: new Date().toISOString(), senderName: 'Le chef' }, 'files', [wa]), 'web');
const files = [(await chef.file(same.id, wa)).status, (await chantier.file(one.id, wa)).status];
t.add('good', 'Chef de chantier', 'shares a voice of WhatsApp into the app and says who spoke', (await state(one.id)).row.sender, (await state(one.id)).row.sender === 'Le chef (ST-1 Terrassement)');
t.add('mistake', "Three people", 'share the same voice: two phones, and the office in the web page', `${messages() - before} message; the web page opens the first one; files ${files.join(', ')}`, messages() - before === 1 && third.id === one.id);
await bureau.go('/a-ecouter?message=' + one.id);
await bureau.page.locator('dialog[open]').first().waitFor();
await bureau.shot('22-05-whatsapp-partage');

// ── Mistakes of people ────────────────────────────────────────────────────────────────────
const late = trench[1].e.id;
must(await bureau.form(`/api/voices/${late}/ask`, 'words', words('Combien ?'), 'files', []), 'ask');
must(await bureau.post(`/api/voices/${late}/close`, { text: 'Vu au téléphone' }), 'close');
const shown = await chef.mine(late);
const lateSound = sound(), lateAnswer = chef.say(co.siteA, [lateSound], { repliesTo: late });
await chef.send(lateAnswer);
await chef.file(lateAnswer.id, lateSound);
t.add('mistake', 'Bureau', 'closes the message while the answer is still in the trench', `the phone says « ${shown.reason} »; then the voice arrives and the message is ${(await state(late)).row.state === 'OPEN' ? 'open again' : 'still closed'}`, shown.reason === 'Vu au téléphone' && (await state(late)).row.state === 'OPEN');
const s8 = sound(), wrongHour = chef.say(co.siteA, [s8], { capturedAt: new Date(Date.now() + 2 * 3600_000).toISOString() });
await chef.call('POST', '/api/mobile/entries', { sentAt: new Date(Date.now() + 2 * 3600_000).toISOString(), entries: [wrongHour] });
await chef.file(wrongHour.id, s8);
await bureau.go('/a-ecouter?message=' + wrongHour.id);
await bureau.see('Heure du téléphone à vérifier');
await bureau.shot('22-06-heure-a-verifier');
t.add('mistake', "Chef d'équipe", 'his phone is two hours ahead', '« Heure du téléphone à vérifier », and never a day in the future', new Date((await state(wrongHour.id)).row.saidAt) <= new Date());
const s9 = sound(), wrongSite = chantier.say(co.siteA, [s9], { ...stSays, speaker: { partyId: co.st2 }, note: 'Il manque du sable' });
await chantier.send(wrongSite); await chantier.file(wrongSite.id, s9);
const noContract = await bureau.post(`/api/voices/${wrongSite.id}/correct`, { projectId: co.siteB, who: { partyId: co.st1, senderName: 'Le chef' } });
t.add('mistake', 'Bureau', 'corrects towards a chantier where this subcontractor has no contract', `${noContract.status} ${noContract.says}`, noContract.status === 400);
const fixed = await bureau.post(`/api/voices/${wrongSite.id}/correct`, { projectId: co.siteB, who: { partyId: co.st3, senderName: 'Le chef' } });
const after = await state(wrongSite.id);
t.add('mistake', 'Chef de chantier', 'chose the wrong person and the wrong chantier; the office corrects', `${fixed.status} ${fixed.says}: ${after.row.sender}, ${after.row.projectName ?? after.row.project ?? ''}`, fixed.status < 300 && after.row.sender === 'Le chef (ST-3 Béton)');
const empty = await chef.send({ ...chef.say(co.siteA, []), files: 0 }), nobody = await chantier.send(chantier.say(co.siteA, [sound()], { source: 'WHATSAPP' })), nowhere = await chef.send(chef.say(undefined, [sound()]));
t.add('mistake', "Chef d'équipe", 'sends nothing', said(empty), first(empty).code === 'MESSAGE_EMPTY');
t.add('mistake', 'Chef de chantier', 'shares a voice and does not say who spoke', said(nobody), first(nobody).code === 'SENDER_REQUIRED');
t.add('mistake', "Chef d'équipe", 'has no chantier', said(nowhere), first(nowhere).code === 'PROJECT_REQUIRED');
const twoOffices = await Promise.all([bureau, bureau2].map(b => b.post(`/api/voices/${trench[2].e.id}/take`)));
t.add('mistake', 'Two people of the office', 'open the same message at the same second', twoOffices.map(r => `${r.status} ${r.says}`).join(' / '), count(`event_log where entity_id = '${trench[2].e.id}' and action = 'VOICE_TAKEN'`) <= 1);

// ── Technical mistakes ────────────────────────────────────────────────────────────────────
const s10 = sound(), cut = chef.say(co.siteA, [s10]);
await chef.send(cut);
if (process.env.RESTART) execSync(process.env.RESTART, { stdio: 'ignore', timeout: 100_000 });
const afterCut = await chef.file(cut.id, s10);
t.add('technical', "Chef d'équipe", 'the server restarts between the message and its sound', `${afterCut.status}; ${(await state(cut.id)).row.where}`, afterCut.status === 201);
const big = { ...s10, buffer: Buffer.concat([s10.buffer, Buffer.alloc(2 * 1024 * 1024)]) }, film = { buffer: Buffer.from('RIFF....AVI LIST film') }, nothing = { buffer: Buffer.alloc(0) };
const s11 = sound(), waits = chef.say(co.siteA, [s11]);
await chef.send(waits);
const bad = [await chef.file(waits.id, big), await chef.file(waits.id, film), await chef.file(waits.id, nothing), await chef.file(waits.id, s11, id(), '0'.repeat(64))];
t.add('technical', "Chef d'équipe", 'a sound too long, a film, an empty file, a damaged file', bad.map(r => `${r.status} ${r.says}`).join(' / '), bad.every(r => r.status === 400 && r.says));
t.add('technical', "Chef d'équipe", 'after these refusals, the good one', `${(await chef.file(waits.id, s11)).status}`, (await state(waits.id)).row.sounds === 1);
sql(`update mobile_phone set revoked_at = now() where user_id = '${co.people.chefEquipe.id}'`);
const s12 = sound(), kept = chef.say(co.siteA, [s12]), stopped = await chef.send(kept);
await chef.enter();
t.add('technical', "Chef d'équipe", 'the office stopped his phone; the message stays on it until he signs in again', `${stopped.status} ${stopped.says}; then ${said(await chef.send(kept))}`, stopped.status === 401);
await chef.file(kept.id, s12);

// ── The wrong person ──────────────────────────────────────────────────────────────────────
const tries = [['the chief of another chantier', far, co.siteA], ['a person of another company', stranger, co.siteA]];
for (const [who, p, site] of tries) {
  const r = [await p.send(p.say(site, [sound()])), await p.send(p.say(p === far ? co.siteB : other.siteA, [sound()], { repliesTo: need })), await p.send({ ...trench[0].e, projectId: p === far ? co.siteB : other.siteA })];
  const f = [await p.file(need, sound()), await p.call('GET', `/api/mobile/answers/${asked.voice}/voice`)];
  t.add('technical', who, 'speaks on this chantier, answers, takes an id, adds a sound, hears the question', `${r.map(x => first(x).code ?? x.status).join(', ')}, ${f.map(x => x.status).join(', ')}`, r.every(x => first(x).state === 'rejected' || first(x).state === 'duplicate') && f.every(x => x.status === 404));
}
const total = messages(), listed = (await bureau.get('/api/voices?size=200&view=ALL')).json;
t.add('good', 'HYDRA', 'at the end: nothing lost, nothing counted twice', `${total} messages: 20 of the trench, 1 shared, ${total - 21} others; every one has its sound: ${count(`site_message m where m.org_id = '${co.org}' and not exists (select 1 from site_message_part p where p.message_id = m.id and p.sha256 is not null)`)} without`, total === 26 && count(`site_message m where m.org_id = '${co.org}' and not exists (select 1 from site_message_part p where p.message_id = m.id and p.sha256 is not null)`) === 0 && !!listed);
// ── The app itself: its own database, its own sending, this server ─────────────────────────
if (process.env.HYDRA_V0) {
  const sounds = mkdtempSync(join(tmpdir(), 'sons-'));
  mkdirSync(sounds, { recursive: true });
  for (let i = 0; i < 20; i++) copyFileSync(sound().path, join(sounds, `${i}.opus`));
  let out = '';
  try { out = execSync('flutter test testing/live/say_live.dart', { cwd: process.env.HYDRA_V0, encoding: 'utf8', timeout: 180_000, env: { ...process.env, HYDRA_URL: URL_, EMAIL: co.people.chefEquipe.email, SECRET, SOUNDS: sounds } }); } catch (e) { out = String(e.stdout ?? e); console.log(out.slice(-1500)); }
  t.add('good', 'The app itself (hydra_v0)', 'its real outbox keeps 20 voices without network, then sends them to this server', `${messages() - total} messages more, ${count(`site_message m where m.org_id = '${co.org}' and not exists (select 1 from site_message_part p where p.message_id = m.id and p.sha256 is not null)`)} without sound`, messages() - total === 20 && out.includes('All tests passed'));
}
const h = (await bureau.get(`/api/history/SITE_MESSAGE?id=${need}`)).text;
t.add('good', 'HYDRA', 'the history of the message', /Quel diamètre/.test(h) ? 'the question, the answer from the phone, what it became' : h.slice(0, 150), /éléphone/.test(h));
await bureau.go(`/historique?type=SITE_MESSAGE&id=${need}`);
await done();
process.exitCode = t.end(bureau, bureau2) ? 1 : 0;
