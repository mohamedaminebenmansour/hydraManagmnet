import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { TaxInForce } from '@app/core/services/purchase-tax.service';
import { TaxDraft, byHand, calculate, emptyVat, expectedOf, fromList, onAnotherDay, taxProblem, toSend, totalTaxes } from './invoice-taxes';
import { InvoiceTaxesComponent } from './invoice-taxes.component';

const VAT19: TaxInForce = { id: 'v19', name: 'TVA, taux normal', family: 'VAT', mode: 'PERCENT', value: 19, inVatBase: false };
const VAT7: TaxInForce = { ...VAT19, id: 'v7', name: 'TVA, taux réduit', value: 7 };
const FODEC: TaxInForce = { id: 'f', name: 'FODEC', family: 'OTHER', mode: 'PERCENT', value: 1, inVatBase: true };
const STAMP: TaxInForce = { id: 's', name: 'Timbre fiscal', family: 'OTHER', mode: 'AMOUNT', value: 1, inVatBase: false };

describe('T93: taxes of an invoice', () => {
  it('FODEC enters the base of the TVA, the stamp does not (§4 of the spec)', () => {
    const all = calculate(1000, [fromList(VAT19, 0), fromList(FODEC, 1), fromList(STAMP, 2)]);
    expect(all.map(t => t.amount)).toEqual([191.9, 10, 1]);
    expect(totalTaxes(all)).toBe(202.9);
    expect(toSend(1000, all)[0]).toEqual({ taxId: 'v19', name: 'TVA, taux normal', family: 'VAT', value: null, base: 1010, amount: 191.9 });
  });

  it('rounds half a millime up, as the server', () => {
    expect(calculate(10.05, [fromList(VAT19, 0)])[0].amount).toBe(1.91);   // 1,9095
    expect(calculate(0.05, [fromList(FODEC, 1)])[0].amount).toBe(0.001);   // 0,0005
  });

  it('the first TVA takes what the second leaves; the paper wins over the calculation', () => {
    const two = calculate(1000, [fromList(VAT19, 0), { ...fromList(VAT7, 1), base: 400 }]);
    expect(two.map(t => t.amount)).toEqual([114, 28]);
    const typed: TaxDraft[] = calculate(1000, [{ ...two[0], amount: 114.5, typed: true }, two[1]]);
    expect(typed[0].amount).toBe(114.5);
    expect(expectedOf(1000, typed, typed[0])).toBe(114);
  });

  it('says what is missing, never sends an empty tax', () => {
    expect(taxProblem(100, [emptyVat(0)])).toBeNull();
    expect(toSend(100, [emptyVat(0)])).toEqual([]);
    expect(taxProblem(100, [emptyVat(0), { ...byHand(1), amount: 5 }])).toContain('nom de la taxe');
    expect(taxProblem(100, [emptyVat(0), { ...byHand(1), name: 'Transport' }])).toContain('Transport');
    expect(taxProblem(100, [fromList(VAT19, 0), fromList(VAT7, 1)])).toContain('deuxième TVA');
    expect(taxProblem(100, [fromList(VAT19, 0), { ...fromList(VAT7, 1), base: 200, amount: 14 }])).toContain('plus que le total');
  });

  it('another date: the value of that day, and a tax not in force stays as written', () => {
    const before = calculate(1000, [fromList(VAT19, 0), fromList(FODEC, 1)]);
    const r = onAnotherDay(before, [{ ...VAT19, value: 20 }]);
    expect(r.gone).toEqual(['FODEC']);
    expect(r.drafts[0].value).toBe(20);
    expect([r.drafts[1].id, r.drafts[1].amount, r.drafts[1].typed]).toEqual([null, 10, true]);
    expect(onAnotherDay(r.drafts, [VAT19, FODEC]).drafts[1]).toEqual(jasmine.objectContaining({ id: 'f', amount: 10, inVatBase: true }));
  });

  it('screen: one tap per tax, the usual rate of the supplier first', async () => {
    TestBed.configureTestingModule({ imports: [InvoiceTaxesComponent], providers: [provideHttpClient(), provideHttpClientTesting()] });
    const f = TestBed.createComponent(InvoiceTaxesComponent), http = TestBed.inject(HttpTestingController), el: HTMLElement = f.nativeElement;
    let drafts = [emptyVat(0)];
    f.componentInstance.drafts.subscribe(d => { drafts = d; });
    for (const [k, v] of Object.entries({ ht: 1000, date: '2026-12-23', usual: 7, drafts })) f.componentRef.setInput(k, v);
    f.detectChanges();
    http.expectOne('/api/purchase-taxes?on=2026-12-23').flush([VAT19, VAT7, FODEC, STAMP]);
    f.detectChanges();
    const chips = () => Array.from(el.querySelectorAll<HTMLButtonElement>('.chips button'));
    expect(chips().map(b => b.textContent!.trim())).toEqual(['7\u00a0%', '19\u00a0%', 'FODEC 1\u00a0%', 'Timbre fiscal 1,000\u00a0TND', '+ autre taxe']);
    chips()[1].click(); f.detectChanges();
    expect(drafts[0].amount).toBe(190);
    chips().find(b => b.textContent!.includes('FODEC'))!.click(); f.detectChanges();
    expect(drafts.map(t => t.amount)).toEqual([191.9, 10]);
    expect((el.querySelector('#f-tva') as HTMLInputElement).value).toBe('191,900');
    const tva = el.querySelector('#f-tva') as HTMLInputElement;
    tva.value = '190'; tva.dispatchEvent(new Event('input')); f.detectChanges();
    expect(el.textContent).toContain('Le montant du papier est gardé');
    f.componentRef.setInput('ht', 2000); f.detectChanges();
    expect(drafts.map(t => t.amount)).toEqual([190, 20]);
  });
});
