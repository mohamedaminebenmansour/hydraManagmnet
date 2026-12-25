import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { MyTask } from '@app/core/models/process.model';
import { CompanyComponentHarness } from '../cash/dashboard/dashboard.spec.data';
import { SitePageComponent } from './site-page.component';
import { processDetail } from './site-processes.component';

/** T72: the page of a chantier. Invented data only. */
describe('Page of a chantier (T72)', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;
  const text = () => (harness.routeNativeElement as HTMLElement).textContent!;
  const buttons = () => Array.from(harness.routeNativeElement!.querySelectorAll('hydra-button')).map(b => b.textContent!.trim());

  const open = async (url: string, rights: string[]) => {
    TestBed.configureTestingModule({
      providers: [provideZoneChangeDetection(), provideRouter([{ path: 'projects/:id', component: SitePageComponent }]), provideHttpClient(), provideHttpClientTesting(), MessageService,
        { provide: AuthService, useValue: { me: () => null, can: (p: string) => rights.includes(p) } }],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create(url);
    http.expectOne('/api/projects/p1').flush({ id: 'p1', name: 'PRJ-A', code: 'A-1', status: 'ACTIF', clientName: 'MO-A' });
    harness.detectChanges();
  };
  const see = () => (harness as unknown as { fixture: ComponentFixture<unknown> }).fixture.detectChanges();

  it('opens on the dashboard, and reads neither the folders nor the team', async () => {
    await open('/projects/p1', []);
    http.expectOne('/api/cash/insight/dashboard/projects/p1').flush(CompanyComponentHarness.site());
    http.expectOne('/api/projects/p1/start').flush({ missing: [], skipped: [], done: ['TEAM'] });
    see();
    expect(harness.routeNativeElement!.querySelector('h1')!.textContent).toBe('PRJ-A');
    expect(text()).withContext('nothing missing: nothing said').not.toContain('Dossier de départ');
    expect(text()).toContain('Engagé : 20 % du marché.');
    expect(buttons()).withContext('no money action without the right to prepare one').not.toContain('Payer');
    http.verify();
  });

  it('keeps the address « ?onglet=equipe », and shows no button to who may not change the team', async () => {
    await open('/projects/p1?onglet=equipe', []);
    http.expectOne('/api/projects/p1/members').flush([{ userId: 'u1', fullName: 'MO-B', email: 'b@hydra.test', projectRole: 'MANAGER', canUpload: true }]);
    see();
    http.expectOne('/api/projects/p1/process-role-assignees').flush([]);   // T162: « Responsables du chantier »
    see();
    expect(text()).toContain('Place libre');
    expect(text()).toContain('Chef de projet · dépose des documents · b@hydra.test');
    expect(buttons()).toEqual([]);
    http.verify();
  });

  it('who manages the team may add, change and remove', async () => {
    await open('/projects/p1?onglet=equipe', ['PROJECT_ASSIGN']);
    http.expectOne('/api/projects/p1/members').flush([{ userId: 'u1', fullName: 'MO-B', email: 'b@hydra.test', projectRole: 'VIEWER', canUpload: false }]);
    see();
    expect(buttons()).toEqual(jasmine.arrayContaining(['Ajouter un membre', 'Modifier', 'Retirer']));
  });

  it('another chantier in the address is read again', async () => {
    await open('/projects/p1?onglet=equipe', []);
    http.expectOne('/api/projects/p1/members').flush([]);
    await harness.navigateByUrl('/projects/p2?onglet=equipe');
    http.expectOne('/api/projects/p2').flush({ id: 'p2', name: 'PRJ-B', status: 'ACTIF' });
    http.expectOne('/api/projects/p2/members').flush([]);
    see();
    expect(harness.routeNativeElement!.querySelector('h1')!.textContent).toBe('PRJ-B');
  });

  it('says at whose desk an approval waits', () => {
    const p = { instanceId: 'i', stepInstanceId: 's', projectId: 'p1', status: 'RUNNING', currentStepName: 'Visa', currentAssigneeName: 'MO-B', currentStepOrder: 2, totalSteps: 3, createdAt: '2026-12-10T08:00:00Z' } as MyTask;
    expect(processDetail(p)).toBe('Visa · chez MO-B · étape 2 sur 3 · lancé le 10/12/2026');
    expect(processDetail({ ...p, status: 'COMPLETED' })).not.toContain('chez');
  });
});
