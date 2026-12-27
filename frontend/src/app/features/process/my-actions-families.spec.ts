import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { actionTarget } from '@app/core/services/my-actions.service';
import { MyActionsComponent } from './my-actions.component';

/** T289: « Mes actions » is the one inbox: one word per family, with its number. */
describe('Mes actions by family (T289)', () => {
  function open(params: Record<string, string>) {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
      { provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap(params)) } }] });
    const f = TestBed.createComponent(MyActionsComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    const asked = http.expectOne(r => r.url === '/api/my-actions');
    asked.flush({ items: [], total: 0, page: 0, size: 50, todo: 0, late: 0, done: 0, families: [{ code: 'VOICE', count: 2, late: 0 }, { code: 'MONEY', count: 3, late: 1 }] });
    f.detectChanges();
    return { f, http, asked: asked.request.params, words: () => Array.from((f.nativeElement as HTMLElement).querySelectorAll('[aria-label="Montrer seulement"] button')).map(b => b.textContent!.replace(/\s+/g, ' ').trim()) };
  }

  it('shows only the families that have a line, with their late ones in words', () => {
    expect(open({}).words()).toEqual(['Tout', 'Voix 2', 'Argent 3 dont 1 en retard']);
  });

  it('keeps the open family in sight when it is empty, and asks the server for it', () => {
    const { words, asked, http } = open({ family: 'PROBLEM' });
    expect(asked.get('family')).toBe('PROBLEM');
    expect(asked.get('others')).toBeNull();
    expect(words()[1]).toBe('Problèmes 0');
    expect(http.match(r => r.url === '/api/my-actions/decisions').length).toBe(0);
  });

  it('« Argent » shows its payments with their buttons; a family clears the kind', () => {
    const { f, http } = open({ family: 'MONEY', type: '' });
    expect(http.match(r => r.url === '/api/my-actions/decisions')[0].request.params.get('type')).toBe('CASH_MOVEMENT');
    const go = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    f.componentInstance.query.update(q => ({ ...q, f: { type: ['VOICE'], family: ['MONEY'] } }));
    f.componentInstance.toFamily('VOICE');
    expect(go.calls.mostRecent().args[1]!.queryParams).toEqual({ family: 'VOICE' });
  });

  it('a problem opens its own page', () => {
    expect(actionTarget({ subjectType: 'PROBLEM', stepInstanceId: 't1', instanceId: '', subjectId: 't1' }, () => true)).toEqual([['/tickets', 't1'], {}]);
  });
});
