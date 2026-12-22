import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { routes } from '@app/app.routes';
import { AuthService } from '@app/core/auth.service';
import { ProblemCode, SiteProblem, SiteProgress, SiteState } from './dashboard.api';
import { SiteStateComponent } from './site-state.component';
import { lookedText, problemLine, progressBars } from './site-state-words';

const paths = routes.flatMap(r => r.children ?? []).map(r => r.path ?? '');
const exists = (to: string) => paths.some(p => new RegExp('^/' + p.replace(/:\w+/g, '[^/]+') + '$').test(to));
const problem = (code: ProblemCode, o: Partial<SiteProblem> = {}): SiteProblem => ({ code, count: 2, late: 0, since: '2026-12-10', names: [], ...o });
const NONE: SiteProgress = { start: null, end: null, timePercent: null, daysLate: 0, worksPercent: null, worksAsOf: null, articles: null, started: null, lastWork: null };

describe('Progress and problems of a chantier (T72)', () => {
  it('every problem is a sentence, and its link opens a page that exists, filtered on this chantier', () => {
    for (const code of ['MONEY', 'OVER', 'TICKETS', 'ENTRIES'] as ProblemCode[]) {
      const l = problemLine(problem(code), 'p1', '2026-12-22', true);
      expect(exists(l.link!)).withContext(code).toBeTrue();
      expect(l.params!['projectId']).withContext(code).toBe('p1');
    }
    expect(problemLine(problem('TICKETS', { names: ['Fuite', 'Joint'], late: 1 }), 'p1', '', true)).toEqual(jasmine.objectContaining({ title: '2 signalements ouverts', detail: 'Fuite · Joint', late: '1 en retard' }));
    expect(problemLine(problem('OVER', { count: 5, names: ['2.1 — Tube'] }), 'p1', '', true).detail).toBe('2.1 — Tube …');
    expect(problemLine(problem('DELAY', { count: 1 }), 'p1', '', true).title).toBe('Fin prévue dépassée de 1 jour');
  });

  it('a line this person cannot open is said, not linked', () => {
    expect(problemLine(problem('ENTRIES'), 'p1', '', false).link).toBeUndefined();
  });

  it('a missing figure is « — » with what to fill, never 0 %', () => {
    expect(progressBars(NONE)).toEqual([{ label: 'Temps écoulé', value: '—', percent: null, note: 'Dates de début et de fin à remplir' }]);
    const bars = progressBars({ ...NONE, start: '2026-01-01', end: '2026-12-31', timePercent: 97, worksPercent: 40, worksAsOf: '2026-11-30', articles: 8, started: 2, lastWork: '2026-12-01' });
    expect(bars.map(b => b.value)).toEqual(['97 %', '40 %', '2 sur 8']);
    expect(bars[2].percent).toBe(25);
  });

  it('says what was checked before saying that there is no problem', () => {
    const show = (state: SiteState) => {
      TestBed.resetTestingModule();
      TestBed.configureTestingModule({ imports: [SiteStateComponent], providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { can: () => true } }] });
      const f = TestBed.createComponent(SiteStateComponent);
      f.componentRef.setInput('state', state); f.componentRef.setInput('siteId', 'p1'); f.componentRef.setInput('today', '2026-12-22');
      f.detectChanges();
      return (f.nativeElement as HTMLElement).textContent!;
    };
    expect(lookedText(['MONEY', 'TICKETS'])).toBe('Vérifié : argent, signalements');
    expect(show({ progress: NONE, problems: [], looked: ['TICKETS'] })).toContain('Aucun problème trouvé');
    expect(show({ progress: NONE, problems: [], looked: [] })).not.toContain('problème');
  });
});
