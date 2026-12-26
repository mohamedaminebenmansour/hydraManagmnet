import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { lastMonth } from './period-export.component';
import { PotListComponent } from './pot-list.component';

describe('the one page of balances (T223)', () => {
  const pots = [{ id: 'b', type: 'BANK', name: 'Banque A', active: true }, { id: 'c', type: 'PROJECT', name: 'Caisse PRJ-A', active: true }, { id: 'p', type: 'CURRENT', name: 'Associé A', active: true }];

  async function open(balances: Record<string, number | null>, seen = pots) {
    TestBed.configureTestingModule({ imports: [PotListComponent], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
      { provide: AuthService, useValue: { can: () => true, me: () => ({ isOwner: true }) } }] });
    const f = TestBed.createComponent(PotListComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.match(r => r.url === '/api/cash/pots').forEach(r => r.flush(seen));
    f.detectChanges();
    for (const p of seen) http.match(r => r.url === `/api/cash/pots/${p.id}/balance`).forEach(r => r.flush({ balance: balances[p.id], hidden: balances[p.id] === null }));
    f.detectChanges();
    http.match(r => r.url === '/api/cash/movements').forEach(r => r.flush([
      { id: '1', label: 'Facture A', amount: 500, status: 'DRAFT', movementDate: '2026-12-01', processInstanceId: 'x' }, { id: '2', label: 'Brouillon', amount: 10, status: 'DRAFT', movementDate: '2026-12-01' }]));
    f.detectChanges();
    return (f.nativeElement as HTMLElement).textContent!.replace(/[\s\u00a0\u202f]+/g, ' ');
  }

  it('the total holds the banks and the boxes, never the debt of a partner', async () => {
    expect(await open({ b: 1000, c: 200.5, p: -9000 })).toContain('Dans les banques et les caisses1 200,500');
  });

  it('a box to count first: the total says it, it does not leave it out', async () => {
    expect(await open({ b: 1000, c: null, p: 0 })).toContain('Dans les banques et les caissesComptez d\'abord');
  });

  it('who does not see the banks is not told that they are in the total', async () => {
    expect(await open({ c: 200.5 }, [pots[1]])).toContain('Dans les caisses200,500');
  });

  it('a payment sent for approval waits; a draft nobody sent does not', async () => {
    const text = await open({ b: 1, c: 1, p: 0 });
    expect(text).toContain('Paiements en attente de visa (1)');
    expect(text).toContain('Facture A');
    expect(text).not.toContain('Brouillon');
  });

  it('the export opens on the month that ended', () => {
    expect(lastMonth(new Date(2027, 0, 15))).toEqual({ from: '2026-12-01', to: '2026-12-31' });
    expect(lastMonth(new Date(2027, 2, 31))).toEqual({ from: '2027-02-01', to: '2027-02-28' });
  });
});
