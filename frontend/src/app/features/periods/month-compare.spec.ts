import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { CompareLine, MonthCompareComponent, compareSentence } from './month-compare.component';

const line = (over: Partial<CompareLine> = {}): CompareLine => ({ kind: 'POT_OUT', refId: 'b', name: 'Banque X', hydra: 300, excel: null, gap: null, cause: null, state: 'EMPTY', ...over });

describe('T160 the month in HYDRA and in the Excel', () => {
  function start(lines: CompareLine[], typed: number, open: number) {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(MonthCompareComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('month', '2026-11');
    f.detectChanges();
    http.expectOne('/api/periods/compare?month=2026-11').flush({ lines, typed, open, causes: [] });
    f.detectChanges();
    return { f, http, c: f.componentInstance as unknown as { type(l: CompareLine, v: number | null): void; name(l: CompareLine, v: string): void; save(): void; gapOf(l: CompareLine): number | null }, text: () => f.nativeElement.textContent as string };
  }

  it('says how many differences have no name', () => {
    expect(compareSentence({ lines: [], typed: 0, open: 0, causes: [] })).toContain('Tapez les totaux');
    expect(compareSentence({ lines: [], typed: 4, open: 2, causes: [] })).toBe('4 totaux comparés : 2 écarts sans nom.');
  });

  it('stays one button until somebody compares', () => {
    const { text } = start([line()], 0, 0);
    expect(text()).toContain('Comparer avec mon Excel');
    expect(text()).not.toContain('Enregistrer');
  });

  it('counts the difference while typing and sends only what changed', () => {
    const l = line({ excel: 300, gap: 0, state: 'SAME' }), { c, http, text, f } = start([l, line({ kind: 'POT_IN', hydra: 0.3 })], 1, 0);
    expect(text()).toContain('Pareil');
    c.type(l, 350.5);
    c.name(l, 'Oublié dans HYDRA');
    f.detectChanges();
    expect(c.gapOf(l)).toBe(50.5);
    c.save();
    const sent = http.expectOne('/api/periods/compare');
    expect(sent.request.body).toEqual({ month: '2026-11', lines: [{ kind: 'POT_OUT', refId: 'b', excel: 350.5, cause: 'Oublié dans HYDRA' }] });
  });
});
