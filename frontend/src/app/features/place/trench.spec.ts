import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { PlacePage, Trench, TrenchBook } from './place.api';
import { TrenchComponent } from './trench.component';

const sizes = { widthMin: 0.6, sideSpace: 0.2, bed: 0.1, bedWhere: 'ALL', cover: 0.1, sandWhere: 'ROCK', slope: 0, swelling: 1.3, digUnit: null, rockUnit: 'M3', sandUnit: null, fillUnit: null };
const page = { projectId: 's1', lines: [{ id: 'l1', name: 'Conduite A', from: 500, to: 600, points: [{ label: 'P1', pk: 500 }, { label: 'P2', pk: 560 }, { label: 'P3', pk: 600 }], steps: [] }] } as unknown as PlacePage;
const books: TrenchBook[] = [{ marketId: null, contractId: null, name: "Réglage de l'entreprise", sizes, changed: false, canChange: false }, { marketId: null, contractId: 'c1', name: 'ST-A, CT-1', sizes, changed: false, canChange: true }];
const trench = (more: Partial<Trench> = {}): Trench => ({ lineId: 'l1', line: 'Conduite A', what: 'SAID', where: 'de P1 à P3', metres: 100, bookId: null, book: "Réglage de l'entreprise", sizes, missing: [],
  rows: [{ key: 'DIG', label: 'Fouille en terrain ordinaire', metres: 80, volume: 76.7, formula: null, unit: null }, { key: 'ROCK', label: 'Fouille en rocher', metres: 20, volume: 19.3, formula: '0,60 × 20', unit: 'M3' }],
  cuttings: [{ from: 500, to: 600, where: 'de P1 à P3', rock: false, sand: false, digFrom: 1.4, digTo: 1.775, volume: 76.7, formula: 'x' }], ...more });

describe('Tranchée (T378)', () => {
  const start = () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(TrenchComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    f.componentRef.setInput('page', page);
    f.detectChanges();
    http.expectOne(r => r.url.endsWith('/trench-settings')).flush(books);
    const choose = (id: string, value: string) => { const s = el.querySelector<HTMLSelectElement>('#' + id)!; s.value = value; s.dispatchEvent(new Event('change')); f.detectChanges(); };
    const answer = (t: Trench) => { const r = http.match(x => x.url.endsWith('/lines/l1/trench')).filter(x => !x.cancelled).at(-1)!; r.flush(t); f.detectChanges(); return r.request; };
    return { f, http, el, choose, answer };
  };

  it('shows the rock apart, with two digits and its formula', () => {
    const { el, answer } = start();
    expect(answer(trench()).params.get('what')).toBe('SAID');
    const text = el.textContent!;
    expect(text).toContain('76,70');
    expect(text).toContain('19,30');
    expect(text).toContain('0,60 × 20');
    expect(text).not.toContain('payé au m³');                                  // the company is not a contract
  });

  it('a volume that the plan does not give is never a zero', () => {
    const { el, answer } = start();
    answer(trench({ missing: ['la profondeur entre P1 et P2'], rows: [{ key: 'DIG', label: 'Fouille', metres: 100, volume: null, formula: null, unit: null }] }));
    expect(el.querySelector('tbody td.big')!.textContent).toBe('pas connu');
    expect(el.querySelector('.lack')!.textContent).toContain('la profondeur entre P1 et P2');
  });

  it('asks the server for the contract and the part chosen; two points in the wrong order ask nothing', () => {
    const { http, el, choose, answer } = start();
    answer(trench());
    choose('tr-book', 'c1');
    expect(answer(trench({ bookId: 'c1', book: 'ST-A, CT-1' })).params.get('book')).toBe('c1');
    expect(el.textContent).toContain('payé au m³');
    choose('tr-what', 'PART');
    expect(answer(trench()).params.get('to')).toBe('600');
    choose('tr-from', '600');
    http.expectNone(x => x.url.endsWith('/lines/l1/trench'));
    expect(el.textContent).toContain('plus loin que le premier');
  });
});
