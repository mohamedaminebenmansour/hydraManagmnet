import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { BankLine, BankTwin } from '@app/core/models/bank.model';
import { BankTwinsComponent } from './bank-twins.component';

/** T133: what differs is said; a payment is linked in one press only when nothing has to be corrected first. */
describe('BankTwinsComponent', () => {
  const twin = (more: Partial<BankTwin>): BankTwin => ({ movementId: 'm1', number: 'OP-1', movementDate: '2026-01-05', label: 'Chèque', amount: -3000, partyName: 'FRN-1',
    potName: 'BQ-1', sameCheque: false, sameAccount: true, sameAmount: true, canLink: true, ...more });
  const show = (t: BankTwin) => {
    TestBed.configureTestingModule({ imports: [BankTwinsComponent], providers: [provideRouter([])] });
    const f = TestBed.createComponent(BankTwinsComponent);
    f.componentRef.setInput('line', { id: 'l', amount: -3326.25 } as BankLine);
    f.componentRef.setInput('twins', [t]);
    f.detectChanges();
    const linked: BankTwin[] = [];
    f.componentInstance.link.subscribe(x => linked.push(x));
    return { el: f.nativeElement as HTMLElement, linked };
  };

  it('links an old payment of the same account and amount', () => {
    const { el, linked } = show(twin({}));
    expect(el.textContent).toContain('Même montant');
    el.querySelector('button')!.click();
    expect(linked.length).toBe(1);
  });

  it('opens the payment when its account or its amount is wrong', () => {
    const { el } = show(twin({ sameCheque: true, sameAccount: false, sameAmount: false, canLink: false, potName: 'BQ-2' }));
    expect(el.textContent).toContain('Même numéro de chèque');
    expect(el.textContent).toContain('BQ-2');
    expect(el.textContent).toContain('la banque dit');
    expect(el.textContent).not.toContain('Rapprocher');
    expect(el.querySelector('a')!.getAttribute('href')).toBe('/tresorerie/operations/m1');
  });
});
