import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { MeetingPage } from './meeting.api';
import { MeetingComponent } from './meeting.component';

const PAGE: MeetingPage = {
  sites: [{ id: 'p1', name: 'PRJ-A' }], projectId: 'p1', day: '2026-12-28', today: '2026-12-28', meeting: { id: 'm1', heldOn: '2026-12-28', present: 'Topographe', notes: null, version: 3 }, decisions: [],
  before: [{ id: 'd1', heldOn: '2026-12-21', what: 'Donner le plan', who: 'Client', dueOn: '2026-12-23', state: 'En attente', done: false, late: true, ticketId: null, mayClose: true }],
  problems: [{ id: 't1', type: 'RESERVE', title: 'Regard R7', who: null, dueOn: null, late: false }], problemCount: 1, past: [{ id: 'm0', heldOn: '2026-12-21', decisions: 1 }], people: [{ id: 'u1', name: 'Chef 1' }], mayWrite: true,
};

/** T229 « Réunion de chantier ». Invented data only. */
describe('Réunion de chantier (T229)', () => {
  function open(page: MeetingPage) {
    TestBed.configureTestingModule({ imports: [MeetingComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(MeetingComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    f.detectChanges();
    http.expectOne(r => r.url === '/api/site-meetings').flush(page);
    f.detectChanges();
    const press = (label: string) => { Array.from(el.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click(); f.detectChanges(); };
    const type = (id: string, v: string, event = 'input') => { const i = el.querySelector<HTMLInputElement>('#' + id)!; i.value = v; i.dispatchEvent(new Event(event)); f.detectChanges(); };
    return { f, http, el, press, type };
  }

  it('asks the week of the day of the meeting', () => {
    const { http } = open({ ...PAGE, day: '2026-12-31' });
    expect(http.expectOne(r => r.url === '/api/site-week').request.params.get('week')).toBe('2026-12-28');
  });

  it('a decision needs somebody, then it is sent once with its day', () => {
    const { http, el, press, type } = open(PAGE);
    type('mt-what', 'Commander les tampons');
    press('Ajouter la décision');
    expect(el.textContent).toContain('Choisissez qui s\'en occupe.');
    type('mt-who', 'u1', 'change');
    press('Ajouter la décision');
    const r = http.expectOne('/api/site-meetings/decisions').request;
    expect(r.body).toEqual(jasmine.objectContaining({ projectId: 'p1', heldOn: '2026-12-28', what: 'Commander les tampons', userId: 'u1', outside: null }));
  });

  it('what somebody outside had to do is closed here, and the notes know their version', () => {
    const { http, press, type } = open(PAGE);
    press('C\'est fait');
    expect(http.expectOne('/api/site-meetings/decisions/d1/done').request.body).toEqual({ done: true });
    type('mt-notes', 'Rue fermée lundi');
    press('Enregistrer');
    expect(http.expectOne('/api/site-meetings').request.body).toEqual(jasmine.objectContaining({ present: 'Topographe', notes: 'Rue fermée lundi', version: 3 }));
  });

  it('who only reads writes nothing', () => {
    const { el } = open({ ...PAGE, mayWrite: false, before: PAGE.before.map(d => ({ ...d, mayClose: false })) });
    expect(el.querySelector('form, textarea')).toBeNull();
    expect(el.textContent).toContain('Topographe');
  });
});
