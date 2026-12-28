import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { Ticket } from '@app/core/models/ticket.model';
import { emptyQuery } from '@app/shared/list/list-query';
import { cardOf } from '@app/shared/list/grid.component';
import { COLUMNS, readTab, rowOf, searchOf } from './ticket-list';
import { TicketsComponent } from './tickets.component';

const ticket = (o: Partial<Ticket>) => ({ id: 't1', title: 'Pompe en panne', status: 'OPEN', typeLabel: 'Problème chantier', dueAt: '2026-12-02', overdue: true, projectName: 'PRJ-B', ...o }) as Ticket;
const ask = (f: Record<string, string[]>) => searchOf({ ...emptyQuery(), f });

describe('Signalements: the list (T203)', () => {
  it('each button asks the server the same words as its number', () => {
    expect(ask({})).toEqual(jasmine.objectContaining({ status: undefined, mine: false, overdue: false }));
    expect(ask({ state: ['mine'] })).toEqual(jasmine.objectContaining({ status: 'ACTIVE', mine: true }));
    expect(ask({ state: ['overdue'] })).toEqual(jasmine.objectContaining({ status: undefined, overdue: true }));
    expect(ask({ state: ['free'] }).status).toBe('FREE');
    expect(ask({ state: ['verify'] }).status).toBe('VERIFY');
    expect(ask({ state: ['mine'], step: ['CLOSED'] })).withContext('a state chosen by the person wins').toEqual(jasmine.objectContaining({ status: 'CLOSED', mine: true }));
  });

  it('the links of the home page, written with « tab », open the same list', () => {
    expect(readTab({ tab: 'free' })['state']).toBe('free');
    expect(readTab({ tab: 'all' })['state']).toBeUndefined();
    expect(readTab({ tab: 'mine', state: 'verify' })['state']).toBe('verify');
  });

  it('on a phone too, the card says who has it (T336)', () => expect(cardOf(COLUMNS)['person']).toBe('amount'));

  it('a line says who has it, and that it is late in words', () => {
    expect(rowOf(ticket({}))).toEqual(jasmine.objectContaining({ due: '02/12/2026', late: 'En retard', person: 'Personne', place: 'PRJ-B' }));
    expect(rowOf(ticket({ responsiblePartyName: 'ST-1', overdue: false }))).toEqual(jasmine.objectContaining({ person: 'ST-1 (externe)', late: '' }));
    expect(rowOf(ticket({ projectName: null }))['place']).toBe('Bureau');
  });

  async function open(url: string, can: boolean) {
    TestBed.configureTestingModule({
      providers: [provideZonelessChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'tickets', component: TicketsComponent }]), MessageService, { provide: AuthService, useValue: { can: () => can } }],
    });
    const h = await RouterTestingHarness.create(url), http = TestBed.inject(HttpTestingController);
    http.match('/api/tickets/catalog').forEach(r => r.flush([]));
    http.match(r => r.url.startsWith('/api/projects')).forEach(r => r.flush([]));
    http.expectOne('/api/tickets/summary').flush({ mine: 2, overdue: 1, toVerify: 0, free: 0, open: 3, inProgress: 0, byType: {} });
    const asked = http.expectOne(r => r.url === '/api/tickets/search');
    return { h, http, asked, el: h.routeNativeElement! };
  }

  it('« Nouveau signalement » is in the page, never fixed under the bar of the phone, and only for who may write', async () => {
    const { h, asked, el } = await open('/tickets?tab=mine', true);
    expect(asked.request.params.get('mine')).toBe('true');
    asked.flush({ items: [{ ticket: ticket({}), photoCount: 0 }], total: 1, page: 0, size: 50 });
    await h.fixture.whenStable();
    const button = Array.from(el.querySelectorAll('header button')).find(b => b.textContent?.includes('Nouveau signalement'))!;
    expect(button).toBeTruthy();
    for (let e: Element | null = button; e; e = e.parentElement) expect(getComputedStyle(e).position).not.toBe('fixed');
    expect(Array.from(el.querySelectorAll('.states button')).map(b => b.textContent!.trim().replace(/\s+/g, ' '))).toEqual(['Tout', 'À moi 2', 'En retard 1']);
  });

  it('who only reads has no button; a failure is said, never « tout est en ordre »', async () => {
    const { h, asked, el } = await open('/tickets', false);
    asked.flush(null, { status: 500, statusText: 'x' });
    await h.fixture.whenStable();
    expect(el.textContent).not.toContain('Nouveau signalement');
    expect(el.querySelector('[role=alert]')?.textContent).toContain('Impossible de charger');
  });
});
