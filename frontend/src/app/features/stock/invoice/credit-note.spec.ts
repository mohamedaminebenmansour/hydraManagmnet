import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { mapFacture } from '@app/core/models/stock.model';
import { billChain } from '@app/features/market/bill-words';
import { PartyAccountComponent } from '@app/features/cash/party/party-account.component';
import { CreditNoteComponent, creditVat } from './credit-note.component';

/** T451: what the three repairs say on their page. */
describe('The credit note, the account of a supplier, the reason of the client (T451)', () => {
  beforeEach(() => TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] }));
  const words = (e: HTMLElement) => e.textContent!.replace(/\s+/g, ' ');

  it('proposes the TVA with the rate of the invoice', () => {
    expect(creditVat(544.75, { amountHt: 5382, amountTva: 1022.58 })).toBe(103.503);
    expect(creditVat(null, { amountHt: 5382, amountTva: 1022.58 })).toBeNull();
    expect(creditVat(10, { amountHt: null, amountTva: null })).toBeNull();
  });

  it('lists the credit notes and sends positive amounts', () => {
    const f = TestBed.createComponent(CreditNoteComponent);
    f.componentRef.setInput('invoice', mapFacture({ id: 'f1', reference: 'FA-77', amountHt: 5382, amountTva: 1022.58, balance: { leftToPay: 6404.58 }, credits: [{ id: 'c1', reference: 'AV-12', date: '2026-12-12', amount: 648.253 }] }));
    f.componentRef.setInput('mayWrite', true);
    f.detectChanges();
    expect(words(f.nativeElement)).toContain('Avoir AV-12 du 12/12/2026');
    const p = f.componentInstance as unknown as { number: { set(v: string): void }; why: { set(v: string): void }; setHt(v: number): void; save(): void; after(): number };
    p.number.set('AV-13'); p.why.set('1 tube cassé'); p.setHt(100);
    expect(p.after()).toBe(6285.58);
    p.save();
    const sent = TestBed.inject(HttpTestingController).expectOne('/api/factures/f1/credits').request.body;
    expect([sent.amountHt, sent.amountTva, sent.reference]).toEqual([100, 19, 'AV-13']);
  });

  it('says what is left to a supplier, and why his statement differs', () => {
    const f = TestBed.createComponent(PartyAccountComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('partyId', 'p1');
    f.detectChanges();
    http.expectOne('/api/parties/p1/account').flush({ left: 1428, unlinked: 0, drafts: 1, draftAmount: 357, invoices: [{ id: 'i1', reference: 'FA-1', projectName: 'PRJ-A', date: '2026-12-12', state: 'TO_PAY', amount: 1190, paid: 0, left: 1190, documentId: null }] });
    f.detectChanges();
    expect(words(f.nativeElement)).toContain('1 facture attend une validation : 357,000 TND');
    http.expectOne(r => r.url === '/api/evidence/invoices').flush([{ key: 'i1', papers: 0, missing: 'ni scan ni photo', more: 0, items: [] }]);   // T452: the server says which paper is there
    f.detectChanges();
    expect(words(f.nativeElement)).toContain('Pas de papier');
    const p = f.componentInstance as unknown as { his: { set(v: number): void }; compare(): void };
    p.his.set(1785); p.compare();
    http.expectOne('/api/parties/p1/account/compare?balance=1785').flush({ ours: 1428, his: 1785, difference: 357, why: ['La facture FA-3 est encore en brouillon.'] });
    f.detectChanges();
    expect(words(f.nativeElement)).toContain('Il demande plus que votre compte');
  });

  it('keeps the life of a bill when the reason of a part payment is written', () => {
    const chain = billChain({ id: 'b', number: 1, opening: false, day: '2026-11-30', amount: 100, paid: 60, left: 40, state: { code: 'PART_PAID', since: null, due: null, lateDays: 0 }, paidOn: null, daysToPay: null, next: [],
      steps: [{ id: 's', kind: 'SHORT', day: '2026-12-20', note: 'Pénalité', by: null }] });
    expect(chain.map(c => c.title)).toEqual(['Payé en partie', 'À déposer', 'Payé en partie']);
  });
});
