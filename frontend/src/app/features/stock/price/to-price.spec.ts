import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ToPriceComponent } from './to-price.component';
import { ToPriceLine } from './to-price.api';

const LINE: ToPriceLine = { lineId: 'l1', deliveryId: 'b1', delivery: 'BL-7', receivedOn: '2026-12-10', order: null, supplierName: 'Fournisseur A', projectName: 'PRJ-A',
  itemName: 'Sable', uom: 'm3', quantity: 8, unitPrice: null, value: null, knownPrice: 45.5, knownFrom: 'BC-1', knownOn: '2026-11-02', state: 'NO_PRICE' };

describe('« À valoriser » (T37 A8)', () => {
  const setup = (...perms: string[]) => {
    TestBed.configureTestingModule({
      imports: [ToPriceComponent, NoopAnimationsModule],
      providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
        { provide: AuthService, useValue: { can: (p: string) => perms.includes(p), me: () => null } }],
    });
    const f = TestBed.createComponent(ToPriceComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    const answer = () => {
      http.expectOne(r => r.method === 'GET' && r.url === '/api/purchase-orders/to-price').flush({ items: [LINE], total: 1, pricedValue: 0, noPrice: 1, priced: 0, page: 0, size: 50 });
      f.detectChanges();
    };
    answer();
    (f.nativeElement.querySelector('tbody tr') as HTMLElement).click();
    f.detectChanges();
    const button = (text: string) => Array.from(document.querySelectorAll('button')).find(b => b.textContent!.includes(text));
    return { f, http, button, answer };
  };

  it('copies the last known price in one tap, shows the value and saves it', () => {
    const { f, http, button, answer } = setup(PERM.PURCHASE_READ, PERM.PURCHASE_WRITE);
    expect(document.body.textContent).toContain('Dernier prix de ce fournisseur');
    button('Reprendre ce prix')!.click();
    f.detectChanges();
    expect(document.body.textContent!.replace(/\s/g, ' ')).toContain('364,000');
    button('Enregistrer le prix')!.click();
    const put = http.expectOne('/api/purchase-orders/to-price/l1');
    expect(put.request.body).toEqual({ unitPrice: 45.5 });
    put.flush(null, { status: 204, statusText: 'No Content' });
    answer();
  });

  it('asks for a price instead of sending nothing', () => {
    const { f, http, button } = setup(PERM.PURCHASE_READ, PERM.PURCHASE_WRITE);
    button('Enregistrer le prix')!.click();
    f.detectChanges();
    expect(document.body.textContent).toContain('Écrivez le prix.');
    http.expectNone(r => r.method === 'PUT');
  });

  it('who may only read sees the line, without a form', () => {
    const { button } = setup(PERM.PURCHASE_READ);
    expect(document.body.textContent).toContain('Reste à facturer');
    expect(document.querySelector('#tp-price')).toBeNull();
    expect(button('Enregistrer le prix')).toBeUndefined();
  });
});
