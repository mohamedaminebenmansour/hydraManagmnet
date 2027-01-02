import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { FuelToConfirmComponent } from './fuel-to-confirm.component';

/** T444 (docs/modules/stock/gasoil-du-depot.md GD3 to GD6). Invented data only. */
describe('Gasoil sorti du dépôt (T444)', () => {
  const ASK = { dayId: 'd1', projectId: 'p1', project: 'PRJ-A', day: '2026-12-23', author: 'Personne A', partyId: null, party: null, litres: 170.5, machines: 'Pelle 1', lentTo: 'ST-A' };
  const STORES = [{ locationId: 's1', location: 'Dépôt PRJ-A', itemId: 'i1', item: 'Gasoil', inStock: 1000 }];
  let page: ComponentFixture<FuelToConfirmComponent>, http: HttpTestingController;
  const text = () => (document.body.textContent ?? '').replace(/\s+/g, ' ');
  const press = (label: string) => { Array.from(document.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click(); page.detectChanges(); };
  const open = (already: object[], stores = STORES) => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    http = TestBed.inject(HttpTestingController);
    page = TestBed.createComponent(FuelToConfirmComponent);
    http.expectOne('/api/stock/fuel-exits').flush([ASK]);
    page.detectChanges();
    press('Vérifier');
    http.expectOne('/api/stock/fuel-exits/start?dayId=d1').flush({ ask: ASK, stores, already });
    page.detectChanges();
  };
  afterEach(() => { page.destroy(); http.verify(); });

  it('the exit is ready: store and litres filled, one press', () => {
    open([]);
    expect(text()).toContain('170,5 litres');
    expect(text()).toContain('Son compte a déjà ces litres');
    press('Confirmer la sortie');
    const call = http.expectOne('/api/stock/fuel-exits');
    expect(call.request.body).toEqual(jasmine.objectContaining({ dayId: 'd1', expected: 170.5, litres: 170.5, locationId: 's1', itemId: 'i1' }));
    call.flush(null);
    http.expectOne('/api/stock/fuel-exits').flush([]);
    page.detectChanges();
    expect(page.nativeElement.querySelector('section')).toBeNull();
  });

  it('an exit already written that day is asked about first, never added in silence', () => {
    open([{ moveId: 'm1', item: 'Gasoil', litres: 175, location: 'Dépôt PRJ-A', receiver: 'Ali', author: 'Personne B' }]);
    expect(text()).not.toContain('Confirmer la sortie');
    press('Oui, c\'est le même');
    const call = http.expectOne('/api/stock/fuel-exits');
    expect(call.request.body.moveId).toBe('m1');
    call.flush({ message: 'Cette sortie ne peut pas être celle de la fiche.' }, { status: 409, statusText: 'x' });
    page.detectChanges();
    expect(text()).toContain('ne peut pas être celle de la fiche');
    press('Non, une autre sortie');
    press('Confirmer la sortie');
    expect(http.expectOne('/api/stock/fuel-exits').request.body.another).toBeTrue();
  });

  it('no fuel in stock: it says what to do', () => {
    open([], []);
    expect(text()).toContain('Aucun gasoil en stock');
    expect(text()).not.toContain('Confirmer la sortie');
  });
});
