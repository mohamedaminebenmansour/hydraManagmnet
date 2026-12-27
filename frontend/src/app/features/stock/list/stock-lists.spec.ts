import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Type, provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { StockListComponent } from '../stock-list.component';
import { StockMovesComponent } from '../stock-moves.component';

/** T209: « En stock » and « Mouvements ». Invented data only. */
describe('Lists of the stock (T209)', () => {
  const open = <T>(type: Type<T>, params: Record<string, string>, address: string, page: object, writes = true) => {
    TestBed.configureTestingModule({
      imports: [type],
      providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService,
        { provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap(params)), snapshot: { queryParamMap: convertToParamMap(params) } } },
        { provide: AuthService, useValue: { can: () => writes, me: () => null } }],
    });
    const f = TestBed.createComponent(type);
    const http = TestBed.inject(HttpTestingController);
    const asked = http.expectOne(r => r.url === address);
    asked.flush(page);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const press = () => { el.querySelector<HTMLElement>('tbody tr')!.click(); f.detectChanges(); };
    return { f, http, el, asked, press, words: () => el.textContent!.replace(/\s+/g, ' ') };
  };
  const STOCK = { total: 1, page: 0, size: 50, articles: 1, places: 1,
    items: [{ itemId: 'i', item: 'Tube A', code: 'T1', unit: 'ML', locationId: 'l', location: 'Dépôt A', central: false, projectName: 'PRJ-A', quantity: 4, level: 'LOW' }] };
  const move = (more: object) => ({ total: 1, page: 0, size: 50, items: [{ id: 'm', day: '2026-12-01', kind: 'IN', item: 'Tube A', quantity: 4, unit: 'ML', fromPlace: null, toPlace: 'Dépôt A', projectId: 'p', projectName: 'PRJ-A',
    author: 'Personne A', note: null, papers: 0, delivery: false, cancelled: false, ...more }] });

  it('the filters of the address go to the server, and the line says its unit and its state', () => {
    const { asked, words } = open(StockListComponent, { level: 'LOW' }, '/api/stock/lists/stock', STOCK);
    expect(asked.request.params.get('level')).toBe('LOW');
    expect(words()).toContain('4 ML');
    expect(words()).toContain('Faible');
    expect(words()).toContain('Exporter Excel');
  });

  it('a line opens the acts, with its article and its store already chosen', () => {
    const { el, press } = open(StockListComponent, {}, '/api/stock/lists/stock', STOCK);
    press();
    const links = Array.from(el.querySelectorAll('hydra-panel a')).map(a => a.getAttribute('href'));
    expect(links).toContain('/stock/mouvements/new?type=IN&itemId=i&toLocationId=l');
    expect(links).toContain('/stock/sorties/new?depot=l&materiel=i');
    expect(links).toContain('/stock/mouvements/new?type=TRANSFER&itemId=i&fromLocationId=l');
  });

  it('who only reads the stock has no button that writes', () => {
    const { press, words } = open(StockListComponent, {}, '/api/stock/lists/stock', STOCK, false);
    press();
    expect(words()).not.toMatch(/Nouveau mouvement|Faire une entrée|Sortir du matériel|Déplacer/);
    expect(words()).toContain('Voir ses mouvements');
  });

  it('a mistake is taken back with a reason', () => {
    const { f, http, el, press } = open(StockMovesComponent, {}, '/api/stock/lists/moves', move({}));
    press();
    const button = (label: string) => Array.from(el.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!;
    button('Annuler ce mouvement').click();
    f.detectChanges();
    const why = el.querySelector<HTMLInputElement>('#move-why')!;
    why.value = 'Erreur de saisie';
    why.dispatchEvent(new Event('input'));
    f.detectChanges();
    button('Annuler ce mouvement').click();
    const sent = http.expectOne('/api/stock/moves/m/reverse');
    expect(sent.request.body).toEqual({ reason: 'Erreur de saisie' });
  });

  it('a move already taken back says it, and cannot be taken back again', () => {
    const { press, words } = open(StockMovesComponent, {}, '/api/stock/lists/moves', move({ cancelled: true }));
    press();
    expect(words()).toContain('Annulé');
    expect(words()).toContain('Ce mouvement est annulé');
    expect(words()).not.toContain('Annuler ce mouvement');
  });
});
