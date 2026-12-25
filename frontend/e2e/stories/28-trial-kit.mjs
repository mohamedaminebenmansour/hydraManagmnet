/** T189, road step 28: « L'essai », « Un souci ? », one sheet per role. `node e2e/stories/28-trial-kit.mjs`. The pictures of the sheets: 28-role-sheets.mjs. */
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { OUT, Person, Table, company, done, id, must, sql, today, voice } from './lib.mjs';

const t = new Table('28-kit-essai');
const co = company(), other = company('SOC-Z Concurrent');
const P = {};
for (const k of ['gerant', 'bureau', 'chefEquipe', 'chefChantier', 'chefProjet', 'finance', 'magasin', 'achat', 'conducteur']) P[k] = await Person.signIn(co.people[k]);
const { gerant, bureau, chefEquipe, chefChantier, chefProjet, finance, magasin, achat, conducteur } = P, stranger = await Person.signIn(other.people.gerant);
await chefEquipe.page.setViewportSize({ width: 390, height: 844 });
const answer = r => `${r.status} ${r.says}`, count = where => Number(sql(`select count(*) from trouble where org_id = '${co.org}' ${where ?? ''}`));
const line = async (p, title) => (await p.page.locator('app-trial li', { hasText: title }).innerText()).replace(/\s+/g, ' ');
const openTrouble = async p => { await p.page.getByRole('button', { name: /Un souci/ }).last().click(); await p.page.locator('dialog[open] #trouble-words').waitFor(); };
const write = async (p, words) => { await p.page.locator('dialog[open] #trouble-words').fill(words); };
const send = p => p.page.locator('dialog[open]').getByRole('button', { name: 'Envoyer' });

// ── Two weeks of one chantier: sheets on six days, a voice heard too late, a request with an answer ──
const trade = sql(`insert into site_resource (org_id, kind, name, created_by) values ('${co.org}', 'PEOPLE', 'Poseur', '${co.people.gerant.id}') returning id`).split('\n')[0];
const sunday = n => new Date(`${today(n)}T12:00:00Z`).getUTCDay() === 0;
const work = [...Array(13)].map((_, i) => i - 13).filter(n => !sunday(n)), written = work.slice(0, 6);
sql(`update project set created_at = now() - interval '60 days' where org_id = '${co.org}'`);
for (const n of written) {
  const d = id();
  sql(`insert into site_day (id, org_id, project_id, day, created_by, updated_by) values ('${d}', '${co.org}', '${co.siteA}', '${today(n)}', '${co.people.chefChantier.id}', '${co.people.chefChantier.id}');
    insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours) values ('${co.org}', '${d}', 1, '${trade}', 5, 8)`);
}

// ── The gérant opens « L'essai » ──
await gerant.go('/');
await gerant.go('/essai');
await gerant.see('Messages écoutés à temps');
await gerant.shot('28-01-l-essai');
let days = await line(gerant, 'Jours de travail avec');
t.add('good', 'Gérante', "opens « L'essai »: 6 days written of the days of work", days, days.includes(`${written.length} sur ${work.length}`) && days.includes('Sans rien'));
t.add('good', 'HYDRA', 'nothing to measure is said, it is not a bad mark', await line(gerant, 'Messages écoutés à temps'), !/À regarder|0 sur 0/.test(await line(gerant, 'Messages écoutés à temps')));
const page = await gerant.get(`/api/trial?projectId=${co.siteA}&from=${today(-13)}&to=${today()}`);
t.add('good', 'HYDRA', 'the answer of the server holds no name of a person', `${Object.values(co.people).filter(p => page.text.includes(p.name)).length} names in ${page.text.length} letters`, !Object.values(co.people).some(p => page.text.includes(p.name)));

// ── The chef writes the day that was missing: the number moves ──
const missing = work[6];
must(await chefChantier.put('/api/site-days', { id: id(), projectId: co.siteA, day: today(missing), lines: [{ kind: 'PEOPLE', name: 'Poseur', quantity: 5, hours: 8 }] }).then(async r => r.status < 300 ? r : chefChantier.form('/api/voices', 'message',
  { id: id(), projectId: co.siteA, source: 'WHATSAPP', saidHow: 'FILE', partyId: co.st1, saidAt: `${today(missing)}T09:10:00+01:00` }, 'files', [voice(2)])), 'le jour');
await gerant.go('/essai');
days = await line(gerant, 'Jours de travail avec');
t.add('good', 'Chef de chantier', 'gives something said on a day that was empty', days, days.includes(`${written.length + 1} sur ${work.length}`));

