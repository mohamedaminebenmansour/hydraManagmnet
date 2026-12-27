import { provideZonelessChangeDetection } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ElsewhereRow, PriceElsewhereComponent } from './price-elsewhere.component';

describe('T240 « Ce prix ailleurs »', () => {
  const row = (x: Partial<ElsewhereRow>): ElsewhereRow => ({ side: 'BOUGHT', projectId: 'p2', project: 'PRJ-B', party: 'ST-A', contractId: 'c1', designation: 'Pose', unit: 'ML', quantity: 500, price: 12, day: '2026-05-01', ...x });

  async function open(rows: ElsewhereRow[]) {
    TestBed.configureTestingModule({ providers: [provideZonelessChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    const f = TestBed.createComponent(PriceElsewhereComponent);
    f.componentRef.setInput('projectId', 'p1'); f.componentRef.setInput('articleId', 'a1');
    await f.whenStable();
    TestBed.inject(HttpTestingController).expectOne('/api/projects/p1/articles/a1/prices-elsewhere').flush({ sold: true, bought: true, rows, more: false });
    await f.whenStable();
    return (f.nativeElement as HTMLElement).textContent!.replace(/[\s\u00a0\u202f]+/g, ' ');
  }

  it('gives the lowest and the highest, then each chantier', async () => {
    const text = await open([row({}), row({ price: 14.5, party: 'ST-B', contractId: 'c2' }), row({ side: 'SOLD', party: null, contractId: null, price: 20 })]);
    expect(text).toContain('De 12,000 à 14,500 TND pour 1 ML');
    expect(text).toContain('20,000 TND pour 1 ML');
    expect(text).toContain('ST-B');
  });

  it('says nothing when there is nothing elsewhere', async () => { expect((await open([])).trim()).toBe(''); });
});
