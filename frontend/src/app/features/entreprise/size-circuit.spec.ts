import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { stopLink } from './circuit-try.component';
import { SizePage } from './size-circuit.api';
import { SizeCircuitComponent, levelsProblem, levelsText, orderEffect } from './size-circuit.component';

const URL = '/api/size-circuit';
const CHEF = { role: 'CHEF_PROJET', upTo: 10000 }, GERANT = { role: 'OWNER', upTo: null }, SITE = { role: 'CHEF_CHANTIER', upTo: 1000 };
const page = (over: Partial<SizePage> = {}): SizePage => ({
  size: null, way: null, freeUpTo: null, levels: [], requests: [], own: [],
  models: [{ code: 'PETITE', label: 'Petite', help: '', freeUpTo: 1000, levels: [GERANT], requests: [SITE, GERANT] }, { code: 'MOYENNE', label: 'Moyenne', help: '', freeUpTo: 1000, levels: [CHEF, GERANT], requests: [SITE, CHEF, GERANT] }],
  roles: [{ code: 'OWNER', label: 'Gérant' }, { code: 'CHEF_PROJET', label: 'Chef de projet' }, { code: 'DIRECTION', label: 'Direction' }, { code: 'CHEF_CHANTIER', label: 'Chef de chantier' }], ...over,
});

describe('« Qui décide d\'une commande » (T163)', () => {
  let f: ComponentFixture<SizeCircuitComponent>;
  let http: HttpTestingController;
  const root = () => f.nativeElement as HTMLElement;
  const text = () => root().textContent!.replace(/[\s\u00a0\u202f]+/g, ' ');
  const pick = (i: number) => { root().querySelectorAll<HTMLInputElement>('.card input')[i].dispatchEvent(new Event('change')); f.detectChanges(); };
  const press = (label: string) => { Array.from(root().querySelectorAll('button')).find(b => b.textContent!.includes(label))!.click(); f.detectChanges(); };
  const effect = () => { http.match(`${URL}/effect`).forEach(r => { if (!r.cancelled) r.flush({ orders: 8, direct: 3, owner: 2, empty: [{ roleLabel: 'Chef de projet', sites: 1 }] }); }); f.detectChanges(); };

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [SizeCircuitComponent], providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    f = TestBed.createComponent(SizeCircuitComponent);
    http = TestBed.inject(HttpTestingController);
    http.expectOne(URL).flush(page());
    f.detectChanges();
  });

  it('nothing chosen: says what is in place; one press shows the effect, one press saves', () => {
    expect(text()).toContain('Le circuit de HYDRA');
    pick(1);
    effect();
    expect(text()).toContain('Sans visa jusqu\'à 1 000 TND. Ensuite : Chef de projet jusqu\'à 10 000 TND, puis Gérant.');
    expect(text()).toContain('Sur 8 commandes des 30 derniers jours, 3 sans visa et 2 jusqu\'au gérant.');
    expect(text()).toContain('Chef de projet : personne sur 1 chantier.');
    press('Enregistrer');
    const put = http.expectOne(r => r.method === 'PUT');
    expect(put.request.body).toEqual({ size: 'MOYENNE', way: 'HYBRID', freeUpTo: 1000, levels: [CHEF, GERANT], requests: [SITE, CHEF, GERANT] });
    put.flush(page({ size: 'MOYENNE', way: 'HYBRID', freeUpTo: 1000, levels: [CHEF, GERANT], requests: [SITE, CHEF, GERANT] }));
    effect();
    expect(text()).toContain('MoyenneEn place');
  });

  it('« Personnaliser » adds a level before the last one, and a wrong limit cannot be saved', () => {
    pick(1);
    press('Personnaliser');
    press('Ajouter un niveau');
    expect(root().querySelectorAll('[aria-label="Les niveaux, dans l\'ordre"] select').length).toBe(3);
    expect(text()).toContain('Chef de projet jusqu\'à 10 000 TND, puis Direction jusqu\'à 20 000 TND, puis Gérant');
    press('Enlever');
    expect(root().querySelectorAll('[aria-label="Les niveaux, dans l\'ordre"] select').length).toBe(2);
    expect(levelsProblem(1000, [{ role: 'CHEF_PROJET', upTo: 900 }, GERANT])).toContain('plus grande');
    expect(levelsProblem(0, [CHEF, { role: 'CHEF_PROJET', upTo: null }])).toContain('deux fois');
    expect(levelsProblem(null, [GERANT])).toContain('sans visa');
    expect(levelsProblem(1000, [CHEF, GERANT])).toBe('');
  });

  it('the requests of the chantier have their own levels (T164)', () => {
    pick(1);
    expect(text()).toContain('« J\'ai besoin de… ») : Chef de chantier jusqu\'à 1 000 TND, puis Chef de projet jusqu\'à 10 000 TND, puis Gérant.');
    press('Personnaliser');
    Array.from(root().querySelectorAll<HTMLButtonElement>('[aria-label="Les niveaux d\'une demande du chantier"] button')).find(b => b.textContent!.includes('Enlever'))!.click();
    f.detectChanges();
    press('Enregistrer');
    expect(http.expectOne(r => r.method === 'PUT').request.body.requests).toEqual([CHEF, GERANT]);
  });

  it('« Essayer » plays the invented request with real names', () => {
    pick(1);
    http.expectOne(r => r.url.startsWith('/api/projects')).flush([{ id: 'p1', name: 'CH-1' }]);
    f.detectChanges();
    http.expectOne(r => r.url === `${URL}/people`).flush([]);
    const ask = http.match(`${URL}/try`).pop()!;
    expect(ask.request.body.amount).toBe(36000);
    ask.flush({ direct: false, stops: [
      { role: 'CHEF_PROJET', label: 'Chef de projet', upTo: 10000, people: ['P-1'], state: 'WAITS', why: null },
      { role: 'OWNER', label: 'Gérant', upTo: null, people: ['P-2'], state: 'DECIDES', why: 'Au-dessus de 10 000 TND.' }] });
    f.detectChanges();
    expect(text()).toContain('P-1 : Valide, puis la demande monte.');
    expect(text()).toContain('P-2 : Décide. Au-dessus de 10 000 TND.');
  });

  it('words of the levels, the effect and a passed level', () => {
    expect(levelsText([GERANT], () => 'Gérant')).toBe('Gérant');
    expect(orderEffect({ orders: 0, direct: 0, owner: 0, empty: [] })).toContain('rien à comparer');
    expect(stopLink({ role: 'X', label: 'Direction', upTo: null, people: ['P-1'], state: 'PASSED', why: 'Passé : c\'est la personne qui demande.' }))
      .toEqual({ title: 'Direction', tone: 'none', detail: 'Passé : c\'est la personne qui demande.' });
  });
});
