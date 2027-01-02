import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { share } from '../projects/article-page.api';
import { DayFormComponent } from './day-form.component';
import { DaySheet, NewDay, SiteDayApi } from './site-day.api';
import { DraftRow, addDays, hoursOf, linesOf, mainArticle, rowsOf, rowsProblem } from './site-day-words';

const row = (o: Partial<DraftRow> = {}): DraftRow => ({ name: 'Maçon', quantity: '4', hours: '8', idle: '', article: '', ...o });
const sheet = (day: string, o: object = {}): DaySheet => ({
  day: { id: 's0', projectId: 'p1', projectName: 'PRJ-A', day, authorName: 'Personne A', note: 'hier', version: 0, people: 5, peopleHours: 38, machines: 1, machineHours: 0, idle: 1, articles: null, canChange: true, ...o },
  lines: [
    { kind: 'PEOPLE', resourceId: 'r1', name: 'Maçon', quantity: 4, hours: 8, idleReason: null, articleId: 'a1', article: '101 — Pose' },
    { kind: 'PEOPLE', resourceId: 'r2', name: 'Manœuvre', quantity: 1, hours: 6, idleReason: null, articleId: 'a2', article: '102 — Fouille' },
    { kind: 'MACHINE', resourceId: 'r3', name: 'Pelle', quantity: 1, hours: 0, idleReason: 'BREAKDOWN', articleId: null, article: null }],
  works: [{ entryId: 'e9', article: '101 — Pose', quantity: 30, uom: 'ML', status: 'ACCEPTED' }],
} as DaySheet);

describe('Fiche du jour: words and checks (T59)', () => {
  it('the hours are the people times the hours of each, a comma is a decimal', () => {
    expect(hoursOf([row(), row({ quantity: '1', hours: '7,5' }), row({ hours: 'x' })])).toBe(39.5);
  });

  it('says what is wrong in the first bad row', () => {
    expect(rowsProblem([row()], false)).toBe('');
    expect(rowsProblem([row({ quantity: '0' })], false)).toContain('combien');
    expect(rowsProblem([row({ hours: '25' })], false)).toContain('heures');
    expect(rowsProblem([row({ hours: '0' })], true)).toContain('pourquoi');
    expect(rowsProblem([row({ hours: '0', idle: 'RAIN' })], true)).toBe('');
    expect(rowsProblem([row({ name: ' ' })], true)).toContain('engin');
  });

  it('the article of the day goes to each row, unless the row has its own or none', () => {
    expect(linesOf([row(), row({ article: 'a2' }), row({ article: 'NONE' })], 'PEOPLE', 'a1').map(l => l.articleId)).toEqual(['a1', 'a2', null]);
    expect(linesOf([row()], 'PEOPLE', '')[0].articleId).toBeNull();
  });

  it('copies people and machines of another day; an article no longer offered is not copied', () => {
    const all = new Set(['a1', 'a2']);
    expect(mainArticle(sheet('2026-12-22'), all)).toBe('a1');
    expect(rowsOf(sheet('2026-12-22'), 'PEOPLE', 'a1', all).map(r => [r.name, r.quantity, r.hours, r.article])).toEqual([['Maçon', '4', '8', ''], ['Manœuvre', '1', '6', 'a2']]);
    expect(rowsOf(sheet('2026-12-22'), 'PEOPLE', 'a1', new Set(['a1']))[1].article).toBe('');
    expect(rowsOf(sheet('2026-12-22'), 'MACHINE', 'a1', all)[0].article).toBe('NONE');
  });

  it('goes from one day to the next over a month, and a share needs a planned quantity', () => {
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01');
    expect([share(50, 200), share(5, null), share(5, 0)]).toEqual([25, null, null]);
  });
});

