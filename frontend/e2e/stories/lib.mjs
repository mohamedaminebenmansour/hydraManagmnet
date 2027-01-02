/**
 * T182: the pieces of the stories played in the real application (docs/product/SCENARIOS-2.md).
 * A real server, a real database, a real browser; invented people and amounts only. Never against a real company: `company()` writes in the database.
 *   HYDRA_URL (http://localhost:3000), PGHOST/PGUSER/PGPASSWORD and PGDATABASE (hydra_live), OUT (folder of the pictures, outside git).
 */
import { execFileSync } from 'node:child_process';
import { createHash, randomUUID } from 'node:crypto';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { join } from 'node:path';
import { deflateRawSync } from 'node:zlib';

const require = createRequire(import.meta.url);
let playwright;
try { playwright = require('playwright'); } catch { playwright = require('@playwright/test'); }

export const URL_ = process.env.HYDRA_URL ?? 'http://localhost:3000';
export const OUT = process.env.OUT ?? '/tmp/hydra-stories';
const DB = process.env.PGDATABASE ?? 'hydra_live';
export const SECRET = process.env.STORY_PASSWORD ?? `Essai-${randomUUID()}`;
mkdirSync(OUT, { recursive: true });

/** One value or many lines, as the owner of the tables. Only to prepare a story and to look behind the screen. */
export function sql(text) { return execFileSync('psql', ['-d', DB, '-qAt', '-v', 'ON_ERROR_STOP=1', '-c', text], { encoding: 'utf8' }).trim(); }
export const id = () => randomUUID();
/** T409: how far the clock of the server is from ours (clock.sh), in milliseconds. */
export const clock = { shift: 0, now: () => Date.now() + clock.shift };
export const today = (plus = 0) => new Intl.DateTimeFormat('en-CA', { timeZone: 'Africa/Tunis' }).format(new Date(clock.now() + plus * 86_400_000));

/** A company with two chantiers, three subcontractors, one supplier, a bank, and one person per role. */
export function company(name = 'SOC-A Travaux') {
  if (sql("select count(*) from pg_extension where extname = 'pgcrypto'") === '0') try { sql('create extension if not exists pgcrypto'); } catch { /* another story makes it at the same moment */ }
  const hash = sql(`select crypt('${SECRET}', gen_salt('bf', 10))`), tag = randomUUID().slice(0, 8);
  const org = sql(`insert into organization (name) values ('${name}') returning id`).split('\n')[0];
  const people = {};
  const person = (key, full, role, owner = false) => {
    const who = randomUUID(), email = `${key}.${tag}@essai.test`;
    sql(`insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password) values ('${who}', '${org}', '${email}', '${hash}', '${full}', ${owner}, true, false)`);
    if (role) sql(`insert into user_role (user_id, role_id) select '${who}', id from role where org_id is null and code = '${role}'`);
    people[key] = { key, id: who, email, name: full };
    return who;
  };
  const boss = person('gerant', 'Gérante Un', null, true);
  const site = (n) => sql(`insert into project (org_id, name, created_by, kind) values ('${org}', '${n}', '${boss}', 'CHANTIER') returning id`).split('\n')[0];
  const siteA = site('PRJ-A Conduite nord'), siteB = site('PRJ-B Réservoir');
  const join_ = (who, project) => sql(`insert into project_member (project_id, user_id) values ('${project}', '${who}')`);
  for (const [key, full, role] of [['bureau', 'Bureau Un', 'BUREAU'], ['chefEquipe', 'Chef Équipe Un', 'TEAM_LEAD'], ['chefChantier', 'Chef Chantier Un', 'CHEF_CHANTIER'], ['conducteur', 'Conducteur Un', 'CONDUCTEUR'],
    ['chefProjet', 'Chef Projet Un', 'CHEF_PROJET'], ['achat', 'Achat Un', 'ACHAT'], ['magasin', 'Magasin Un', 'MAGASIN'], ['metreur', 'Métreur Un', 'METREUR'], ['finance', 'Finance Un', 'FINANCE'],
    ['comptable', 'Comptable Externe', 'COMPTABLE_EXT'], ['mecano', 'Mécanicien Un', 'MECHANIC']]) join_(person(key, full, role), siteA);
  join_(person('bureau2', 'Bureau Deux', 'BUREAU'), siteA);
  join_(person('autreChantier', 'Chef Chantier Deux', 'CHEF_CHANTIER'), siteB);          // the office of a company sees every chantier; a chef de chantier only his
  const party = (type, n) => sql(`insert into party (org_id, type, name) values ('${org}', '${type}', '${n}') returning id`).split('\n')[0];
  const contract = (project, st, ref) => sql(`insert into sub_contract (org_id, project_id, party_id, reference, title, signed_on, price_basis, vat_rate, retention_rate, supply_rule, created_by) values ('${org}', '${project}', '${st}', '${ref}', 'Pose de conduite', '${today(-40)}', 'HT', 19, 10, 'DEDUCT', '${boss}') returning id`).split('\n')[0];
  const st1 = party('SUB', 'ST-1 Terrassement'), st2 = party('SUB', 'ST-2 Pose'), st3 = party('SUB', 'ST-3 Béton'), supplier = party('SUPPLIER', 'Fournisseur Alpha');
  const contracts = { st1: contract(siteA, st1, 'CT-1'), st2: contract(siteA, st2, 'CT-2'), st3: contract(siteB, st3, 'CT-3') };
  sql(`insert into sub_contract_line (org_id, contract_id, position, code, designation, unit, quantity, unit_price, created_by) values ('${org}', '${contracts.st1}', 1, '101', 'Pose de conduite DN 200', 'ML', 100, 120, '${boss}')`);
  const bank = sql(`insert into cash_pot (org_id, type, name, bank_name) values ('${org}', 'BANK', 'Compte principal', 'Banque X') returning id`).split('\n')[0];
  sql(`insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by) values ('${org}', 'IN', 50000, 'TND', '${today(-60)}', '${bank}', 'POSTED', '${boss}')`);
  const item = (code, n, unit) => sql(`insert into stock_item (org_id, code, name, uom, created_by) values ('${org}', '${code}', '${n}', '${unit}', '${boss}') returning id`).split('\n')[0];
  const tube = item('T200', 'Tube DN 200', 'ML'), valve = item('V200', 'Vanne DN 200', 'U');
  return { org, tag, people, siteA, siteB, st1, st2, st3, contracts, supplier, bank, tube, valve };
}

