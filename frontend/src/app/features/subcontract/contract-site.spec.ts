import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ContractSiteComponent, emptySay, lineSay } from './contract-site.component';
import { ContractMonth } from './site.api';

const MONTH: ContractMonth = {
  month: '2026-11', firstMonth: '2026-11', summary: '2 jours, 10 présences, 80 h, 180 ml acceptés', projectId: 'p1', sheets: true,
  people: [{ name: 'Poseur', worked: 2, people: 10, hours: 80, stops: [] }], machines: [{ name: 'Pelle 1', worked: 1, people: null, hours: 6, stops: ['En panne : 1 jour'] }],
  works: [{ label: 'Pose', quantity: 180, unit: 'ML', days: 2 }],
  days: [{ first: '2026-11-03', last: '2026-11-30', what: 'NO_SHEET', lines: [], works: [] },
    { first: '2026-11-02', last: '2026-11-02', what: 'HIM', lines: [{ machine: true, name: 'Pelle 1', quantity: 1, hours: 0, idle: 'BREAKDOWN' }], works: [] }],
};

describe('T352 « Sur le chantier », on the page of a contract', () => {
  it('says a line in simple words, with its reason when nothing turned', () => {
    expect(lineSay({ machine: false, name: 'Poseur', quantity: 4, hours: 32, idle: null })).toBe('4 Poseur, 32 h en tout');
    expect(lineSay({ machine: true, name: 'Pelle 1', quantity: 1, hours: 0, idle: 'RAIN' })).toBe('Pelle 1, arrêt, pluie');
  });

  it('never says « absent » (SC4)', () => {
    expect(emptySay(MONTH.days[0])).toBe('Pas de fiche');
    expect(emptySay({ ...MONTH.days[0], what: 'NOT_HIM' })).toContain('rien d\'écrit sur lui');
  });

  it('shows his month, and asks the server for the next one', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    const http = TestBed.inject(HttpTestingController), f = TestBed.createComponent(ContractSiteComponent);
    f.componentRef.setInput('contract', 'c1');
    f.detectChanges();
    http.expectOne('/api/subcontracts/c1/site').flush(MONTH);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).toContain('2 jours, 10 présences, 80 h, 180 ml acceptés');
    expect(el.textContent).toContain('Pas de fiche');
    expect(el.textContent).toContain('En panne : 1 jour');
    expect(el.querySelector('a[href="/fiches/p1/2026-11-02"]')).toBeTruthy();
    Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes('Après'))!.click();
    http.expectOne(r => r.url === '/api/subcontracts/c1/site' && r.params.get('month') === '2026-12').flush({ ...MONTH, month: '2026-12' });
  });
});