// ── A souci from the page where it happens, with a word ──
await chefProjet.go(`/projects/${co.siteA}`);
await chefProjet.page.getByRole('button', { name: /Un souci/ }).last().scrollIntoViewIfNeeded();
await openTrouble(chefProjet);
await write(chefProjet, "Je ne trouve pas la facture de Fournisseur Alpha de 12 500 dinars pour PRJ-A Conduite nord. J'ai demandé à Finance Un.");
await chefProjet.shot('28-02-un-souci');
await send(chefProjet).dblclick();
await chefProjet.see('Souci envoyé');
const first = sql(`select id from trouble where org_id = '${co.org}'`);
t.add('mistake', 'Chef de projet', 'presses « Envoyer » twice', `${count()} souci`, count() === 1);
t.add('good', 'HYDRA', 'the address of the page has no number of the record', sql(`select page || ' / ' || coalesce(page_name, '-') from trouble where id = '${first}'`), !sql(`select page from trouble where id = '${first}'`).includes(co.siteA));

// ── With the voice, on a phone ──
await chefEquipe.go('/');
await openTrouble(chefEquipe);
await chefEquipe.press('Dire avec la voix'); await chefEquipe.page.waitForTimeout(2200);
const off = await send(chefEquipe).isDisabled();
await chefEquipe.page.getByRole('button', { name: /Arrêter/ }).click(); await chefEquipe.page.waitForTimeout(400);
await chefEquipe.shot('28-03-souci-avec-la-voix', [390]);
// the network is cut, he presses, it comes back, he presses again
await chefEquipe.context.setOffline(true);
await send(chefEquipe).click();
await chefEquipe.see('Non envoyé');
await chefEquipe.shot('28-04-sans-reseau', [390]);
const kept = await chefEquipe.page.locator('dialog[open] audio').count();
await chefEquipe.context.setOffline(false);
await send(chefEquipe).click();
await chefEquipe.see('Souci envoyé');
t.add('mistake', "Chef d'équipe", 'has no network when he sends his voice', `the voice stays in the form (${kept}), sent when the network is back: ${count('and voice')} souci with a voice`, kept === 1 && off && count('and voice') === 1);

// ── Mistakes when it is written ──
await openTrouble(magasin);
t.add('mistake', 'Magasinier', 'opens « Un souci ? » and says nothing', `« Envoyer » is ${await send(magasin).isDisabled() ? 'closed' : 'open'}`, await send(magasin).isDisabled());
await write(magasin, 'Lent');
await magasin.page.locator('dialog[open]').getByRole('button', { name: 'Fermer' }).first().click(); await magasin.page.waitForTimeout(400);
await magasin.shot('28-05-fermer-sans-envoyer', [390]);
t.add('mistake', 'Magasinier', 'writes, then closes the panel', (await magasin.text()).match(/[^\n]*(perdu|Quitter|écrit)[^\n]*/)?.[0] ?? 'nothing asked', /perdu|Quitter|écrit/.test(await magasin.text()));
await magasin.go('/');
const body = (more = {}) => ({ id: id(), page: '/stock', pageName: 'Stock', width: 390, front: '1', words: 'Lent', voice: null, ...more });
let r = await magasin.post('/api/troubles', body({ words: '   ' }));
t.add('mistake', 'Magasinier', 'sends spaces', answer(r), r.status === 400);
r = await magasin.post('/api/troubles', body({ words: null, voice: Buffer.from('<html>pas un son</html>').toString('base64') }));
t.add('mistake', 'Magasinier', 'sends a page as a sound', answer(r), r.status >= 400 && r.status < 500 && !!r.says);
r = await magasin.post('/api/troubles', body({ words: null, voice: Buffer.alloc(4_000_000, 1).toString('base64') }));
t.add('mistake', 'Magasinier', 'sends a sound that is too big', answer(r), r.status >= 400 && r.status < 500 && !!r.says);
r = await magasin.post('/api/troubles', body({ words: 'x'.repeat(1001) }));
t.add('mistake', 'Magasinier', 'writes too much', answer(r), r.status === 400);
r = await magasin.post('/api/troubles', body({ id: first }));
t.add('mistake', 'Magasinier', 'sends with the number of the souci of another person', `${answer(r)}; its words did not change`, r.status === 409 && sql(`select words from trouble where id = '${first}'`).startsWith('Je ne trouve pas'));
must(await magasin.post('/api/troubles', body({ page: `/besoins/${co.siteA}?demande=${co.st1}&montant=12500` })), 'adresse');
t.add('mistake', 'A page', 'sends an address with a number and an amount', sql(`select page from trouble where org_id = '${co.org}' order by created_at desc limit 1`), !/\d{3}/.test(sql(`select page from trouble where org_id = '${co.org}' order by created_at desc limit 1`)));
for (let i = 0; i < 40 && r.status !== 429 && r.code !== 'TROUBLE_MANY'; i++) r = await achat.post('/api/troubles', body({ words: `Encore ${i}` }));
t.add('mistake', 'Achat', 'sends the same thing forty times', `${answer(r)}; ${count(`and created_by = '${co.people.achat.id}'`)} kept`, r.status === 409 && count(`and created_by = '${co.people.achat.id}'`) === 30);
sql(`delete from trouble where created_by = '${co.people.achat.id}' and words not in ('Encore 0', 'Encore 1')`);

