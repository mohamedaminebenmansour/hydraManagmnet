import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { Project } from '@app/core/models/project.model';
import { ProjectService } from '@app/core/services/project.service';
import { AskService } from '@app/shared/ui/ask.service';
import { SiteEndComponent } from './site-end.component';

/** T306: the end of a chantier. Invented data only. */
describe('End of a chantier (T306)', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<SiteEndComponent>;
  const text = () => (f.nativeElement as HTMLElement).textContent!;
  const buttons = () => Array.from((f.nativeElement as HTMLElement).querySelectorAll('hydra-button')).map(b => b.textContent!.trim());

  const show = (status: string, rights: string[], open = false) => {
    TestBed.configureTestingModule({
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
        { provide: AuthService, useValue: { me: () => null, can: (p: string) => rights.includes(p) } }],
    });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(SiteEndComponent);
    f.componentRef.setInput('site', { id: 'p1', name: 'PRJ-A', status } as Project);
    f.componentRef.setInput('open', open);
    f.detectChanges();
  };

  it('says what is not finished before closing, and what stops the deletion', async () => {
    show('ACTIF', ['PROJECT_WRITE', 'PROJECT_MANAGE'], true);
    http.expectOne('/api/projects/p1/end').flush({ closed: false, open: ['2 commandes pas terminées'], stops: ['2 commandes', '1 document'] });
    f.detectChanges();
    expect(text()).toContain('2 commandes pas terminées.');
    expect(text()).toContain('Celui-ci contient : 2 commandes, 1 document.');
    expect(buttons()).not.toContain('Supprimer le chantier');
    Array.from((f.nativeElement as HTMLElement).querySelectorAll('button')).find(b => b.textContent!.includes('Clôturer le chantier'))!.click();
    http.expectNone('/api/projects/p1/close');
    TestBed.inject(AskService).reply(true);
    await f.whenStable();
    http.expectOne({ method: 'POST', url: '/api/projects/p1/close' }).flush({ closed: true, open: [], stops: [] });
  });

  it('an empty chantier may be deleted, by who manages the chantiers only', () => {
    show('ACTIF', ['PROJECT_WRITE'], true);
    http.expectOne('/api/projects/p1/end').flush({ closed: false, open: [], stops: [] });
    f.detectChanges();
    expect(buttons()).toContain('Clôturer le chantier');
    expect(buttons()).not.toContain('Supprimer le chantier');
  });

  it('closed: says it, and only who manages the chantiers opens it again', () => {
    show('CLOTURE', ['PROJECT_WRITE']);
    expect(text()).toContain('Chantier clôturé');
    expect(text()).toContain('Le gérant peut le rouvrir.');
    expect(buttons()).not.toContain('Rouvrir le chantier');
  });

  it('a closed chantier is offered by the pages of the money only', () => {
    show('ACTIF', []);
    const names: string[][] = [], api = TestBed.inject(ProjectService);
    api.carriers().subscribe(l => names.push(l.map(p => p.name)));
    api.moneyCarriers().subscribe(l => names.push(l.map(p => p.name)));
    http.match('/api/projects/options').forEach(r => r.flush([{ id: 'p1', name: 'PRJ-A' }, { id: 'p2', name: 'PRJ-B', closed: true }]));
    expect(names).toEqual([['PRJ-A'], ['PRJ-A', 'PRJ-B (clôturé)']]);
  });
});
