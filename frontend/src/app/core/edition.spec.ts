import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { AskService } from '@app/shared/ui/ask.service';
import { apiInterceptor } from './api.interceptor';
import { EDITION } from './edition';
import { PartyService } from './services/party.service';
import { ProjectService } from './services/project.service';
import { PurchaseService } from './services/purchase.service';
import { UserService } from './services/user.service';

/** T79: the state that was read goes back with the save, and a refusal is said once. */
describe('Someone else changed this (T79)', () => {
  let http: HttpTestingController;
  let toasts: string[];
  beforeEach(() => {
    toasts = [];
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(withInterceptors([apiInterceptor])), provideHttpClientTesting(),
      { provide: MessageService, useValue: { add: (m: { detail: string }) => toasts.push(m.detail) } }] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('an order read, then confirmed: the edition goes there and back', () => {
    const s = TestBed.inject(PurchaseService);
    let edition: string | null | undefined;
    s.getBc('o1').subscribe(o => (edition = o?.edition));
    http.expectOne('/api/purchase-orders/o1').flush({ id: 'o1' }, { headers: { [EDITION]: '41-3' } });
    expect(edition).toBe('41-3');
    s.confirmBc('o1', edition).subscribe(o => (edition = o?.edition));
    const sent = http.expectOne('/api/purchase-orders/o1/confirm');
    expect(sent.request.headers.get(EDITION)).toBe('41-3');
    sent.flush({ id: 'o1' }, { headers: { [EDITION]: '44-4' } });
    expect(edition).toBe('44-4');
  });

  it('every save of the five records sends it', () => {
    const p = TestBed.inject(PurchaseService), u = TestBed.inject(UserService);
    const calls: Observable<unknown>[] = [p.saveDraft('x', {}, '1-1'), p.updateBc('x', {}, '1-1'), p.confirmBc('x', '1-1'), p.cancelBc('x', '', '1-1'), p.closeBc('x', false, '', '1-1'),
      p.updateFacture('x', {}, '1-1'), p.validateFacture('x', null, '1-1'), p.cancelFacture('x', '', '1-1'), TestBed.inject(PartyService).updateParty('x', {}, '1-1'),
      TestBed.inject(ProjectService).update('x', { name: 'PRJ-A', status: 'ACTIF' }, '1-1'), u.update('x', { fullName: 'A' }, '1-1'), u.assignRoles('x', { roleCodes: [] }, '1-1')];
    for (const c of calls) c.subscribe();
    const sent = http.match(() => true);
    expect(sent.length).toBe(calls.length);
    expect(sent.filter(r => r.request.headers.get(EDITION) !== '1-1').map(r => r.request.url)).toEqual([]);
  });

  it('a refusal says who and when, once, and reloads only when asked', () => {
    let done: unknown = 'nothing';
    TestBed.inject(PurchaseService).confirmBc('o1', '1-1').subscribe(o => (done = o));
    http.expectOne('/api/purchase-orders/o1/confirm').flush({ code: 'RECORD_CHANGED', message: 'Personne B a changé cette commande aujourd\'hui à 10:12 (lignes).' }, { status: 409, statusText: 'Conflict' });
    const asked = TestBed.inject(AskService).question();
    expect(asked?.text).toContain('Personne B a changé cette commande');
    expect(asked?.no).toBe('Garder ma saisie à l\'écran');
    expect(done).withContext('the screen is free again').toBeNull();
    expect(toasts).withContext('said once').toEqual([]);
  });

  it('a list has no edition, and other answers are left alone', () => {
    const got: unknown[] = [];
    TestBed.inject(HttpClient).get('/api/x').subscribe(r => got.push(r));
    http.expectOne('/api/x').flush([1], { headers: { [EDITION]: '1-1' } });
    TestBed.inject(HttpClient).get('/api/y').subscribe(r => got.push(r));
    http.expectOne('/api/y').flush({ a: 1 });
    expect(got).toEqual([[1], { a: 1 }]);
  });
});
