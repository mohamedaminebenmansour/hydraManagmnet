import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { MessageService } from 'primeng/api';
import { DossierKind, dossierKind, dossierLink } from '@app/shared/chain/dossier-link.component';
import { DossierPage, DossierStep, MonthToSee, afterText, hourText, waitText } from './dossier.api';
import { DossierComponent } from './dossier.component';
import { MonthToSeeComponent } from './month-to-see.component';

const step = (s: Partial<DossierStep>): DossierStep => ({ kind: 'INVOICE', id: 'f1', title: 'Facture', ref: 'FA-1', party: 'FRN-A', date: '2026-12-01', amount: 100, state: 'DONE', acts: [], papers: [], sounds: [], waited: null, after: null, ...s });

/** T159 (docs/modules/cash/dossier.md). */
describe('« Le dossier » (T159)', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService,
      provideRouter([{ path: 'dossier/:kind/:id', component: DossierComponent }, { path: 'a-regarder', component: MonthToSeeComponent }])] });
    http = TestBed.inject(HttpTestingController);
  });

  it('says how long a step took, or since when it waits', () => {
    expect(waitText(step({ waited: 3 }))).toBe('Fait en 3 jours');
    expect(waitText(step({ state: 'WAIT', waited: 1 }))).toBe('Attend depuis 1 jour');
    expect(waitText(step({ state: 'REFUSED' }))).toBe('Refusé ou annulé');
    expect(afterText(step({ after: 2 }))).toBe("2 jours après l'étape d'avant");
    expect(hourText('2026-12-01T08:05:11')).toBe('01/12/2026 à 08:05');
    for (const k of ['PAYMENT', 'INVOICE', 'ORDER', 'DELIVERY', 'CONTRACT', 'ATTACHMENT', 'ENTRY', 'NEED', 'MESSAGE', 'LETTER'] as DossierKind[]) expect(dossierKind(dossierLink(k, 'x').split('/')[2])).toBe(k);
  });

  it('shows the photo of the paper itself, and says when there is none', async () => {
    const h = await RouterTestingHarness.create('/dossier/paiement/m1');
    http.expectOne('/api/dossiers/PAYMENT/m1').flush({ kind: 'PAYMENT', id: 'm1', title: 'Paiement 7', project: 'PRJ-A', party: 'FRN-A', amount: 100, hidden: true,
      steps: [step({ papers: [{ id: 'd1', name: 'facture.jpg', type: 'image/jpeg' }], acts: [{ what: 'Saisie', who: 'Personne A', at: '2026-12-01T08:05:00', note: null }] }), step({ kind: 'PAYMENT', id: 'm1', title: 'Paiement' })] } satisfies DossierPage);
    h.detectChanges();
    const el = h.routeNativeElement!;
    expect(el.querySelector('img')!.getAttribute('src')).toBe('/api/dossiers/PAYMENT/m1/files/d1');
    expect(el.textContent).toContain('Pas de papier');
    expect(el.textContent).toContain('Votre rôle ne voit pas toutes les étapes');
    expect(el.textContent).toContain('Personne A');
  });

  it('plays the voice that started it, and never says « Pas de papier » beside a sound (DO10)', async () => {
    const h = await RouterTestingHarness.create('/dossier/message/v1');
    http.expectOne('/api/dossiers/MESSAGE/v1').flush({ kind: 'MESSAGE', id: 'v1', title: 'Message du chantier', project: 'PRJ-A', party: 'ST-1', amount: null, hidden: false,
      steps: [step({ kind: 'MESSAGE', id: 'v1', title: 'Message du chantier', ref: null, party: 'ST-1', amount: null, sounds: ['p1'] })] } satisfies DossierPage);
    h.detectChanges();
    const el = h.routeNativeElement!;
    expect(el.querySelector('audio')!.getAttribute('src')).toBe('/api/voices/v1/parts/p1');
    expect(el.textContent).not.toContain('Pas de papier');
  });

  it('the month: four questions, ten lines first, each line opens its dossier', async () => {
    const h = await RouterTestingHarness.create('/a-regarder?mois=2026-11');
    const line = { group: 'ALONE' as const, at: '2026-11-02T09:00:00', title: 'Paiement 7', detail: 'Saisi et validé par la même personne', who: 'Personne A', project: null, amount: 10, kind: 'PAYMENT' as const, id: 'm1' };
    http.expectOne('/api/dossiers/month?month=2026-11').flush({ month: '2026-11', payments: 12, paid: 120, lines: Array.from({ length: 12 }, () => line) } satisfies MonthToSee);
    h.detectChanges();
    const el = h.routeNativeElement!;
    expect(el.querySelectorAll('section').length).toBe(4);
    expect(el.querySelectorAll('li').length).toBe(10);
    expect(el.textContent).toContain('Voir les 12 lignes');
    expect(el.querySelector('li a')!.getAttribute('href')).toBe('/dossier/paiement/m1');
    expect(el.textContent).toContain('Chaque paiement a son papier.');
  });
});
