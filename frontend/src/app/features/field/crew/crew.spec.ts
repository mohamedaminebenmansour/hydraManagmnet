import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { CrewMonthComponent } from './crew-month.component';
import { CrewMonth } from './crew.api';
import { cellSay, daySay, phoneDays } from './crew-words';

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
