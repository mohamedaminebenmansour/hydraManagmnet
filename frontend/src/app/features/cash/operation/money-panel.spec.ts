import { Component, provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, RouterOutlet, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { MessageService } from 'primeng/api';
import { chainSteps } from './money-chain.component';
import { MoneyPanelComponent } from './money-panel.component';
import { MoneyPanel, besideThePage } from './money-panel.service';

@Component({ template: 'liste' }) class ListPage { static opened = 0; constructor() { ListPage.opened++; } }
@Component({ template: 'formulaire' }) class FormPage {}

describe('The money form beside the page (T69)', () => {
  let router: Router;
  beforeEach(() => {
    ListPage.opened = 0;
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), MessageService, provideRouter([
      { path: 'liste', component: ListPage }, { path: 'nouveau', canActivate: [besideThePage], component: FormPage }])] });
    router = TestBed.inject(Router);
  });

  it('a link keeps the page and opens the panel with its values', async () => {
    await RouterTestingHarness.create('/liste?q=tuyaux');
    await router.navigateByUrl('/nouveau?type=TRANSFER&toPotId=p1&amount=12.5');
    expect(router.url).toBe('/liste?q=tuyaux');
    const s = TestBed.inject(MoneyPanel).start();
    expect([s?.kind, s?.toPotId, s?.amount]).toEqual(['TRANSFER', 'p1', 12.5]);
  });

  it('the address opened directly is still a whole page', async () => {
    await RouterTestingHarness.create('/nouveau?type=IN');
    expect(router.url).toBe('/nouveau?type=IN');
    expect(TestBed.inject(MoneyPanel).start()).toBeNull();
  });

  it('after saving: the answer and the path; « Terminé » reads the page behind again', async () => {
    await RouterTestingHarness.create('/liste?q=tuyaux');
    TestBed.inject(MoneyPanel).start.set({ kind: 'OUT' });
    let refreshed = 0;
    spyOn(TestBed.inject(MoneyPanel), 'refresh').and.callFake(() => { refreshed++; });
    const f = TestBed.createComponent(MoneyPanelComponent);
    f.detectChanges();
    (f.componentInstance as unknown as { done(r: object): void }).done({ id: 'm1', state: 'SENT', warnings: ['Même montant hier'] });
    f.detectChanges();
    await new Promise(r => setTimeout(r));
    TestBed.inject(HttpTestingController).expectOne('/api/cash/movements/m1/chain').flush([{ code: 'VISA', state: 'NOW', text: 'Attend : Contrôle', date: null, id: null }]);
    await new Promise(r => setTimeout(r));
    f.detectChanges();
    const text = (f.nativeElement as HTMLElement).textContent!;
    for (const t of ['Paiement envoyé', 'Même montant hier', "Où c'est allé", 'Attend : Contrôle']) expect(text).toContain(t);
    Array.from((f.nativeElement as HTMLElement).querySelectorAll('button')).find(b => b.textContent!.includes('Terminé'))!.click();
    await new Promise(r => setTimeout(r, 20));
    expect(TestBed.inject(MoneyPanel).start()).toBeNull();
    expect(refreshed).toBe(1);
    f.destroy();
  });

  it('refresh takes the page away and puts it back: it is opened again at the same address', async () => {
    @Component({ imports: [RouterOutlet], template: '@if (panel.page()) { <router-outlet /> }' }) class Frame { panel = TestBed.inject(MoneyPanel); }
    const f = TestBed.createComponent(Frame);
    await router.navigateByUrl('/liste?q=tuyaux');
    f.detectChanges();
    TestBed.inject(MoneyPanel).refresh();
    f.detectChanges();
    await new Promise(r => setTimeout(r, 5));
    f.detectChanges();
    expect([ListPage.opened, router.url]).toEqual([2, '/liste?q=tuyaux']);
  });

  it('a link that this person may not open is only a text', () => {
    const [order, bank] = chainSteps([{ code: 'ORDER', state: 'DONE', text: 'BC-1', date: null, id: null }, { code: 'BANK', state: 'NOW', text: 'BQ-1', date: null, id: 'b1' }]);
    expect([order.link, bank.link]).toEqual([null, '/tresorerie/caisses/b1']);
  });
});
