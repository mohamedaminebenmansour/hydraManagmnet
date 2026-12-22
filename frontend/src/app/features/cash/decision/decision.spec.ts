import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { MyActionsService } from '@app/core/services/my-actions.service';
import { ProcessService } from '@app/core/services/process.service';
import { AskService } from '@app/shared/ui/ask.service';
import { Decision, actWord, afterVisa, clearOnes } from './decision.api';
import { DecisionsComponent } from './decisions.component';

const pay = (n: number, over: Partial<Decision> = {}): Decision => ({
  stepInstanceId: 's' + n, instanceId: 'i' + n, movementId: 'm' + n, payee: 'ST-' + n, amount: 100.1 * n, label: 'Tuyaux', invoice: 'F-' + n, projectName: 'PRJ-A',
  accountName: 'BQ-1', stepKey: 'APPROVE', stepName: 'Visa gérant', mine: true, askedBy: 'SOC-A', since: '2026-12-20T08:00:00Z', late: false, documentId: null, source: 'INVOICE', reason: null,
  warnings: [], canApprove: true, lastStep: true, clear: true, ...over,
});
const warned = pay(3, { clear: false, warnings: [{ level: 'WARN', icon: 'late', text: 'Même montant hier' }] });

describe('Payments decided in the list', () => {
  let f: ComponentFixture<DecisionsComponent>;
  let http: HttpTestingController;
  const text = () => (f.nativeElement as HTMLElement).innerText.replace(/\s+/g, ' ');
  const press = (label: string, nth = 0) => {
    Array.from((f.nativeElement as HTMLElement).querySelectorAll('button')).filter(b => b.innerText.includes(label))[nth].click();
    f.detectChanges();
  };
  const answer = (...items: Decision[]) => { http.expectOne(r => r.url === '/api/cash/decisions').flush({ items, total: items.length }); f.detectChanges(); };
  const step = (id: string, act: string) => http.expectOne(`/api/processes/i${id}/steps/s${id}/${act}`);

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    f = TestBed.createComponent(DecisionsComponent);
    http = TestBed.inject(HttpTestingController);
    f.detectChanges();
  });

  it('approves in the line, says where the money went, and the number in the header is read again', () => {
    answer(pay(1), warned);
    expect(text()).toContain('2 paiements à valider');
    press('Valider');
    step('1', 'complete').flush({ newStatus: 'DONE' });
    answer(warned);
    expect(text()).toContain('ST-1, 100,100 TND : validé. Le paiement est enregistré dans BQ-1.');
    expect(TestBed.inject(MyActionsService).decided()).toBe(1);
  });

  it('a refusal by the server stays on the line and never says « validé »', () => {
    answer(pay(1));
    press('Valider');
    step('1', 'complete').flush({ message: 'Solde insuffisant' }, { status: 422, statusText: 'x' });
    answer(pay(1));
    expect(text()).toContain('Pas enregistré. Solde insuffisant');
    expect(text()).not.toContain('validé.');
  });

  it('someone else decided meanwhile: it is said, although the line is gone', () => {
    answer(pay(1));
    press('Valider');
    step('1', 'complete').flush({ message: "L'étape n'est pas en attente" }, { status: 422, statusText: 'x' });
    answer();
    expect(text()).toContain('Une autre personne a déjà traité ce paiement.');
  });

  it('together: only the ones with a document and nothing to check, one after the other, after a question', async () => {
    answer(pay(1), pay(2), warned);
    press('Valider les 2 en règle, 300,300 TND');
    TestBed.inject(AskService).reply(true);
    await Promise.resolve(); await Promise.resolve();
    step('1', 'complete').flush({});
    http.expectNone('/api/processes/i3/steps/s3/complete');
    step('2', 'complete').flush({});
    answer(warned);
    expect(text()).toContain('2 paiements validés, 300,300 TND.');
  });

  it('refusing asks why', () => {
    answer(warned);
    press('Refuser');
    press('Refuser ce paiement');
    expect(text()).toContain('Dites pourquoi, en quelques mots.');
    press('Déjà payé');
    press('Refuser ce paiement');
    const r = step('3', 'reject');
    expect(r.request.body).toEqual({ comment: 'Déjà payé' });
    r.flush({});
    answer();
    expect(text()).toContain('ST-3 : refusé. SOC-A voit votre réponse et peut corriger.');
  });

  it('what blocks the payment stops the button', () => {
    answer(pay(1, { canApprove: false, clear: false, warnings: [{ level: 'BLOCK', icon: 'money', text: 'Solde insuffisant' }] }));
    const b = Array.from((f.nativeElement as HTMLElement).querySelectorAll('button')).find(x => x.innerText.includes('Valider quand même'))!;
    expect(b.disabled).toBeTrue();
    expect(text()).toContain("À régler d'abord. Solde insuffisant");
  });

  it('pure: the sum has no rounding error; a second visa of the same person is announced', () => {
    expect(clearOnes([pay(1), pay(2), warned]).sum).toBe(300.3);
    expect(afterVisa(pay(1, { stepName: 'Contrôle' }), [pay(1)])).toBe('ST-1, 100,100 TND : étape « Contrôle » validée. Il reste « Visa gérant ».');
    expect(afterVisa(pay(1, { lastStep: false }), [])).toContain('La personne suivante est prévenue.');
  });

  it('the button says what the click means, and whose step it is', () => {
    expect(actWord(pay(1))).toBe('Valider');
    expect(actWord(warned)).toBe('Valider quand même');
    expect(actWord(pay(1, { stepKey: 'POST' }))).toBe('Paiement fait');
    expect(actWord(pay(1, { stepKey: 'DRAFT', mine: false }))).toBe('Le faire à sa place');
  });

  it('the shared service gives the failure to the page (before, three pages said « validé » after it)', () => {
    http.expectOne(r => r.url === '/api/cash/decisions').flush({ items: [], total: 0 });
    let said = '';
    TestBed.inject(ProcessService).complete('i1', 's1').subscribe({ next: () => said = 'validé', error: () => said = 'refusé' });
    step('1', 'complete').flush({ message: 'non' }, { status: 422, statusText: 'x' });
    expect(said).toBe('refusé');
  });
});
