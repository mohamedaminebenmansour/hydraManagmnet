import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { HomeWarningsComponent, Warning, warningLook } from './warnings-card.component';

const stock: Warning = { kind: 'STOCK_LOW', projectId: 'p1', site: 'PRJ-A', subjectId: 'i1', what: 'Tube DN 200', mark: '2026-12-20', reason: 'Reste 10 ML : un jour environ.' };
const fuel: Warning = { kind: 'FUEL_GAP', projectId: 'p1', site: 'PRJ-A', subjectId: 'm1', what: 'Pelle 1', mark: '2026-12-01', reason: '340 L pour 20 h : d\'habitude 240 L.', since: '2026-12-01' };

describe('T385: three warnings at most', () => {
  let fixture: ComponentFixture<HomeWarningsComponent>, http: HttpTestingController;
  const words = () => (fixture.nativeElement as HTMLElement).textContent ?? '';
  const press = (label: string) => { (Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button')).find(b => b.textContent?.trim() === label) as HTMLButtonElement).click(); fixture.detectChanges(); };

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [HomeWarningsComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService, { provide: AuthService, useValue: { can: () => true } }] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(HomeWarningsComponent);
    fixture.detectChanges();
  });
  const answer = (items: Warning[], more = 0) => { http.expectOne('/api/warnings').flush({ items, more }); fixture.detectChanges(); };

  it('shows nothing when there is nothing, or when the server does not answer', () => {
    answer([]);
    expect(words().trim()).toBe('');
  });

  it('says what, where, why, and how many wait behind', () => {
    answer([stock, fuel], 2);
    expect(words()).toContain('Tube DN 200 : bientôt fini');
    expect(words()).toContain('Reste 10 ML');
    expect(words()).toContain('2 autres attendent derrière');
  });

  it('« Pas utile » sends what was read, and « Annuler » takes it back', () => {
    answer([stock]);
    press('Pas utile');
    const sent = http.expectOne('/api/warnings/useless');
    expect(sent.request.body).toEqual({ kind: 'STOCK_LOW', projectId: 'p1', subjectId: 'i1', mark: '2026-12-20' });
    sent.flush(null); fixture.detectChanges();
    expect(words()).toContain('Mise de côté');
    press('Annuler');
    http.expectOne('/api/warnings/back').flush(null); fixture.detectChanges();
    expect(words()).toContain('Reste 10 ML');
  });

  it('opens the page where it is settled', () => {
    expect(warningLook(stock, true).params).toEqual({ nouveau: 'p1', article: 'i1' });
    expect(warningLook(stock, false).link).toBe('/stock/stocks');
    expect(warningLook(fuel, true).params).toEqual({ projectId: 'p1', mois: '2026-12' });
    expect(warningLook({ ...fuel, kind: 'MACHINE_SILENT' }, true).link).toBe('/engins/m1');
  });
});
