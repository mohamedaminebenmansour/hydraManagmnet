import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Route, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Decision } from '@app/core/services/decisions.service';
import { MyActionsService } from '@app/core/services/my-actions.service';
import { AskService } from '@app/shared/ui/ask.service';
import { PAGES } from '../../app.pages';
import { DecisionsComponent } from './decisions.component';
import { LOOKS, fileLink, rulesOf, sinceText, sumText } from './decision-words';

const LIST = '/api/my-actions/decisions';
const one = (n: number, x: Partial<Decision> = {}): Decision => ({
  stepInstanceId: 's' + n, instanceId: 'i' + n, subjectType: 'CASH_MOVEMENT', subjectId: 'm' + n, who: 'Fournisseur ' + n, amount: 100.1 * n, what: 'Travaux', invoice: null,
  source: 'PAPER', projectName: 'PRJ-B', askedBy: 'MO-A', since: null, late: false, stepName: 'Visa', act: 'APPROVE', paper: null, hasPaper: true, looks: [], canApprove: true,
  bulk: true, ...x });

describe('Words of a decision (T69)', () => {
  it('what is wrong hides « facture liée »; a fact of the circuit does not', () => {
    expect(rulesOf(one(1, { source: 'INVOICE' })).map(r => [r.tone, r.text])).toEqual([['ok', 'Facture liée']]);
    expect(rulesOf(one(1, { source: 'INVOICE', looks: ['RIB'] })).map(r => r.tone)).toEqual(['wait']);
    expect(rulesOf(one(1, { source: 'INVOICE', looks: ['LIMIT'] })).map(r => r.tone)).toEqual(['ok', 'info']);
    expect(rulesOf(one(1, { source: 'NONE', looks: ['PROOF', 'SOURCE'] })).map(r => r.text)).toEqual([LOOKS.PROOF]);
  });

  it('counts the days, adds in millimes, and opens a page that exists', () => {
    const now = new Date(2026, 11, 22, 8);
    expect([sinceText('2026-12-22T07:00:00', now), sinceText('2026-12-21T23:00:00', now), sinceText('2026-12-19T10:00:00', now)])
      .toEqual(['depuis aujourd\'hui', 'depuis hier', 'depuis 3 jours']);
    expect(sumText([one(1, { amount: 0.1 }), one(2, { amount: 0.2 })])).toBe('0,300\u00a0TND');
    const pages: Route[] = PAGES;
    for (const d of [one(1), one(2, { subjectType: 'PURCHASE_ORDER' })]) {
      expect(pages.some(r => new RegExp('^/' + (r.path ?? '').replace(/:\w+/g, '[^/]+') + '$').test(fileLink(d)))).withContext(fileLink(d)).toBeTrue();
    }
  });
});

