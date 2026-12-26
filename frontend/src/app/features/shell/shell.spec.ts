import { Component, provideZoneChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { MODULE_MANIFESTS } from '@app/core/modules/menu';
import { MODULES } from '../../app.modules';
import { ShellComponent } from './shell.component';

@Component({ template: '<p>page</p>' })
class PageStub {}

/** T18: what each person sees around the page. The places themselves are tested in places.spec.ts. */
describe('ShellComponent', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  const all = (s: string) => Array.from(document.querySelectorAll<HTMLElement>('app-shell ' + s)).map(e => e.textContent!.replace(/\s+/g, ' ').trim());
  const one = <T extends HTMLElement = HTMLElement>(s: string) => document.querySelector<T>('app-shell ' + s)!;
  const tick = async () => { await new Promise(r => setTimeout(r)); harness.detectChanges(); };

  async function open(perms: string[], url: string): Promise<void> {
    const me = signal({ fullName: 'Personne Test', email: 'p@test.local', isOwner: false, permissions: perms });
    TestBed.configureTestingModule({
      providers: [
        provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), MessageService,
        provideRouter([{ path: '', component: ShellComponent, children: [{ path: '**', component: PageStub }] }]),
        { provide: AuthService, useValue: { me, can: (p: string) => !p || perms.includes(p), logout: () => undefined } },
        { provide: MODULE_MANIFESTS, useValue: MODULES },
      ],
    });
    harness = await RouterTestingHarness.create(url);
    http = TestBed.inject(HttpTestingController);
    await tick();
  }

  it('asks the number of actions also for a person without chantiers', async () => {
    await open(['CASH_READ'], '/');
    const r = http.match(q => q.url.includes('my-actions') || q.url.includes('actions'));
    expect(r.length).toBe(1);
  });

  it('shows the place, its three groups, and the pages of the open group (T58)', async () => {
    await open(['PROJECT_READ', 'CASH_READ', 'CASH_SUBMIT'], '/tresorerie/a-payer');
    expect(all('app-side-nav .place span')).toEqual(['Accueil', 'Chantiers', 'Argent']);
    expect(all('app-side-nav .on')).toEqual(['Argent']);
    expect(all('hydra-tabs .line a')).toEqual(['À payer', 'Caisses', 'Bons pour paiement', 'Relevés de caisse', 'Avances ouvertes', 'Vue d\'ensemble']);
    expect(all('hydra-tabs .on')).toEqual(['À payer']);
    expect(all('hydra-tab-groups a')).toEqual(['Chaque jour', 'Contrôler', 'Décider']);
    expect(all('hydra-tab-groups .on')).toEqual(['Chaque jour']);
    expect(one('hydra-tabs details')).toBeNull();                     // nothing hidden under « Plus »
    one<HTMLAnchorElement>('hydra-tab-groups a:last-child').click();
    await harness.fixture.whenStable();
    await tick();
    expect(all('hydra-tab-groups .on')).toEqual(['Décider']);
    expect(all('hydra-tabs .on')).toEqual(['Où va l\'argent']);
  });

  it('a place without groups keeps its one line of tabs', async () => {
    await open(['PROJECT_READ'], '/');
    expect(one('hydra-tab-groups')).toBeNull();
    expect(all('hydra-tabs .line a').length).toBeGreaterThan(1);
  });

  it('a fiche keeps its place lit, without the tabs', async () => {
    await open(['CASH_READ'], '/tresorerie/operations/12');
    expect(all('app-side-nav .on')).toEqual(['Argent']);
    expect(one('hydra-tabs')).toBeNull();
  });

  it('the journal is under the name of who sets nothing', async () => {
    await open(['AUDIT_VIEW'], '/');
    expect(all('app-side-nav .place span')).toEqual(['Accueil']);
    expect(all('app-account-menu a')).toEqual(['Mon compte', 'Journal', 'À regarder', 'Ma fiche']);
  });

  it('another page starts at its top, a filter keeps the position', async () => {
    await open(['CASH_READ'], '/tresorerie');
    const scroll = spyOn(window, 'scrollTo');
    await harness.navigateByUrl('/tresorerie?q=x');
    expect(scroll).not.toHaveBeenCalled();
    await harness.navigateByUrl('/tresorerie/caisses');
    expect(scroll).toHaveBeenCalledTimes(1);
  });

  it('the number is asked again on another page, not for a filter: work done leaves the header (T67)', async () => {
    await open(['CASH_READ'], '/');
    const answer = async (todo: number) => { http.expectOne('/api/my-actions/count').flush({ todo }); await tick(); };
    await answer(3);
    expect(all('header a.todo')).toEqual(['3 à faire']);
    expect(all('app-side-nav .place b')).toEqual(['3']);
    await harness.navigateByUrl('/?x=1');
    http.expectNone('/api/my-actions/count');
    await harness.navigateByUrl('/mes-actions');
    await answer(2);
    expect(all('header a.todo')).toEqual(['2 à faire']);
    await harness.navigateByUrl('/tresorerie');
    await answer(0);
    expect(all('header a.todo')).toEqual(['Mes actions']);   // not « Rien à faire »: the home page also has other kinds of work
    expect(all('app-side-nav .place b')).toEqual([]);
  });

  describe('the menu narrowed on a computer (T67)', () => {
    const KEY = 'hydra.menu.narrow';
    const forget = () => localStorage.removeItem(KEY);
    beforeEach(forget);
    afterEach(forget);
    const state = () => [one('aside').classList.contains('narrow'), one('.fold').textContent!.trim(), one('.fold').getAttribute('aria-expanded')];

    it('is open at first; the button narrows it, keeps every word and the number, and this computer remembers it', async () => {
      await open(['PROJECT_READ', 'ORG_SETTINGS'], '/');
      http.expectOne('/api/my-actions/count').flush({ todo: 4 });
      await tick();
      expect(state()).toEqual([false, 'Réduire', 'true']);
      expect(one(`#${one('.fold').getAttribute('aria-controls')}`)).toBe(one('aside'));
      one('.fold').click();
      await tick();
      expect(state()).toEqual([true, 'Ouvrir', 'false']);
      expect(all('app-side-nav .place span')).toEqual(['Accueil', 'Chantiers', 'Réglages']);
      expect(all('app-side-nav .place b')).toEqual(['4']);
      expect(localStorage.getItem(KEY)).toBe('1');
      one('.fold').click();
      await tick();
      expect(state()).toEqual([false, 'Réduire', 'true']);
      expect(localStorage.getItem(KEY)).toBe('0');
    });

    it('starts narrow when it was left narrow; the mouse over it opens nothing', async () => {
      localStorage.setItem(KEY, '1');
      await open(['PROJECT_READ'], '/');
      one('aside').dispatchEvent(new MouseEvent('mouseenter'));
      one('aside').dispatchEvent(new MouseEvent('mouseover', { bubbles: true }));
      await tick();
      expect(state()).toEqual([true, 'Ouvrir', 'false']);
    });

    it('works when the browser refuses to remember', async () => {
      spyOn(Storage.prototype, 'getItem').and.throwError('refused');
      spyOn(Storage.prototype, 'setItem').and.throwError('refused');
      await open(['PROJECT_READ'], '/');
      one('.fold').click();
      await tick();
      expect(state()).toEqual([true, 'Ouvrir', 'false']);
    });
  });

  it('phone bar: four places at most, then « Menu »', async () => {
    await open(['PROJECT_READ', 'CASH_READ', 'STOCK_VIEW', 'PURCHASE_READ'], '/');
    expect(all('app-bottom-bar nav > *')).toEqual(['Accueil', 'Chantiers', 'Stock', 'Argent', 'Menu']);
    one('app-bottom-bar button').click();
    await tick();
    expect(one('aside').classList).toContain('open');
    await TestBed.inject(Router).navigateByUrl('/stock');
    await tick();
    expect(one('aside').classList).not.toContain('open');
  });

  it('« Ctrl K » finds a page by its old name and opens it with the keyboard', async () => {
    await open(['PROJECT_READ', 'CASH_READ'], '/');
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', ctrlKey: true, bubbles: true }));
    await tick();
    http.expectOne(r => r.url.includes('/api/projects')).flush([{ id: '7', name: 'PRJ-B', kind: 'CHANTIER' }]);
    const field = one<HTMLInputElement>('app-page-finder input');
    const type = async (t: string) => { field.value = t; field.dispatchEvent(new Event('input')); await tick(); };
    await type('prj');
    expect(all('app-page-finder [role=option]')).toEqual(['PRJ-BChantier']);
    await type('tresorerie');
    expect(all('app-page-finder .on')[0]).toContain('(Trésorerie)');
    field.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    await tick();
    expect(TestBed.inject(Router).url).toBe('/tresorerie');
    expect(one<HTMLDialogElement>('app-page-finder dialog').open).toBeFalse();
  });
});
