/**
 * T438 (ROAD-15 step 18): every page on a phone of 360 px, then with the text twice as large, then with the keyboard only. It measures what a person would miss: a page wider than the phone, words cut, a control the keyboard cannot reach or
 * that does not show where it is, and words too pale to read in the sun (4.5 to 1; 3 to 1 for large words and for a button that is off).
 *   node e2e/stories/438-small-large-keyboard.mjs      PAGES=/a,/b plays some pages; WHO=finance another role; PIC=1 takes the pictures. It ends with 1 when something is found.
 */
import { join } from 'node:path';
import { OUT, Person, Table, done } from './lib.mjs';
import { must, pay, settled, sql, world } from './finance-world.mjs';

const t = new Table('438-petit-grand-clavier'), PIC = process.env.PIC, WHO = process.env.WHO ?? 'gerant';
/** ORG: a company already made by a story is read again, nothing is written in it. */
const org = process.env.ORG, w = org ? null : await settled(await world('SOC-W Travaux'));
if (w) must(await pay(w, { amount: 320, partyId: w.co.supplier, paymentRef: 'V-300', label: 'Coudes' }), 'a payment that waits');
const ORG = org ?? w.co.org, one = q => sql(q.replaceAll('$', `'${ORG}'`)).split('\n')[0];
const person = org ? (([email, name]) => ({ email, name }))(one(`select email || '|' || full_name from app_user where org_id = $ and email like '${WHO}.%'`).split('|')) : w.co.people[WHO];
const site = one('select id from project where org_id = $ order by code limit 1'), contract = one('select id from sub_contract where org_id = $ order by created_at limit 1');
const PAGES = process.env.PAGES?.split(',') ?? [...'/ /a-ecouter /a-reclamer /a-regarder /arrets /audit /avancement /besoins /ce-soir /clotures /controle /courriers /couts /couts/depenses /deux-preuves /engins /entreprise /essai /essais /essais-chantier /evenements /fiches /heures /ma-caisse /marches /mes-actions /mise-en-route /papiers /pointage /processus /projects /qui-bloque /reunion /roles /semaine /sous-traitants /stock /stock/a-comparer /stock/a-valoriser /stock/agrements /stock/articles /stock/chez-qui /stock/commandes /stock/devis /stock/emplacements /stock/factures /stock/fournisseurs /stock/mouvements /stock/non-pose /stock/rapprochement /stock/receptions /stock/sorties /stock/stocks /tableau-de-bord /terrain /tickets /travaux-en-plus /tresorerie/a-expliquer /tresorerie/a-payer /tresorerie/avances /tresorerie/bons /tresorerie/caisses /tresorerie/comptages /tresorerie/ecarts /tresorerie/etat-comptes /tresorerie/ou-va-argent /tresorerie/parties /tresorerie/prevision /tresorerie/reglages-paiement /tresorerie/releves /tresorerie/retenues /users'.split(' '),
  `/projects/${site}`, `/sous-traitants/${contract}`, `/sous-traitants/${contract}?onglet=attachements`, `/sous-traitants/${contract}?onglet=deductions`, `/stock/factures/${one('select id from facture where org_id = $ limit 1')}`, `/stock/commandes/${one('select id from purchase_order where org_id = $ limit 1')}`,
  `/tresorerie/operations/${one("select id from cash_movement where org_id = $ and facture_id is not null limit 1")}`, `/tresorerie/caisses/${one('select id from cash_pot where org_id = $ limit 1')}`, '/tresorerie/operations/new?type=OUT', '/stock/commandes/new', '/stock/factures/new', '/stock/devis/new', '/stock/sorties/new', '/stock/mouvements/new', '/stock/receptions/new', '/tickets/new', '/besoins?nouveau=1', '/arrets?nouveau=1', '/fiches?nouveau=1', '/avancement?dire=1', '/avancement?vue=verifier', '/terrain?nouveau=CASH'];

