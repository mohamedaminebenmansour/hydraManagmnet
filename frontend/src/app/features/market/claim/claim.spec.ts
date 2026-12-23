import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Claim } from './claim.api';
import { ClaimPanelComponent } from './claim-panel.component';
import { STATES, claimKey, claimNext } from './claim-words';

const claim = (o: Partial<Claim> = {}): Claim => ({ id: null, marketId: 'm', market: 'M-1', projectId: 'p', projectName: 'PRJ-A', client: 'MO-A', kind: 'ADVANCE', stopId: null, reason: 'Le marché prévoit une avance de 10 %.',
  amount: 10000, missing: null, bills: [], askedOn: null, askRef: null, answeredOn: null, acceptedAmount: null, detail: null, note: null, answerNote: null, dropReason: null, letter: null, letterId: null, state: 'FOUND', due: null, late: false,
  by: null, version: 0, canWrite: true, ...o });
const flat = (s: string | null) => (s ?? '').replace(/[\s\u00a0\u202f]+/g, ' ').trim();

describe('Argent à réclamer (R-54-12)', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    http = TestBed.inject(HttpTestingController);
  });

  function panel(c: Claim) {
    const f = TestBed.createComponent(ClaimPanelComponent);
    f.detectChanges();
    f.componentInstance.show(c);
    f.detectChanges();
    return f;
  }
  const button = (root: HTMLElement, label: string) => Array.from(root.querySelectorAll<HTMLButtonElement>('button')).find(b => flat(b.textContent) === label)!;

  it('says the next step in every state', () => {
    expect(claimNext(claim({ missing: 'Montant à calculer' }))).toBe('Montant à calculer.');
    expect(claimNext(claim({ state: 'WAITING', askedOn: '2026-11-01', askRef: 'COU-2026-0004', due: '2026-12-01', late: true }))).toBe('Demandé le 01/11/2026 (COU-2026-0004). Réponse attendue le 01/12/2026 : relancez le client.');
    expect(claimNext(claim({ state: 'DROPPED', dropReason: 'Petit montant' }))).toContain('Petit montant');
    for (const s of Object.values(STATES)) { expect(s.label).toBeTruthy(); expect(s.icon).toMatch(/^pi-/); }
    expect(claimKey(claim({ kind: 'INDEMNITY', stopId: 's' }))).toBe('m/INDEMNITY/s');
  });

  it('asks what HYDRA found, with its amount, and never without one', () => {
    const f = panel(claim());
    button(f.nativeElement, 'Réclamer').click();
    const sent = http.expectOne('/api/claims').request;
    expect(sent.body).toEqual(jasmine.objectContaining({ marketId: 'm', kind: 'ADVANCE', amount: 10000, dropReason: null }));
    const empty = panel(claim({ kind: 'PRICE_UPDATE', amount: null }));
    button(empty.nativeElement, 'Réclamer').click();
    empty.detectChanges();
    http.expectNone('/api/claims');
    expect(flat(empty.nativeElement.textContent)).toContain('Écrivez le montant.');
  });

  it('shows the interest of each bill, and nothing to press for a reader', () => {
    const f = panel(claim({ kind: 'LATE_INTEREST', amount: 600, bills: [{ number: 1, due: '2026-11-03', paidOn: null, days: 50, amount: 600 }], canWrite: false }));
    expect(flat(f.nativeElement.textContent)).toContain('Décompte n° 1À payer avant le 03/11/2026, pas encore soldé · 50 jours de retard');
    expect(button(f.nativeElement, 'Réclamer')).toBeUndefined();
  });
});
