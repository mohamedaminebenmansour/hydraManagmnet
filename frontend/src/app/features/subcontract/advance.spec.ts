import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { SubAdvanceComponent } from './advance.component';
import { AdvancePage } from './subcontract.api';
import { advanceError, advanceText } from './subcontract-words';

/** T167: the repayment of an advance, on the account of a subcontractor. Invented data only. */
describe('Avance reprise', () => {
  const PAGE: AdvancePage = {
    way: { way: 'SHARE', share: 10, fixed: null }, reason: null, given: 10000, repaid: 4000, open: 6000, atEnd: 0, askReason: true, canChange: true, version: 3,
    steps: [{ attachmentId: 'a1', number: 1, periodEnd: '2026-12-01', proposed: 4000, said: null, reason: null, taken: 4000, open: 6000 }],
  };
  let http: HttpTestingController;

  function show(page: AdvancePage) {
    TestBed.configureTestingModule({ imports: [SubAdvanceComponent], providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    http = TestBed.inject(HttpTestingController);
    const f = TestBed.createComponent(SubAdvanceComponent);
    f.componentRef.setInput('contract', 'c1');
    f.componentRef.setInput('version', 1);
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1/advance').flush(page);
    f.detectChanges();
    return f;
  }

  it('says what was given, repaid and what stays open', () => {
    const text = (show(PAGE).nativeElement as HTMLElement).textContent!.replace(/\s/g, ' ');
    expect(text).toContain('encore ouverte 6 000,000 TND (reprise 10 % de chaque situation)');
    expect(text).toContain('Situation n°1');
  });

  it('shows no button without the right, and asks a reason once the contract is used', () => {
    expect((show({ ...PAGE, canChange: false }).nativeElement as HTMLElement).textContent).not.toContain('Changer');
    TestBed.resetTestingModule();
    const f = show(PAGE), c = f.componentInstance as unknown as { openWay(): void; saveWay(): void; reason: { set(v: string): void } };
    c.openWay();
    c.saveWay();
    http.expectNone(r => r.method === 'PUT');
    c.reason.set('Article 6 du contrat');
    c.saveWay();
    expect(http.expectOne(r => r.method === 'PUT').request.body).toEqual({ way: 'SHARE', share: 10, fixed: null, reason: 'Article 6 du contrat', version: 3 });
  });

  it('uses the words of the contract', () => {
    expect(advanceText({ way: 'ONCE', share: null, fixed: null })).toBe('reprise en une fois');
    expect(advanceError('SHARE', 101)).toBeTruthy();
    expect(advanceError('FIXED', null)).toBeTruthy();
    expect(advanceError('ONCE', null)).toBeNull();
  });
});
