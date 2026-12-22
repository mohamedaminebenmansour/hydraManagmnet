import { signal } from '@angular/core';
import { TestBed, fakeAsync, tick } from '@angular/core/testing';
import { of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { BankCreateBody, BankService } from '@app/core/services/bank.service';
import { OperationApi } from '../operation/operation.api';
import { BankCreateComponent } from './bank-create.component';

/** T37 A4 (BL9): the number is asked with the supplier who wrote it, and what it says is shown before creating. */
describe('BankCreateComponent', () => {
  const asked: string[] = [];
  const make = (amount: number) => {
    asked.length = 0;
    TestBed.configureTestingModule({ imports: [BankCreateComponent], providers: [
      { provide: AuthService, useValue: { can: () => true, user: signal(null) } }, { provide: OperationApi, useValue: { who: () => of([]) } },
      { provide: BankService, useValue: { deliveries: (p: string, r: string) => { asked.push(`${p}|${r}`); return of(['Bon de livraison BL 45 : déjà payé.']); } } }] });
    const f = TestBed.createComponent(BankCreateComponent);
    f.componentRef.setInput('line', { id: 'l', label: 'VIREMENT', amount });
    f.detectChanges();
    const sent: BankCreateBody[] = [];
    f.componentInstance.create.subscribe(b => sent.push(b));
    return { f, sent, c: f.componentInstance as unknown as { choose(p: object | null): void; send(): void }, el: f.nativeElement as HTMLElement };
  };

  it('asks the number once a supplier is chosen, and says what it finds', fakeAsync(() => {
    const { f, sent, c, el } = make(-800);
    expect(el.querySelector('#bk-bl')).toBeNull();
    c.choose({ id: 's', label: 'FRN-1' });
    f.detectChanges();
    const field = el.querySelector<HTMLInputElement>('#bk-bl')!;
    field.value = 'BL 45';
    field.dispatchEvent(new Event('input'));
    tick(300);
    f.detectChanges();
    expect(asked).toEqual(['s|BL 45']);
    expect(el.textContent).toContain('déjà payé');
    c.send();
    expect(sent[0]).toEqual({ label: 'VIREMENT', partyId: 's', deliveryRefs: 'BL 45', notEntered: false });
  }));

  it('never asks it for money received', fakeAsync(() => {
    const { f, sent, c, el } = make(800);
    c.choose({ id: 's', label: 'MO-A' });
    f.detectChanges();
    tick(300);
    expect(el.querySelector('#bk-bl')).toBeNull();
    c.send();
    expect(sent[0].deliveryRefs).toBeNull();
  }));
});
