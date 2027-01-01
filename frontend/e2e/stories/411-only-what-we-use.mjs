/**
 * T411 (docs/modules/organization/modules.md): a company puts aside what it does not use, one part after the other. Each time, every page of HYDRA is opened: it works, or it says that it is closed.
 * Never a page that asks a closed door. Then all comes back with its data. Invented people and things only.
 *   node e2e/stories/411-only-what-we-use.mjs   (settings: top of lib.mjs; SHOTS=no takes no picture; WALK=no opens no page). It ends with 1 when something is not as written.
 */
import { readFileSync } from 'node:fs';
import { Person, Phone, Table, company, done, id, must, sql } from './lib.mjs';

const t = new Table('411-modules'), SHOTS = process.env.SHOTS !== 'no', SIZES = [390, 1440];
const good = (who, did, says, right) => t.add('good', who, did, says, right), odd = (who, did, says, right) => t.add('mistake', who, did, says, right);
const menu = async p => { await p.go('/'); return [...new Set(await p.page.locator('nav a[href^="/"]').evaluateAll(a => a.map(x => x.getAttribute('href').split('?')[0])))]; };
const CODES = ['SITE', 'TICKET', 'MACHINE', 'QUALITY', 'LETTER', 'MARKET', 'SUBCONTRACT', 'PURCHASE', 'STOCK', 'CASH', 'COST', 'CONTROLE'];

// ── One part aside, by its button ─────────────────────────────────────────────────────────
const co = company('SOC-A'), { people } = co;
const [boss, keeper, phone] = await Promise.all([Person.signIn(people.gerant), Person.signIn(people.magasin), Phone.signIn(people.chefChantier)]);
const whole = await menu(boss), his = await menu(keeper);
await boss.go('/entreprise');
await boss.page.getByRole('link', { name: 'Ce que nous utilisons' }).click();
await boss.see('12 sur 12 utilisés');
if (SHOTS) await boss.shot('411-tout', SIZES);
const card = name => boss.page.getByRole('listitem', { name, exact: true });
const aside = async name => { await card(name).getByRole('button', { name: 'Mettre de côté' }).click(); await boss.see('Rien n\'est effacé.'); };
await aside('Stock');
if (SHOTS) await boss.shot('411-question', SIZES);
await boss.press('Annuler');
good('Gérante', 'gives up at the question: nothing changes', '', must(await boss.get('/api/modules')).every(m => m.enabled));
await aside('Stock');
await boss.press('Oui, mettre de côté');
await boss.see('11 sur 12 utilisés');
if (SHOTS) await boss.shot('411-sans-stock', SIZES, 'li.off');
const less = await menu(boss), hisLess = await menu(keeper);
good('Gérante', `the menu at once: ${whole.length} links, then ${less.length}`, whole.filter(x => !less.includes(x)).join(' '), less.length < whole.length && !less.some(x => x.startsWith('/stock/stocks')));
good('Magasinier', `signed in before, and his menu follows: ${his.length} links, then ${hisLess.length}`, his.filter(x => !hisLess.includes(x)).join(' '), hisLess.length < his.length);
const refused = await keeper.get('/api/stock/balances');
odd('Magasinier', 'asks the server without the menu', refused.says, refused.status === 403 && refused.code === 'MODULE_OFF' && refused.says.includes('« Stock »'));
await keeper.go('/stock/stocks');
odd('Magasinier', 'opens an old link', (await keeper.text()).match(/Cette page[^\n]*/)?.[0], (await keeper.text()).includes('mis cette partie de côté'));
if (SHOTS) await keeper.shot('411-ancien-lien', SIZES);

// ── The phone ─────────────────────────────────────────────────────────────────────────────
must(await boss.put('/api/modules/SITE', { enabled: false }), 'site off');
const work = { id: id(), projectId: co.siteA, kind: 'WORK', capturedAt: new Date(Date.now() - 60_000).toISOString(), text: 'Tranchée', files: 1 };
const kept = must(await phone.send(work), 'send').results[0];
odd('Chef chantier', 'sends work of a part put aside: it stays on his phone', `${kept.state} ${kept.code}`, kept.state === 'retry' && sql(`select count(*) from site_entry where id = '${work.id}'`) === '0');
must(await boss.put('/api/modules/SITE', { enabled: true }), 'site on');
const sent = must(await phone.send(work), 'send again').results[0];
good('Chef chantier', 'the part is back: the same entry leaves', sent.state, sql(`select count(*) from site_entry where id = '${work.id}'`) === '1');

// ── Back ──────────────────────────────────────────────────────────────────────────────────
await boss.go('/entreprise/modules');
await card('Stock').getByRole('button', { name: 'Remettre' }).click();
await boss.see('12 sur 12 utilisés');
const items = must(await keeper.get('/api/stock/items'), 'items');
good('Magasinier', 'on again: his articles are where they were', `${(items.items ?? items).length} articles`, (items.items ?? items).length === 2 && (await menu(keeper)).length === his.length);

// ── The smallest company: one chantier, its phone and its money ───────────────────────────
for (const c of CODES.filter(x => !['SITE', 'CASH', 'SUBCONTRACT'].includes(x))) must(await boss.put(`/api/modules/${c}`, { enabled: false }), c);
const small = await menu(boss);
good('Gérante', `three parts kept: ${whole.length} links become ${small.length}`, small.join(' '), small.length < less.length && !small.some(x => /^\/(stock|marches|courriers|engins|essais|couts)/.test(x)));
if (SHOTS) { await boss.go('/'); await boss.shot('411-petite-entreprise', SIZES); await boss.go('/entreprise/modules'); await boss.shot('411-trois-parties', SIZES); }

// ── Every page, with each part aside in its turn ──────────────────────────────────────────
if (process.env.WALK !== 'no') {
  const plain = [...readFileSync(new URL('../../src/app/app.pages.ts', import.meta.url), 'utf8').matchAll(/^ {2}\{ path: '([^':]*)'/gm)].map(m => `/${m[1]}`);
  const left = ['', ...CODES], seen = {};
  await Promise.all(Array.from({ length: Number(process.env.SIDE ?? 7) }, async () => {
    while (left.length) {
      const code = left.shift(), mine = company(`SOC-${code || 'TOUT'}`), one = await Person.signIn(mine.people.gerant), bad = [];
      const wait = one.page;
      if (code) must(await one.put(`/api/modules/${code}`, { enabled: false }), code);
      let at = '';
      wait.on('response', r => { if (r.url().includes('/api/') && r.status() >= 400) bad.push(`${at} ${r.status()} ${new URL(r.url()).pathname}`); });
      let closed = 0;
      for (const path of [...plain, `/projects/${mine.siteA}`, `/projects/${mine.siteA}/tableau`, `/sous-traitants/${mine.contracts.st1}`, `/tresorerie/parties/${mine.st1}`]) { at = path; await one.page.goto(path); await one.page.waitForLoadState('networkidle'); if (one.page.url().includes('sans-droit')) closed++; }
      seen[code] = bad;
      (code ? good : odd)('Gérante', code ? `« ${code} » aside: ${plain.length + 4} pages opened, ${closed} say that they are closed` : `all parts: ${plain.length + 4} pages opened`, [...new Set(bad)].filter(b => !code || !seen['']?.includes(b)).join(' | ') || 'no closed door is asked', code ? closed > 0 && bad.filter(b => !seen['']?.includes(b)).length === 0 : closed === 0);
      if (one.errors.length) t.add('page', 'Gérante', code, one.errors.join(' | '), false);
      await one.context.close();
    }
  }));
}
const faults = t.end(boss, keeper);
await done();
process.exit(faults ? 1 : 0);
