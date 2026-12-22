import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { MessageService } from 'primeng/api';
import { BlockedItem, BlockerGroup } from '@app/core/services/blockers.service';
import { BlockedItemsComponent } from './blocked-items.component';
import { blockedLink, days, reminder } from './blockers-words';
import { BlockersComponent } from './blockers.component';

const today = new Date(2026, 11, 22, 9);
const group = (over: Partial<BlockerGroup> = {}): BlockerGroup =>
  ({ key: 'u-1', kind: 'PERSON', name: 'MO-B', note: 'Chef de projet', count: 1, late: 0, oldest: null, amount: null, ...over });
const item = (over: Partial<BlockedItem> = {}): BlockedItem => ({
  who: 'MO-B', stepInstanceId: 's-1', instanceId: 'i-1', projectId: 'p-1', projectName: 'PRJ-A', subjectType: 'CASH_MOVEMENT', subjectId: 'm-1',
  subjectLabel: 'Travaux', subjectAmount: 4200, stepName: 'Contrôle', startedAt: '2026-12-14T08:00:00', late: true, why: null, ...over,
});

describe('« Qui bloque quoi » (T60)', () => {
  it('counts whole days, and says nothing when the date is unknown', () => {
    expect([days('2026-12-22T08:00:00', today), days('2026-12-21T23:00:00', today), days('2026-12-13T08:00:00', today), days(null, today)])
      .toEqual(['aujourd\'hui', '1 jour', '9 jours', '—']);
  });

  it('opens the page of the item; an approval that nobody can give opens the team of the chantier', () => {
    expect(blockedLink(item(), false).link).toEqual(['/processus/etapes', 's-1', 'validation']);
    expect(blockedLink(item(), true)).toEqual({ link: ['/projects', 'p-1'], params: { onglet: 'equipe' } });
    expect(blockedLink(item({ subjectType: 'BOX_LEFT', instanceId: null, subjectId: 'box-1' }), true).link).toEqual(['/tresorerie/caisses', 'box-1']);
  });

  it('writes a message with the first items, and how many more', () => {
    const one = reminder(group(), [item()], today).replace(/\s/g, ' ');
    expect(one).toContain('Bonjour MO-B, Un élément vous attend dans HYDRA : - Paiement : Travaux (PRJ-A), 4 200,000 TND, depuis 8 jours');
    const many = reminder(group({ kind: 'SHARED', name: 'MO-B ou MO-C', count: 12 }), Array.from({ length: 12 }, () => item()), today).split('\n');
    expect(many[0]).toBe('Bonjour à tous,');
    expect(many[1]).toBe('12 éléments vous attendent dans HYDRA :');
    expect(many[10]).toBe('- et 4 autres');
  });

  async function open(url: string) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), MessageService,
        provideRouter([{ path: 'qui-bloque', component: BlockersComponent }, { path: 'qui-bloque/:who', component: BlockedItemsComponent }])],
    });
    const harness = await RouterTestingHarness.create(url);
    return { harness, http: TestBed.inject(HttpTestingController), text: () => (harness.routeNativeElement?.textContent ?? '').replace(/\s+/g, ' ') };
  }

  it('lists the people, and a click keeps the filters', async () => {
    const { harness, http, text } = await open('/qui-bloque?state=LATE');
    http.expectOne(r => r.url === '/api/blockers' && r.params.get('state') === 'LATE').flush({
      items: [group({ key: 'NOBODY', kind: 'NOBODY', name: 'Personne ne peut agir' }), group({ late: 1 })],
      total: 2, page: 0, size: 50, waiting: 2, late: 1, nobody: 1, amount: 4200 });
    harness.detectChanges();
    expect(text()).toContain('2 éléments en attente · 1 en retard · 1 que personne ne peut traiter');
    expect(text()).toContain('Bloqué');
    harness.routeNativeElement!.querySelectorAll<HTMLElement>('tbody tr')[1].click();
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/qui-bloque/u-1?state=LATE');
  });

  it('offers the message for a colleague, never for « Personne »', async () => {
    const { harness, http, text } = await open('/qui-bloque/NOBODY');
    http.expectOne(r => r.url === '/api/blockers/items' && r.params.get('who') === 'NOBODY').flush({
      group: group({ key: 'NOBODY', kind: 'NOBODY', name: 'Personne ne peut agir' }), items: [item({ why: 'Seul le demandeur a ce rôle' })], total: 1, page: 0, size: 50 });
    harness.detectChanges();
    expect(text()).toContain('Seul le demandeur a ce rôle');
    expect(text()).not.toContain('Copier le message');
    await harness.navigateByUrl('/qui-bloque/u-1');
    http.expectOne(r => r.params.get('who') === 'u-1').flush({ group: group(), items: [item()], total: 1, page: 0, size: 50 });
    harness.detectChanges();
    expect(text()).toContain('Copier le message');
  });
});