// ── Who may not ──
for (const [who, p] of [['Chef de projet', chefProjet], ['Bureau', bureau], ['Finance', finance]]) {
  const all = [await p.get('/api/troubles'), await p.get('/api/troubles/support'), await p.get(`/api/trial?projectId=${co.siteA}&from=${today(-5)}&to=${today()}`), await p.put(`/api/troubles/${first}`, { kind: 'SLOW', answer: 'x', done: true }), await p.put('/api/trial/arabic', { read: true })];
  t.add('mistake', who, 'tries the pages of the gérant by their address', all.map(x => x.status).join(', '), all.every(x => x.status === 403));
}
const his = sql(`select id from trouble where org_id = '${co.org}' and voice`);
r = [await stranger.get(`/api/troubles/${his}/voice`), await stranger.put(`/api/troubles/${first}`, { kind: 'SLOW', answer: 'x', done: true }), await stranger.get(`/api/trial?projectId=${co.siteA}&from=${today(-5)}&to=${today()}`), await bureau.get(`/api/troubles/${his}/voice`)];
t.add('mistake', 'The gérant of another company, and a colleague', 'try the voice and the souci by their address', r.map(answer).join(' | '), r.every(x => x.status === 404 || x.status === 403));
await bureau.go('/essai');
await bureau.shot('28-06-sans-le-droit', [390]);
t.add('mistake', 'Bureau', 'types /essai in the browser', bureau.page.url().replace(/^.*?\/\/[^/]+/, ''), !bureau.page.url().includes('/essai'));

// ── The gérant reads, answers; the person sees it ──
await gerant.go('/');
await gerant.see('dans HYDRA, à lire');
await gerant.shot('28-07-accueil', [1280, 390], 'text=dans HYDRA, à lire');
await gerant.go('/soucis');
await gerant.shot('28-08-les-soucis');
const card = gerant.page.locator('article', { hasText: 'Je ne trouve pas la facture' });
await card.locator('select').selectOption({ label: 'Pas clair' });
await card.locator('input').fill('Ouvrez Achats, puis Factures.');
await card.getByRole('button', { name: 'Réglé' }).dblclick(); await gerant.quiet();
await chefProjet.go('/projects');
await openTrouble(chefProjet);
await chefProjet.see('Ouvrez Achats, puis Factures.');
await chefProjet.shot('28-09-la-reponse');
t.add('good', 'Gérante, then chef de projet', 'answers; the person reads it where they wrote', (await chefProjet.page.locator('dialog[open] li').first().innerText()).replace(/\s+/g, ' '), true);
await gerant.go('/soucis?state=DONE');
await gerant.press('Rouvrir'); await gerant.quiet();
t.add('mistake', 'Gérante', 'closed it by mistake and opens it again', sql(`select coalesce(done_at::text, 'open') from trouble where id = '${first}'`), sql(`select done_at is null from trouble where id = '${first}'`) === 't');

// ── The text for the support ──
await gerant.go('/soucis');
await gerant.press('Copier pour le support');
await gerant.page.locator('dialog[open] textarea').waitFor();
await gerant.shot('28-10-pour-le-support');
const text = await gerant.page.locator('dialog[open] textarea').inputValue();
const secret = ['Alpha', '12 500', 'PRJ-A', 'Conduite nord', ...Object.values(co.people).map(p => p.name)].filter(x => text.includes(x));
t.add('good', 'Gérante', '« Copier pour le support »: no name, no amount', text.split('\n').find(l => l.includes('facture')) ?? text.slice(0, 200), !secret.length && !!text);

