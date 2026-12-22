import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { UrlTree, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { AuthService } from './auth.service';
import { permGuard } from './perm.guard';
import { ProcessService } from './services/process.service';

/** T77: a refusal of the server is never shown as done, and a page without right says so. */
describe('A refusal is said', () => {
  let said: string[];
  beforeEach(() => {
    said = [];
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      { provide: MessageService, useValue: { add: (m: { summary: string; detail: string }) => said.push(`${m.summary} ${m.detail}`) } },
      { provide: AuthService, useValue: { can: (p: string) => p === 'YES', me: () => null } }] });
  });

  it('approve, refuse and take back fail for the page too', () => {
    const s = TestBed.inject(ProcessService), http = TestBed.inject(HttpTestingController);
    let done = 0, failed = 0;
    const calls: Observable<unknown>[] = [s.complete('i', 's'), s.reject('i', 's', 'Non'), s.cancel('i', 'Reprise')];
    for (const call of calls) call.subscribe({ next: () => done++, error: () => failed++ });
    for (const r of http.match(() => true)) r.flush({ code: 'STEP_NOT_PENDING', message: 'Déjà traitée' }, { status: 409, statusText: 'Conflict' });
    expect([done, failed]).toEqual([0, 3]);
    expect(said.every(t => t.includes('Déjà traitée'))).toBeTrue();
  });

  it('a page without the right goes back to the home page and says why', () => {
    const open = (perm: string) => TestBed.runInInjectionContext(() => permGuard(perm)(null!, null!));
    expect(open('YES')).toBeTrue();
    expect(open('NO') instanceof UrlTree).toBeTrue();
    expect(said.join()).toContain('Page non accessible');
  });
});
