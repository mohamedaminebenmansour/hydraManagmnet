import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { MyActionsComponent } from './my-actions.component';

/** T69: « Mes actions » shows the decisions above, the rest below, and nothing twice. */
describe('Mes actions with decisions (T69)', () => {
  function open(params: Record<string, string>) {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
      { provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap(params)) } }] });
    const f = TestBed.createComponent(MyActionsComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    const rest = http.expectOne(r => r.url === '/api/my-actions');
    rest.flush({ items: [], total: 0, page: 0, size: 50, todo: 0, late: 0, done: 4 });
    f.detectChanges();
    return { f, http, rest: rest.request.params };
  }
  const decisions = (http: HttpTestingController) => http.match(r => r.url === '/api/my-actions/decisions');

  it('the number of the tab counts both, and « rien à faire » waits for the answer', () => {
    const { f, http, rest } = open({});
    expect(rest.get('others')).toBe('true');
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).not.toContain('Rien à faire');
    decisions(http)[0].flush({ items: [], total: 3, late: 1, page: 0, size: 20 });
    f.detectChanges();
    expect(Array.from(el.querySelectorAll('.tab .n')).map(e => e.textContent!.trim())).toEqual(['3', '1', '4']);
    expect(el.textContent).not.toContain('Rien à faire');
  });

  it('nothing above and nothing below is said once', () => {
    const { f, http } = open({ type: 'CASH_MOVEMENT' });
    const asked = decisions(http);
    expect(asked[0].request.params.get('type')).toBe('CASH_MOVEMENT');
    asked[0].flush({ items: [], total: 0, late: 0, page: 0, size: 20 });
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('Rien à faire');
  });

  it('a search, another kind or what is done keeps the plain list', () => {
    for (const params of [{ q: 'gasoil' }, { type: 'PARTY_RIB' }, { tab: 'DONE' }] as Record<string, string>[]) {
      const { http, rest } = open(params);
      expect(rest.get('others')).withContext(JSON.stringify(params)).toBeNull();
      expect(decisions(http).length).toBe(0);
      TestBed.resetTestingModule();
    }
  });
});
