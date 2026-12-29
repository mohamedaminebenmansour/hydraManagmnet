import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { PlacePage, Problem } from './place.api';
import { ProblemsComponent } from './problems.component';

const page = { projectId: 'site', mayMessage: true, mayPlan: false, lines: [], specials: [], readers: [], words: { jumps: [], problems: [], specials: [], parties: [] } } as unknown as PlacePage;
const problem = (id: string, more: Partial<Problem>) => ({ id, title: 'Rocher', kind: 'Rocher', text: null, open: true, hours: 2, happenedAt: '2026-12-29T08:00:00Z', who: 'Chef', photos: 0, photo: null, line: null, from: null, lostHours: null, cost: null, ...more }) as Problem;

/** T363: a button is shown to who may use it, and the photo is in the list. */
describe('Problems of the chantier (T363)', () => {
  let http: HttpTestingController, page$: ComponentFixture<ProblemsComponent>;
  const cards = () => Array.from<HTMLElement>(page$.nativeElement.querySelectorAll('li.card'));
  const press = (label: string, inside: Element = page$.nativeElement) => Array.from(inside.querySelectorAll('button')).find(b => b.textContent!.includes(label))!.click();
  const settle = async () => { page$.detectChanges(); await page$.whenStable(); page$.detectChanges(); };

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [ProblemsComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideNoopAnimations(), provideRouter([]), MessageService] }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    page$ = TestBed.createComponent(ProblemsComponent);
    page$.componentRef.setInput('page', page);
    page$.detectChanges();
    http.expectOne(r => r.url === '/api/places/problems').flush({ items: [problem('mine', { maySolve: true, mayGive: true, photo: '/api/tickets/mine/photos/p', photos: 1 }), problem('other', { maySolve: false, mayGive: false })], total: 2, page: 0, size: 20, counts: [], seesCost: false });
    await settle();
  });

  it('« C\'est réglé » and « Confier à… » only where the person may', () => {
    expect(cards()[0].textContent).toContain('C\'est réglé');
    expect(cards()[0].textContent).toContain('Confier à…');
    expect(cards()[1].textContent).not.toContain('C\'est réglé');
    expect(cards()[1].textContent).not.toContain('Confier à…');
    expect(cards()[0].querySelector('img')!.getAttribute('src')).toBe('/api/tickets/mine/photos/p');
  });

  it('gives it by the door of the problems', async () => {
    press('Confier à…', cards()[0]);
    await settle();
    http.expectOne('/api/places/problems/mine/people').flush([{ id: 'u1', name: 'Chef Deux', role: 'Chef de chantier' }]);
    await settle();
    press('Chef Deux', document.body);
    const sent = http.expectOne({ method: 'PUT', url: '/api/places/problems/mine/person' });
    expect(sent.request.body).toEqual({ personId: 'u1' });
  });
});