/** In the page. large: every written word is made twice as large first, as the setting of a browser does. */
const look = ({ large }) => {
  const shown = e => { const r = e.getBoundingClientRect(), s = getComputedStyle(e); return r.width > 1 && r.height > 1 && s.visibility !== 'hidden' && s.clipPath === 'none' && !e.closest('[aria-hidden=true], [inert], .cdk-visually-hidden') && e.checkVisibility({ opacityProperty: true }); };
  const own = e => [...e.childNodes].filter(n => n.nodeType === 3).map(n => n.textContent.trim()).join(' ').trim(), name = e => `${e.tagName.toLowerCase()}${typeof e.className === 'string' && e.className ? '.' + e.className.trim().split(/\s+/)[0] : ''} « ${(e.innerText ?? e.value ?? '').trim().replace(/\s+/g, ' ').slice(0, 40)} »`;
  const all = [...document.querySelectorAll('body *')];
  if (large && !document.body.dataset.large) { document.body.dataset.large = '1'; for (const [e, size] of all.filter(e => own(e) || e.matches('input, select, textarea, button')).map(e => [e, parseFloat(getComputedStyle(e).fontSize)])) e.style.setProperty('font-size', `${size * 2}px`, 'important'); }
  const root = document.documentElement, found = [], scrolls = e => { for (let p = e.parentElement; p; p = p.parentElement) if (/auto|scroll/.test(getComputedStyle(p).overflowX) && p.scrollWidth > p.clientWidth + 1) return true; return false; };
  const wide = root.scrollWidth - root.clientWidth;
  if (wide > 1) found.push(['wide', `${wide} px: ${all.filter(e => shown(e) && e.getBoundingClientRect().right > root.clientWidth + 1 && !scrolls(e) && e.parentElement.getBoundingClientRect().right <= root.clientWidth + 1).slice(0, 3).map(e => `${e.parentElement.tagName.toLowerCase()}.${e.parentElement.className} > ${name(e)}`)}`]);
  for (const e of all) {
    if (!own(e) || !shown(e)) continue;
    const r = e.getBoundingClientRect(), s = getComputedStyle(e);
    if ((r.right > root.clientWidth + 2 || r.left < -2) && !scrolls(e) && wide <= 1) found.push(['outside', name(e)]);
    for (let p = e; p && p !== document.body; p = p.parentElement) {
      const c = getComputedStyle(p), b = p.getBoundingClientRect();
      if (c.overflowX !== 'visible' && !/auto|scroll/.test(c.overflowX + c.overflowY)) { const range = document.createRange(); range.selectNodeContents(e); const q = range.getBoundingClientRect(); if ((q.right > b.right + 2 || q.bottom > b.bottom + 4) && c.textOverflow !== 'ellipsis') found.push(['cut', `${name(e)} in ${name(p).split(' ')[0]}`]); break; }
      if (/auto|scroll/.test(c.overflowX + c.overflowY)) break;
    }
    if (s.textOverflow === 'ellipsis' && s.overflowX !== 'visible' && e.scrollWidth > e.clientWidth + 1 && !e.title && !e.closest('[title]')) found.push(['dots', name(e)]);
    if (large) continue;
    const rgb = c => { const m = c.match(/[\d.]+/g)?.map(Number) ?? [0, 0, 0, 0]; return c.startsWith('color(') ? [m[0] * 255, m[1] * 255, m[2] * 255, m[3] ?? 1] : [m[0], m[1], m[2], m[3] ?? 1]; }, over = (a, b) => [0, 1, 2].map(i => a[i] * a[3] + b[i] * (1 - a[3])).concat(1);
    const chain = []; let picture = false; for (let p = e; p; p = p.parentElement) { chain.unshift(p); if (getComputedStyle(p).backgroundImage !== 'none') picture = true; }
    if (picture) continue;
    let back = [255, 255, 255, 1], behind = back, fade = 1;
    for (const p of chain) { const c = getComputedStyle(p), o = Number(c.opacity); if (o < 1) { if (fade === 1) behind = back; fade *= o; } back = over(rgb(c.backgroundColor), back); }
    const ink = over(rgb(s.color), back), seen = a => over([...a.slice(0, 3), fade], behind), lum = a => a.slice(0, 3).map(v => (v /= 255) <= .03928 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4).reduce((n, v, i) => n + v * [.2126, .7152, .0722][i], 0);
    const [hi, lo] = [lum(seen(ink)), lum(seen(back))].sort((a, b) => b - a), ratio = (hi + .05) / (lo + .05), px = parseFloat(s.fontSize), off = e.closest(':disabled, [aria-disabled=true], .p-disabled');
    if (ratio < (off || px >= 24 || px >= 18.6 && s.fontWeight >= 700 ? 3 : 4.5) - .05) found.push(['pale', `${name(e)} ${ratio.toFixed(1)} to 1${off ? ', off' : ''}`]);
  }
  if (!large) for (const e of all) {
    if (getComputedStyle(e).cursor !== 'pointer' || !shown(e) || e.parentElement && getComputedStyle(e.parentElement).cursor === 'pointer') continue;
    const can = 'a[href], button, input, select, textarea, summary, [tabindex]:not([tabindex="-1"]), label';
    if (!e.closest(can) && !e.querySelector(can)) found.push(['mouse only', name(e)]);
  }
  return [...new Map(found.map(f => [f.join(), f])).values()];
};
/** Tab through the page: each stop must show where it is. */
async function keys(page, most = 45) {
  const bad = [], seen = new Set();
  await page.evaluate(() => { document.activeElement?.blur(); window.scrollTo(0, 0); });
  for (let i = 0; i < most; i++) {
    await page.keyboard.press('Tab');
    const s = await page.evaluate(() => {
      const e = document.activeElement; if (!e || e === document.body) return null;
      const id = e.dataset.n ??= String(window.stops = (window.stops ?? 0) + 1), r = e.getBoundingClientRect();
      const ring = p => { const c = getComputedStyle(p); return c.outlineStyle !== 'none' && parseFloat(c.outlineWidth) >= 2 || c.boxShadow !== 'none' && /0px 0px 0px [1-9]/.test(c.boxShadow); };
      let p = e, ok = false; for (let n = 0; p && n < 4; n++, p = p.parentElement) ok ||= ring(p);
      if (!ok && e.matches('input')) ok = [...(e.parentElement?.querySelectorAll('*') ?? [])].some(ring);
      return { id, ok, hidden: r.width > 1 && (r.bottom < 0 || r.top > innerHeight), name: `${e.tagName.toLowerCase()}.${String(e.className).split(' ')[0]} « ${(e.getAttribute('aria-label') ?? e.innerText ?? '').trim().replace(/\s+/g, ' ').slice(0, 40)} »` };
    });
    if (!s || seen.has(s.id)) break;
    seen.add(s.id);
    if (s.name.startsWith('a.skip')) continue;          // it is out of sight until the keyboard is on it: its coming is the mark
    if (!s.ok) bad.push(['no mark', s.name]); else if (s.hidden) bad.push(['mark out of sight', s.name]);
  }
  return bad;
}

