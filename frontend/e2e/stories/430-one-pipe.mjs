/**
 * T430 (ROAD-15 step 10): one pipe from the order to the payment: ordered, delivered, stored, given, laid, on his account, paid. Received = laid + given back + left + explained.
 * Then the same amount is read on his account, « À payer », « Tiers », « Papiers du mois », « Égal ou pas ? », the PDF and the Excel files, before the payment and after it.
 *   node e2e/stories/430-one-pipe.mjs      (settings: top of lib.mjs). It ends with 1 when two places do not say the same millime.
 */
import { execFileSync } from 'node:child_process';
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { OUT, Table, done } from './lib.mjs';
import { EXPECTED as X, HisPhone, QTY, account, charged, flat, fr, invoiced, must, papered, pay, same, sql, today, visas, worked, world } from './finance-world.mjs';

const t = new Table('430-one-pipe'), SIZES = [1440, 390], w = await charged(await worked(await world())), { co, finance, gerant, chefProjet, magasin } = w;
const line = (what, hydra, mine) => t.add('pipe', 'Magasinier', what, `HYDRA ${hydra}, by hand ${mine}`, same(hydra, mine));
w.paper = (await papered(w)).paper; w.invoice = await invoiced(w, w.paper);

// ── The pipe ────────────────────────────────────────────────────────────────────────────────
const order = must(await gerant.get(`/api/purchase-orders/${w.order}`)).lines[0], hands = must(await gerant.get(`/api/stock/holders/${w.holder}`)).rows.find(r => r.itemId === co.tube);
const laid = QTY.pipe[0] + QTY.pipe[1], store = Number(sql(`select sum(case when to_location_id = '${w.depot}' then qty else 0 end) - sum(case when from_location_id = '${w.depot}' then qty else 0 end) from stock_move where item_id = '${co.tube}'`));
line('ordered', order.qtyOrdered, 400); line('delivered', sql(`select sum(qty) from stock_move where item_id = '${co.tube}' and move_type = 'IN' and from_location_id is null`), 300);
line('left in the store: 300 − 130 given + 12 back', store, 300 - QTY.given + QTY.back);
line('given to him', hands.received, QTY.given); line('given back', hands.returned, QTY.back); line('laid', hands.laid, laid); line('explained (offcuts)', hands.explained, QTY.scrap);
line('left in his hands', hands.toExplain, X.inHands);
t.add('pipe', 'HYDRA', 'received = laid + given back + explained + left', `${QTY.given} = ${laid} + ${QTY.back} + ${QTY.scrap} + ${X.inHands}`, QTY.given === laid + QTY.back + QTY.scrap + X.inHands);

// ── One amount, everywhere ──────────────────────────────────────────────────────────────────
const his = new HisPhone(), code = must(await chefProjet.post(`/api/subcontractors/${co.st1}/phone-code`, {}).then(r => r.status < 300 ? r : { status: 200, json: null, text: '' })), save = async (path, name) => { const r = await finance.context.request.get(path), f = join(OUT, name); writeFileSync(f, await r.body()); return [r.status(), f]; };
/** Each number of every sheet of an Excel file, and each text. */
const excel = f => execFileSync('python3', ['-c', "import sys,zipfile,re,html\nz=zipfile.ZipFile(sys.argv[1])\nt=' '.join(z.read(n).decode() for n in z.namelist() if 'sheet' in n or 'shared' in n)\nprint(' '.join(re.findall(r'<v>([^<]*)</v>',t)),html.unescape(' '.join(re.findall(r'<t[^>]*>([^<]*)</t>',t))))", f], { encoding: 'utf8' });
const holds = (text, n) => flat(text).includes(fr(n)) || new RegExp(`(^|[^0-9.])${String(Number(n))}(0*)([^0-9]|$)`).test(text);
const everywhere = async (when, n, shots) => {
  const at = async (place, get) => { let text, ok; try { text = await get(); ok = holds(text, n); } catch (e) { text = e.message; ok = false; } t.add(when, place, `says ${fr(n)}`, ok ? fr(n) : flat(text).slice(0, 200), ok); };
  const page = (who, path, name) => async () => { await who.go(path); await who.quiet(); await who.page.waitForTimeout(500); if (shots) await who.shot(`430-${when}-${name}`, SIZES); return who.text(); };
  await at('His account, the page', page(chefProjet, `/sous-traitants/${w.contract}`, 'compte'));
  await at('« À payer »', page(finance, '/tresorerie/a-payer', 'a-payer'));
  await at('« Tiers », his page', page(finance, `/tresorerie/parties/${co.st1}`, 'tiers'));
  await at('« Papiers du mois »', page(gerant, '/papiers-du-mois', 'papiers-du-mois'));
  await at('« Égal ou pas ? »', page(gerant, `/egal?projectId=${co.siteA}&end=${today()}`, 'egal'));
  await at('His statement, PDF', async () => { const [s, f] = await save(`/api/subcontracts/${w.contract}/statement.pdf`, `430-${when}-releve.pdf`); return s === 200 ? execFileSync('pdftotext', ['-layout', f, '-'], { encoding: 'utf8' }) : `status ${s}`; });
  await at('The list of contracts, Excel', async () => excel((await save('/api/subcontracts/export', `430-${when}-contrats.xlsx`))[1]));
  await at('« À payer », Excel', async () => excel((await save('/api/payables/export', `430-${when}-a-payer.xlsx`))[1]));
  await at('« Tiers », Excel', async () => excel((await save('/api/parties/list/export', `430-${when}-tiers.xlsx`))[1]));
  await at('« Égal ou pas ? », Excel', async () => excel((await save(`/api/month-equal/export?projectId=${co.siteA}&end=${today()}`, `430-${when}-egal.xlsx`))[1]));
};
t.add('avant', 'Chef de projet', 'what is left', (await account(w)).account.left, same((await account(w)).account.left, X.left));
await everywhere('avant', X.left, true);
w.bon = must(await pay(w, { amount: 1000, factureId: w.invoice, noInvoiceReason: null, paymentRef: 'V-102', label: 'Situation 1, première part' }), 'payment').id; await visas(w, w.bon);
await everywhere('apres', X.left - 1000, true);

// ── From the pipe to the money, in the pages ────────────────────────────────────────────────
await magasin.go('/stock/chez-qui'); await magasin.quiet(); await magasin.shot('430-chez-qui', SIZES);
const bad = t.end(finance, gerant, chefProjet, magasin);
await done();
process.exit(bad ? 1 : 0);
