import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { RockPriceComponent } from './rock-price.component';

/** T401: what the contract says about the rock. */
describe('price of the rock', () => {
  const choices = [{ id: 'a1', label: '3.1 — Fouille', unit: 'M3' }, { id: 'a2', label: '3.2 — Rocher', unit: 'M3' }, { id: 'a3', label: '9.1 — Installation', unit: null }];
  const book = (more: object = {}) => ({ id: 'b1', client: true, name: 'Client, marché M-1', said: null, used: false, canChange: true, choices, notes: ['20 m de rocher, prix pas dit.'], ...more });
  const page = (books: object[], more: object = {}) => ({ said: 0, measured: 0, accepted: 20, refused: 0, books, ...more });
  const show = (answer: object, one: string | null = null) => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(RockPriceComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('projectId', 'p1');
    f.componentRef.setInput('book', one);
    f.detectChanges();
    http.expectOne('/api/rock-prices?projectId=p1').flush(answer);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement, press = (label: string) => { Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes(label))!.click(); f.detectChanges(); };
    return { f, http, el, press };
  };
  const choose = (el: HTMLElement, id: string, value: string) => { const s = el.querySelector<HTMLSelectElement>('#' + id)!; s.value = value; s.dispatchEvent(new Event('change')); };

  it('nothing said: nothing is calculated, and the page says it', () => {
    const { el } = show(page([book()]));
    expect(el.textContent).toContain('20 m accepté par le client');
    expect(el.textContent).toContain('HYDRA ne calcule pas le rocher');
  });

  it('a whole price needs the ordinary trench; an article without metre nor m³ is not offered', () => {
    const { f, http, el, press } = show(page([book()]));
    press('Dire le prix');
    expect(el.querySelector('#rp-rock')!.textContent).not.toContain('Installation');
    press('Prix entier');
    choose(el, 'rp-rock', 'a2'); f.detectChanges();
    press('Enregistrer');
    http.expectNone('/api/rock-prices');
    choose(el, 'rp-dig', 'a1'); f.detectChanges();
    press('Enregistrer');
    const put = http.expectOne({ method: 'PUT', url: '/api/rock-prices' });
    expect(put.request.body).toEqual({ projectId: 'p1', book: 'b1', articleId: 'a2', digArticleId: 'a1', way: 'FULL' });
    put.flush(page([book({ said: { article: choices[1], dig: choices[0], way: 'FULL' }, notes: [] })]));
    f.detectChanges();
    expect(el.textContent).toContain('enlevés de « 3.1 — Fouille »');
  });

  it('frozen on an issued paper, and only the contract of the page', () => {
    const { el } = show(page([book({ said: { article: choices[1], dig: null, way: 'SUPPLEMENT' }, used: true }), book({ id: 'b2', name: 'ST-A, CT-1' })]), 'b1');
    expect(el.textContent).toContain('ne change plus');
    expect(el.textContent).not.toContain('ST-A');
    expect(el.querySelector('button')).toBeNull();
  });

  it('is not shown to who only reads, on a chantier without rock', () => {
    expect(show(page([book({ canChange: false })], { accepted: 0 })).el.querySelector('section')).toBeNull();
  });
});
