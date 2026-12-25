import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { SiteFormComponent } from './site-form.component';
import { SitePageComponent } from './site-page.component';
import { SitesComponent, problemLook } from './sites.component';

/** T73: the list of the chantiers and its form. Invented data only. */
describe('Chantiers (T73)', () => {
  const start = async (url: string, rights: string[]) => {
    TestBed.configureTestingModule({
      providers: [provideZoneChangeDetection(), provideRouter([{ path: 'projects', component: SitesComponent }, { path: 'projects/:id', component: SitePageComponent }]),
        provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: AuthService, useValue: { me: () => null, can: (p: string) => rights.includes(p) } }],
    });
    return { harness: await RouterTestingHarness.create(url), http: TestBed.inject(HttpTestingController) };
  };
  const row = { id: 'p1', name: 'PRJ-A', code: 'A-1', client: 'MO-A', status: 'ACTIF', type: 'RESERVOIR', place: 'Lieu 1', start: null, end: '2026-12-01', problems: ['DELAY', 'TICKETS'] };

  it('the address is the filter, and the server filters', async () => {
    const { harness, http } = await start('/projects?problem=ANY&status=ACTIF', []);
    const asked = http.expectOne(r => r.url === '/api/sites');
    expect(asked.request.params.get('problem')).toBe('ANY');
    asked.flush({ items: [row], total: 1, page: 0, size: 50, statuses: { ACTIF: 1 } });
    harness.detectChanges();
    const text = harness.routeNativeElement!.textContent!;
    expect(text).toContain('Fin dépassée + 1');
    expect(text).toContain('A-1 · MO-A');
    expect(text).withContext('no creation without the right').not.toContain('Nouveau chantier');
  });

  it('a problem is a word, an icon and a colour; none is an empty cell', () => {
    expect(problemLook('DELAY')).toEqual(jasmine.objectContaining({ label: 'Fin dépassée', color: 'var(--hy-bad)' }));
    expect(problemLook('TICKETS').color).toBe('var(--hy-wait)');
  });

  it('« Modifier » opens the form on the page of the chantier, filled', async () => {
    const { harness, http } = await start('/projects/p1?onglet=equipe', ['PROJECT_WRITE']);
    http.expectOne('/api/projects/p1').flush({ id: 'p1', name: 'PRJ-A', status: 'ACTIF' });
    http.expectOne('/api/projects/p1/members').flush([]);
    harness.detectChanges();
    const button = Array.from(harness.routeNativeElement!.querySelectorAll('button')).find(b => b.textContent!.includes('Modifier'))!;
    button.click();
    harness.detectChanges();
    await harness.fixture.whenStable();
    harness.detectChanges();
    const form = harness.routeDebugElement!.query(d => d.componentInstance instanceof SiteFormComponent).componentInstance as SiteFormComponent;
    expect(form.showDialog).toBeTrue();
    expect(form.formName).toBe('PRJ-A');
  });
});
