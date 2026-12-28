import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { OrderLookComponent } from '@app/features/stock/order/order-look.component';
import { DecisionsComponent } from './decisions.component';

@Component({ imports: [DecisionsComponent, OrderLookComponent], template: `<app-decisions><ng-template let-id><app-order-look [id]="id" /></ng-template></app-decisions>` })
class PageComponent {}

describe('« Voir » opens the order where it is decided (T343)', () => {
  it('supplier, lines and prices, then « Valider » in the same window', async () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(PageComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    const button = (label: string, inside: Element = el) => Array.from(inside.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!;
    f.detectChanges();
    http.expectOne(r => r.url === '/api/my-actions/decisions').flush({ total: 1, late: 0, page: 0, size: 20, items: [{ stepInstanceId: 's1', instanceId: 'i1', subjectType: 'PURCHASE_ORDER', subjectId: 'o1',
      who: 'Fournisseur Alpha', amount: 1200, what: null, invoice: null, source: null, projectName: 'PRJ-A', askedBy: null, since: null, late: false, stepName: 'Visa', act: 'APPROVE', paper: null,
      hasPaper: false, looks: [], canApprove: true, bulk: false }] });
    f.detectChanges();
    button('Voir').click();
    f.detectChanges();
    await f.whenStable(); // the window comes at the first « Voir »
    f.detectChanges();
    http.expectOne('/api/purchase-orders/o1').flush({ id: 'o1', projectId: 'p', projectName: 'PRJ-A', supplierPartyId: 'f', supplierName: 'Fournisseur Alpha', status: 'PENDING_APPROVAL', expectedAt: '2027-01-15',
      lines: [{ id: 'l', purchaseOrderId: 'o1', itemId: 't', itemName: 'Tube DN 200', qtyOrdered: 100, uom: 'ML', unitPrice: 12 }] });
    f.detectChanges();
    const panel = el.querySelector('dialog')!;
    expect(panel.open).toBeTrue();
    for (const said of ['Fournisseur Alpha', '15/01/2027', 'Tube DN 200', '100', '12,000', '1 200,000']) expect(panel.textContent!.replace(/\s/g, ' ')).toContain(said);
    button('Valider', panel).click();
    f.detectChanges();
    http.expectOne({ method: 'POST', url: '/api/processes/i1/steps/s1/complete' }).flush({ newStatus: 'DONE' });
    expect(panel.open).toBeFalse();
  });
});
