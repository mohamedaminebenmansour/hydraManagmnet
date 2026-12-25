import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { QuantityPage, QuantityRow } from './article-gaps.component';
import { QuantitiesComponent, rowStates } from './quantities.component';

/** T158 « Quantités ». Invented data only. */
describe('Three quantities side by side (T158)', () => {
  let fixture: ComponentFixture<QuantitiesComponent>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;
  const row = (over: Partial<QuantityRow>): QuantityRow => ({ articleId: 'a1', articleNo: '101', designation: 'Pose PEHD', lot: 'Lot 1', unit: 'ML', planned: 2000, plannedAmount: 40000, done: 1050, due: 1000,
    dueAmount: 12000, billed: 900, billedAmount: 18000, gaps: [], ...over });
  const page = (over: Partial<QuantityPage>): QuantityPage => ({ rows: [], totals: { planned: 40000, due: 12000, billed: 18000 }, seesDone: true, seesDue: true, seesBilled: true, seesPrices: true, market: true,
    withVat: [], ...over });
  const open = (p: QuantityPage) => {
    TestBed.configureTestingModule({ imports: [QuantitiesComponent], providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(QuantitiesComponent);
    fixture.componentRef.setInput('projectId', 'p1');
    fixture.detectChanges();
    http.expectOne('/api/projects/p1/quantities').flush(p);
    fixture.detectChanges();
  };

  it('says a gap in words, and each paper to open appears once', () => {
    open(page({ rows: [row({ gaps: [
      { kind: 'DUE_NOT_BILLED', tone: 'bad', quantity: 100, text: 'Dû à ST-A, pas facturé au client : 100 ml.', open: 'DECOMPTE', target: 'm1' },
      { kind: 'DONE_NOT_BILLED', tone: 'wait', quantity: 150, text: 'Fait et accepté, pas facturé au client : 150 ml.', open: 'DECOMPTE', target: 'm1' },
      { kind: 'HIS_NOT_DUE', tone: 'wait', quantity: 50, text: 'Fait par ST-A, pas dans son attachement : 50 ml.', open: 'ATTACHEMENT', target: 'c1' }] }), row({ articleId: 'a2', articleNo: '102', designation: 'Tranchée' })] }));
    const text = el().textContent!;
    expect(text).toContain('1 article a un écart à regarder.');
    expect(text).toContain('Dû à ST-A, pas facturé au client : 100 ml.');
    const links = Array.from(el().querySelectorAll('app-article-gaps a')).map(a => a.getAttribute('href'));
    expect(links).toEqual(['/marches/m1?decompte=1', '/sous-traitants/c1?onglet=attachements&attachement=1']);
    const only = Array.from(el().querySelectorAll('button')).find(b => b.textContent!.includes('Dû, pas facturé'))!;
    only.click();
    fixture.detectChanges();
    expect(el().querySelectorAll('ul > li').length).toBe(1);
  });

  it('a column without its right is absent, not zero', () => {
    open(page({ rows: [row({ due: null, dueAmount: null, billed: null, billedAmount: null, plannedAmount: null })], seesDue: false, seesBilled: false, seesPrices: false, totals: { planned: null, due: null, billed: null } }));
    const text = el().textContent!;
    expect(text).not.toContain('Dû aux sous-traitants');
    expect(text).not.toContain('Facturé au client');
    expect(text).not.toContain('TND');
    expect(text).toContain('Fait et accepté');
  });

  it('a row HYDRA does not compare is not counted as a gap', () => {
    expect(rowStates(row({ gaps: [{ kind: 'NOT_COMPARED', tone: 'info', quantity: null, text: '…', open: 'CONTRAT', target: 'c1' }] }))).toEqual([]);
  });
});
