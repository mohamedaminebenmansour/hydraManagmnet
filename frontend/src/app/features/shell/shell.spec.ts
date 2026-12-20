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

  it('shows the place, its tabs, and the rare pages under « Plus »', async () => {
    await open(['PROJECT_READ', 'CASH_READ', 'CASH_SUBMIT'], '/tresorerie/a-payer');
    expect(all('app-side-nav .place span')).toEqual(['Accueil', 'Chantiers', 'Argent']);
    expect(all('app-side-nav .on')).toEqual(['Argent']);
    expect(all('hydra-tabs .line a')).toEqual(['À payer', 'Où va l\'argent', 'État des comptes', 'Caisses']);
    expect(all('hydra-tabs .list a')).toContain('Bons pour paiement');
    expect(all('hydra-tabs .list a')).toContain('Vue d\'ensemble');   // the old hub, kept for one version
    expect(all('hydra-tabs .on')).toEqual(['À payer']);
  });

  it('a fiche keeps its place lit, without the tabs', async () => {
    await open(['CASH_READ'], '/tresorerie/operations/12');
    expect(all('app-side-nav .on')).toEqual(['Argent']);
    expect(one('hydra-tabs')).toBeNull();
  });

  it('the journal is under the name of who sets nothing', async () => {
    await open(['AUDIT_VIEW'], '/');
    expect(all('app-side-nav .place span')).toEqual(['Accueil']);
    expect(all('app-account-menu a')).toEqual(['Mon compte', 'Journal']);
  });

  it('another page starts at its top, a filter keeps the position', async () => {
    await open(['CASH_READ'], '/tresorerie');
    const scroll = spyOn(window, 'scrollTo');
    await harness.navigateByUrl('/tresorerie?q=x');
    expect(scroll).not.toHaveBeenCalled();
    await harness.navigateByUrl('/tresorerie/caisses');
    expect(scroll).toHaveBeenCalledTimes(1);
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
