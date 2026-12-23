import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { BillLifeComponent } from './bill-life.component';
import { BILL_STATES, awaited, billChain, delayText, placesText } from './bill-words';
import { Bill, Detail, Receipt } from './market.api';
import { ReceiptPlacesComponent } from './receipt-places.component';

const flat = (s: string) => s.replace(/[\s\u00a0\u202f]+/g, ' ').trim();

const bill = (o: Partial<Bill> = {}): Bill => ({
  id: 'b1', number: 1, opening: false, day: '2026-02-28', amount: 8150.85, paid: 0, left: 8150.85, state: { code: 'TO_FILE', since: null, due: null, lateDays: 0 },
  paidOn: null, daysToPay: null, steps: [], next: ['FILED'], ...o,
});
const filed = bill({ steps: [{ id: 's1', kind: 'FILED', day: '2026-03-05', note: null, by: 'Finance' }], next: ['ACCEPTED', 'RETURNED'],
  state: { code: 'FILED', since: '2026-03-05', due: '2026-03-13', lateDays: 12 } });

describe('Life of a client bill (T88)', () => {
  beforeEach(() => TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] }));

  it('names each state with a word, an icon and a colour', () => {
    for (const s of Object.values(BILL_STATES)) { expect(s.label).toBeTruthy(); expect(s.look.icon).toMatch(/^pi-/); }
  });

  it('says what is awaited and how late it is', () => {
    expect(awaited(filed)).toBe('Réponse en retard de 12 jours');
    expect(awaited({ ...filed, state: { ...filed.state, lateDays: 0 } })).toBe('Réponse attendue le 13/03/2026');
    expect(awaited(bill())).toBe('');
    expect(billChain(filed).map(s => s.title)).toEqual(['Déposé', 'Réponse du client', 'Paiement']);
    expect(billChain(bill({ paidOn: '2026-05-15', daysToPay: 71, steps: filed.steps })).at(-1)?.detail).toBe('15/05/2026 · 71 jours après le dépôt');
  });

  it('never gives two steps the same name', () => {
    const s = (id: string, kind: 'FILED' | 'RETURNED') => ({ id, kind, day: '2026-03-05', note: null, by: null });
    const names = billChain(bill({ steps: [s('1', 'FILED'), s('2', 'RETURNED'), s('3', 'FILED'), s('4', 'RETURNED')] })).map(x => x.title);
    expect(new Set(names).size).toBe(names.length);
  });

  it('gives the real delay with the bills behind it, or says it is unknown', () => {
    expect(delayText({ days: null, bills: 0, toAccept: null, toPay: null })).toContain('inconnu');
    expect(delayText({ days: 62, bills: 4, toAccept: 12, toPay: 50 })).toBe('Ce client paie en 62 jours après le dépôt, dont 12 jours pour accepter et 50 jours pour payer (médiane des 4 derniers décomptes payés).');
    expect(flat(placesText({ id: 'r', places: [{ billId: null, number: null, amount: 100 }, { billId: 'b1', number: 1, amount: 50.5 }], unplaced: 0, chosen: true })))
      .toBe('avance : 100,000 · n°1 : 50,500 (choisi)');
  });

  it('says the next step in one click, with the date of today', () => {
    const f = TestBed.createComponent(BillLifeComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('bill', filed);
    f.componentRef.setInput('today', '2026-03-25');
    f.componentRef.setInput('canSay', true);
    f.detectChanges();
    const button = (text: string) => [...f.nativeElement.querySelectorAll('button')].find((b: HTMLElement) => b.textContent!.includes(text)) as HTMLElement;
    button('Accepté par le client').click();
    const call = http.expectOne('/api/markets/decomptes/b1/steps');
    expect(call.request.body).toEqual({ kind: 'ACCEPTED', day: '2026-03-25', note: null });
    call.flush(null);
    // a bill sent back needs its reason
    f.detectChanges();
    button('Renvoyé par le client').click();
    f.detectChanges();
    button('Enregistrer le renvoi').click();
    f.detectChanges();
    http.expectNone('/api/markets/decomptes/b1/steps');
    expect(f.nativeElement.textContent).toContain('Écrivez ce qu\'il faut corriger.');
  });

  it('shows no button to the person who only reads', () => {
    const f = TestBed.createComponent(BillLifeComponent);
    f.componentRef.setInput('bill', filed);
    f.componentRef.setInput('today', '2026-03-25');
    f.detectChanges();
    expect(f.nativeElement.querySelector('button')).toBeNull();
  });

  it('refuses to place more than the receipt, and gives it back to the calculation', () => {
    const f = TestBed.createComponent(ReceiptPlacesComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    const receipt: Receipt = { id: 'r1', number: null, date: '2026-05-15', label: 'Virement', amount: 5000 };
    f.componentInstance.show({ market: { id: 'm1' }, life: { bills: [bill(), bill({ id: 'b2', number: 2, amount: 14490.4 }), bill({ id: 'b3', number: 3, amount: -10 })],
      receipts: [{ id: 'r1', places: [{ billId: 'b1', number: 1, amount: 0.1 }, { billId: 'b2', number: 2, amount: 0.2 }], unplaced: 0, chosen: true }] } } as unknown as Detail, receipt);
    f.detectChanges();
    const c = f.componentInstance as unknown as { total(): number; problem(): string; type(b: Bill, v: string): void; save(auto: boolean): void };
    expect(f.nativeElement.querySelectorAll('input').length).toBe(2);
    expect(c.total()).toBe(0.3);
    c.type(bill({ id: 'b2' }), '6 000');
    expect(c.problem()).toContain('dépasse');
    c.save(true);
    const call = http.expectOne('/api/markets/m1/receipts/r1/places');
    expect(call.request.body).toEqual([]);
    call.flush(null);
  });
});
