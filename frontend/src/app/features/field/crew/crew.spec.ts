import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { MessageService } from 'primeng/api';
import { CrewMonthComponent } from './crew-month.component';
import { CrewWeeksComponent } from './crew-weeks.component';
import { CrewMonth, CrewPersonRow, CrewWeek, CrewYesterdaySite } from './crew.api';
import { CrewNamesComponent } from './crew-names.component';
import { DraftRow } from '../site-day-words';
import { cellSay, crewSay, daySay, draftWorkers, markSay, markText, marked, rained, oneLess, personSay, phoneDays, weekSay, workersBody, workersProblem, yesterdayLine, yesterdayTitle } from './crew-words';

const day = (n: number, more = {}) => ({ day: `2026-11-0${n}`, sheets: 1, people: 6, missing: false, ...more });
const MONTH: CrewMonth = {
  sites: [{ id: 'p1', name: 'PRJ-A' }], projectId: 'p1', month: '2026-11', personDays: 7, hours: 56, missing: 1,
  days: [day(1, { sheets: 0, people: 0 }), day(2), day(3, { sheets: 0, people: 0, missing: true }), day(4)],
  rows: [{ name: 'Poseur', team: null, personDays: 5, hours: 40, cells: [{ day: '2026-11-02', people: 4, hours: 32, idle: 1 }, { day: '2026-11-04', people: 1, hours: 8, idle: 0 }] },
    { name: 'Poseur', team: 'ST-1', personDays: 2, hours: 16, cells: [{ day: '2026-11-02', people: 2, hours: 16, idle: 0 }] }],
};

/** T214 « Pointage »: the month of a chantier, read from its sheets. Invented data only. */
describe('Pointage (T214)', () => {
  it('says who was there, and never mixes our people with a subcontractor\'s', () => {
    expect(daySay(MONTH.rows, '2026-11-02')).toBe('4 poseur, 2 poseur (ST-1)');
    expect(cellSay(MONTH.rows[0], MONTH.days[1], MONTH.rows[0].cells[0])).toBe('lun. 2, Poseur : 4 personnes, 32 h, 1 sans travail');
  });

  it('on a phone: the newest day first, a day without a sheet stays, an empty Sunday and tomorrow do not', () => {
    expect(phoneDays(MONTH.days, '2026-11-03').map(d => d.day)).toEqual(['2026-11-03', '2026-11-02']);
  });

  it('a day without a sheet is in view and opens the form of that day', () => {
    TestBed.configureTestingModule({ imports: [CrewMonthComponent], providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(CrewMonthComponent);
    f.detectChanges();
    TestBed.inject(HttpTestingController).expectOne(r => r.url === '/api/crew/month').flush(MONTH);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).toContain('1 jour sans fiche.');
    const missing = el.querySelector<HTMLAnchorElement>('.days li.miss a')!;
    expect(missing.textContent).toContain('Pas de fiche');
    expect(missing.getAttribute('href')).toContain('jour=2026-11-03');
    expect(el.querySelectorAll('app-crew-grid tbody tr').length).toBe(2);
  });
});

/** T215, T216: the names of our own people. Invented names only. */
describe('Nos gens (T215, T216)', () => {
  const worker = (name: string, mark: 'PRESENT' | 'HALF' | 'ABSENT' = 'PRESENT', hours = 8) => ({ name, trade: 'Poseur', mark, hours });

  it('one touch says who is away; the erased name is never sent back', () => {
    const draft = draftWorkers([worker('Ali Un'), worker('Nom effacé'), worker('Sami Deux', 'HALF', 4)]);
    expect(draft.map(w => w.name)).toEqual(['Ali Un', 'Sami Deux']);
    const away = [marked(draft[0], 'ABSENT'), draft[1]];
    expect(crewSay(away)).toBe('0 présent, 1 demi-journée, 1 absent');
    expect(workersBody(away, 'a1').map(w => [w.mark, w.hours, w.articleId])).toEqual([['ABSENT', null, 'a1'], ['HALF', 4, 'a1']]);
    expect(workersProblem([draft[0], { ...draft[0], name: 'ali un' }])).toContain('deux fois');
    expect(workersProblem([{ ...draft[0], hours: '30' }])).toContain('24 au plus');
  });

  it('came and did not work: zero hours needs its reason, and is not an absence (T364)', () => {
    const [ali, sami] = draftWorkers([worker('Ali Un'), worker('Sami Deux', 'ABSENT', 0)]);
    expect(workersProblem([{ ...ali, hours: '0' }])).toContain('choisissez pourquoi');
    const wet = [ali, sami].map(rained);
    expect(workersProblem(wet)).toBe('');
    expect(crewSay(wet)).toBe('1 présent (1 sans travail), 1 absent');
    expect(workersBody(wet, '').map(w => [w.mark, w.hours, w.idleReason])).toEqual([['PRESENT', 0, 'RAIN'], ['ABSENT', null, null]]);
  });

  it('a person who gets a name leaves the number typed for the trade', () => {
    const row = { name: 'Poseur', quantity: '2', hours: '8', idle: '', article: '', team: '' } as unknown as DraftRow;
    const once = oneLess([row], 'poseur');
    expect(once[0].quantity).toBe('1');
    expect(oneLess(once, 'Poseur')).toEqual([]);
    expect(oneLess([row], 'Maçon')).toEqual([row]);
  });

  it('names stay off until the gérant says that the people were told', () => {
    TestBed.configureTestingModule({ imports: [CrewNamesComponent], providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting()] });
    const f = TestBed.createComponent(CrewNamesComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    f.componentRef.setInput('open', true);
    f.detectChanges();
    http.expectOne(r => r.url === '/api/crew/people').flush({ on: false, canSwitch: true, canWrite: false, items: [], total: 0, page: 0, size: 50 });
    f.detectChanges();
    const use = () => Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes('Utiliser les noms'))!;
    expect(use().disabled).toBeTrue();
    el.querySelector<HTMLInputElement>('.told input')!.click();
    f.detectChanges();
    use().click();
    const call = http.expectOne('/api/crew/names');
    expect(call.request.body).toEqual({ on: true, told: true });
    f.destroy();
  });
});

