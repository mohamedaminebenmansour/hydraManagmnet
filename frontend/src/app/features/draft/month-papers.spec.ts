import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { MonthPapersComponent } from './month-papers.component';

/** T380: the papers of the month. */
describe('papers of the month', () => {
  const paper = (more: object = {}) => ({ id: 'c1', client: false, name: 'ST-A', reference: 'CT-1', basis: 'HT', state: 'READY', last: null, draft: null, amount: 966.825, missing: [], lines: [{ label: 'Fouille', unit: 'm3', before: 0, take: 96, after: 96, price: 6, amount: 576 }], ...more });
  const page = (papers: object[], more: object = {}) => ({ sites: [{ id: 'p1', name: 'PRJ-A' }], projectId: 'p1', end: '2026-12-31', today: '2027-01-01', toVerify: 0, papers, refused: [], ...more });
  const show = (answer: object) => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(MonthPapersComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    f.detectChanges();
    http.expectOne('/api/month-papers').flush(answer);
    f.detectChanges();
    return { f, http, el, press: (label: string) => { Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes(label))!.click(); f.detectChanges(); } };
  };

  it('prepares every draft in one press, and says the one that is refused', () => {
    const { f, http, el, press } = show(page([paper(), paper({ id: 'm1', client: true, name: 'Client A', reference: 'M-1' }), paper({ id: 'c2', name: 'ST-B', state: 'NOTHING', lines: [], amount: 0 })]));
    press('Préparer les 2 brouillons');
    const post = http.expectOne({ method: 'POST', url: '/api/month-papers' });
    expect(post.request.body).toEqual({ projectId: 'p1', end: '2026-12-31', ids: ['c1', 'm1'] });
    post.flush(page([paper({ state: 'DRAFT', draft: { id: 'a', number: 1, end: '2026-12-31' } }), paper({ id: 'm1', client: true, name: 'Client A' })], { refused: [{ id: 'm1', why: 'Un décompte est déjà en brouillon.' }] }));
    f.detectChanges();
    expect(el.textContent).toContain('Il ne compte pas tant qu\'il n\'est pas validé');
    expect(el.querySelector('[role=alert]')!.textContent).toContain('déjà en brouillon');
  });

  it('says what is missing, and what would stop the paper', () => {
    const { el } = show(page([paper({ missing: [{ text: 'Essai manquant.', stops: true }, { text: '20 m de rocher attendent.', stops: false }] })], { toVerify: 2 }));
    expect(el.textContent).toContain('Ce qui manque (2)');
    expect(el.querySelectorAll('li.bad').length).toBe(1);
    expect(el.textContent).toContain('2 saisies de travaux attendent');
  });

  it('a chantier without a contract, a person without a chantier', () => {
    expect(show(page([])).el.textContent).toContain('Aucun contrat');
    TestBed.resetTestingModule();
    expect(show(page([], { sites: [], projectId: null })).el.textContent).toContain('Aucun chantier');
  });
});
