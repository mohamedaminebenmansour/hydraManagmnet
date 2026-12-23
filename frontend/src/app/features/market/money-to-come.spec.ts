import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MessageService } from 'primeng/api';
import { Coming } from './coming.api';
import { MoneyToComeComponent } from './money-to-come.component';

const flat = (s: string) => s.replace(/[\s\u00a0\u202f]+/g, ' ').trim();
const none = { date: null, passed: null, said: false };
const coming = (o: Partial<Coming> = {}): Coming => ({
  bills: [{ kind: 'BILL', refId: 'b2', label: 'Décompte n°2', amount: 8000, when: { date: '2027-02-01', why: 'déposé le 03/12/2026 + 60 j', passed: null, said: false } },
    { kind: 'BILL', refId: 'b3', label: 'Décompte n°3', amount: 5000, when: { ...none, why: 'pas encore déposé chez le client' } }],
  retention: { kept: 3000, back: 1000, left: 2000, finalAcceptance: null, expectedOn: null, when: { ...none, why: 'réception définitive sans date' } },
  cautions: [], canSay: true, canMark: true, ...o,
});

/** T65 (docs/modules/market/argent-attendu.md): the tab « À recevoir ». */
describe('Argent attendu', () => {
  function page(data: Coming) {
    TestBed.configureTestingModule({ imports: [MoneyToComeComponent], providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(MoneyToComeComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('market', 'm');
    f.detectChanges();
    http.expectOne('/api/markets/m/coming').flush(data);
    f.detectChanges();
    return { f, http, text: () => flat((f.nativeElement as HTMLElement).textContent ?? '') };
  }

  it('says the date, or why there is none', () => {
    const { text } = page(coming());
    expect(text()).toContain('Attendu le 01/02/2027');
    expect(text()).toContain('pas encore déposé chez le client');
    expect(text()).toContain('déjà rendue : 1 000,000 TND');
  });

  it('sends the date a person gives, then reads again', () => {
    const { f, http } = page(coming());
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const dates = (f.componentInstance as any).dates();
    dates.showBill('m', coming().bills[1]);
    dates.day.set('2027-03-10');
    dates.save();
    const sent = http.expectOne('/api/markets/m/expected');
    expect(sent.request.body).toEqual({ billId: 'b3', day: '2027-03-10', note: null });
    sent.flush(null);
    http.expectOne('/api/markets/m/coming').flush(coming());
  });

  it('refuses a caution that blocks more than its amount', () => {
    const { f, http } = page(coming());
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const form = (f.componentInstance as any).form();
    form.show('m', null);
    form.amount.set('6000');
    form.blocked.set('6000,5');
    form.save();
    http.expectNone('/api/markets/m/cautions');
    form.blocked.set('1500');
    form.save();
    expect(http.expectOne('/api/markets/m/cautions').request.body).toEqual(jasmine.objectContaining({ kind: 'FINAL', amount: 6000, blocked: 1500, releasedOn: null }));
  });

  it('shows no button to who only reads', () => {
    const { f } = page(coming({ canSay: false, canMark: false }));
    expect((f.nativeElement as HTMLElement).querySelectorAll('li hydra-button').length).toBe(0);
  });
});