/** T217, T218: the month of each person, the week that somebody checked. Invented names only. */
describe('Le mois de chacun et la semaine vérifiée (T217, T218)', () => {
  const person: CrewPersonRow = { id: 'w1', name: 'Sami Deux', trade: 'Poseur', days: 1.5, halves: 1, absences: 1, hours: 12,
    marks: [{ day: '2026-11-02', days: 1, hours: 8 }, { day: '2026-11-03', days: 0.5, hours: 4 }, { day: '2026-11-04', days: 0, hours: 0 }] };
  const week: CrewWeek = { from: '2026-11-02', to: '2026-11-08', sheets: 5, missing: 1, checkedBy: null, checkedAt: null, changed: [], mayCheck: true };

  it('reads like the notebook: 1, a half, A', () => {
    expect(['02', '03', '04', '05'].map(d => markText(person, '2026-11-' + d))).toEqual(['1', '½', 'A', '']);
    expect(markSay(person, '2026-11-04')).toBe('mer. 4, Sami Deux : absent');
    expect(personSay(person)).toBe('1,5 journées, dont 1 demi-journée, 1 absence, 12 h');
    expect(weekSay(week)).toBe('5 jours écrits, 1 sans fiche');
    expect(weekSay({ ...week, checkedBy: 'Personne A', checkedAt: '2026-11-09T08:00:00Z', changed: ['2026-11-03'] })).toContain('changé depuis : mar. 3');
  });

  it('one press checks a week; what changed after can be checked again', () => {
    TestBed.configureTestingModule({ imports: [CrewWeeksComponent], providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting()] });
    const f = TestBed.createComponent(CrewWeeksComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    f.componentRef.setInput('projectId', 'p1');
    f.componentRef.setInput('month', '2026-11');
    f.detectChanges();
    http.expectOne(r => r.method === 'GET' && r.url === '/api/crew/weeks').flush([week]);
    f.detectChanges();
    expect(el.textContent).toContain('À vérifier');
    el.querySelector('button')!.click();
    const call = http.expectOne(r => r.method === 'POST');
    expect(call.request.body).toEqual({ projectId: 'p1', week: '2026-11-02' });
    call.flush(null);
    http.expectOne(r => r.method === 'GET').flush([{ ...week, checkedBy: 'Personne A', checkedAt: '2026-11-09T08:00:00Z' }]);
    f.detectChanges();
    expect(el.textContent).toContain('Vérifiée');
    expect(el.querySelector('button')).toBeNull();
  });

  it('the names arrive even when the month was read first', () => {
    TestBed.configureTestingModule({ imports: [CrewMonthComponent], providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap({ vue: 'personnes' })) } }] });
    const f = TestBed.createComponent(CrewMonthComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne(r => r.url === '/api/crew/month').flush(MONTH);
    f.detectChanges();
    const names = http.expectOne(r => r.url === '/api/crew/month/people');
    expect(names.cancelled).toBeFalse();
    names.flush({ on: true, items: [person], total: 1, page: 0, size: 50, days: 1.5, absences: 1, hours: 12 });
    f.detectChanges();
    expect((f.nativeElement as HTMLElement).textContent).toContain('Sami Deux');
  });
});

/** T219: « Hier sur vos chantiers ». Invented data only. */
describe('Hier sur vos chantiers (T219)', () => {
  const site: CrewYesterdaySite = { projectId: 'p1', name: 'PRJ-A', written: true, people: 10, hours: 80, article: 'Conduite DN 110', quantity: 40, uom: 'ML', others: 1 };

  it('says who was there and what was done, and opens the day', () => {
    const l = yesterdayLine(site, '2026-12-25', true);
    expect(l.detail).toBe('10 personnes, 80 h. 40 ML : Conduite DN 110, et 1 autre');
    expect(l.link).toBe('/fiches/p1/2026-12-25');
    expect(yesterdayTitle('2026-12-25', '2026-12-26')).toBe('Hier sur vos chantiers');
    expect(yesterdayTitle('2026-12-26', '2026-12-28')).toBe('Samedi sur vos chantiers');
  });

  it('a chantier without a sheet opens the form of that day, or the month for who only reads', () => {
    expect(yesterdayLine({ ...site, written: false }, '2026-12-25', true)).toEqual(jasmine.objectContaining({ late: 'Pas de fiche', link: '/fiches', params: { nouveau: '1', jour: '2026-12-25', chantier: 'p1' } }));
    expect(yesterdayLine({ ...site, written: false }, '2026-12-25', false).link).toBe('/pointage');
  });
});
