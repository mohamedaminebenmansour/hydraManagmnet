import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { MonthReview } from '@app/core/services/period.service';
import { AskService, Question } from '@app/shared/ui/ask.service';
import { MonthReviewComponent } from '../../periods/month-review.component';
import { BcDetailComponent } from '../bc-detail.component';

/** T318: one question before what is final, and it says the result. */
describe('One question before what is final (T318)', () => {
  let asked: Question[], yes: boolean, http: HttpTestingController;
  const plain = (s: string) => s.replace(/\s/g, ' ');
  beforeEach(() => {
    asked = [];
    yes = false;
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
      { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({})), snapshot: { paramMap: convertToParamMap({ month: '2026-11' }), queryParamMap: convertToParamMap({}) } } },
      { provide: AuthService, useValue: { can: () => true, me: () => ({ isOwner: true }) } },
      { provide: AskService, useValue: { ask: (q: Question) => { asked.push(q); return Promise.resolve(yes); } } }] });
    http = TestBed.inject(HttpTestingController);
  });

  it('an order: supplier, total, and a delivery day already gone; « Annuler » sends nothing', async () => {
    const page = TestBed.createComponent(BcDetailComponent).componentInstance;
    page.bc.set({ id: 'o1', projectId: 'p', projectName: 'PRJ-A', supplierName: 'Fournisseur Alpha', status: 'DRAFT', expectedAt: '2026-01-15',
      lines: [{ id: 'l', purchaseOrderId: 'o1', itemId: 't', qtyOrdered: 100, uom: 'ML', unitPrice: 12 }] });
    await page.confirm();
    expect(plain(asked[0].text)).toContain('Fournisseur Alpha, PRJ-A : 1 200,000 TND HT. La livraison prévue le 15/01/2026 est déjà passée.');
    http.expectNone(r => r.method === 'POST');
    yes = true;
    await page.confirm();
    http.expectOne(r => r.method === 'POST' && r.url === '/api/purchase-orders/o1/confirm');
  });

  it('a month: its name, the money at its end, what is left to look at', async () => {
    const page = TestBed.createComponent(MonthReviewComponent).componentInstance;
    const r = { state: { month: '2026-11', label: 'novembre 2026' }, blocks: [], warnings: [{ code: 'NO_RIB', level: 'WARN' }], pots: [{ closing: 1000.1 }, { closing: 0.2 }], canForce: true } as unknown as MonthReview;
    await page.close(r);
    expect(asked[0].title).toBe('Clôturer novembre 2026 ?');
    expect(plain(asked[0].text)).toContain('1 000,300 TND. 1 point encore à régler ou à regarder. Plus rien ne change');
    http.expectNone(x => x.method === 'POST');
    yes = true;
    await page.close(r);
    http.expectOne(x => x.method === 'POST' && x.url.startsWith('/api/periods/close'));
  });
});
