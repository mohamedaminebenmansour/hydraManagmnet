import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { answerLook } from './request-words';
import { MoneyRequestsComponent } from './requests.component';

const asked = { id: 'r1', potId: 'box', potName: 'Caisse PRJ-A', amount: 300, reason: 'Gasoil', askedBy: 'MO-A', askedAt: '2026-01-05T08:00:00Z', status: 'PENDING',
  decidedBy: null, decidedAt: null, refuseReason: null, movementId: null, movementStatus: null, usualSource: 'bank', canAnswer: true };

describe('Demandes d\'argent (T130)', () => {
  function open(request: object) {
    TestBed.configureTestingModule({ imports: [MoneyRequestsComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const http = TestBed.inject(HttpTestingController);
    const page = TestBed.createComponent(MoneyRequestsComponent);
    page.detectChanges();
    http.match(r => r.url === '/api/cash/pots').forEach(r => r.flush([{ id: 'bank', type: 'BANK', name: 'BQ-1' }, { id: 'box', type: 'PROJECT', name: 'Caisse PRJ-A' }]));
    http.expectOne('/api/cash/money-requests').flush([request]);
    page.detectChanges();
    const text = () => (page.nativeElement as HTMLElement).textContent ?? '';
    const press = (label: string) => Array.from((page.nativeElement as HTMLElement).querySelectorAll('button')).find(b => b.textContent!.includes(label));
    return { http, page, text, press };
  }

  it('sends the amount asked from the usual account, in one press', () => {
    const { http, press } = open(asked);
    press('Envoyer l\'argent')!.click();
    expect(http.expectOne('/api/cash/money-requests/r1/send').request.body).toEqual({ fromPotId: 'bank', amount: 300 });
  });

  it('never proposes the box itself, and waits for an account', () => {
    const { page, press } = open({ ...asked, usualSource: null });
    expect(Array.from((page.nativeElement as HTMLElement).querySelectorAll('option')).map(o => o.textContent!.trim())).toEqual(['Choisir un compte…', 'BQ-1']);
    expect(press('Envoyer l\'argent')!.disabled).toBeTrue();
  });

  it('shows no button to the person who asked', () => {
    const { press, text } = open({ ...asked, canAnswer: false });
    expect(press('Envoyer l\'argent')).toBeUndefined();
    expect(text()).toContain('Une autre personne doit répondre');
  });

  it('says where the money is', () => {
    expect(answerLook({ status: 'SENT', movementStatus: 'IN_TRANSIT' }).label).toBe('En route');
    expect(answerLook({ status: 'SENT', movementStatus: 'DRAFT' }).label).toBe('Envoi à valider');
    expect(answerLook({ status: 'REFUSED', movementStatus: null }).label).toBe('Refusée');
  });
});
