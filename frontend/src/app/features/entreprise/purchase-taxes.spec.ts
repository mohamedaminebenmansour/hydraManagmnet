import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { PurchaseTax } from '@app/core/services/purchase-tax.service';
import { PurchaseTaxesComponent } from './purchase-taxes.component';

const FODEC: PurchaseTax = { id: 'f', name: 'FODEC', family: 'OTHER', mode: 'PERCENT', inVatBase: true, followsVat: false, stoppedFrom: null, now: 1,
  values: [{ id: 'b', value: 2, from: '2999-01-01', reason: 'Loi', by: 'Gérant' }, { id: 'a', value: 1, from: '2018-01-01', reason: 'Valeur proposée', by: null }] };
const VAT: PurchaseTax = { ...FODEC, id: 'v', name: 'TVA, taux normal', family: 'VAT', inVatBase: false, followsVat: true, now: 19, values: [] };

describe('T93: « Taxes sur les achats »', () => {
  const open = () => {
    TestBed.configureTestingModule({ imports: [PurchaseTaxesComponent], providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(PurchaseTaxesComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/purchase-taxes/all').flush([VAT, FODEC]);
    f.detectChanges();
    const press = (text: string, n = 0) => { [...f.nativeElement.querySelectorAll('button')].filter((b: HTMLButtonElement) => b.textContent!.includes(text))[n].click(); f.detectChanges(); };
    return { f, http, press };
  };

  it('shows the value of today and the one that comes; the normal TVA is changed with the company', () => {
    const { f, press } = open();
    expect(f.nativeElement.textContent).toContain('2\u00a0% à partir du 01/01/2999');
    let asked = 0;
    f.componentInstance.changeVat.subscribe(() => asked++);
    press('Changer', 0);
    expect(asked).toBe(1);
  });

  it('a new value needs its day and its reason', () => {
    const { f, http, press } = open();
    press('Changer', 1);
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const c = (f.componentInstance as any).form();
    c.value.set('1,5');
    c.save();
    http.expectNone(r => r.method === 'POST');
    c.from.set('2027-01-01');
    c.reason.set('LF 2027');
    c.save();
    expect(http.expectOne('/api/purchase-taxes/f/values').request.body).toEqual({ value: 1.5, from: '2027-01-01', reason: 'LF 2027', fromAmount: null, belowAmount: null });
  });

  it('a new tax is a percentage or an amount, in the base of the TVA or not', () => {
    const { f, http, press } = open();
    press('Ajouter une taxe');
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const c = (f.componentInstance as any).form();
    c.name.set('Taxe carrière'); c.mode.set('AMOUNT'); c.inBase.set(true); c.value.set('0,800'); c.from.set('2027-01-01'); c.reason.set('Arrêté');
    c.save();
    expect(http.expectOne({ url: '/api/purchase-taxes', method: 'POST' }).request.body)
      .toEqual({ name: 'Taxe carrière', family: 'OTHER', mode: 'AMOUNT', inVatBase: true, value: 0.8, from: '2027-01-01', reason: 'Arrêté', fromAmount: null, belowAmount: null });
  });

  it('T100: a withholding rule has its minimum; two limits in the wrong order are refused', () => {
    const { f, http, press } = open();
    press('Ajouter une retenue');
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const c = (f.componentInstance as any).form();
    c.name.set('Société à 20 %'); c.value.set('1'); c.from.set('2027-01-01'); c.reason.set('LF 2027'); c.min.set('1 000'); c.max.set('500');
    c.save();
    http.expectNone(r => r.method === 'POST');
    c.max.set('');
    c.save();
    expect(http.expectOne({ url: '/api/purchase-taxes', method: 'POST' }).request.body)
      .toEqual({ name: 'Société à 20 %', family: 'WITHHOLDING', mode: 'PERCENT', inVatBase: false, value: 1, from: '2027-01-01', reason: 'LF 2027', fromAmount: 1000, belowAmount: null });
  });
});
