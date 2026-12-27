import { provideZonelessChangeDetection } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { UnlaidComponent, lastYearEnd } from './unlaid.component';

describe('T145 « Matériel non posé »', () => {
  const row = { projectId: 'p1', project: 'PRJ-A', itemId: 'i1', item: 'Tube DE 110', code: 'TPE-1', unit: 'ML', inStore: 400, withOthers: 60, quantity: 460, price: 10.5, value: 4830, state: 'FINE' };

  async function open(page: object) {
    TestBed.configureTestingModule({ providers: [provideZonelessChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(UnlaidComponent), http = TestBed.inject(HttpTestingController);
    await f.whenStable();
    http.expectOne(r => r.url === '/api/stock/unlaid').flush({ items: [row], total: 1, page: 0, size: 50, on: '2026-12-31', ...page });
    await f.whenStable();
    return (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  }

  it('gives the day, the total, and what the total leaves out', async () => {
    const text = await open({ seesValue: true, value: 4830, noPrice: 2 });
    expect(text).toContain('Au 31/12/2026');
    expect(text).toContain('4 830,000 TND HT');
    expect(text).toContain('2 lignes n\'ont aucun prix et ne comptent pas dans ce total.');
    expect(text).toContain('Chez les sous-traitants');
  });

  it('without the right to the costs, quantities only', async () => {
    const text = await open({ items: [{ ...row, price: null, value: null }], seesValue: false, value: null, noPrice: 0 });
    expect(text).not.toContain('TND');
    expect(text).not.toContain('Valeur HT');
    expect(text).toContain('460 ML');
  });

  it('proposes the last 31 December that has come', () => {
    expect(lastYearEnd('2027-01-14')).toBe('2026-12-31');
    expect(lastYearEnd('2026-12-31')).toBe('2026-12-31');
    expect(lastYearEnd('2026-12-30')).toBe('2025-12-31');
  });
});
