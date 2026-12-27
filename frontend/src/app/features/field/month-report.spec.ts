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
});
