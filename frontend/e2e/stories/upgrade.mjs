/**
 * T198: an older database becomes the new one, and no line changes. docs/core/EVERYTHING-TOGETHER.md
 *   node e2e/stories/upgrade.mjs before    on the old database, server stopped
 *   (start the new server once: it applies the migrations; stop it)
 *   node e2e/stories/upgrade.mjs after     each table: the same lines, the same values in the columns that existed; and the money of each company
 * PGDATABASE, OUT (where « before » is kept). Never on real data without a copy: it only reads, but the new server writes.
 */
import { readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { OUT, sql } from './lib.mjs';

const FILE = join(OUT, 'upgrade-before.json');
const lines = text => text.split('\n').filter(Boolean);
/** Tables of the machine, not of the company: they move at each start. */
const MOVES = /^(flyway_schema_history|spring_session.*|job_run|clock_.*)$/;
const columns = () => {
  const tables = {};
  for (const l of lines(sql(`select c.table_name || '|' || c.column_name from information_schema.columns c join information_schema.tables t using (table_schema, table_name)
      where c.table_schema = 'public' and t.table_type = 'BASE TABLE' and c.is_generated = 'NEVER' order by c.table_name, c.column_name`))) {
    const [t, c] = l.split('|');
    if (!MOVES.test(t)) (tables[t] ??= []).push(c);
  }
  return tables;
};
const print = (table, cols) => sql(`select count(*) || '|' || coalesce(sum(hashtextextended(row(${cols.map(c => `"${c}"`).join(',')})::text, 7)::numeric), 0) from "${table}"`);
const MONEY = `select o.id || '|' || o.name
  || '|' || coalesce((select sum(case movement_type when 'IN' then amount when 'OUT' then -amount else 0 end) from cash_movement m where m.org_id = o.id and m.status = 'POSTED'), 0)
  || '|' || coalesce((select sum(q.quantity * q.unit_price) from sub_contract_line q where q.org_id = o.id), 0)
  from organization o order by o.id`;

if (process.argv[2] === 'before') {
  const tables = columns(), prints = {};
  for (const [t, cols] of Object.entries(tables)) prints[t] = print(t, cols);
  writeFileSync(FILE, JSON.stringify({ version: sql('select max(version::int) from flyway_schema_history where success'), tables, prints, money: lines(sql(MONEY)) }));
  console.log(`before: V${JSON.parse(readFileSync(FILE)).version}, ${Object.keys(tables).length} tables, ${Object.values(prints).reduce((n, p) => n + Number(p.split('|')[0]), 0)} lines`);
} else {
  const old = JSON.parse(readFileSync(FILE)), now = columns();
  let bad = 0;
  const say = text => { bad++; console.log('DIFFERENT', text); };
  for (const [t, cols] of Object.entries(old.tables)) {
    if (!now[t]) { say(`table ${t} is gone, it had ${old.prints[t].split('|')[0]} lines`); continue; }
    const gone = cols.filter(c => !now[t].includes(c));
    if (gone.length) { say(`${t}: column ${gone.join(', ')} is gone`); continue; }
    const p = print(t, cols);
    if (p !== old.prints[t]) say(`${t}: ${old.prints[t].split('|')[0]} lines before, ${p.split('|')[0]} after${p.split('|')[0] === old.prints[t].split('|')[0] ? ', a value changed' : ''}`);
  }
  const money = lines(sql(MONEY));
  old.money.forEach((m, i) => { if (m !== money[i]) say(`money: ${m} → ${money[i]}`); });
  console.log(`after: V${sql('select max(version::int) from flyway_schema_history where success')} (was V${old.version}), ${Object.keys(old.tables).length} tables compared, ${old.money.length} companies, ${bad} difference(s)`);
  process.exitCode = bad ? 1 : 0;
}
