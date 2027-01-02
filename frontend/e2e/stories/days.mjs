/** T446: the days of a story on a server with a moved clock (clock.sh), and the sentences that compare the money. Used by 446 and 448. */
import { execFileSync } from 'node:child_process';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { SECRET, Table, clock, must } from './lib.mjs';

const HERE = dirname(fileURLToPath(import.meta.url)), wait = ms => new Promise(ok => setTimeout(ok, ms));
export const same = (a, b) => a !== null && a !== undefined && Math.abs(Number(a) - b) < 0.0005;
export const fr = n => { const [a, b] = Math.abs(n).toFixed(3).split('.'); return (n < 0 ? '−' : '') + a.replace(/\B(?=(\d{3})+$)/g, ' ') + ',' + b; };

export class Days {
  constructor(name, year = 2026, month = 11) { Object.assign(this, { table: new Table(name), year, month, web: [], phones: [], now: '' }); }
  /** A session ends after twelve hours: each day everybody signs in again. */
  async login(p) { await p.plain('GET', '/api/auth/password-policy'); must(await p.plain('POST', '/api/auth/login', { email: p.who.email, password: SECRET }), 'sign-in of the day'); }
  async day(n, hour = '09:00', month = this.month) {
    this.now = `${this.year}-${String(month).padStart(2, '0')}-${String(n).padStart(2, '0')}`;
    const at = new Date(`${this.now}T${hour}:00+01:00`);
    execFileSync(join(HERE, 'clock.sh'), ['set', this.now, hour]); clock.shift = at - Date.now();
    for (const p of this.web) {
      await p.context.clock.setSystemTime(at);
      p.plain ??= p.call.bind(p);
      p.call = async (...a) => { let r = await p.plain(...a); for (let k = 0; r.status === 401 && k < 4; k++) { await wait(900); await this.login(p); r = await p.plain(...a); } return r; };
      await this.login(p); await p.get('/api/auth/me');
    }
    console.log(`\n── ${this.now} ${hour}`);
  }
  get at() { return new Date(clock.now()).toISOString(); }
  line(kind, who, did, says, right) { this.table.add(kind, who, `${this.now.slice(8)}/${this.now.slice(5, 7)} ${did}`, says, right); }
  /** One figure written by hand before, and the same figure in HYDRA. */
  money(who, where, by, hydra) { this.line('same', who, `${where}: ${fr(by)} by hand`, hydra === null || hydra === undefined ? 'HYDRA says nothing' : fr(Number(hydra)), same(hydra, by)); }
  /** A page that a person opens: the words must be read there. */
  async read(p, name, path, words, near) {
    await p.go(path); const text = (await p.text()).replace(/\s+/g, ' '), missing = words.filter(x => !text.includes(x));
    this.line('page', p.who.name, `reads ${path.split('?')[0].replace(/[0-9a-f-]{36}/g, '…')}`, missing.length ? `absent: ${missing.join(' ; ')}` : words.join(' ; '), !missing.length);
    if (process.env.SHOTS !== 'no') await p.shot(name, [1440, 390], near);
  }
}