let browser;
export async function open() { browser ??= await playwright.chromium.launch({ executablePath: process.env.CHROME || undefined, args: ['--use-fake-ui-for-media-stream', '--use-fake-device-for-media-stream', '--autoplay-policy=no-user-gesture-required'] }); return browser; }
export async function done() { await browser?.close(); browser = undefined; }

/** One person: a browser of their own, and the same session for calls that no button does. */
export class Person {
  static async signIn(who, size = { width: 1280, height: 900 }) {
    const p = new Person();
    p.who = who;
    p.context = await (await open()).newContext({ viewport: size, deviceScaleFactor: 2, locale: 'fr-FR', timezoneId: 'Africa/Tunis', baseURL: URL_, permissions: ['microphone', 'camera', 'geolocation'], geolocation: { latitude: 36.8, longitude: 10.2 } });
    p.page = await p.context.newPage();
    p.errors = [];
    p.page.on('pageerror', e => p.errors.push(`navigateur: ${e.message}`));
    p.page.on('response', r => { if (r.url().includes('/api/') && r.status() >= 500) p.errors.push(`${r.status()} ${r.url()}`); });
    await p.page.goto('/login');
    await p.page.locator('#email').fill(who.email);
    await p.page.locator('#password').fill(SECRET);
    await p.page.getByRole('button', { name: 'Se connecter' }).click();
    await p.page.waitForURL(u => !u.pathname.startsWith('/login'), { timeout: 30_000 });
    return p;
  }
  async go(path) { await this.page.goto(path); await this.quiet(); return this.page; }
  async quiet() { await this.page.waitForLoadState('networkidle'); await this.page.waitForTimeout(250); }
  async press(name, inside = this.page) { await inside.getByRole('button', { name, exact: typeof name === 'string' }).first().click(); await this.page.waitForTimeout(150); }
  /** T453: the page says the dangerous point first; the others are one press away. */
  async unfold() { const more = this.page.getByRole('button', { name: /^Voir \d+ autres? points?/ }).first(); if (await more.waitFor({ timeout: 3000 }).then(() => true, () => false)) await more.click(); }
  async see(text) { await this.page.getByText(text).first().waitFor({ timeout: 10_000 }); }
  async text() { return (await this.page.locator('body').innerText()).replace(/\u202f|\u00a0/g, ' '); }

