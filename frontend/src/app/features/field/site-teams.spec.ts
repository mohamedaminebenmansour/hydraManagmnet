import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { SiteTeamsComponent } from './site-teams.component';
import { TeamPage } from './site-team.api';

const page = (o: Partial<TeamPage> = {}): TeamPage => ({ canWrite: true, people: [{ id: 'u1', name: 'Personne A' }, { id: 'u2', name: 'Personne B' }], trades: ['Poseur', 'Maçon'],
  teams: [{ id: 'k1', name: 'Pose A', chiefId: null, chiefName: null, deputyId: null, deputyName: null, version: 3, lastDay: null, trades: [{ name: 'Poseur', quantity: 4 }] }], ...o });

describe('Teams of a chantier (T162)', () => {
  let f: ComponentFixture<SiteTeamsComponent>, http: HttpTestingController;
  const text = () => (document.body.textContent ?? '').replace(/\s+/g, ' ');
  const press = (label: string) => { Array.from(document.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click(); f.detectChanges(); };
  const set = (id: string, value: string, event: string) => { const e = document.getElementById(id) as HTMLInputElement; e.value = value; e.dispatchEvent(new Event(event, { bubbles: true })); f.detectChanges(); };
  const open = (p: TeamPage) => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    f = TestBed.createComponent(SiteTeamsComponent);
    http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('siteId', 'p1');
    f.detectChanges();
    http.expectOne('/api/site-teams?projectId=p1').flush(p);
    f.detectChanges();
  };
  afterEach(() => { f.destroy(); http.verify(); });

  it('says the empty place, and who only reads has no button', () => {
    open(page({ canWrite: false, people: [], trades: [] }));
    expect(text()).toContain('place libre');
    expect(text()).toContain('4 Poseur');
    expect(text()).not.toContain('Modifier');
    expect(text()).not.toContain('Nouvelle équipe');
  });

  it('a team is a name, a chef, trades with numbers; the version goes back to the server', () => {
    open(page());
    press('Modifier');
    set('team-chief', 'u1', 'change');
    expect(Array.from((document.getElementById('team-deputy') as HTMLSelectElement).options).map(o => o.value)).toEqual(['', 'u2']);
    press('Maçon');
    press('Enregistrer l\'équipe');
    const call = http.expectOne('/api/site-teams/k1');
    expect(call.request.body).toEqual({ name: 'Pose A', chiefId: 'u1', deputyId: null, version: 3, trades: [{ name: 'Poseur', quantity: 4 }, { name: 'Maçon', quantity: 1 }] });
    call.flush({ message: 'Une autre personne vient de changer cette équipe.' }, { status: 409, statusText: 'x' });
    f.detectChanges();
    expect(text()).toContain('Une autre personne vient de changer cette équipe.');
  });

  it('a team without a name is not sent', () => {
    open(page({ teams: [] }));
    press('Nouvelle équipe');
    press('Enregistrer l\'équipe');
    expect(text()).toContain('Donnez un nom à l\'équipe.');
  });
});
