import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed, fakeAsync, flush, tick } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { BcFormComponent } from '../bc-form.component';
import { ItemCreateComponent } from '../catalogue/item-create.component';
import { KnownPrice, priceNote, totalOf, unitNote } from './order-line';

const known: KnownPrice = { itemId: 'i1', uom: 'm3', price: 40, document: 'BC-2026-0031', day: '2026-11-02', sameDay: false };
const plain = (s: string | null | undefined) => (s ?? '').replace(/\s/g, ' ');

describe('T37 A9: the other price of a supplier', () => {
  it('is said when it differs, with its document and the gap', () => {
    const n = priceNote('i1', 'M3 ', 44, [known])!;
    expect(plain(n.text)).toBe('Dernier prix de ce fournisseur : 40,000 TND par m3 (BC-2026-0031, 02/11/2026). Soit +10 %.');
    expect(n.different).toBeTrue();
    expect(plain(priceNote('i1', 'm3', 30, [{ ...known, sameDay: true }])!.text)).toContain('Le même jour');
    expect(priceNote('i1', 'm3', 30, [known])!.text).toMatch(/−25\s%/);
  });

  it('is silent for the same price, another unit, another article', () => {
    expect(priceNote('i1', 'm3', 40, [known])).toBeNull();
    expect(priceNote('i1', 'sac', 44, [known])).toBeNull();
    expect(priceNote('i2', 'm3', 44, [known])).toBeNull();
  });

  it('says the unit of the article when another one is written (T297)', () => {
    expect(unitNote('ml', 'barre')).toBe('Cet article se compte en ml : écrivez la quantité en ml.');
    for (const same of ['ML', ' ml ', '']) expect(unitNote('ml', same)).toBe('');
    expect(unitNote('m3', 'M³')).toBe('');
    expect(unitNote(undefined, 'sac')).toBe('');
  });

  it('is proposed, not a warning, while no price is typed', () => {
    expect(priceNote('i1', 'm3', null, [known])!.different).toBeFalse();
  });

  it('no total while a price is missing', () => {
    expect(totalOf([{ qty: 2, price: 10.5 }, { qty: 1, price: 1 }])).toBe(22);
    expect(totalOf([{ qty: 2, price: 10.5 }, { qty: 1, price: null }])).toBeNull();
    expect(totalOf([])).toBeNull();
  });
});

describe('T37 A9: « Nouveau bon de commande »', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<BcFormComponent>;
  const el = <T extends HTMLElement>(css: string) => f.nativeElement.querySelector(css) as T;
  const pick = (id: string) => { el('#' + id).click(); f.detectChanges(); el(`#${id}-0`).click(); f.detectChanges(); };
  const write = (id: string, v: string) => { const i = el<HTMLInputElement>('#' + id); i.value = v; i.dispatchEvent(new Event('input', { bubbles: true })); f.detectChanges(); };
  const press = (text: string) => { (Array.from(f.nativeElement.querySelectorAll('button')) as HTMLButtonElement[]).find(b => b.textContent!.includes(text))!.click(); f.detectChanges(); };

  /** Called inside fakeAsync: the wait before asking the prices then uses the simulated clock. */
  const open = () => {
    TestBed.configureTestingModule({ imports: [BcFormComponent, NoopAnimationsModule],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: '**', children: [] }]), MessageService] });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(BcFormComponent);
    f.detectChanges();
    http.expectOne('/api/projects/options').flush([{ id: 'p1', name: 'PRJ-A' }]);
    http.expectOne(r => r.url === '/api/parties').flush([{ id: 's1', name: 'Fournisseur A', type: 'SUPPLIER', active: true }]);
    http.expectOne(r => r.url === '/api/stock/items').flush([{ id: 'i1', name: 'Sable', uom: 'm3', active: true }]);
    f.detectChanges();
  };

  it('sends the supplier, the unit of the article and the price; the last price is one tap away', fakeAsync(() => {
    open();
    pick('o-site'); pick('o-supplier'); pick('o-item-0');
    tick(200);
    const ask = http.expectOne(r => r.url === '/api/purchase-orders/known-prices');
    expect(ask.request.params.get('supplierId')).toBe('s1');
    ask.flush([known]);
    f.detectChanges();
    write('o-qty-0', '3');
    press('Reprendre ce prix');
    expect(plain(el('.total').textContent)).toContain('120,000');
    write('o-price-0', '44');
    expect(plain(f.nativeElement.textContent)).toContain('+10 %');
    press('Enregistrer le brouillon');
    const post = http.expectOne('/api/purchase-orders');
    expect(post.request.body.supplierPartyId).toBe('s1');
    expect(post.request.body.lines).toEqual([{ itemId: 'i1', qtyOrdered: 3, uom: 'm3', unitPrice: 44 }]);
    post.flush({ id: 'o1', status: 'DRAFT', lines: [] });
    expect(f.componentInstance.dirty()).toBeFalse();
    flush();
  }));

  it('says what is missing and sends nothing', fakeAsync(() => {
    open();
    press('Enregistrer le brouillon');
    expect(f.nativeElement.textContent).toContain('Choisissez le chantier.');
    expect(f.nativeElement.textContent).toContain('Ajoutez au moins un article.');
    http.expectNone('/api/purchase-orders');
    flush();
  }));
});

