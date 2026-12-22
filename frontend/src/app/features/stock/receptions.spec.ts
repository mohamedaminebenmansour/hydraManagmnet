import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { ReceptionsComponent, expectedLine } from './receptions.component';

/** T74: the list « Réceptions ». Invented data only. */
describe('Réceptions (T74)', () => {
  const start = async (rights: string[]) => {
    TestBed.configureTestingModule({
      providers: [provideZoneChangeDetection(), provideRouter([{ path: 'stock/receptions', component: ReceptionsComponent }]), provideHttpClient(), provideHttpClientTesting(), MessageService,
        { provide: AuthService, useValue: { can: (p: string) => rights.includes(p) } }],
    });
    const harness = await RouterTestingHarness.create('/stock/receptions?status=POSTED');
    const http = TestBed.inject(HttpTestingController);
    http.match(r => r.url.startsWith('/api/projects')).forEach(r => r.flush([]));
    const asked = http.expectOne(r => r.url === '/api/receptions');
    expect(asked.request.params.get('status')).toBe('POSTED');
    asked.flush({ items: [{ id: 'b1', reference: 'BL-1', supplierName: 'ST-1', projectName: 'PRJ-A', status: 'POSTED', receivedAt: '2026-12-20', lines: 2 }], total: 1, statuses: { POSTED: 1 } });
    return { harness, http };
  };

  it('shows the lines the server gives, and one press from a late delivery to its form', async () => {
    const { harness, http } = await start(['STOCK_MOVE']);
    http.expectOne('/api/receptions/expected').flush({ total: 1, items: [{ id: 'o1', order: 'BC-1', supplierName: 'ST-1', projectName: 'PRJ-A', expectedAt: '2026-12-18', late: 4 }] });
    harness.detectChanges();
    const el = harness.routeNativeElement!;
    expect(el.textContent).toContain('BL-1');
    expect(el.textContent).toContain('4 jours de retard');
    expect(el.querySelector('hydra-list-row a')!.getAttribute('href')).toBe('/stock/receptions/new?bcId=o1');
  });

  it('who only reads has neither the button nor the deliveries to receive', async () => {
    const { harness, http } = await start([]);
    http.expectNone('/api/receptions/expected');
    harness.detectChanges();
    expect(harness.routeNativeElement!.textContent).not.toContain('Nouvelle réception');
  });

  it('a delivery planned today is not late', () => {
    const o = { id: 'o', order: null, supplierName: null, projectName: 'PRJ-A', expectedAt: '2026-12-22', late: 0 };
    expect(expectedLine(o)).toEqual({ title: 'Fournisseur non choisi', detail: 'PRJ-A · prévue aujourd\'hui', late: '' });
  });
});
