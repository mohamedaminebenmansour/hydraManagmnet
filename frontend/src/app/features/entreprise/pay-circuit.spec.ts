import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { CircuitEffect, CircuitPage } from './pay-circuit.api';
import { PayCircuitComponent, effectText } from './pay-circuit.component';

const URL = '/api/cash/pay-circuit';
const FINANCE = { key: 'POST', name: 'Contrôler et payer', role: 'FINANCE' };
const SITE = { key: 'SERVICE', name: 'Dire que le travail est fait', role: 'CHEF_PROJET' };
const OWNER = { key: 'APPROVE', name: 'Approuver le paiement', role: 'OWNER' };
const rows = [{ upTo: 1000, steps: [FINANCE] }, { upTo: 10000, steps: [SITE, FINANCE] }, { upTo: null, steps: [SITE, FINANCE, OWNER] }];
const page = (chosen: CircuitPage['chosen'] = null): CircuitPage => ({
  chosen, financeUpTo: chosen ? 1000 : null, ownerAbove: chosen ? 10000 : null, own: [],
  models: [{ code: 'SOUPLE', label: 'Souple', help: '', financeUpTo: 5000, ownerAbove: 5000, rows },
    { code: 'EQUILIBREE', label: 'Équilibrée', help: '', financeUpTo: 1000, ownerAbove: 10000, rows }],
});
const effect = (over: Partial<CircuitEffect> = {}): CircuitEffect => ({ payments: 12, finance: 4, siteAndFinance: 2, owner: 6, ownerNow: 12, nobody: 0, rows, ...over });

describe('« Qui valide un paiement » (T156)', () => {
  let f: ComponentFixture<PayCircuitComponent>;
  let http: HttpTestingController;
  const text = () => (f.nativeElement as HTMLElement).textContent!.replace(/[\s\u00a0\u202f]+/g, ' ');
  const pick = (i: number) => { (f.nativeElement as HTMLElement).querySelectorAll<HTMLInputElement>('input[type=radio]')[i].dispatchEvent(new Event('change')); f.detectChanges(); };
  const save = () => Array.from((f.nativeElement as HTMLElement).querySelectorAll('button')).find(b => b.textContent!.includes('Enregistrer'))!;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [PayCircuitComponent], providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    f = TestBed.createComponent(PayCircuitComponent);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('one press shows who approves by amount and what it would have changed, then one press saves', () => {
    http.expectOne(URL).flush(page());
    f.detectChanges();
    expect(text()).toContain('Le gérant valide toutEn place');
    expect(text()).toContain('ÉquilibréeConseillée');
    expect(save().disabled).toBeTrue();
    pick(1);
    http.expectOne(r => r.url === `${URL}/effect` && r.body.model === 'EQUILIBREE' && r.body.financeUpTo === 1000).flush(effect({ nobody: 1 }));
    f.detectChanges();
    expect(text()).toContain('Jusqu\'à 1 000 TND');
    expect(text()).toContain('Au-dessus de 10 000 TND');
    expect(text()).toContain('Sur 12 paiements des 30 derniers jours, 6 auraient demandé le gérant. Aujourd\'hui : 12.');
    expect(text()).toContain('1 chantier n\'a pas de chef de projet');
    save().click();
    const put = http.expectOne(r => r.method === 'PUT' && r.url === URL);
    expect(put.request.body).toEqual({ model: 'EQUILIBREE', financeUpTo: 1000, ownerAbove: 10000 });
    put.flush(page('EQUILIBREE'));
    http.expectOne(`${URL}/effect`).flush(effect());
    f.detectChanges();
    expect(text()).toContain('ÉquilibréeEn place');
    expect(save().disabled).toBeTrue();
  });

  it('the effect of an older choice is never shown under a newer one', () => {
    http.expectOne(URL).flush(page());
    f.detectChanges();
    pick(0);
    const old = http.expectOne(r => r.url === `${URL}/effect` && r.body.model === 'SOUPLE');
    pick(1);
    const now = http.expectOne(r => r.url === `${URL}/effect` && r.body.model === 'EQUILIBREE');
    now.flush(effect({ owner: 3 }));
    old.flush(effect({ owner: 9 }));
    f.detectChanges();
    expect(text()).toContain('3 auraient demandé');
    expect(text()).not.toContain('9 auraient demandé');
  });

  it('says it in the singular, and when there is nothing to compare', () => {
    http.expectOne(URL).flush(page());
    expect(effectText(effect({ payments: 1, owner: 1, ownerNow: 1 }))).toBe('Sur 1 paiement des 30 derniers jours, 1 aurait demandé le gérant, comme aujourd\'hui.');
    expect(effectText(effect({ payments: 0 }))).toContain('rien à comparer');
  });
});