describe('« Créer cet article » inside an order (T341)', () => {
  it('gives the new article and its unit to the line that asked, and keeps the rest', () => {
    TestBed.configureTestingModule({ imports: [BcFormComponent, NoopAnimationsModule], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: AuthService, useValue: { can: (p: string) => p === PERM.ITEM_WRITE, me: () => null } }] });
    const http = TestBed.inject(HttpTestingController), f = TestBed.createComponent(BcFormComponent);
    f.detectChanges();
    http.expectOne(r => r.url === '/api/stock/items').flush([{ id: 'i1', name: 'Sable', uom: 'm3', active: true }]);
    f.detectChanges();
    f.componentInstance['lines'].set([{ itemId: 'i1', qty: 3, uom: 'm3', price: 40 }, { itemId: null, qty: 2, uom: '', price: 9 }]);
    f.detectChanges();
    const field = f.nativeElement.querySelector('#o-item-1') as HTMLInputElement;
    field.click(); field.value = 'Collier'; field.dispatchEvent(new Event('input', { bubbles: true })); f.detectChanges();
    const add = Array.from(f.nativeElement.querySelectorAll('[role=option][id^=o-item-1-]') as NodeListOf<HTMLElement>).find(b => b.textContent!.includes('Créer cet article'))!;
    add.click(); f.detectChanges();
    expect(f.nativeElement.querySelector('app-item-form')).withContext('the form opens beside').not.toBeNull();
    f.debugElement.query(By.directive(ItemCreateComponent)).componentInstance['take']('i9');
    http.expectOne(r => r.url === '/api/stock/items').flush([{ id: 'i1', name: 'Sable', uom: 'm3', active: true }, { id: 'i9', name: 'Collier DN 110', uom: 'u', active: true }]);
    f.detectChanges();
    expect(f.componentInstance['lines']()).toEqual([{ itemId: 'i1', qty: 3, uom: 'm3', price: 40 }, { itemId: 'i9', qty: 2, uom: 'u', price: 9 }] as never);
    expect(f.nativeElement.querySelector('app-item-form')).toBeNull();
  });
});

describe('« Modifier » a draft order', () => {
  it('opens filled in, sends the whole draft with the state that was read, and drops a removed line', () => {
    TestBed.configureTestingModule({ imports: [BcFormComponent, NoopAnimationsModule], providers: [provideHttpClient(), provideHttpClientTesting(),
      provideRouter([{ path: '**', children: [] }]), MessageService, { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: 'o1' }) } } }] });
    const http = TestBed.inject(HttpTestingController);
    const f = TestBed.createComponent(BcFormComponent);
    f.detectChanges();
    const button = (text: string) => (Array.from(f.nativeElement.querySelectorAll('button')) as HTMLButtonElement[]).filter(b => b.textContent!.includes(text));
    expect(button('Enregistrer le brouillon')[0].disabled).withContext('nothing can be saved over a draft that is not read yet').toBeTrue();
    http.expectOne(r => r.url === '/api/stock/items').flush([{ id: 'i1', name: 'Sable', uom: 'm3', active: true }]);
    http.expectOne('/api/purchase-orders/o1').flush({ id: 'o1', projectId: 'p1', projectName: 'PRJ-A', supplierPartyId: 's1', supplierName: 'Fournisseur A', status: 'DRAFT',
      reference: 'DEV-1', orderedAt: '2026-12-20', updatedAt: '2026-12-20T08:00:00.123456Z', lines: [
        { id: 'l1', itemId: 'i1', itemName: 'Sable', qtyOrdered: 3, uom: 'm3', unitPrice: 40 }, { id: 'l2', itemId: 'i1', itemName: 'Sable', qtyOrdered: 1, uom: 'sac', unitPrice: null }] });
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('Modifier le brouillon');
    expect(f.nativeElement.querySelector('#o-site')).withContext('the chantier of an order does not change').toBeNull();
    expect(f.componentInstance.dirty()).toBeFalse();
    button('Retirer')[1].click();
    f.detectChanges();
    expect(f.componentInstance.dirty()).withContext('a removed line is a change to keep').toBeTrue();
    const qty = f.nativeElement.querySelector('#o-qty-0') as HTMLInputElement;
    qty.value = '5'; qty.dispatchEvent(new Event('input', { bubbles: true })); f.detectChanges();
    button('Enregistrer le brouillon')[0].click();
    const put = http.expectOne('/api/purchase-orders/o1/draft');
    expect(put.request.body).toEqual({ supplierPartyId: 's1', reference: 'DEV-1', orderedAt: '2026-12-20', expectedAt: null, notes: null, updatedAt: '2026-12-20T08:00:00.123456Z',
      lines: [{ id: 'l1', itemId: 'i1', qtyOrdered: 5, uom: 'm3', unitPrice: 40 }] });
    put.flush({ id: 'o1', status: 'DRAFT', lines: [] });
    expect(f.componentInstance.dirty()).toBeFalse();
  });
});
