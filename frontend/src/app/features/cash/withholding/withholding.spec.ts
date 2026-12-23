import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { BehaviorSubject } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { taxLimitsText } from '@app/core/services/purchase-tax.service';
import { emptyQuery } from '@app/shared/list/list-query';
import { ClientBoard, Register, WithheldLine } from './withholding.api';
import { givenGroups, monthText, pageOf, total } from './withholding-words';
import { WithholdingsComponent } from './withholdings.component';

const line = (id: string, more: Partial<WithheldLine> = {}): WithheldLine => ({
  id, movementId: 'm-' + id, number: 'DEP-' + id, date: '2026-12-05', partyId: 's1', party: 'Fournisseur A', taxId: null, project: 'PRJ-A', factureId: null, invoice: 'FA-1', rule: 'Société à 20 %', rate: 1,
  settled: 2000, base: 2000, amount: 20, reason: null, state: 'PAID', certificateId: null, certificate: null, certificateOn: null, certificateBy: '2027-01-31', late: false, ...more,
});
const REGISTER: Register = {
  dueDay: 28, left: 50, toCertify: 2, wrong: [], lines: [line('1'), line('2', { amount: 30, base: 3000 }), line('3', { state: 'IN_PROGRESS' })],
  months: [{ month: '2026-12', dueOn: '2027-01-28', payments: 2, withheld: 50, waiting: 20, paid: 0, left: 50, state: 'DUE', settlements: [] }],
};
const BOARD: ClientBoard = { missing: 653.5, mayWrite: true, rows: [{ billId: 'd1', marketId: 'k1', market: 'M-1', partyId: 'c1', client: 'MO-A', project: 'PRJ-A', number: 2, paidOn: '2026-12-01', tax: 178.5, vat: 475,
  receivedTax: 0, receivedVat: 0, state: 'TO_CLAIM', certificates: [] }] };

describe('T101, T102: withholding tax', () => {
  let http: HttpTestingController, f: ComponentFixture<WithholdingsComponent>, may: Set<string>;
  const params = new BehaviorSubject(convertToParamMap({}));
  const el = () => f.nativeElement as HTMLElement;
  const button = (text: string) => Array.from(el().querySelectorAll('button')).find(b => b.textContent?.includes(text))!;

  const open = (query: Record<string, string> = {}) => {
    params.next(convertToParamMap(query));
    f = TestBed.createComponent(WithholdingsComponent);
    f.detectChanges();
    http.expectOne('/api/withholdings').flush(REGISTER);
    http.match('/api/market-certificates').forEach(r => r.flush(BOARD));
    f.detectChanges();
  };

  beforeEach(() => {
    may = new Set(['BANK_READ', 'CASH_SUBMIT', 'MARKET_READ']);
    TestBed.configureTestingModule({ imports: [WithholdingsComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: ActivatedRoute, useValue: { queryParamMap: params } }, { provide: AuthService, useValue: { can: (p: string) => may.has(p), me: () => null } }] });
    http = TestBed.inject(HttpTestingController);
    spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
  });

  it('one certificate per supplier, month and state', () => {
    const g = givenGroups(REGISTER.lines);
    expect(g.map(x => [x.state, x.payments, x.amount])).toEqual([['TO_GIVE', 2, 50], ['WAITING', 1, 20]]);
    expect(givenGroups([line('1', { amount: 0 })])).withContext('nothing kept, nothing to certify').toEqual([]);
    expect(monthText('2026-08')).toBe('août 2026');
    const p = pageOf(g, { ...emptyQuery(), q: 'dep-3' }, x => x.lines.map(l => l.number).join(' '), x => x.state);
    expect(total(p.found, x => x.amount)).toBe(20);
    expect(taxLimitsText(1000, null)).toBe('à partir de 1\u00a0000\u00a0TND TTC');
    expect(taxLimitsText(null, null)).toBe('');
  });

  it('a payment cancelled after its certificate: the paper is to do again, even with no payment left', () => {
    const paper = { partyId: 's1', party: 'Fournisseur A', taxId: null, month: '2026-12', issuedOn: '2026-12-20', now: 0 };
    const g = givenGroups([line('1', { certificateId: 'c1', certificate: 'TEJ-1' }), line('2', { certificateId: 'c3', certificate: 'TEJ-3' })],
      [{ ...paper, id: 'c1', number: 'TEJ-1', written: 50, now: 20 }, { ...paper, id: 'c2', number: 'TEJ-2', written: 30 }]);
    expect(g.map(x => [x.certificate, x.state, x.amount, x.written])).toEqual([['TEJ-1', 'WRONG', 20, 50], ['TEJ-2', 'WRONG', 0, 30], ['TEJ-3', 'DONE', 20, undefined]]);
  });

  it('says what is due, and links a payment to the State', () => {
    open();
    expect(el().textContent).toContain('50,000 TND à verser pour décembre 2026, avant le 28/01/2027');
    expect(el().textContent).toContain('2 paiements attendent une attestation');
    button("C'est déjà payé").click();
    f.detectChanges();
    http.expectOne('/api/withholdings/2026-12/candidates').flush([{ movementId: 'x', number: 'DEP-9', date: '2026-12-20', party: null, label: 'Recette des finances', amount: 70, free: 70, waiting: false }]);
    f.detectChanges();
    el().querySelector<HTMLInputElement>('input[name=wd-pay]')!.dispatchEvent(new Event('change'));
    f.detectChanges();
    button('Lier ce paiement').click();
    const sent = http.expectOne('/api/withholdings/2026-12/settlements');
    expect(sent.request.body).withContext('only the part of the withholding').toEqual({ movementId: 'x', amount: 50 });
  });

  it('a certificate needs its number', () => {
    open({ vue: 'donner' });
    const row = Array.from(el().querySelectorAll<HTMLElement>('tbody tr')).find(r => r.textContent!.includes('À faire'))!;
    row.click();
    f.detectChanges();
    button('Attestation faite').click();
    f.detectChanges();
    http.expectNone('/api/withholdings/certificates');
    const n = el().querySelector<HTMLInputElement>('#pp-number')!;
    n.value = ' TEJ-1 ';
    n.dispatchEvent(new Event('input'));
    f.detectChanges();
    button('Attestation faite').click();
    const body = http.expectOne('/api/withholdings/certificates').request.body;
    expect(body.lines).toEqual(['1', '2']);
    expect(body.number).toBe('TEJ-1');
  });

  it('the paper of a client starts with the amounts of the décompte', () => {
    open({ vue: 'recevoir' });
    el().querySelector<HTMLElement>('tbody tr')!.click();
    f.detectChanges();
    expect(el().querySelector<HTMLInputElement>('#rc-vat')!.value).toBe('475,000');
  });

  it('who only reads sees no button, and no clients without the right on the markets', () => {
    may = new Set(['BANK_READ']);
    open();
    expect(button("C'est déjà payé")).toBeUndefined();
    expect(el().textContent).not.toContain('Attestations à recevoir');
    http.expectNone('/api/market-certificates');
  });
});
