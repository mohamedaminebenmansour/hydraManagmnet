/**
 * T416 (docs/core/UPDATE-PROOF.md): on a database just updated, every page opens, for every company, with what it already holds.
 * The gérant of each company opens every page, and the page of one real thing of each kind; then each role of the company with the most roles opens every link of its own menu; then the phone reads its pages.
 *   PGDATABASE=<copy of the updated database> node e2e/stories/416-every-page.mjs      SIZE=390 for the width of a phone, ONLY=stock for the pages of the gérants that begin so
 * It gives the people of that copy a password of its own: never on a real database, always on a copy. It ends with 1 when a page does not open.
 */
import { readFileSync } from 'node:fs';
import { open, done, Person, Phone, sql, SECRET, Table } from './lib.mjs';

const t = new Table('416-every-page'), size = { width: Number(process.env.SIZE ?? 1440), height: 900 }, SIDE = Number(process.env.SIDE ?? 5);
if (sql("select count(*) from pg_extension where extname = 'pgcrypto'") === '0') sql('create extension pgcrypto');
sql(`update app_user set password_hash = '${sql(`select crypt('${SECRET}', gen_salt('bf', 6))`)}', must_change_password = false where is_active`);
const rows = text => sql(text).split('\n').filter(Boolean).map(l => l.split('|'));

// ── The pages, read in the code: a page of a part carries the address of the part ─────────
const pages = [];
let part = '';
for (const m of readFileSync(new URL('../../src/app/app.pages.ts', import.meta.url), 'utf8').matchAll(/^( +)\{ path: '([^']*)'/gm)) {
  if (m[1].length === 2) part = m[2];
  const path = m[1].length === 2 ? m[2] : [part, m[2]].filter(Boolean).join('/');
  if (!path.includes('*') && !pages.includes(path)) pages.push(path);
}
/** One real thing of the company for an address with a name in it. */
const one = (table, more = '', col = 'id') => org => sql(`select ${col} from ${table} where org_id = '${org}' ${more} limit 1`);
const THINGS = [
  ['dossier/:kind/:id', org => { const id = one('cash_movement')(org); return id && `dossier/paiement/${id}`; }],
  ['projects/:id/articles/:articleId', org => one('project_article', '', "'projects/' || project_id || '/articles/' || id")(org)],
  ['projects/:projectId/folders/:folderId', org => sql(`select 'projects/' || project_id || '/folders/' || f.id from doc_folder f join project p on p.id = f.project_id where p.org_id = '${org}' limit 1`)],
  ['fiches/:projectId/:day', org => one('site_day', '', "'fiches/' || project_id || '/' || day")(org)], ['rapport/:projectId/:month', org => one('site_day', '', "'rapport/' || project_id || '/' || to_char(day, 'YYYY-MM')")(org)],
  ['clotures/:month', () => `clotures/${new Date().toISOString().slice(0, 7)}`], ['fiche-de-role/:role', () => 'fiche-de-role/moi'],
  ['qui-bloque/:who', one('app_user', 'and is_owner')], ['tickets/:id', one('ticket')], ['projects/:id', one('project', "and kind = 'CHANTIER'")], ['documents/:id', one('document')], ['roles/:id', () => sql("select id from role where org_id is null limit 1")],
  ['processes/builder/:id', one('process_template')], ['processes/:id', one('process_instance')], ['processus/etapes/:stepInstanceId/validation', org => sql(`select s.id from process_step_instance s join process_instance i on i.id = s.instance_id where i.org_id = '${org}' and i.subject_type = 'CASH_MOVEMENT' limit 1`)],
  ['sous-traitants/:id', one('sub_contract')], ['marches/:id', one('mkt_market')], ['tresorerie/caisses/', one('cash_pot')], ['tresorerie/operations/', one('cash_movement', "and status = 'DRAFT'")], ['tresorerie/parties/', one('party')],
  ['terrain/:id', one('site_entry')], ['engins/:id', one('site_resource', "and kind = 'MACHINE'")], ['morceau/:id', one('site_entry', "and kind = 'WORK' and status = 'PENDING' and exists (select 1 from lin_seen n where n.id = site_entry.id)")], ['stock/chez-qui/', one('stock_location', "and type = 'HOLDER' and project_id is not null")], ['stock/articles/', one('stock_item')],
  ['stock/commandes/:id/modifier', one('purchase_order', "and status = 'DRAFT'")], ['stock/commandes/', one('purchase_order')], ['stock/devis/', one('supplier_quote')], ['stock/a-comparer/', one('price_request')], ['stock/receptions/', one('bon_livraison')], ['stock/factures/', one('facture')],
];
const real = (path, org) => {
  if (!path.includes(':')) return path;
  const thing = THINGS.find(([p]) => path.startsWith(p)), id = thing?.[1](org);
  return !id ? null : id.includes('/') ? id : path.replace(/:[A-Za-z]+/, id);
};

