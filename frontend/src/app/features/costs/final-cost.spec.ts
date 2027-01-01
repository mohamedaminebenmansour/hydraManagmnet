import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { CostMonth, FinalCostPage, notCounted, paperLink } from './final-cost.api';
import { FinalCostComponent } from './final-cost.component';

describe('Coût à la fin (T413)', () => {
  const said: CostMonth = { month: '2026-12-01', spent: 180000, ordered: 120000, left: 190000, extra: 15000, total: 505000, works: 500000, margin: -5000, ruleCost: 450000, note: 'Sable', why: null, by: 'Chef Un', on: '2026-12-03' };
  const page: FinalCostPage = { projectId: 'p1', projectName: 'PRJ-A', today: '2026-12-20', marketId: 'm1', opened: null, spent: 180000, ordered: 120000, left: 190000, extra: 15000, total: 505000, works: 500000, margin: -5000,
    percent: -1, said, toSayAgain: false, since: 0, rule: { amount: 50000, percent: 10, works: 500000, cost: 450000, done: 40 },
    orders: [{ kind: 'ORDER', id: 'o1', reference: 'BC-1', who: 'FR-A', day: '2026-12-01', worth: 240000, amount: 70000, why: null }, { kind: 'CONTRACT', id: 'c1', reference: 'CT-1', who: 'ST-A', day: '2026-12-01', worth: 60000, amount: 50000, why: null }],
    extras: [{ kind: 'EXTRA', id: 'e1', reference: 'Casser un regard', who: null, day: '2026-12-02', worth: 15000, amount: 15000, why: null }], months: [said], whyFrom: null, canSay: true };
  const text = (e: Element) => (e.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');

  beforeEach(() => TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
    { provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap({ projectId: 'p1' })) } }] }));

  function open(answer: FinalCostPage | null) {
    const f = TestBed.createComponent(FinalCostComponent), http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/projects/options').flush([{ id: 'p1', name: 'PRJ-A' }]);
    const ask = http.expectOne('/api/projects/p1/final-cost');
    if (answer) ask.flush(answer); else ask.flush(null, { status: 500, statusText: 'no' });
    f.detectChanges();
    return f;
  }

  it('says the loss first, then the four parts that make it, and the rule of three beside', () => {
    const words = text(open(page).nativeElement);
    expect(words).toContain('Prévision : une perte de 5 000,000 TND (-1 %).');
    expect(words).toContain('500 000,000 TND de travaux − 505 000,000 TND de coûts.');
    for (const part of ['Dépensé', 'Commandé, pas facturé', 'Reste à acheter', 'Travaux en plus sans réponse', 'Coût à la fin']) expect(words).toContain(part);
    expect(words).toContain('Pour comparer, la règle de trois : 450 000,000 TND de coûts, 50 000,000 TND pour nous');
  });

  it('« pas dit » is never 0, and gives no margin', () => {
    const words = text(open({ ...page, left: null, margin: null, percent: null, said: null, months: [], total: 315000 }).nativeElement);
    expect(words).toContain('Au moins 315 000,000 TND de coûts.');
    expect(words).toContain('pas dit');
    expect(words).not.toContain('une perte');
  });

  it('asks why when the sum moved, and keeps what was typed', () => {
    const f = open({ ...page, toSayAgain: true, whyFrom: 480000 }), http = TestBed.inject(HttpTestingController);
    expect(text(f.nativeElement)).toContain('Dit pour décembre 2026 : à redire.');
    f.componentInstance['amount'].set(200000);
    f.componentInstance['say']();
    const sent = http.expectOne('/api/projects/p1/final-cost/word');
    expect(sent.request.body).toEqual({ amount: 200000, note: 'Sable', why: null });
    sent.flush({ code: 'WHY_NEEDED', message: 'Dites pourquoi en une phrase.' }, { status: 409, statusText: 'no' });
    f.detectChanges();
    expect(text(f.nativeElement)).toContain('Dites pourquoi en une phrase.');
    expect(f.componentInstance['amount']()).toBe(200000);
  });

  it('opens each paper, and says what is not counted', () => {
    const f = open(page), go = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    f.componentInstance['open'](page.orders[0] as unknown as Record<string, unknown>);
    expect(go.calls.mostRecent().args[0]).toEqual(['/stock/commandes', 'o1']);
    expect(paperLink(page.orders[1]).link).toEqual(['/sous-traitants', 'c1']);
    expect(paperLink(page.extras[0])).toEqual({ link: ['/travaux-en-plus'], params: { travail: 'e1' } });
    expect(notCounted(page.orders)).toBe('');
    expect(notCounted([{ ...page.orders[0], amount: 10, why: 'NO_PRICE' }, { ...page.orders[1], amount: null, why: 'NOT_SIGNED' }])).toBe('Pas compté ici : 1 commande a un prix qui manque, 1 contrat n\'est pas signé.');
  });

  it('hides the form from who may only read, and says an error', () => {
    expect(open({ ...page, canSay: false }).nativeElement.querySelector('form')).toBeNull();
    TestBed.resetTestingModule();
  });

  it('an error can be tried again', () => expect(text(open(null).nativeElement)).toContain('Impossible de lire les coûts du chantier.'));
});
