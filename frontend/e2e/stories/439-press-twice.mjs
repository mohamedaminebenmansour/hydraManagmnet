/**
 * T439 (ROAD-15 step 19): the whole month of a subcontractor, where EVERY saving is sent twice at the same moment, as a person who presses twice or a network that repeats. Each thing must exist once, and his account be
 * the one written by hand. A second answer may be a refusal; two different things made from one press is a fault.
 *   node e2e/stories/439-press-twice.mjs        ALL=1 writes every pair of answers, not only the doubtful ones
 */
import { Person, Phone, Table, done, id } from './lib.mjs';
import { EXPECTED as X, account, must, same, settled, sql, world } from './finance-world.mjs';

const t = new Table('439-press-twice'), pairs = new Map(), short = p => p.split('?')[0].replace(/[0-9a-f]{8}-[0-9a-f-]{27}/g, '{id}');
let on = false;
/** Two times the same, together. The one that was accepted is given to the story; both are kept for the table. */
for (const who of [Person, Phone]) {
  const once = who.prototype.call;
  who.prototype.call = async function (method, path, ...more) {
    if (!on || method === 'GET' || path.includes('sign-in')) return once.call(this, method, path, ...more);
    if (this instanceof Person) more = [more[0], { ...more[1], 'X-Press': id() }];   // what the page writes
    const [a, b] = await Promise.all([once.call(this, method, path, ...more), once.call(this, method, path, ...more)]);
    const ids = r => r.json?.id ?? r.json?.movementId ?? r.json?.documentId ?? null, ok = r => r.status < 300, k = `${method} ${short(path)}`;
    const fault = a.status >= 500 || b.status >= 500 ? 'error 500' : ok(a) && ok(b) && method === 'POST' && ids(a) && ids(a) !== ids(b) ? 'two things made' : '';
    const line = pairs.get(k) ?? { n: 0, says: new Set(), faults: new Set() }; pairs.set(k, line);
    line.n++; line.says.add([a, b].map(r => `${r.status}${r.code ? ' ' + r.code : ''}`).sort().join(' + ')); if (fault) line.faults.add(fault + ([a, b].find(r => r.status >= 500)?.text.slice(0, 160) ?? ''));
    return ok(a) && !(ok(b) && a.text.includes('"duplicate"')) ? a : b;
  };
}
const w = await world('SOC-T Travaux'); on = true;
let stop = null; try { await settled(w); } catch (e) { stop = e; }
on = false;
for (const [k, l] of [...pairs].sort()) if (process.env.ALL || l.faults.size) t.add('press twice', k, `${l.n} times`, `${[...l.says].join(' ; ')}${l.faults.size ? ' | ' + [...l.faults].join(' ; ') : ''}`, !l.faults.size);
t.add('press twice', 'the whole month', 'goes to its end', stop ? stop.message : 'yes', !stop);
if (!stop) {
  const { account: a } = await account(w), org = w.co.org, n = q => Number(sql(q.replaceAll('$', `'${org}'`)));
  for (const [what, seen, right] of [['work HT', a.works, X.ht], ['kept as a guarantee', a.retention, X.kept], ['supplied', a.supplied, X.supplied], ['paid for him', a.paidForHim, X.forHim], ['days late', a.late, X.late],
    ['due', a.due, X.due], ['paid', a.paid, X.advance + X.left], ['left', a.left, 0]]) t.add('his account', what, `by hand ${right}`, String(seen), same(seen, right));
  for (const [what, q, right] of [['payments', "select count(*) from cash_movement where org_id = $ and movement_type = 'OUT'", 3], ['invoices', "select count(*) from facture where org_id = $", 1], ['papers of the month', 'select count(*) from sub_attachment where org_id = $', 1],
    ['orders', 'select count(*) from purchase_order where org_id = $', 1], ['deductions', 'select count(*) from sub_charge where org_id = $', 6],
    ['bons', 'select count(*) - count(distinct number) from payment_voucher where org_id = $', 0], ['entries of the site', "select count(*) from site_entry where org_id = $", 5]]) {
    let seen; try { seen = n(q); } catch (e) { seen = e.message.split('\n').find(l => /ERROR/.test(l)) ?? e.message; } t.add('counted once', what, `by hand ${right}`, String(seen), seen === right);
  }
}
const bad = t.end(); await done(); process.exit(bad ? 1 : 0);