/** One person opens these pages; what a page asks and does not get, what breaks in the browser, and the words of a page that could not read. */
async function walk(who, paths) {
  const p = await Person.signIn(who, size), bad = [];
  let at = '', opened = 0, closed = 0;
  p.page.on('response', r => { if (r.url().includes('/api/') && r.status() >= 400) bad.push(`${at}: ${r.status()} ${new URL(r.url()).pathname}`); });
  p.page.on('pageerror', e => bad.push(`${at}: ${e.message.slice(0, 120)}`));
  for (const path of paths) {
    at = `/${path}`;
    await p.page.goto(at);
    await p.page.waitForLoadState('networkidle');
    if (p.page.url().includes('sans-droit')) { closed++; continue; }
    opened++;
    const words = await p.page.locator('body').innerText();
    if (/Impossible de|n'a pas pu être|Page introuvable|\{\{/.test(words)) bad.push(`${at}: « ${words.match(/[^\n]*(Impossible de|n'a pas pu être|Page introuvable|\{\{)[^\n]*/)[0].slice(0, 100)} »`);
  }
  await p.context.close();
  return { opened, closed, bad: [...new Set(bad)] };
}
const email = (org, more) => rows(`select u.email, u.full_name from app_user u where u.org_id = '${org}' and u.is_active ${more} limit 1`).map(([e, name]) => ({ email: e, name }))[0];

// ── Every company, by its gérant; then every role, by its own menu ────────────────────────
await open();
const jobs = [];
for (const [org, name] of rows('select id, name from organization order by created_at')) {
  const boss = email(org, 'and u.is_owner');
  if (!boss) continue;
  const all = pages.filter(p => p.startsWith(process.env.ONLY ?? '')).map(p => real(p, org)), paths = all.filter(p => p !== null);
  jobs.push(async () => { const r = await walk(boss, paths); t.add('company', name, `${r.opened} pages opened by the gérant, ${all.length - paths.length} need a thing that this company does not have, ${r.closed} closed`, r.bad.join(' | ') || 'every page opens', !r.bad.length); });
}
const [[rich]] = rows('select u.org_id, count(distinct r.role_id) from app_user u join user_role r on r.user_id = u.id where u.is_active group by 1 order by 2 desc limit 1');
if (!process.env.ONLY) for (const [role] of rows(`select distinct r.code from user_role ur join role r on r.id = ur.role_id join app_user u on u.id = ur.user_id where u.org_id = '${rich}' and u.is_active order by 1`)) {
  jobs.push(async () => {
    const who = email(rich, `and not u.is_owner and exists (select 1 from user_role ur join role r on r.id = ur.role_id where ur.user_id = u.id and r.code = '${role}')`);
    if (!who) return;
    const look = await Person.signIn(who, { width: 1440, height: 900 });
    await look.go('/');
    const links = [...new Set(await look.page.locator('nav a[href^="/"]').evaluateAll(a => a.map(x => x.getAttribute('href').split('?')[0].slice(1))))];
    await look.context.close();
    const r = await walk(who, links);
    t.add('role', role, `${r.opened} links of his menu`, r.bad.join(' | ') || (r.closed ? `${r.closed} closed` : 'every page opens'), !r.bad.length && !r.closed);
  });
}
// ── The phone reads what was there before the update ──────────────────────────────────────
for (const [org, name] of rows("select distinct o.id, o.name from organization o join app_user u on u.org_id = o.id join user_role ur on ur.user_id = u.id join role r on r.id = ur.role_id where r.code = 'CHEF_CHANTIER'")) jobs.push(async () => {
  const phone = await Phone.signIn(email(org, "and exists (select 1 from user_role ur join role r on r.id = ur.role_id where ur.user_id = u.id and r.code = 'CHEF_CHANTIER')"));
  const said = [];
  for (const path of ['start', 'entries', 'places', 'money']) { const r = await phone.call('GET', `/api/mobile/${path}`); if (r.status >= 400) said.push(`${path} ${r.status} ${r.code}`); if (r.status < 300) said.ok = (said.ok ?? 0) + 1; }
  t.add('phone', name, `${said.ok} pages read`, said.join(' | ') || 'all read', !said.length && said.ok >= 3);
});
await Promise.all(Array.from({ length: SIDE }, async () => { while (jobs.length) await jobs.shift()(); }));
const faults = t.end();
await done();
process.exit(faults ? 1 : 0);
