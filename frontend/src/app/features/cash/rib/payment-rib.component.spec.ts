import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { AccountLook, PaymentRib, ribParts } from '@app/core/models/party-rib.model';
import { PartyRibService } from '@app/core/services/party-rib.service';
import { PaymentRibComponent } from './payment-rib.component';

const OLD = '00000000000000000101';
const NEW = '00000000000000000202';
const look = (over: Partial<AccountLook> = {}): AccountLook => ({ state: 'ASK', text: 'Le RIB de ce tiers a changé hier.', nowRib: NEW, nowBank: 'Banque 2', otherRib: OLD, otherBank: 'Banque 1',
  otherIsNew: false, mayAnswer: true, alone: false, by: null, at: null, how: null, reason: null, ...over });
const paid = (account: AccountLook | null): PaymentRib => ({ transfer: true, paid: false, rib: NEW, bankName: 'Banque 2', accountName: null, warnings: [], account });

describe('T461: the account of a transfer', () => {
  let sent: unknown[] = [];

  function open(r: PaymentRib) {
    sent = [];
    TestBed.configureTestingModule({
      imports: [PaymentRibComponent],
      providers: [MessageService, { provide: PartyRibService, useValue: {
        forMovement: () => of(r),
        checkAccount: (_: string, body: unknown) => { sent.push(body); return of(paid(look({ state: 'SEEN', text: null, by: 'Trésorier 2', at: '2027-01-02T08:00:00Z', how: 'Appelé à son numéro habituel' }))); },
      } }],
    });
    const f = TestBed.createComponent(PaymentRibComponent);
    f.componentRef.setInput('movementId', 'm1');
    f.detectChanges();
    return f;
  }
  const text = (f: ReturnType<typeof open>) => (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');

  it('shows the end of the number apart, whole or masked', () => {
    expect(ribParts(OLD).end.replace(' ', '')).toBe('00101');
    expect(ribParts(OLD).start + ribParts(OLD).end).toBe('00 000 0000000000001 01');
    expect(ribParts('•••• 0202')).toEqual({ start: '•••• ', end: '0202' });
  });

  it('puts the old account beside the new one', () => {
    const f = open(paid(look()));
    expect(f.componentInstance.sides(paid(look())).map(s => s.title)).toEqual(['Ancien compte', 'Nouveau compte (utilisé)']);
    expect(f.componentInstance.sides(paid(look({ otherIsNew: true }))).map(s => s.title)).toEqual(['Ancien compte (utilisé)', 'Nouveau, pas encore validé']);
    expect((f.nativeElement as HTMLElement).querySelectorAll('.one').length).toBe(2);
  });

  it('who asked the payment reads that another person checks, without a button', () => {
    const f = open(paid(look({ mayAnswer: false })));
    expect(text(f)).toContain('Une autre personne vérifie ce compte');
    expect((f.nativeElement as HTMLElement).querySelector('hydra-button')).toBeNull();
  });

  it('sends how the account was checked, then says who checked', () => {
    const f = open(paid(look()));
    f.componentInstance.how = 'PHONE';
    let gone = 0;
    f.componentInstance.checked.subscribe(() => gone++);
    f.componentInstance.send();
    f.detectChanges();
    expect(sent).toEqual([{ how: 'PHONE', reason: null }]);
    expect(gone).toBe(1);
    expect(text(f)).toContain('Compte vérifié par Trésorier 2');
  });
});
