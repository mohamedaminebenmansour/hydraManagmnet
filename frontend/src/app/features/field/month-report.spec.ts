import { provideZonelessChangeDetection } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { MonthReport, MonthReportComponent } from './month-report.component';

describe('T245 « Rapport du mois »', () => {
  const REPORT: MonthReport = { company: 'SOC-A', projectId: 'p', project: 'PRJ-B', client: 'MO-A', month: '2026-03', waiting: 1, sheets: 2, peopleHours: 80, machineHours: 12, daysStopped: 3,
    works: [{ article: 'Pose DN 110', unit: 'ml', month: 80, since: 180, planned: 360 }], hours: [{ kind: 'PEOPLE', name: 'Manœuvre', hours: 80 }],
    stops: [{ cause: 'Pluie', from: '2026-03-02', to: null, place: null, days: 3 }], tests: null, materials: null, photos: [] };

  async function open(month: string) {
    TestBed.configureTestingModule({ providers: [provideZonelessChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
      { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ projectId: 'p', month })) } }] });
    const f = TestBed.createComponent(MonthReportComponent);
    await f.whenStable();
    const call = TestBed.inject(HttpTestingController).expectOne(r => r.url === '/api/site-days/month');
    call.flush(REPORT);
    await f.whenStable();
    return { month: call.request.params.get('month'), text: (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ') };
  }

  it('says the month, the total since the start and what is not counted yet', async () => {
    const p = await open('2026-03');
    expect(p.month).toBe('2026-03');
    expect(p.text).toContain('360 (50 %)');
    expect(p.text).toContain('1 quantité envoyée ce mois n\'a pas encore été acceptée');
    expect(p.text).toContain('3 jours d\'arrêt ce mois.');
    expect(p.text).not.toContain('Essais');
  });

  it('never opens a month to come', async () => {
    expect((await open('2999-01')).month).not.toBe('2999-01');
  });

  it('T376: a day says what is counted, where, and apart what waits; the files have the same address', async () => {
    TestBed.configureTestingModule({ providers: [provideZonelessChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
      { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ projectId: 'p', month: '2026-03-10' })) } }] });
    const f = TestBed.createComponent(MonthReportComponent);
    await f.whenStable();
    const call = TestBed.inject(HttpTestingController).expectOne(r => r.url === '/api/site-days/report');
    expect(call.request.params.get('period')).toBe('2026-03-10');
    const piece = { entryId: 'e1', day: '2026-03-10', number: '2.4', article: 'Pose DN 110', unit: 'ml', quantity: 50.5, where: 'Conduite A : de R1 à R2' };
    call.flush({ ...REPORT, pieces: [piece], waits: [{ ...piece, entryId: 'e2', quantity: 70, where: null }], closed: [{ day: '2026-03-10', by: 'Chef A', at: '16:10' }] });
    await f.whenStable();
    const el = f.nativeElement as HTMLElement, text = el.textContent!.replace(/\s+/g, ' ');
    expect(text).toContain('Rapport du mardi 10 mars 2026');
    expect(text).toContain('Journée finie, dit par Chef A à 16:10.');
    expect(text).toContain('Conduite A : de R1 à R2');
    expect(el.querySelector('.apart')!.textContent!.replace(/\s+/g, ' ')).toContain('70 ml');
    expect(Array.from(el.querySelectorAll('a.file')).map(a => a.getAttribute('href'))).toEqual(['pdf', 'excel'].map(k => `/api/site-days/report/${k}?projectId=p&period=2026-03-10`));
  });

  it('T377: a week is its Monday; the columns of the company, the rain and the breakdowns are said, day by day', async () => {
    TestBed.configureTestingModule({ providers: [provideZonelessChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
      { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ projectId: 'p', month: 'semaine-2026-03-15' })) } }] });
    const f = TestBed.createComponent(MonthReportComponent);
    await f.whenStable();
    const call = TestBed.inject(HttpTestingController).expectOne(r => r.url === '/api/site-days/report');
    expect(call.request.params.get('period')).toBe('semaine-2026-03-09');
    call.flush({ ...REPORT, columns: [{ key: 'DONE', label: 'Quantité', number: true }, { key: 'ARTICLE', label: 'Désignation', number: false }, { key: 'BEFORE', label: 'Avant', number: true }, { key: 'LEFT', label: 'Reste', number: true }],
      pieces: [{ entryId: 'e1', day: '2026-03-10', number: null, article: 'Pose DN 110', unit: 'ml', quantity: 80, where: null }],
      said: { days: [{ day: '2026-03-10', peopleHours: 80, machineHours: 0 }, { day: '2026-03-11', peopleHours: 8, machineHours: 0 }], conditions: [{ family: 'WEATHER', label: 'Pluie', days: ['2026-03-11'] }], idle: [{ kind: 'MACHINE', name: 'Pelle 1', reason: 'En panne', days: ['2026-03-10', '2026-03-11'] }] } });
    await f.whenStable();
    const el = f.nativeElement as HTMLElement, say = (n: Element) => n.textContent!.replace(/\s+/g, ' ').trim();
    expect(say(el)).toContain('Rapport de la semaine du 09/03/2026 au 15/03/2026');
    expect(Array.from(el.querySelectorAll('thead th')).map(say)).toEqual(['Quantité', 'Désignation', 'Avant', 'Reste']);
    expect(Array.from(el.querySelectorAll('tbody td')).map(say)).toEqual(['80 ml', 'Pose DN 110', '100 ml', '180 ml']);
    expect(Array.from(el.querySelectorAll('article')).map(say)).toEqual(['mardi 10 mars80 h de travail · Pelle 1 : en pannePose DN 110endroit pas dit80 ml', 'mercredi 11 mars8 h de travail · Pluie · Pelle 1 : en panne']);
    expect(say(el)).toContain('Pelle 1 : en panne10/03, 11/032 j');
  });
});
