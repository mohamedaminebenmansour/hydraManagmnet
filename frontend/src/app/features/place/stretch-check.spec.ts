import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { StretchCheckComponent } from './stretch-check.component';
import { Stretch, StretchRow } from './stretch.api';

const row = (more: Partial<StretchRow> = {}): StretchRow => ({ articleId: 'a1', label: '4.1 — Conduite DE 160', unit: 'ml', measure: 'PIPE', said: 60, planned: 60, formula: 'la longueur du morceau', quantity: 60, held: null, heldBy: null, full: false, outside: false, ...more });
const stretch = (more: Partial<Stretch> = {}): Stretch => ({ entryId: 'e1', projectId: 's1', lineId: 'l1', line: 'Conduite A', step: 'Pose', where: 'de P1 à P2', points: [{ label: 'P1', pk: 500 }, { label: 'P2', pk: 560 }], saidFrom: 500, saidTo: 560, fromPk: 500, toPk: 560, metres: 60, at: '2026-03-10T10:00:00Z',
  who: 'Chef A', note: null, photos: [], rows: [row(), row({ articleId: 'a2', label: '3.3 — Sable', unit: 'm³', measure: 'SAND', said: null, planned: 3.92, quantity: 3.92 })], rock: null, missing: [], team: 'OURS', teamAgain: false, teamAsked: false, teams: [],
  articles: [{ id: 'a1', label: '4.1 — Conduite DE 160', unit: 'ml' }, { id: 'a2', label: '3.3 — Sable', unit: 'm³' }], kinds: [{ key: 'PIPE', label: 'La longueur' }, { key: 'SAND', label: 'Le sable' }], controls: [], next: 'e2', ...more });

describe('Vérifier un morceau (T379)', () => {
  const start = (first: Stretch) => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService, { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: 'e1' })) } }] });
    jasmine.clock().install();
    const f = TestBed.createComponent(StretchCheckComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    const look = (d: Stretch) => { jasmine.clock().tick(500); const r = http.expectOne('/api/places/stretches/e1/look'); r.flush(d); f.detectChanges(); return r.request.body; };
    const button = (name: string) => Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes(name))!;
    f.detectChanges();
    look(first);
    return { f, http, el, look, button };
  };
  afterEach(() => jasmine.clock().uninstall());

  it('the usual case is one press for all its articles, then the next one opens', () => {
    const { http, button } = start(stretch()), go = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    button('Accepter les 2 articles').click();
    const r = http.expectOne('/api/places/stretches/e1/accept');
    expect(r.request.body.lines).toEqual([{ articleId: 'a1', measure: 'PIPE', quantity: null }, { articleId: 'a2', measure: 'SAND', quantity: null }]);
    r.flush({ next: 'e2' });
    expect(go).toHaveBeenCalledWith(['/morceau', 'e2']);
  });

  it('another figure asks the server what the company says, and the reason is needed', () => {
    const { f, http, el, look, button } = start(stretch());
    const q = el.querySelector<HTMLInputElement>('#sc-q-0')!;
    q.value = '50'; q.dispatchEvent(new Event('input')); f.detectChanges();
    const asked = look(stretch({ rows: [row({ quantity: 50 })], controls: [{ code: 'SITE_STRETCH', mode: 'REASON', label: 'Écart', text: 'Le chantier a dit 60 ml, vous acceptez 50.' }] }));
    expect(asked.lines[0].quantity).toBe(50);
    expect(el.textContent).toContain('vous acceptez 50');
    button('Accepter').click();
    http.expectNone('/api/places/stretches/e1/accept');
    const why = el.querySelector<HTMLTextAreaElement>('#cp-reason')!;
    why.value = 'Mesuré avec lui'; why.dispatchEvent(new Event('input')); f.detectChanges();
    button('Accepter').click();
    expect(http.expectOne('/api/places/stretches/e1/accept').request.body.reason).toBe('Mesuré avec lui');
  });

  it('nobody guesses who did the work, and metres already counted cannot be accepted again', () => {
    const { http, button, look, el } = start(stretch({ team: null, teamAsked: true, teams: [{ id: 'OURS', name: 'Notre équipe' }, { id: 'c1', name: 'ST-A' }] }));
    button('Accepter').click();
    http.expectNone('/api/places/stretches/e1/accept');
    button('ST-A').click();
    expect(look(stretch({ rows: [row({ full: true, quantity: null, planned: null, heldBy: 'Chef B, le 09/03/2026' })], team: 'c1' })).team).toBe('c1');
    expect(el.textContent).toContain('Déjà compté en entier');
    button('Accepter').click();
    http.expectNone('/api/places/stretches/e1/accept');
  });
});
