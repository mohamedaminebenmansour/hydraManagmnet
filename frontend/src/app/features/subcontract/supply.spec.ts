import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed, fakeAsync, flushMicrotasks } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { AskService } from '@app/shared/ui/ask.service';
import { SupplyPage, SupplyTerm } from './supply.api';
import { SupplyTableComponent } from './supply-table.component';

/** T165 (docs/modules/subcontract/qui-apporte-quoi.md): the table « Qui apporte quoi ». */
describe('Qui apporte quoi (T165)', () => {
  const term = (kind: SupplyTerm['kind'], who: SupplyTerm['who'], o: Partial<SupplyTerm> = {}): SupplyTerm => ({ kind, who, itemId: null, itemName: null, price: null, unit: null, ...o });
  const PAGE: SupplyPage = {
    from: null, own: false, terms: [], canEdit: true, frozen: false, onPaper: false, canSite: true, canCompany: false, rev: 'r1', items: [{ id: 'i1', name: 'Ciment', unit: 'SAC' }],
    models: [{ code: 'FIXED', label: 'Forfait', hint: 'Nous donnons le matériel.', who: { MATERIAL: 'FREE', MACHINE: 'HE', DRIVER: 'HE', FUEL: 'HE', LODGING: 'HE' } }],
  };
  let f: ComponentFixture<SupplyTableComponent>, http: HttpTestingController;
  const el = () => f.nativeElement as HTMLElement;
  const flat = () => el().textContent!.replace(/[\s\u00a0\u202f]+/g, ' ');
  const press = (label: string) => { Array.from(el().querySelectorAll('button')).find(b => b.textContent!.includes(label))!.click(); f.detectChanges(); };

  function open(p: Partial<SupplyPage> = {}): void {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(SupplyTableComponent);
    f.componentRef.setInput('contract', 'c1');
    f.componentRef.setInput('project', 'p1');
    f.detectChanges();
    http.expectOne('/api/subcontracts/supply?contractId=c1').flush({ ...PAGE, ...p });
    f.detectChanges();
  }

  it('a ready table fills the lines in one press; an article apart has its own price', () => {
    open();
    expect(flat()).toContain('Rien n\'est écrit');
    press('Forfait');
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const c = f.componentInstance as any;
    c.add('i1');
    c.patch(1, { price: '18,333' });
    f.detectChanges();
    press('Enregistrer le tableau');
    const sent = http.expectOne(r => r.method === 'PUT' && r.params.get('contractId') === 'c1').request.body as { rev: string; terms: SupplyTerm[] };
    expect(sent.rev).toBe('r1');
    expect(sent.terms.map(t => [t.kind, t.itemId, t.who, t.price, t.unit])).toEqual([['MATERIAL', null, 'FREE', null, null], ['MATERIAL', 'i1', 'DEDUCT', 18.333, 'SAC'], ['MACHINE', null, 'HE', null, null],
      ['DRIVER', null, 'HE', null, null], ['FUEL', null, 'HE', null, null], ['LODGING', null, 'HE', null, null], ['OTHER', null, 'ASK', null, null]]);
  });

  it('one price for all the material is never asked; a wrong price is not sent', () => {
    open({ from: 'SITE', terms: [term('MATERIAL', 'DEDUCT'), term('FUEL', 'DEDUCT', { price: 2.205, unit: 'L' })] });
    expect(flat()).toContain('la règle du chantier');
    expect(el().querySelector('[aria-label="Prix convenu : Matériel"]')).toBeNull();
    const fuel = el().querySelector<HTMLInputElement>('[aria-label="Prix convenu : Carburant"]')!;
    expect(fuel.value).toBe('2,205');
    fuel.value = 'x'; fuel.dispatchEvent(new Event('input')); f.detectChanges();
    press('Enregistrer le tableau');
    http.expectNone(r => r.method === 'PUT');
  });

  it('a signed contract is only read, with its prices in words', () => {
    open({ from: 'CONTRACT', own: true, canEdit: false, frozen: true, canSite: false, items: [], terms: [term('MATERIAL', 'FREE'), term('FUEL', 'DEDUCT', { price: 2.205, unit: 'L' })] });
    expect(el().querySelector('select')).toBeNull();
    expect(flat()).toContain('Donné et déduit, 2,205 TND par L');
    expect(flat()).toContain('ne change plus');
  });

  it('the rule of the chantier is written in the same table; leaving without saving is asked', fakeAsync(() => {
    open();
    press('Forfait');
    press('Tout le chantier');
    TestBed.inject(AskService).reply(true); flushMicrotasks();
    http.expectOne('/api/subcontracts/supply?projectId=p1').flush({ ...PAGE, rev: 'r2' });
    f.detectChanges();
    expect(flat()).toContain('contrats non signés de ce chantier');
    press('Forfait');
    press('Enregistrer le tableau');
    expect(http.expectOne(r => r.method === 'PUT' && r.params.get('projectId') === 'p1').request.body.rev).toBe('r2');
  }));
});
