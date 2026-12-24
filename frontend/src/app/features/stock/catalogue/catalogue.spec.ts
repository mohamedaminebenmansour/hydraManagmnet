import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Type, provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { Family, ItemSheet, Trait, itemState } from './catalogue.api';
import { ItemComponent } from './item.component';
import { ItemFormComponent } from './item-form.component';
import { CatalogueSettingsComponent } from './settings.component';

const trait = (t: Partial<Trait>): Trait => ({ id: 't', label: 'T', kind: 'NUMBER', before: '', after: '', choices: [], required: false, identity: true, mainSize: false, inName: true, stopped: false, ...t });
const VALVE: Family = { id: 'f1', prefix: 'RVA', name: 'Robinet-vanne', unit: 'U', named: true, order: 1, stopped: false, version: 2, traits: [
  trait({ id: 'dn', label: 'DN', before: 'DN', required: true, mainSize: true }),
  trait({ id: 'body', label: 'Corps', kind: 'CHOICE', choices: [{ key: 'f4', label: 'court (F4)', stopped: false }, { key: 'f5', label: 'long (F5)', stopped: false }, { key: 'old', label: 'ancien', stopped: true }] }),
  trait({ id: 'gone', label: 'Retirée', stopped: true })] };
const FORM = { families: [VALVE], brandReasons: [{ id: 'r1', label: 'Exigée par le client', stopped: false }], sizes: ['100'] };
const SHEET: ItemSheet = { id: 'i1', code: 'RVA-100-01', name: 'Robinet-vanne DN 100', unit: 'U', active: true, familyId: 'f1', familyName: 'Robinet-vanne', toComplete: false, brand: null, brandReasonId: null,
  brandReason: null, used: true, version: 0, oldCodes: ['V-12'], supplierNames: [{ supplier: 'FRN-A', name: 'RV MEPLAT 100', unit: 'U', factor: '1' }],
  traits: [{ traitId: 'dn', label: 'DN', value: '100', shown: '100', identity: true, missing: false }] };

const text = () => document.body.textContent!.replace(/\s+/g, ' ');
const button = (words: string) => Array.from(document.querySelectorAll('button')).find(b => b.textContent!.includes(words));

function open<T>(type: Type<T>, id: string | null, ...perms: string[]) {
  const map = convertToParamMap(id ? { id } : {});
  TestBed.configureTestingModule({
    imports: [type, NoopAnimationsModule],
    providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: ActivatedRoute, useValue: { paramMap: of(map), snapshot: { paramMap: map, queryParamMap: convertToParamMap({}) } } },
      { provide: AuthService, useValue: { can: (p: string) => perms.includes(p), me: () => null } }],
  });
  const f = TestBed.createComponent(type), http = TestBed.inject(HttpTestingController);
  f.detectChanges();
  const settle = async (ms = 0) => { await new Promise(r => setTimeout(r, ms)); f.detectChanges(); };
  const write = (id: string, value: string, event = 'input') => {
    const box = document.querySelector<HTMLInputElement>('#' + id)!;
    box.value = value;
    box.dispatchEvent(new Event(event, { bubbles: true }));
    f.detectChanges();
  };
  return { f, http, settle, write };
}