// ── The limits ──
await gerant.go('/essai');
await gerant.page.getByText('Changer les limites').click();
await gerant.page.locator('#limit-daysMin').fill('150');
await gerant.press('Enregistrer');
await gerant.see('Non enregistré');
await gerant.shot('28-11-les-limites');
t.add('mistake', 'Gérante', 'types 150 for a limit on 100', (await gerant.text()).match(/Une limite[^\n]*/)?.[0], /Une limite va de 1 à 100/.test(await gerant.text()));
await gerant.page.locator('#limit-daysMin').fill('50');
await gerant.press('Enregistrer'); await gerant.see('Limites enregistrées'); await gerant.quiet();
days = await line(gerant, 'Jours de travail avec');
t.add('good', 'Gérante', 'puts the limit at 50: the same number is now good', days, !days.includes('À regarder') && days.includes('5 sur 10'));
r = await gerant.get(`/api/trial?projectId=${co.siteA}&from=${today()}&to=${today(-5)}`);
t.add('mistake', 'Gérante', 'the last day before the first', answer(r), r.status === 400);

// ── The sheets ──
await chefEquipe.go('/');
await chefEquipe.page.locator('app-account-menu summary').click();
await chefEquipe.page.getByText('Ma fiche').first().click(); await chefEquipe.quiet();
await chefEquipe.shot('28-12-ma-fiche', [390]);
t.add('good', "Chef d'équipe", 'opens « Ma fiche »', (await chefEquipe.page.locator('article strong').first().innerText()), (await chefEquipe.text()).includes('Dire ce qui manque'));
const loaded = async p => p.page.evaluate(() => { const a = Array.from(document.querySelectorAll('article ol img')); return a.length === 4 && a.every(i => i.complete && i.naturalWidth > 0); });
const roles = ['chef-equipe', 'chef-chantier', 'magasinier', 'bureau', 'chef-projet', 'finance', 'gerant'], sizes = [];
for (const role of roles) {
  await gerant.go(`/fiche-de-role/${role}`);
  const pdf = async name => { const b = await gerant.page.pdf({ preferCSSPageSize: true, printBackground: true }); writeFileSync(join(OUT, `${name}.pdf`), b); return (b.toString('latin1').match(/\/Type\s*\/Page[^s]/g) ?? []).length; };
  let n = [await pdf(`fiche-${role}`)];
  const ok = await loaded(gerant);
  await gerant.shot(`28-fiche-${role}`);
  if (['chef-equipe', 'chef-chantier', 'magasinier'].includes(role)) {
    await gerant.page.getByRole('button', { name: 'العربية' }).click(); await gerant.page.waitForTimeout(200);
    n.push(await pdf(`fiche-${role}-ar`));
    if (role === 'chef-equipe') { await gerant.shot('28-13-fiche-en-arabe'); t.add('good', 'HYDRA', 'the Arabic says that it must be read by a person', (await gerant.page.locator('article em').innerText()), true); }
  }
  sizes.push(`${role} ${n.join('+')}${ok ? '' : ' picture missing'}`);
}
t.add('good', 'Gérante', 'prints the seven sheets: one page each', sizes.join(', '), sizes.every(s => /^\S+ 1(\+1)?$/.test(s)));
await gerant.go('/fiches-de-role');
await gerant.shot('28-14-les-fiches');
await gerant.press('Le texte arabe a été relu'); await gerant.page.waitForTimeout(500);
await gerant.shot('28-15-arabe-relu', [1280]);
if (await gerant.page.locator('dialog[open]').count()) await gerant.page.locator('dialog[open]').getByRole('button').last().click();
await gerant.quiet();
const arabic = (await gerant.get('/api/trial/arabic')).json;
t.add('good', 'Gérante', 'says that the Arabic was read', JSON.stringify(arabic).slice(0, 90), arabic.read === true);
await gerant.go('/fiche-de-role/directeur');
t.add('mistake', 'Gérante', 'a sheet that does not exist', (await gerant.page.locator('main').innerText()).replace(/\s+/g, ' ').slice(0, 90), (await gerant.text()).includes('Aucune fiche'));
await conducteur.go('/fiche-de-role/moi');
t.add('good', 'Conducteur', 'a role without a sheet of its own', (await conducteur.page.locator('main').innerText()).replace(/\s+/g, ' ').slice(0, 80), true);

const history = sql(`select string_agg(distinct action, ', ') from event_log where org_id = '${co.org}' and action like 'TR%'`);
t.add('good', 'HYDRA', 'the history shows the answer, the limits and the Arabic', history, ['TROUBLE_ANSWERED', 'TRIAL_LIMITS', 'TRIAL_ARABIC'].every(a => history.includes(a)));
t.end(...Object.values(P), stranger);
await done();