  /** The same page on a computer and on a phone. */
  async shot(name, sizes = [1280, 390], near) {
    const before = this.page.viewportSize();
    for (const w of sizes) {
      await this.page.setViewportSize({ width: w, height: w < 600 ? 844 : 900 });
      if (near) await this.page.locator(near).first().evaluate(e => e.scrollIntoView({ block: 'center' }));
      await this.page.waitForTimeout(350);
      const wide = await this.page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
      if (wide > 1) this.errors.push(`${name} ${w}px : page trop large de ${wide} px, ${await this.page.evaluate(() => [...document.querySelectorAll('body *')].filter(e => e.getBoundingClientRect().right >= document.documentElement.scrollWidth - 2 && ![...function* (p) { while ((p = p.parentElement)) yield p; }(e)].some(p => /auto|scroll|hidden/.test(getComputedStyle(p).overflowX) && p !== document.body)).slice(0, 4).map(e => `${e.tagName}.${e.className}`).join(' ; '))}`);
      const raw = (await this.text()).match(/[^\n]*\{\{[^\n]*/)?.[0];          // T440: a piece of the program is never read by a person
      if (raw) this.errors.push(`${name} ${w}px : « ${raw.slice(0, 120)} »`);
      await this.page.screenshot({ path: join(OUT, `${name}-${w}.png`) });
    }
    await this.page.setViewportSize(before);
  }

  async call(method, path, body, headers = {}) {
    const token = (await this.context.cookies()).find(c => c.name === 'XSRF-TOKEN')?.value ?? '';
    const r = await this.context.request.fetch(path, { method, headers: { 'X-XSRF-TOKEN': token, Origin: URL_, ...headers }, ...(body?.multipart ? { multipart: body.multipart } : body === undefined ? {} : { data: body }) });
    const text = await r.text();
    let json = null;
    try { json = JSON.parse(text); } catch { /* a file or nothing */ }
    return { status: r.status(), json, text, code: json?.code ?? '', says: json?.message ?? '' };
  }
  get(path) { return this.call('GET', path); }
  post(path, body = {}) { return this.call('POST', path, body); }
  put(path, body = {}) { return this.call('PUT', path, body); }
  /** One JSON part and files: { name, mimeType, buffer }. */
  form(path, part, json, field, files = []) {
    const f = new FormData();
    f.append(part, new Blob([JSON.stringify(json)], { type: 'application/json' }), 'x.json');
    for (const x of files) f.append(field, new Blob([x.buffer], { type: x.mimeType }), x.name);
    return this.call('POST', path, { multipart: f });
  }
  /** The steps of a circuit that wait for this person on this record. */
  async approve(subject, type) {
    const mine = await this.get(`/api/my-actions?size=100&type=${type}`);
    let n = 0;
    for (const s of (mine.json?.items ?? []).filter(x => x.subjectId === subject)) { must(await this.post(`/api/processes/${s.instanceId}/steps/${s.stepInstanceId}/complete`), 'visa'); n++; }
    return n;
  }
}

/** T183: the phone app (hydra_v0), as the server sees it: the same addresses, the same examples (contract/mobile/examples). Its own screens have their tests there. */
export class Phone {
  static async signIn(who) {
    const p = new Phone();
    p.who = who;
    await p.enter();
    return p;
  }
  async enter() { this.token = must(await this.call('POST', '/api/mobile/sign-in', { email: this.who.email, password: SECRET, phoneName: `Téléphone de ${this.who.name}` }), 'phone').token; }
  async call(method, path, body) {
    const file = Buffer.isBuffer(body);
    const go = () => fetch(URL_ + path, { method, headers: { 'Content-Type': file ? 'application/octet-stream' : 'application/json', ...(this.token ? { Authorization: `Bearer ${this.token}` } : {}) }, body: file ? body : body && JSON.stringify(body) });
    const r = await go().catch(go);          // the server was stopped: the phone tries again
    const text = await r.text();
    let json = null;
    try { json = JSON.parse(text); } catch { /* a sound or nothing */ }
    return { status: r.status, json, text, code: json?.code ?? '', says: json?.message ?? '' };
  }
  /** Written on the phone, nothing is sent: what `EntryDraft.toServer()` makes. */
  say(site, sounds, more = {}) { return { id: id(), projectId: site, kind: 'MESSAGE', source: 'SAID', capturedAt: new Date().toISOString(), files: sounds.length, prints: sounds.map(s => print(s.buffer)), ...more }; }
  send(...entries) { return this.call('POST', '/api/mobile/entries', { sentAt: new Date().toISOString(), entries }); }
  file(entry, sound, media = id(), sha = print(sound.buffer), kind = 'VOICE') { return this.call('PUT', `/api/mobile/media/${media}?entryId=${entry}&kind=${kind}&sha256=${sha}`, sound.buffer); }
  async mine(entry) { return (await this.call('GET', '/api/mobile/entries')).json.items.find(i => i.id === entry); }
}
export const print = b => createHash('sha256').update(b).digest('hex');

export async function approveAll(subject, type, ...people) { for (let turn = 0; turn < 4; turn++) for (const p of people) await p.approve(subject, type); }
export function must(r, what = '') { if (r.status < 200 || r.status > 299) throw new Error(`${what} ${r.status} ${r.text.slice(0, 300)}`); return r.json ?? r.text; }

/** A true Ogg/Opus file of WhatsApp's kind: a tone, never a real voice. */
export function voice(seconds = 3, tone = 300 + Math.floor(Math.random() * 600)) {
  const f = join(OUT, `son-${tone}-${seconds}.opus`);
  execFileSync('ffmpeg', ['-y', '-loglevel', 'error', '-f', 'lavfi', '-i', `sine=frequency=${tone}:duration=${seconds}`, '-c:a', 'libopus', '-b:a', '16k', '-f', 'ogg', f]);
  return { name: 'PTT-20261225-WA0001.opus', mimeType: 'audio/ogg', buffer: readFileSync(f), path: f };
}

/** The table of docs/product/SCENARIOS-2.md: who, what they did, what HYDRA did, and whether it is right. */
export class Table {
  constructor(name) { this.name = name; this.rows = []; }
  /** right: a value or a function that throws. A fault does not stop the story: every one is said at the end. */
  add(kind, who, did, hydra, right = true) { this.rows.push({ kind, who, did, hydra: String(hydra).replace(/\s+/g, ' ').slice(0, 220), right: !!right }); console.log(right ? 'OK   ' : 'FAULT', `${who} | ${did} | ${String(hydra).slice(0, 200)}`); }
  end(...people) {
    for (const p of people) for (const e of p.errors) this.add('page', p.who.name, 'page ouverte', e, false);
    writeFileSync(join(OUT, `${this.name}.json`), JSON.stringify(this.rows, null, 1));
    const bad = this.rows.filter(r => !r.right).length;
    console.log(`\n${this.name} : ${this.rows.length} lines, ${bad} fault(s)`);
    return bad;
  }
}

/** An .xlsx made by hand: one sheet, these rows as XML. A true zip, so that the server opens it as it opens the file of a person. */
export function excel(rows, sheet = 'Liste') {
  const part = (name, text) => {
    const data = Buffer.from(text), body = deflateRawSync(data, { level: 9 }), n = Buffer.from(name);
    return { n, data, body, crc: crc(data) };
  };
  const head = '<?xml version="1.0" encoding="UTF-8"?>';
  const parts = [
    part('[Content_Types].xml', head + '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>'),
    part('_rels/.rels', head + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>'),
    part('xl/workbook.xml', head + `<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="${sheet}" sheetId="1" r:id="rId1"/></sheets></workbook>`),
    part('xl/_rels/workbook.xml.rels', head + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>'),
    part('xl/worksheets/sheet1.xml', head + `<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>${rows}</sheetData></worksheet>`),
  ];
  const out = [], central = [];
  let at = 0;
  for (const p of parts) {
    const f = Buffer.alloc(26);
    f.writeUInt16LE(20, 0); f.writeUInt16LE(8, 4); f.writeUInt32LE(p.crc, 10); f.writeUInt32LE(p.body.length, 14); f.writeUInt32LE(p.data.length, 18); f.writeUInt16LE(p.n.length, 22);
    out.push(Buffer.from('PK\x03\x04', 'latin1'), f, p.n, p.body);
    const tail = Buffer.alloc(12);
    tail.writeUInt32LE(at, 8);
    central.push(Buffer.from('PK\x01\x02', 'latin1'), Buffer.from([20, 0]), f, tail.subarray(0, 12), p.n);
    at += 30 + p.n.length + p.body.length;
  }
  const c = Buffer.concat(central), end = Buffer.alloc(18);
  end.writeUInt16LE(parts.length, 4); end.writeUInt16LE(parts.length, 6); end.writeUInt32LE(c.length, 8); end.writeUInt32LE(at, 12);
  return Buffer.concat([...out, c, Buffer.from('PK\x05\x06', 'latin1'), end]);
}
function crc(b) { let c = ~0; for (const x of b) { c ^= x; for (let k = 0; k < 8; k++) c = (c >>> 1) ^ (0xEDB88320 & -(c & 1)); } return ~c >>> 0; }
export const cell = (ref, v) => `<c r="${ref}" t="inlineStr"><is><t>${v}</t></is></c>`;
export const xlsx = (name, buffer) => ({ name, mimeType: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', buffer });
/** Rows of words → the file. */
export const sheetOf = (rows, sheet) => excel(rows.map((r, y) => `<row r="${y + 1}">${r.map((v, x) => cell(String.fromCharCode(65 + x) + (y + 1), v)).join('')}</row>`).join(''), sheet);
