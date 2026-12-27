import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PartyDetailComponent } from './party-detail.component';

/** T126: the page of a client says what it paid us. Invented data only. */
describe('Page of a third party (T126)', () => {
  const PAID = { partyId: 'c', partyName: 'MO-A', partyType: 'OTHER', totalPaid: 0, withheld: 0, movementCount: 0, lastMovementDate: null, recent: [],
    received: 0, receiptCount: 0, lastReceiptDate: null, receives: false, pays: true };

  const open = (summary: object | null, may = true) => {
    TestBed.configureTestingModule({
      imports: [PartyDetailComponent, NoopAnimationsModule],
      providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: 'c' }) } } },
        { provide: AuthService, useValue: { can: () => may, me: () => null } }],
    });
    const f = TestBed.createComponent(PartyDetailComponent);
    f.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/parties/c').flush({ id: 'c', name: 'MO-A', type: 'OTHER' });
    http.expectOne(r => r.url === '/api/cash/movements').flush([]);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const before = el.querySelector('.pd-hero')!.textContent!;
    const asked = http.expectOne('/api/parties/c/cash-summary');
    if (summary) asked.flush({ ...PAID, ...summary }); else asked.flush({}, { status: 500, statusText: 'Erreur' });
    f.detectChanges();
    return { el, before, text: el.querySelector('.party-detail')!.textContent!.replace(/\s+/g, ' ') };
  };
  const link = (el: HTMLElement, label: string) => Array.from(el.querySelectorAll('.pd-cta button, .pd-cta a')).find(b => b.textContent!.trim() === label);

  it('a client: what it paid us and « Encaisser », no word about paying it', () => {
    const { el, before, text } = open({ received: 1500, receiptCount: 2, lastReceiptDate: '2026-11-20', receives: true, pays: false });
    expect(before).withContext('no wrong button while we do not know').not.toContain('Payer ce tiers');
    expect(text).toContain('1 500,000 TNDTotal encaissé');
    expect(text).toContain('2Encaissement(s)');
    expect(text).toContain('20/11/2026Dernier encaissement');
    expect(text).toContain('Aucun encaissement pour ce tiers');
    expect(link(el, 'Encaisser')).toBeDefined();
    expect(text).not.toMatch(/Total payé|Payer ce tiers|Ce qu'on lui doit|Dernier paiement/);
  });

  it('a supplier: as before', () => {
    const { el, text } = open({ totalPaid: 300, movementCount: 1, lastMovementDate: '2026-11-05' });
    expect(text).toContain('300,000 TNDTotal payé');
    expect(text).toContain('Aucun paiement pour ce tiers');
    expect(link(el, 'Payer ce tiers')).toBeDefined();
    expect(link(el, "Ce qu'on lui doit")).toBeDefined();
    expect(text).not.toMatch(/ncaiss/);
  });

  it('who is both shows both', () => {
    const { el, text } = open({ totalPaid: 300, received: 40, receives: true });
    expect(text).toContain('Total payé');
    expect(text).toContain('Total encaissé');
    expect(text).toContain('Paiements et encaissements');
    expect(link(el, 'Payer ce tiers')).toBeDefined();
    expect(link(el, 'Encaisser')).toBeDefined();
  });

  it('when the totals cannot be read, the page still pays, as before', () => {
    const { el } = open(null);
    expect(link(el, 'Payer ce tiers')).toBeDefined();
    expect(link(el, 'Encaisser')).toBeUndefined();
  });

  it('without the right to write money: the figures, no button', () => {
    const { el, text } = open({ received: 40, receives: true, pays: false }, false);
    expect(text).toContain('Total encaissé');
    expect(el.querySelector('.pd-cta')).toBeNull();
  });
});