describe('Fiche du jour: the form (T59)', () => {
  let f: ComponentFixture<DayFormComponent>, http: HttpTestingController;
  const articles = [{ key: 'a1', label: '101 — Pose', lot: null, unit: 'ML', market: 1000, done: 100 }, { key: 'a2', label: '102 — Fouille', lot: null, unit: 'M3', market: 500, done: 0 }];
  const text = () => (document.body.textContent ?? '').replace(/\s+/g, ' ');
  const press = (label: string) => { Array.from(document.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click(); f.detectChanges(); };
  const read = async (body: FormData) => JSON.parse(await (body.get('sheet') as Blob).text()) as NewDay;
  const open = (o: object) => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    f = TestBed.createComponent(DayFormComponent);
    http = TestBed.inject(HttpTestingController);
    f.componentInstance.show([{ id: 'p1', label: 'PRJ-A' }], '', '2026-12-23');
    http.expectOne('/api/site-days/start?projectId=p1&day=2026-12-23').flush({ today: null, before: null, resources: [], articles, ...o });
    f.detectChanges();
  };
  afterEach(() => { f.destroy(); http.verify(); localStorage.removeItem('hydra.fiche.'); });

  it('takes the only chantier, copies the team of the last sheet, and sends no quantity nobody typed', async () => {
    open({ before: sheet('2026-12-22') });
    press('Reprendre l\'équipe du 22/12/2026');
    press('Enregistrer la fiche');
    const call = http.expectOne('/api/site-days');
    const sent = await read(call.request.body as FormData);
    expect(sent.version).toBeNull();
    expect(sent.works).toEqual([]);
    expect(sent.lines.map(l => [l.kind, l.name, l.quantity, l.hours, l.idleReason, l.articleId])).toEqual([
      ['PEOPLE', 'Maçon', 4, 8, null, 'a1'], ['PEOPLE', 'Manœuvre', 1, 6, null, 'a2'], ['MACHINE', 'Pelle', 1, 8, null, null]]); // the breakdown of yesterday is not copied
    call.flush({ sheet: sheet('2026-12-23'), said: ['4 personnes.'] });
    f.detectChanges();
    expect(text()).toContain('Fiche enregistrée');
  });

  it('an empty sheet is not sent, and a sheet of somebody else is only read', () => {
    open({});
    press('Enregistrer la fiche');
    expect(text()).toContain('Ajoutez au moins une équipe');
    f.destroy();
    TestBed.resetTestingModule();
    open({ today: sheet('2026-12-23', { canChange: false, authorName: 'Personne B' }) });
    expect(text()).toContain('Personne B a déjà écrit la fiche de ce jour');
    expect(text()).not.toContain('Enregistrer la fiche');
  });

  it('the team fills the sheet: machines of the last day, people of the team, and the team is sent (T162)', async () => {
    const crew = { id: 'k1', name: 'Pose A', trades: [{ name: 'Poseur', quantity: 4 }, { name: 'Soudeur PEHD', quantity: 1 }] };
    open({ before: sheet('2026-12-22'), crew, crews: [crew], written: ['Tout le chantier'], trades: ['Gardien'] });
    expect(text()).toContain('Équipe Pose A');
    expect(text()).toContain('Déjà écrit ce jour : Tout le chantier');
    expect(Array.from(document.querySelectorAll('#day-people-names option')).map(o => (o as HTMLOptionElement).value)).toEqual(['Gardien']);
    const order = Array.from(document.querySelectorAll('hydra-photos, app-day-rows')).map(e => e.tagName);
    expect(order[0]).toBe('HYDRA-PHOTOS');
    press('Enregistrer la fiche');
    const sent = await read(http.expectOne('/api/site-days').request.body as FormData);
    expect([sent.teamId, sent.whole]).toEqual(['k1', false]);
    expect(sent.lines.map(l => [l.name, l.quantity, l.hours])).toEqual([['Poseur', 4, 8], ['Soudeur PEHD', 1, 8], ['Pelle', 1, 8]]);
  });

  it('our own people have names: the people of the subcontractor and the machines of the last sheet still come with one touch (T364)', async () => {
    const last = sheet('2026-12-22');
    last.lines = [{ kind: 'PEOPLE', resourceId: 'r1', name: 'Poseur', quantity: 2, hours: 8, idleReason: null, articleId: 'a1', article: '', named: true } as never,
      { kind: 'PEOPLE', resourceId: 'r2', name: 'Soudeur', quantity: 3, hours: 8, idleReason: null, articleId: 'a1', article: '', contractId: 'c1', team: 'ST-1' } as never, last.lines[2]];
    const worker = (name: string) => ({ name, trade: 'Poseur', mark: 'PRESENT', hours: 8 });
    open({ before: last, teams: [{ id: 'c1', name: 'ST-1' }], names: { on: true, people: [worker('Ali Un'), worker('Sami Deux')] } });
    press('Reprendre l\'équipe du 22/12/2026');
    expect(text()).not.toContain('Reprendre l\'équipe');
    press('Pluie : 0 h pour tous');
    press('Enregistrer la fiche');
    const sent = await read(http.expectOne('/api/site-days').request.body as FormData);
    expect(sent.lines.map(l => [l.name, l.quantity, l.contractId])).toEqual([['Soudeur', 3, 'c1'], ['Pelle', 1, null]]);
    expect(sent.workers!.map(w => [w.name, w.mark, w.hours, w.idleReason])).toEqual([['Ali Un', 'PRESENT', 0, 'RAIN'], ['Sami Deux', 'PRESENT', 0, 'RAIN']]);
  });

  it('a machine of the company comes with one touch, and « En panne » says why it did not work (T227)', async () => {
    open({ resources: [{ id: 'r1', kind: 'MACHINE', name: 'Pelle 1' }, { id: 'r2', kind: 'MACHINE', name: 'Camion 2' }] });
    press('Pelle 1');
    press('Camion 2');
    expect(document.querySelector('#day-machines .known')).toBeNull();
    Array.from(document.querySelectorAll<HTMLButtonElement>('#day-machines .touch button')).filter(b => b.textContent!.trim() === 'En panne')[1].click();
    f.detectChanges();
    press('Enregistrer la fiche');
    const sent = await read(http.expectOne('/api/site-days').request.body as FormData);
    expect(sent.lines.map(l => [l.name, l.quantity, l.hours, l.idleReason])).toEqual([['Pelle 1', 1, 8, null], ['Camion 2', 1, 0, 'BREAKDOWN']]);
  });

  it('a quantity says where it is: what « Jusqu\'où ? » said today comes alone, another place needs an end after its start (T360)', async () => {
    const seen = { lineId: 'l1', step: 'Pose', fromPk: 100, toPk: 240 };
    open({ resources: [{ id: 'r1', kind: 'PEOPLE', name: 'Maçon' }], before: sheet('2026-12-22'), lines: [{ id: 'l1', name: 'T1', steps: ['Fouille', 'Pose'], points: [{ label: 'P1', pk: 0 }, { label: 'P2', pk: 100 }, { label: 'P3', pk: 300 }], seen: [seen] }] });
    press('Reprendre l\'équipe du 22/12/2026');
    const c = f.componentInstance as unknown as { works: { set(v: object[]): void } };
    c.works.set([{ id: 'w1', article: 'a1', quantity: '140', where: null }]); f.detectChanges(); f.detectChanges();
    const where = () => document.querySelector<HTMLSelectElement>('#day-where-0')!;
    expect(where().selectedOptions[0].text).toContain('T1 — Pose : de P2 à P2 + 140 m (140 m)');
    const change = (id: string, v: string, e = 'change') => { const x = document.querySelector<HTMLInputElement>(id)!; x.value = v; x.dispatchEvent(new Event(e)); f.detectChanges(); };
    change('#day-where-0', 'l1');
    change('#day-where-0-from', 'P3');
    press('Enregistrer la fiche');
    expect(text()).toContain('la fin doit être plus loin que le début');
    change('#day-where-0', 'S0');
    press('Enregistrer la fiche');
    expect((await read(http.expectOne('/api/site-days').request.body as FormData)).works[0].stretch).toEqual(seen);
  });

  it('who checks the chantier chooses the team, or the whole chantier (T162)', () => {
    const crews = [{ id: 'k1', name: 'Pose A', trades: [] }, { id: 'k2', name: 'Terrassement', trades: [] }];
    open({ crew: null, crews, written: [] });
    const pick = document.querySelector<HTMLSelectElement>('#day-crew')!;
    expect(Array.from(pick.options).map(o => o.text)).toEqual(['Pose A', 'Terrassement', 'Tout le chantier']);
    expect(pick.value).toBe('WHOLE');
    pick.value = 'k2'; pick.dispatchEvent(new Event('change'));
    http.expectOne('/api/site-days/start?projectId=p1&day=2026-12-23&team=k2').flush({ today: null, before: null, resources: [], articles, crew: crews[1], crews });
    f.detectChanges();
    expect(document.querySelector<HTMLSelectElement>('#day-crew')!.value).toBe('k2');
    document.querySelector<HTMLSelectElement>('#day-crew')!.value = 'WHOLE';
    document.querySelector<HTMLSelectElement>('#day-crew')!.dispatchEvent(new Event('change'));
    http.expectOne('/api/site-days/start?projectId=p1&day=2026-12-23&whole=true');
  });

  it('without network the sheet stays on the phone with the same id', async () => {
    open({ today: sheet('2026-12-23') });
    press('Enregistrer la fiche');
    http.expectOne('/api/site-days').error(new ProgressEvent('error'));
    f.detectChanges();
    expect(text()).toContain('gardée sur ce téléphone');
    const api = TestBed.inject(SiteDayApi);
    api.readKept();
    expect(api.kept()?.sheet.id).toBe('s0');
    expect(api.kept()?.sheet.version).toBe(0);
  });

  it('asks once where the fuel comes from: the last answer is proposed, a station may give its ticket (T444)', async () => {
    open({ before: sheet('2026-12-22') });
    press('Reprendre l\'équipe du 22/12/2026');
    expect(text()).not.toContain('D\'où vient le gasoil');
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const form = f.componentInstance as any;
    form.machines.update((rows: DraftRow[]) => rows.map(r => ({ ...r, fuel: '170' })));
    f.detectChanges();
    press('Enregistrer la fiche');
    expect(text()).toContain('Dites d\'où vient le gasoil');
    press('D\'une station');
    form.tickets.set([new File(['x'], 'ticket.jpg', { type: 'image/jpeg' })]);
    press('Enregistrer la fiche');
    const call = http.expectOne('/api/site-days');
    expect((await read(call.request.body as FormData)).fuelFrom).toBe('STATION');
    call.flush({ sheet: sheet('2026-12-23'), said: ['Une ligne.'] });
    http.expectOne('/api/site-days/s0/fuel-ticket').flush({ message: 'Fichier trop lourd.' }, { status: 400, statusText: 'x' });
    f.detectChanges();
    expect(text()).toContain('Fiche enregistrée');
    expect(text()).toContain('Le ticket n\'est pas joint : Fichier trop lourd.');
  });

  it('the answer of the last sheet is already chosen (T444)', async () => {
    open({ before: sheet('2026-12-22'), fuelFrom: 'STORE' });
    press('Reprendre l\'équipe du 22/12/2026');
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    (f.componentInstance as any).machines.update((rows: DraftRow[]) => rows.map(r => ({ ...r, fuel: '170' })));
    press('Enregistrer la fiche');
    expect((await read(http.expectOne('/api/site-days').request.body as FormData)).fuelFrom).toBe('STORE');
  });
});