describe('the article form (T136)', () => {
  async function valve() {
    const t = open(ItemFormComponent, null);
    t.http.expectOne('/api/items/form').flush(FORM);
    t.f.detectChanges();
    document.querySelector<HTMLInputElement>('#it-family')!.click();
    t.f.detectChanges();
    document.querySelector<HTMLElement>('#it-family-0')!.click();
    t.f.detectChanges();
    return t;
  }

  it('asks only what the settings of the family say, and shows the name of the server', async () => {
    const { http, settle, write } = await valve();
    expect(document.querySelector('#it-dn')).not.toBeNull();
    expect(document.querySelector('#it-gone')).toBeNull();
    expect(text()).not.toContain('ancien');
    write('it-dn', '100');
    write('it-body', 'f4', 'change');
    await settle(300);
    const ask = http.expectOne(r => r.url === '/api/items/preview');
    expect(ask.request.body).toEqual({ familyId: 'f1', traits: { dn: '100', body: 'f4' }, unit: 'U', brand: null, brandReasonId: null, version: null });
    ask.flush({ name: 'Robinet-vanne DN 100 court (F4)', missing: [], same: null, near: [] });
    await settle();
    expect(text()).toContain('Robinet-vanne DN 100 court (F4)');
    expect(text()).toContain('RVA-100-…');
    button('Créer l\'article')!.click();
    http.expectOne(r => r.method === 'POST' && r.url === '/api/items');
  });

  it('offers the article that exists already instead of making a second one', async () => {
    const { f, http, settle, write } = await valve();
    let taken = '';
    f.componentInstance.existing.subscribe(o => taken = o.id);
    write('it-dn', '100');
    await settle(300);
    http.expectOne(r => r.url === '/api/items/preview').flush({ name: 'Robinet-vanne DN 100', missing: [], same: { id: 'i1', code: 'RVA-100-01', name: 'Robinet-vanne DN 100' }, near: [] });
    await settle();
    expect(text()).toContain('Cet article existe déjà');
    expect(button('Créer l\'article')!.disabled).toBeTrue();
    button('L\'ouvrir')!.click();
    expect(taken).toBe('i1');
  });

  it('an imposed brand needs its reason', async () => {
    const { f, http, write } = await valve();
    document.querySelector<HTMLInputElement>('.tick input')!.click();
    f.detectChanges();
    write('it-brand', 'MARQUE-A');
    button('Créer l\'article')!.click();
    f.detectChanges();
    http.expectNone(r => r.method === 'POST' && r.url === '/api/items');
    expect(text()).toContain('Dites pourquoi');
  });
});

describe('the page of an article (T136)', () => {
  it('shows the names of the suppliers and the codes of before; who may only read changes nothing', async () => {
    const { f, http, settle } = open(ItemComponent, 'i1', PERM.STOCK_VIEW);
    await settle();
    http.expectOne('/api/items/i1').flush(SHEET);
    http.expectOne(r => r.url.includes('/aliases')).flush([]);
    f.detectChanges();
    for (const w of ['RVA-100-01', 'V-12', 'RV MEPLAT 100', 'FRN-A']) expect(text()).toContain(w);
    for (const b of ['Corriger', 'Changer le code', 'Retirer', 'Ajouter']) expect(button(b)).toBeUndefined();
  });

  it('says the state of an article without a family first', () => {
    expect(itemState({ active: true, familyId: null, toComplete: false })).toBe('NO_FAMILY');
    expect(itemState({ active: false, familyId: null, toComplete: true })).toBe('STOPPED');
  });
});

describe('« Familles et caractéristiques » (D259)', () => {
  const IMPACT = { items: 14, renamed: 14, examples: [{ before: 'Robinet-vanne DN 100', after: 'Vanne DN 100' }], nowToComplete: 0, clashCount: 0, clashes: [] };
  async function family() {
    const t = open(CatalogueSettingsComponent, null, PERM.ORG_SETTINGS);
    t.http.expectOne('/api/item-settings/families').flush([VALVE]);
    t.f.detectChanges();
    button('Robinet-vanne')!.click();
    await t.settle();
    t.write('fa-name', 'Vanne');
    button('Enregistrer')!.click();
    return t;
  }

  it('says what a change touches before it saves', async () => {
    const { http, settle } = await family();
    http.expectOne('/api/item-settings/families/f1/look').flush(IMPACT);
    await settle();
    expect(text()).toContain('14 articles de cette famille, dont 14 à renommer');
    expect(text()).toContain('Vanne DN 100');
    http.expectNone(r => r.method === 'PUT');
    button('Oui, enregistrer')!.click();
    const put = http.expectOne(r => r.method === 'PUT');
    expect([put.request.body.name, put.request.body.version, put.request.body.traits.length]).toEqual(['Vanne', 2, 3]);
  });

  it('cannot be saved when two articles would become one', async () => {
    const { http, settle } = await family();
    http.expectOne('/api/item-settings/families/f1/look').flush({ ...IMPACT, clashCount: 1, clashes: [{ first: 'RVA-100-01', second: 'RVA-100-02' }] });
    await settle();
    expect(text()).toContain('deux articles deviendraient le même');
    expect(button('Oui, enregistrer')!.disabled).toBeTrue();
  });
});
