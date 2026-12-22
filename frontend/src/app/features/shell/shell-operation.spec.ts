import { Component, provideZoneChangeDetection } from '@angular/core';
import { DeferBlockBehavior, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { MODULE_MANIFESTS } from '@app/core/modules/menu';
import { OperationPanelService, inPanel } from '@app/core/services/operation-panel.service';
import { MODULES } from '../../app.modules';
import { OperationWentComponent } from '../cash/operation/operation-went.component';
import { ShellComponent } from './shell.component';

let made = 0;
@Component({ template: 'liste' })
class ListStub { constructor() { made++; } }
@Component({ template: 'formulaire' })
class FormStub {}

/** T71: the money form opens above the page, from the header and from any link to its address. */
describe('ShellComponent, « + Opération »', () => {
  async function open(url: string, perms = ['CASH_DRAFT', 'CASH_READ']) {
    made = 0;
    TestBed.configureTestingModule({
      deferBlockBehavior: DeferBlockBehavior.Manual,
      providers: [
        provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), MessageService,
        provideRouter([{ path: '', component: ShellComponent, children: [{ path: 'tresorerie/operations/new', component: FormStub, canActivate: [inPanel] },
          { path: 'saisie', component: ListStub, canDeactivate: [() => true] }, { path: '**', component: ListStub }] }]),
        { provide: AuthService, useValue: { me: () => ({ fullName: 'MO-A', isOwner: false, permissions: perms }), can: (p: string) => !p || perms.includes(p) } },
        { provide: MODULE_MANIFESTS, useValue: MODULES },
      ],
    });
    const harness = await RouterTestingHarness.create(url);
    harness.detectChanges();
    return { harness, panel: TestBed.inject(OperationPanelService), router: TestBed.inject(Router), text: () => document.querySelector('app-shell main')!.textContent! };
  }

  it('a link to the form keeps the page and gives its values to the panel', async () => {
    const { panel, router, text } = await open('/tresorerie/caisses?page=2');
    await router.navigateByUrl('/tresorerie/operations/new?type=IN&toPotId=p1');
    expect(router.url).toBe('/tresorerie/caisses?page=2');
    expect(text()).toContain('liste');
    expect(panel.asked()).toEqual({ type: 'IN', toPotId: 'p1' });
    await router.navigateByUrl('/tresorerie/avances');
    expect(panel.asked()).withContext('another page closes it').toBeNull();
  });

  it('opened directly (new tab, e-mail), the address is a page', async () => {
    const { panel, text } = await open('/tresorerie/operations/new?type=OUT');
    expect(text()).toContain('formulaire');
    expect(panel.asked()).toBeNull();
  });

  it('after money was written the page behind is made again, except a page with typing', async () => {
    for (const [url, times] of [['/tresorerie/caisses', 2], ['/saisie', 1]] as [string, number][]) {
      const { harness, panel, text } = await open(url);
      panel.saved.update(n => n + 1);
      harness.detectChanges();
      await new Promise(r => setTimeout(r));
      harness.detectChanges();
      expect(made).withContext(url).toBe(times);
      expect(text()).toContain('liste');
      TestBed.resetTestingModule();
    }
  });

  it('the button is for who may write an operation', async () => {
    const button = () => document.querySelector('app-shell header .operate a')?.getAttribute('href') ?? null;
    await open('/');
    expect(button()).toBe('/tresorerie/operations/new');
    TestBed.resetTestingModule();
    await open('/', ['CASH_READ']);
    expect(button()).toBeNull();
  });
});

describe('« Où c\'est allé » (T71)', () => {
  function went(perms: string[]) {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
      { provide: AuthService, useValue: { can: (p: string) => perms.includes(p) } }] });
    const f = TestBed.createComponent(OperationWentComponent);
    f.componentRef.setInput('result', { id: 'm1', state: 'SENT', warnings: ['RIB à vérifier'] });
    f.detectChanges();
    return { f, http: TestBed.inject(HttpTestingController), text: () => (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ') };
  }

  it('says the places, the next person, and the warnings', () => {
    const { f, http, text } = went(['CASH_READ']);
    http.expectOne('/api/chain/payments/m1').flush({ went: [{ code: 'FROM', name: 'BQ-1', nature: null, amount: -85, waiting: true, id: null }],
      steps: [{ code: 'VISA', state: 'WAIT', count: 1, ref: null, date: null, person: 'MO-A', role: null, amount: null, id: 's1' },
        { code: 'PAYMENT', state: 'WAIT', count: 1, ref: null, date: null, person: null, role: null, amount: 85, id: 'm1' }] });
    f.detectChanges();
    expect(text()).toContain('Sortira de « BQ-1 » : −85,000 TND');
    expect(text()).toContain('Attend MO-A');
    expect(text()).toContain('RIB à vérifier');
  });

  it('a chain that cannot be read never looks like a payment that failed', () => {
    const { f, http, text } = went([]);
    http.expectOne('/api/chain/payments/m1').flush('', { status: 500, statusText: 'x' });
    f.detectChanges();
    expect(text()).toContain('Paiement envoyé');
    expect(text()).not.toContain('Où c\'est allé');
    expect(text()).withContext('no link without the right').not.toContain('Voir l\'opération');
  });
});
