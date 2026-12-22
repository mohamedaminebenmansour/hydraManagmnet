import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PartiesComponent, PartyRow, partyState } from './parties.component';

const row = (o: Partial<PartyRow> = {}): PartyRow => ({ id: 't1', name: 'ST-1', type: 'SUPPLIER', phone: null, taxId: null, state: 'ACTIVE', owed: 1500, invoices: 2, oldest: '2026-12-01', late: true, ...o });

/** T75: the list « Tiers » and « Nouveau tiers ». Invented data only. */
describe('Tiers (T75)', () => {
  const start = async (rights: string[], seesOwed: boolean) => {
    TestBed.configureTestingModule({
      providers: [provideZoneChangeDetection(), provideRouter([{ path: 'tresorerie/parties', component: PartiesComponent }, { path: 'tresorerie/parties/:id', children: [] }]), provideHttpClient(),
        provideHttpClientTesting(), MessageService, { provide: AuthService, useValue: { can: (p: string) => rights.includes(p), me: () => null } }],
    });
    const harness = await RouterTestingHarness.create('/tresorerie/parties');
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(r => r.url === '/api/parties/list').flush({ items: [seesOwed ? row() : row({ owed: null, invoices: null, oldest: null, late: false })], total: 1, totalOwed: seesOwed ? 1500 : null, states: { ACTIVE: 1 }, seesOwed });
    harness.detectChanges();
    return { el: harness.routeNativeElement as HTMLElement, harness, http };
  };
  const press = (el: HTMLElement, label: string) => Array.from(el.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click();

  it('shows what we owe, and its total', async () => {
    const { el } = await start([], true);
    expect(el.textContent).toContain('En retard');
    expect(el.querySelector('tfoot')!.textContent!.replace(/\s/g, ' ')).toContain('1 500,000');
  });

  it('without the right of a payer: no column, no zero, no word about a debt', async () => {
    const { el } = await start([], false);
    expect(el.textContent).not.toMatch(/Factures à payer|0,000|doit/);
  });

  it('looks for the same company before creating a second one', async () => {
    const { el, harness, http } = await start(['PARTY_MANAGE'], true);
    press(el, 'Nouveau tiers');
    harness.detectChanges();
    const name = el.querySelector<HTMLInputElement>('#pc-name')!;
    name.value = 'ST-1'; name.dispatchEvent(new Event('input'));
    harness.detectChanges();
    press(el, 'Créer');
    http.expectOne(r => r.url === '/api/parties/duplicates/check').flush([{ id: 't1', name: 'ST-1', reason: 'Même nom', taxId: null }]);
    harness.detectChanges();
    expect(el.textContent).toContain('Ce tiers existe peut-être déjà');
    const again = Array.from(el.querySelectorAll('button')).find(b => b.textContent!.trim() === 'Créer quand même')!;
    expect(again.disabled).withContext('a reason is asked').toBeTrue();
    http.expectNone('/api/parties');
  });

  it('one word for each party', () => {
    expect([row(), row({ late: false }), row({ late: false, owed: 0 }), row({ late: false, owed: null, state: 'INACTIVE' })].map(partyState)).toEqual(['LATE', 'OWED', '', 'INACTIVE']);
  });
});