describe('« À décider » in the line (T69)', () => {
  let f: ComponentFixture<DecisionsComponent>;
  let http: HttpTestingController;
  let asked: string[];
  let yes: boolean;
  let waiting: ({ total: number; late: number } | null)[];
  const el = () => f.nativeElement as HTMLElement;
  const rows = () => Array.from(el().querySelectorAll('hydra-decision-row strong:first-child')).map(e => e.textContent!.trim());
  const button = (label: string, row = 0) => {
    const inside = row < 0 ? el() : el().querySelectorAll('hydra-decision-row')[row];
    return Array.from(inside.querySelectorAll('button')).find(b => b.textContent!.trim().startsWith(label))!;
  };
  const answer = (items: Decision[], total = items.length) => {
    http.expectOne(r => r.url === LIST && r.method === 'GET').flush({ items, total, late: 0, page: 0, size: 20 });
    f.detectChanges();
  };

  beforeEach(() => {
    asked = [];
    yes = true;
    waiting = [];
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
      { provide: AskService, useValue: { ask: (q: { title: string; text: string }) => { asked.push(q.title + ' ' + q.text); return Promise.resolve(yes); } } }] });
    f = TestBed.createComponent(DecisionsComponent);
    f.componentInstance.waiting.subscribe(w => waiting.push(w));
    http = TestBed.inject(HttpTestingController);
    f.detectChanges();
  });

  it('the company asks for a word: the line says it, and the same yes leaves with the word (T431)', async () => {
    answer([one(1)]);
    button('Valider').click();
    http.expectOne(r => r.url.endsWith('/steps/s1/complete')).flush({ code: 'CONTROL_REASON_NEEDED', message: 'Une autre personne doit valider. Écrivez le motif pour continuer.' }, { status: 409, statusText: 'Conflict' });
    answer([one(1)]);
    expect(el().textContent).toContain('Écrivez le motif pour continuer.');
    const word = el().querySelector<HTMLInputElement>('input[aria-label="Motif pour valider"]')!;
    word.value = 'x';
    button('Valider avec ce motif').click();
    http.expectNone(r => r.url.endsWith('/complete'));
    word.value = 'Je suis seul ce mois';
    button('Valider avec ce motif').click();
    expect(http.expectOne(r => r.url.endsWith('/steps/s1/complete')).request.body).toEqual({ comment: 'Je suis seul ce mois' });
  });

  it('in the place of another: « est-il fait ? » is asked once, not again with the word (T440)', async () => {
    const d = one(1, { act: 'EXECUTE', insteadOf: 'FINANCE', bulk: false });
    answer([d]);
    button('Exécuter').click();
    await f.whenStable();
    http.expectOne(r => r.url.endsWith('/complete')).flush({ code: 'CONTROL_REASON_NEEDED', message: 'Écrivez le motif pour continuer.' }, { status: 409, statusText: 'Conflict' });
    answer([d]);
    el().querySelector<HTMLInputElement>('input[aria-label="Motif pour valider"]')!.value = 'Je suis seul ce mois';
    button('Valider avec ce motif').click();
    await f.whenStable();
    http.expectOne(r => r.url.endsWith('/complete'));
    expect(asked.length).toBe(1);
  });

  it('« Valider » sends one request, even on a double click; the line leaves and the next one comes', () => {
    answer([one(1), one(2)], 3);
    button('Valider').click();
    button('Valider').click();
    f.detectChanges();
    expect(button('Valider').disabled).toBeTrue();
    http.expectOne({ method: 'POST', url: '/api/processes/i1/steps/s1/complete' }).flush({ newStatus: 'DONE' });
    f.detectChanges();
    expect(rows()).toEqual(['Fournisseur 2']);
    expect(el().querySelector('[role=status]')!.textContent).toContain('Validé : Fournisseur 1, 100,100');
    answer([one(2), one(3)]);
    expect(rows()).toEqual(['Fournisseur 2', 'Fournisseur 3']);
    expect(TestBed.inject(MyActionsService).changed()).toBe(1);
    expect(el().textContent).not.toContain('Annuler');
    expect(waiting).toEqual([{ total: 3, late: 0 }, { total: 2, late: 0 }]);
  });

  it('a refusal of the server stays on the line, in its words, and nothing is said to be approved', () => {
    answer([one(1)]);
    button('Valider').click();
    http.expectOne(r => r.method === 'POST').flush({ code: 'OWN_REQUEST', message: 'Un autre valideur doit le faire.' }, { status: 409, statusText: 'x' });
    answer([one(1)]);
    expect(el().querySelector('[role=alert]')!.textContent).toContain('Un autre valideur doit le faire.');
    expect(el().querySelector('[role=status]')!.textContent).not.toContain('Validé');
  });

  it('refusing asks for the reason: a ready one, or a written one, never empty', () => {
    answer([one(1), one(2)]);
    button('Refuser').click();
    f.detectChanges();
    http.expectNone(r => r.method === 'POST');
    const why = el().querySelector('.why')!;
    const say = Array.from(why.querySelectorAll('button')).pop()!;
    say.click();
    http.expectNone(r => r.method === 'POST');
    why.querySelector('input')!.value = '  Mauvais chantier ';
    say.click();
    const sent = http.expectOne('/api/processes/i1/steps/s1/reject');
    expect(sent.request.body).toEqual({ comment: 'Mauvais chantier' });
    sent.flush({});
    answer([one(2)]);
    button('Refuser').click();
    f.detectChanges();
    button('Papier manquant').click();
    expect(http.expectOne('/api/processes/i2/steps/s2/reject').request.body).toEqual({ comment: 'Papier manquant' });
  });

  it('the group takes only the lines in order, after a question with the names and the total', async () => {
    answer([one(1), one(2, { bulk: false, looks: ['RIB'] }), one(3)]);
    const group = () => button('Valider les', -1);
    expect(group().textContent).toContain('Valider les 2 paiements en règle · 400,400');
    yes = false;
    group().click();
    await Promise.resolve();
    http.expectNone(r => r.method === 'POST');
    yes = true;
    group().click();
    await Promise.resolve();
    expect(asked[1]).toContain('Fournisseur 1, Fournisseur 3 : 400,400');
    const sent = http.expectOne(LIST + '/approve');
    expect(sent.request.body).toEqual({ steps: ['s1', 's3'] });
    sent.flush({ done: 1, amount: 100.1, items: [{ stepInstanceId: 's1', done: true, message: null }, { stepInstanceId: 's3', done: false, message: 'Solde insuffisant' }] });
    answer([one(2, { bulk: false }), one(3)]);
    expect(el().querySelector('[role=status]')!.textContent).toContain('1 paiement validé : 100,100');
    expect(el().querySelector('[role=alert]')!.textContent).toContain('Solde insuffisant');
    expect(group()).withContext('one line in order: no group').toBeUndefined();
  });

  it('a step that wants a paper cannot be approved; a failure can be tried again and is not « nothing »', () => {
    answer([one(1, { canApprove: false, hasPaper: false, looks: ['PROOF'], bulk: false })]);
    expect(button('Valider').disabled).toBeTrue();
    expect(el().textContent).toContain('Il faut un justificatif avant de valider.');
    f.componentInstance['load']();
    http.expectOne(r => r.url === LIST).flush('', { status: 500, statusText: 'x' });
    f.detectChanges();
    expect(el().querySelector('hydra-error')).not.toBeNull();
    expect(waiting.at(-1)).toBeNull();
  });

  it('the steps of others are a second group: never the main button, and « fait » is asked first (DL8)', async () => {
    const items = [one(1), one(2, { act: 'EXECUTE', insteadOf: 'FINANCE', bulk: false })];
    http.expectOne(r => r.url === LIST).flush({ items, total: 2, late: 0, others: 1, page: 0, size: 20 });
    f.detectChanges();
    expect(Array.from(el().querySelectorAll('h2')).map(h => h.textContent!.trim())).toEqual(['À décider 1', 'À la place d\'un autre 1']);
    expect(el().querySelectorAll('hydra-decision-row')[1].textContent).toContain('À faire par : Finance');
    expect(button('Exécuter', 1).classList).not.toContain('main');
    yes = false;
    button('Exécuter', 1).click();
    await Promise.resolve();
    http.expectNone(r => r.method === 'POST');
    yes = true;
    button('Exécuter', 1).click();
    await new Promise(r => setTimeout(r));
    http.expectOne({ method: 'POST', url: '/api/processes/i2/steps/s2/complete' });
    expect(asked[1]).toContain('Fournisseur 2');
  });
});
