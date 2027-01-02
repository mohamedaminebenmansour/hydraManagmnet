/**
 * T436 (ROAD-15 step 16, docs/modules/line/verifier.md VF10 to VF13): the chef de projet accepts what the site laid. The entry opens on the right page at once; the simple stretches go in one press, each photo seen;
 * the one with a difference, the one with a remark and the one without a photo of its own stay apart, with the word that says why. Invented people and amounts only.
 *   node e2e/stories/436-stretches-together.mjs   (settings: top of lib.mjs). It ends with 1 when something is not as written.
 */
import { Table, done } from './lib.mjs';
import { sql, worked, world } from './finance-world.mjs';

const t = new Table('436-morceaux'), SIZES = [1440, 390], w = await world('SOC-G Travaux'), { co } = w;
await worked(w);
const who = w.chefProjet, page = who.page, list = `/avancement?chantier=${co.siteA}&vue=verifier`;
const say = (from, to, quantity = to - from, more = {}) => w.say(`Pose ${from} à ${to} m`, { articleId: w.article.pipe, quantity, uom: 'ML', place: { lineId: w.line, step: 'Pose', fromPk: from, toPk: to, pictured: true }, ...more });
const laid = () => Number(sql(`select coalesce(sum(done_quantity), 0) from site_work_done where project_id = '${co.siteA}' and contract_id = '${w.contract}' and article_key = '${w.article.pipe}'`));
const good = (did, says, right) => t.add('good', 'Chef de projet', did, says, right), odd = (did, says, right) => t.add('mistake', 'Chef de projet', did, says, right);

// ── 1. The first one: from « Saisies » straight to its page ───────────────────────────────
const first = await say(108, 114);
let presses = 0;
const press = async (name, role = 'button') => { presses++; await page.getByRole(role, { name, exact: typeof name === 'string' }).first().click(); await who.quiet(); };
await who.go(`/terrain/${first}`);
await who.see('Vérifier un morceau');
good('an entry with a place opens on the right page at once', new URL(page.url()).pathname, page.url().endsWith(`/morceau/${first}`));
await who.shot('436-1-un-morceau', SIZES);
await page.getByRole('link', { name: 'Voir la saisie' }).click(); await who.quiet();
good('the entry itself stays one press away, without going round in circles', new URL(page.url()).pathname, page.url().includes(`/terrain/${first}`));
await who.go(`/morceau/${first}`);
await page.getByRole('radio', { name: /ST-1/ }).click(); await who.quiet();
await press(/^Accepter/);
await who.see('Morceau accepté');
good('he laid 6 m more', `${laid()} m`, laid() === 114);

// ── 2. A day of work: four simple ones, three that are not ─────────────────────────────────
const simple = [await say(114, 120), await say(120, 126), await say(126, 138), await say(138, 150)];
const far = await say(150, 156, 9), noted = await say(156, 162, 6, { note: 'Un tuyau est fendu, je le montre' });
await say(110, 114, 4);
await who.go(list);
await who.see('4 morceaux simples');
await who.shot('436-2-ensemble', SIZES);
const text = await who.text();
good('four go together', text.match(/\d morceaux simples[^\n]*/)?.[0], text.includes('4 morceaux simples'));
odd('9 m said where there are 6: it stays apart and says why', text.match(/[^\n]*le plan donne[^\n]*/)?.[0], /le plan donne 6 ML, vous acceptez 9/i.test(text));
odd('a remark of the site is read by a person', text.match(/[^\n]*remarque[^\n]*/)?.[0], text.includes('Le chantier a écrit une remarque'));
odd('metres already counted are not taken again', text.match(/[^\n]*déjà comptés ici[^\n]*/)?.[0], text.includes('Des mètres sont déjà comptés ici'));
await page.setViewportSize({ width: 390, height: 844 });
await who.go(list); await who.see('4 morceaux simples');
const early = await page.getByText(/Regardez encore/).first().innerText().catch(() => '');
odd('no press before each photo was on the screen', early, /Regardez encore/.test(early));
for (const s of simple) { await page.locator(`app-stretch-group li:has(a[href*="${s}"]) img`).evaluate(e => e.scrollIntoView({ block: 'center' })); await page.waitForTimeout(900); }
presses = 0;
await press('Accepter les 4 morceaux');
await who.see('4 morceaux acceptés');
good('one press for four', `${presses} press, ${laid()} m`, presses === 1 && laid() === 150);
await who.shot('436-3-apres', SIZES);
good('each one keeps its own decision, with a name', sql(`select count(*) from lin_check where project_id = '${co.siteA}'`), sql(`select count(*) from lin_check where project_id = '${co.siteA}'`) === '5');
await who.go(`/morceau/${far}`); await page.locator('[aria-busy=false]').waitFor();
odd('the one with a difference asks for a reason', (await who.text()).match(/[^\n]*le plan donne[^\n]*/)?.[0], (await who.text()).includes('le plan donne 6'));
await who.shot('436-4-un-ecart', SIZES);
void noted;

const bad = t.end(who);
await done();
process.exit(bad ? 1 : 0);
