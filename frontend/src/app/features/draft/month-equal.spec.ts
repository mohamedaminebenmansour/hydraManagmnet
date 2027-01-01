import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { EqualRow } from './month-equal.api';
import { MonthEqualComponent } from './month-equal.component';

/** T412 (docs/modules/market/egal.md): the answer first, then the line that makes the difference. */
describe('equal or not', () => {
  const row = (more: Partial<EqualRow> = {}): EqualRow => ({ part: 'WORK', state: 'EQUAL', contract: 'c1', client: false, name: 'ST-A', label: 'Fouille', unit: 'm3', left: 96, right: 96, gap: 0, amount: 0, why: '', ...more });
  const page = (verdict: string, rows: EqualRow[], more: object = {}) => ({ sites: [{ id: 'p1', name: 'PRJ-A' }], projectId: 'p1', end: '2026-11-30', today: '2026-12-01', client: true, subs: true, toVerify: 0, verdict, rows, ...more });
  const show = (answer: object | null) => {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(MonthEqualComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    f.detectChanges();
    const loading = !!el.querySelector('hydra-loading'), call = http.expectOne('/api/month-equal');
    if (answer) call.flush(answer); else call.flush(null, { status: 500, statusText: 'x' });
    f.detectChanges();
    return { f, http, loading, text: el.textContent!.replace(/\s+/g, ' '), el };
  };

  it('names the line that makes the difference, with its gap and its price', () => {
    const { text, el } = show(page('DIFFERENT', [row({ state: 'DIFFERENT', right: 106, gap: -10, amount: -61.25, why: '10 m3 de plus sur les papiers que sur le chantier.' }), row({ label: 'Conduite' })], { toVerify: 1 }));
    expect(text).toContain('Pas égal');
    expect(text).toContain('D\'abord : « Fouille », ST-A.');
    expect(text).toContain('− 10 m3');
    expect(text).toContain('61,250 TND HT');
    expect(text).toContain('1 saisie de travaux attend');
    expect(el.querySelector('a[href="/sous-traitants/c1"]')).not.toBeNull();
  });

  it('what is not known is never 0', () => {
    const { text } = show(page('PARTLY', [row({ state: 'UNKNOWN', left: null, gap: null, amount: null })]));
    expect(text).toContain('Pas tout comparé');
    expect(text).toContain('pas dit');
  });

  it('equal, only one half read, no contract, no chantier, no answer', () => {
    const one = show(page('EQUAL', [row()], { client: false }));
    expect(one.loading).toBeTrue();
    expect(one.text).toContain('Égal');
    expect(one.text).toContain('vous ne lisez pas le marché du client');
    expect(show(page('NOTHING', [])).text).toContain('Rien à comparer');
    expect(show(page('NOTHING', [], { sites: [], projectId: null })).text).toContain('Aucun chantier');
    expect(show(null).text).toContain('Impossible de comparer ce chantier');
  });
});