const queue = [...PAGES], rows = [];
await Promise.all(Array.from({ length: 4 }, async () => {
  const p = await Person.signIn(person, { width: 360, height: 740 });
  for (let path; (path = queue.shift());) {
    const short = path.replace(/[0-9a-f-]{36}/, ':id');
    try {
      await p.go(path);
      const small = await p.page.evaluate(look, { large: false }); if (PIC) await p.page.screenshot({ path: join(OUT, `438${short.replace(/\W+/g, '-')}-360.png`) });
      const tab = await keys(p.page); await p.page.waitForTimeout(400);          // a calendar that the keyboard opened has time to leave
      await p.page.evaluate(() => window.scrollTo(0, 0)); const large = await p.page.evaluate(look, { large: true }); if (PIC) await p.page.screenshot({ path: join(OUT, `438${short.replace(/\W+/g, '-')}-360-x2.png`) });
      rows.push({ short, small, large, tab });
    } catch (e) { rows.push({ short, small: [['not played', e.message.split('\n')[0]]], large: [], tab: [] }); }
  }
}));
const LIST = (what, found) => { const by = Map.groupBy(found, f => f[0]); return [...by].map(([k, l]) => `${k} ${l.length}: ${l.slice(0, process.env.ALL ? 99 : 3).map(f => f[1]).join(' ; ')}`).join(' | '); };
for (const r of rows.sort((a, b) => a.short.localeCompare(b.short))) for (const [what, found] of [['360 px', r.small], ['text twice as large', r.large], ['keyboard', r.tab]]) t.add('good', what, r.short, LIST(what, found) || 'nothing cut, nothing pale, nothing out of reach', !found.length);
const bad = t.end();
await done();
process.exit(bad ? 1 : 0);
