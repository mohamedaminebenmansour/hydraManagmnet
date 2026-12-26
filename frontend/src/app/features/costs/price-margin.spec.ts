import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { PriceMarginComponent } from './price-margin.component';
import { PricePage, PriceRow } from './price-margin.api';

describe('Marge par prix (T39)', () => {
  const row: PriceRow = { kind: 'ARTICLE', key: 'a1', articleNo: '102', label: 'Tranchée', unit: 'M3', lot: 'Lot 1', price: 5, provisional: false, subPrice: 8, contracts: 2, otherUnit: false, ahead: 3000, quantity: 100,
    sold: 500, sub: 800, ours: 0, left: -300, percent: -60, state: 'LOSS' };
  const page: PricePage = { items: [row, { ...row, kind: 'TODO', key: null, articleNo: null, label: 'Dépenses à imputer', lot: null, price: null, subPrice: null, contracts: 0, ahead: null, quantity: null, sold: 0, sub: 0, ours: 7,
    left: -7, percent: null, state: 'TODO' }], total: 2, page: 0, size: 50, projectId: 'p1', market: true, marketId: 'm1', margin: { amount: -307, percent: -61, cost: 807, costAfter: 40, asOf: '2026-11-30', since: null },
    losing: 1, lost: 300, dearer: 1, ahead: 3000, apart: 7, todo: 7, noCost: 0, noCostSold: 0, found: { sold: 500, sub: 800, ours: 7, left: -307 }, lots: ['Lot 1'] };
  const text = (e: Element) => (e.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');

  beforeEach(() => TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
    { provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap({ projectId: 'p1' })), snapshot: { queryParamMap: convertToParamMap({}) } } }] }));

  function open(answer: PricePage) {
    const f = TestBed.createComponent(PriceMarginComponent), http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/projects/options').flush([{ id: 'p1', name: 'PRJ-A' }]);
    http.expectOne(r => r.url === '/api/projects/p1/margin').flush(answer);
    f.detectChanges();
    return f;
  }

  it('says first which price loses, then what the figure is and is not', () => {
    const said = text(open(page).nativeElement);
    expect(said).toContain('1 prix perd 300,000 TND.');
    expect(said).toContain('Prévision : 1 prix est acheté au sous-traitant plus cher que vendu. Si tout le travail des contrats se fait : 3 000,000 TND de perte.');
    expect(said).toContain('Marge du chantier : -307,000 TND HT');
    expect(said).toContain('Pas comptées ici : 40,000 TND');
    expect(said).toContain('7,000 TND de dépenses n\'ont pas d\'article');
    expect(said).toContain('vendu 500,000 − sous-traitants 800,000 − nos achats 7,000 = -307,000 TND HT');
    expect(said).toContain('8,000 (le plus cher de 2)');
  });

  it('T209: a price without any cost is not a gain', () => {
    expect(text(open(page).nativeElement)).not.toContain('sans aucun coût écrit');
  });

  it('T209: says how many, and that HYDRA does not know', () => {
    const said = text(open({ ...page, items: [{ ...row, state: 'NO_COST', percent: null }], noCost: 2, noCostSold: 900 }).nativeElement);
    expect(said).toContain('2 prix vendus sans aucun coût écrit (900,000 TND) : HYDRA ne sait pas ce que cela gagne.');
    expect(said).toContain('Aucun coût écrit');
  });

  it('opens the article, or the expenses that have none', () => {
    const f = open(page), go = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    f.componentInstance['open'](page.items[0] as unknown as Record<string, unknown>);
    expect(go.calls.mostRecent().args[0]).toEqual(['/projects', 'p1', 'articles', 'a1']);
    f.componentInstance['open'](page.items[1] as unknown as Record<string, unknown>);
    expect(go.calls.mostRecent().args).toEqual([['/couts/depenses'], { queryParams: { projectId: 'p1', place: 'TODO', lot: null } }]);
  });

  it('before the first décompte compares the prices, and shows no zero for a figure that does not exist', () => {
    const said = text(open({ ...page, margin: null, items: [{ ...row, sold: null, sub: null, ours: null, left: null, percent: null, state: 'DEARER' }], total: 1, losing: 0, lost: 0, apart: 0, todo: 0 }).nativeElement);
    expect(said).toContain('Rien n\'est encore vendu : ici, seuls les prix se comparent.');
    expect(said).not.toContain('Reste');
    expect(said).not.toContain('0,000 TND HT');
  });
});
