import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { apiInterceptor } from '@app/core/api.interceptor';
import { TicketCreateComponent } from './ticket-create.component';

const catalog = [{ code: 'PROBLEME', label: 'Problème chantier', icon: 'pi-flag', colour: 'red', defaultDays: 2, categories: [{ code: 'METEO', label: 'Météo' }] },
  { code: 'TACHE', label: 'Tâche', icon: 'pi-briefcase', colour: 'blue', defaultDays: null, categories: [] }];
const site = (id: string) => ({ id, name: 'PRJ-' + id, code: null, status: 'ACTIF' });

describe('« Signaler un problème » (T127)', () => {
  let http: HttpTestingController, rights = ['TICKET_WRITE'];
  beforeEach(() => rights = ['TICKET_WRITE']);
  function open(type: string | null, sites: string[]) {
    localStorage.removeItem('hydra.signalement.chantier');
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(withInterceptors([apiInterceptor])), provideHttpClientTesting(), provideRouter([]), MessageService,
      { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(type ? { type } : {}) } } },
      { provide: AuthService, useValue: { can: (p: string) => rights.includes(p), me: () => null } }] });
    const f = TestBed.createComponent(TicketCreateComponent);
    http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne(r => r.url === '/api/tickets/catalog').flush(catalog);
    http.match(r => r.url === '/api/projects').forEach(r => r.flush(sites.map(site)));
    http.match(r => r.url !== '/api/projects').forEach(r => r.flush([]));
    f.detectChanges();
    return f;
  }
  const words = (e: HTMLElement) => e.textContent!.replace(/\s+/g, ' ');

  it('the tile of the home page skips the choice of the type; without it the types are offered', () => {
    const f = open('PROBLEME', ['1']);
    expect(words(f.nativeElement)).toContain('Quel problème');
    expect(f.nativeElement.querySelector('.types')).toBeNull();
    TestBed.resetTestingModule();
    expect(open(null, ['1']).nativeElement.querySelectorAll('.types button').length).toBe(2);
  });

  it('« Demande » and « Visa de document » are no longer offered; a need goes to « J\'ai besoin de… » (T337)', () => {
    const old = { code: 'DEMANDE', label: 'Demande', icon: 'pi-question', colour: 'blue', defaultDays: 3, categories: [], offered: false };
    catalog.push(old as never);
    rights = ['TICKET_WRITE', 'FIELD_CREATE'];
    const f = open('DEMANDE', ['1']);
    catalog.pop();
    expect(f.componentInstance.selectedType()).toBeNull();
    expect([...f.nativeElement.querySelectorAll('.types strong')].map((e: HTMLElement) => e.textContent)).toEqual(['Problème chantier', 'Tâche', 'J\'ai besoin de…']);
    expect(f.nativeElement.querySelector('.types a').getAttribute('href')).toBe('/besoins');
  });

  it('the only chantier is chosen; with two, nothing is guessed', () => {
    expect(open('PROBLEME', ['1']).componentInstance.selectedProject()).toBe('1');
    TestBed.resetTestingModule();
    expect(open('PROBLEME', ['1', '2']).componentInstance.selectedProject()).toBeNull();
  });

  it('the answer pressed names the problem; « Autre » asks for words (T437)', async () => {
    (catalog[0].categories as { code: string; label: string }[]).push({ code: 'AUTRE', label: 'Autre' });
    const f = open('PROBLEME', ['1']), c = f.componentInstance;
    catalog[0].categories.pop();
    c.onCategoryClick('AUTRE'); c.save();
    http.expectNone('/api/tickets/with-photos');
    c.onCategoryClick('METEO'); c.save();
    expect(JSON.parse(await (http.expectOne('/api/tickets/with-photos').request.body.get('ticket') as Blob).text()).title).toBe('Météo');
  });

  it('says what is missing, then a second press after a cut sends the same id', async () => {
    const f = open('PROBLEME', ['1']), c = f.componentInstance;
    c.save();
    http.expectNone('/api/tickets/with-photos');
    c.title.set('Pluie forte');
    c.onCategoryClick('METEO');
    const send = async () => {
      c.save();
      const r = http.expectOne('/api/tickets/with-photos');
      return { r, id: JSON.parse(await (r.request.body.get('ticket') as Blob).text()).id as string };
    };
    const first = await send();
    first.r.error(new ProgressEvent('error'));
    f.detectChanges();
    expect(words(f.nativeElement)).toContain('Pas de connexion internet');
    expect(c.title()).toBe('Pluie forte');
    const go = spyOn(TestBed.inject(Router), 'navigate');
    const second = await send();
    second.r.flush({ id: second.id });
    expect(second.id).toBe(first.id);
    expect(go).toHaveBeenCalledWith(['/tickets', first.id]);
  });
});
