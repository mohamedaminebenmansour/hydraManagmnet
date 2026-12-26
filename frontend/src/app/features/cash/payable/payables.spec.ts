import { Component, provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { OwedToUsComponent } from './owed-to-us.component';
import { PayablesComponent } from './payables.component';

@Component({ template: '' })
class Blank {}

const flat = (s: string | null | undefined) => (s ?? '').replace(/\s+/g, ' ').trim();
const base = { projectId: 'p1', projectName: 'PRJ-A', supplierPartyId: 't1', dueBand: 'NONE', daysLate: null };
const invoice = { ...base, kind: 'INVOICE', id: 'f1', supplierName: 'FRS-1', reference: 'FA-1', invoiceDate: '2026-12-01', dueDate: '2026-12-31', netToPay: 700, paid: 0, inProgress: 0, leftToPay: 700 };
const work = { ...base, kind: 'SUBCONTRACT', id: 'c1', supplierName: 'ST-1', reference: 'ST-C-1', invoiceDate: null, dueDate: null, netToPay: null, paid: null, inProgress: null, leftToPay: 21000 };

/** T149: « À payer », the two sides. */
describe('À payer (T149)', () => {
  async function start(rights: string[], url: string) {
    TestBed.configureTestingModule({
      providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), MessageService,
        provideRouter([{ path: 'tresorerie/a-payer', component: PayablesComponent }, { path: 'tresorerie/a-payer/on-nous-doit', component: OwedToUsComponent }, { path: 'marches/:id', component: Blank }]),
        { provide: AuthService, useValue: { can: (p: string) => rights.includes(p) } }],
    });
    const harness = await RouterTestingHarness.create(url), http = TestBed.inject(HttpTestingController);
    const flush = (path: string, body: object) => { http.match(r => r.url === path).forEach(r => r.flush(body)); harness.detectChanges(); };
    return { harness, http, flush, el: harness.routeNativeElement!.parentElement! };
  }
  const tabs = (el: HTMLElement) => Array.from(el.querySelectorAll('app-payable-tabs a')).map(a => flat(a.textContent));

  it('shows invoices and work without an invoice in one total, and never a zero for what is not known', async () => {
    const { el, flush } = await start(['CASH_SUBMIT', 'MARKET_READ'], '/tresorerie/a-payer');
    flush('/api/payables', { items: [invoice, work], total: 2, totalLeft: 21700, waiting: 21000, page: 0, size: 50 });
    expect(tabs(el)).toEqual(['On doit', 'On nous doit', 'Payé sans facture']);
    expect(flat(el.querySelector('tfoot')!.textContent)).toContain('21 700,000');
    expect(flat(el.querySelector('.part')!.textContent)).toContain('21 000,000');
    const row = flat(Array.from(el.querySelectorAll('tbody tr')).find(r => r.textContent!.includes('ST-1'))!.textContent);
    expect(row).toContain('ST-C-1 · facture à recevoir');
    expect(row).toContain('—');
    expect(row).not.toMatch(/(^|\s)0,000/);
  });

  it('a click asks for the payment, already filled, and says where the amount comes from', async () => {
    const { el, flush, harness } = await start(['CASH_SUBMIT'], '/tresorerie/a-payer');
    expect(tabs(el)).toEqual(['On doit', 'Payé sans facture']);
    flush('/api/payables', { items: [work], total: 1, totalLeft: 21000, waiting: 21000, page: 0, size: 50 });
    const page = harness.routeDebugElement!.componentInstance as PayablesComponent;
    page.open({ ...work });
    expect(page.work()).toEqual({ kind: 'OUT', partyId: 't1', projectId: 'p1', amount: 21000, label: 'Travaux validés — ST-C-1' });
    expect([page.invoice(), page.from()?.link]).toEqual([null, '/sous-traitants/c1']);
    page.open({ ...invoice });
    expect([page.invoice(), page.work(), page.from()?.link]).toEqual(['f1', null, '/stock/factures/f1']);
  });

  it('« On nous doit »: what is late first, its reason, the total; a click on a late décompte opens it, where « Relancer » is', async () => {
    const { el, flush, harness } = await start(['MARKET_READ'], '/tresorerie/a-payer/on-nous-doit');
    expect(tabs(el)).toEqual(['On nous doit']);
    flush('/api/markets/owed', { items: [{ id: 'm1:BILL:d3', marketId: 'm1', kind: 'BILL', label: 'Décompte n°3', who: 'CLIENT-1 · PRJ-A', date: '2026-11-02', state: 'LATE', amount: 90000.5, why: 'Date donnée passée' }],
      total: 1, totalAmount: 90000.5, page: 0, size: 50 });
    const text = flat(el.textContent);
    for (const w of ['Date passée', 'Décompte n°3', 'CLIENT-1 · PRJ-A', 'Date donnée passée', '90 000,500']) expect(text).toContain(w);
    (el.querySelector('tbody tr') as HTMLElement).click();
    await harness.fixture.whenStable();
    const { Router } = await import('@angular/router');
    expect(TestBed.inject(Router).url).toBe('/marches/m1?onglet=decomptes&voir=d3');
  });
});
