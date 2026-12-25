/** Writes the table of one story in docs/product/SCENARIOS-2.md. `node e2e/stories/write-table.mjs <file.json> <mark>`: replaces what is between the two marks. */
import { readFileSync, writeFileSync } from 'node:fs';

const [json, mark] = process.argv.slice(2), page = new URL('../../../docs/product/SCENARIOS-2.md', import.meta.url);
const cell = s => String(s).replace(/\|/g, '/').replace(/\s+/g, ' ').trim();
const rows = JSON.parse(readFileSync(json, 'utf8')).map(r => `| ${r.kind} | ${cell(r.who)} | ${cell(r.did)} | ${cell(r.hydra)} | ${r.right ? 'OK' : '**fault**'} |`);
const from = `<!-- ${mark} -->`, to = `<!-- /${mark} -->`, text = readFileSync(page, 'utf8'), a = text.indexOf(from), b = text.indexOf(to);
if (a < 0 || b < a) throw new Error(`${from} … ${to} is not in SCENARIOS-2.md`);
writeFileSync(page, `${text.slice(0, a + from.length)}\n| Kind | Who | What they did | What HYDRA did | |\n|---|---|---|---|---|\n${rows.join('\n')}\n${text.slice(b)}`);
console.log(`${rows.length} lines written`);
