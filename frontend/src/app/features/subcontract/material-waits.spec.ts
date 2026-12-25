import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { MaterialWaitsComponent } from './material-waits.component';
import { WaitLine, WaitPage, WaitsApi } from './waits.api';

/** T178 (horloge-du-materiel.md): the days are proposed with the sheets, a person decides. */
const line = (id: string, more: Partial<WaitLine> = {}): WaitLine => ({ asked: { requestId: id, what: '3 u Vanne DN 110', askedBy: 'Chef Un', asked: '2026-03-05', due: '2026-03-15', brought: '2026-03-19', late: 4, state: 'LATE',
  says: 'Apporté le 19/03/2026, au plus tard le 15/03/2026 : 4 jours de retard de notre côté.' }, proposal: null, answer: null, answerText: null, changed: false, ...more });
const late = line('r1', { proposal: { first: '2026-03-16', last: '2026-03-19', days: 4, counted: 1, idle: 10, sheets: [{ day: '2026-03-16', present: 5, stopped: 5, why: 'attente', counted: false },
  { day: '2026-03-17', present: 5, stopped: 0, why: null, counted: false }, { day: '2026-03-18', present: null, stopped: null, why: null, counted: true }] } });

describe('T178: « Qui attend qui »', () => {
  function open(p: Partial<WaitPage>) {
    const api = { read: jasmine.createSpy().and.returnValue(of({ lines: [late], added: true, workers: true, canDecide: true, ...p })), decide: jasmine.createSpy().and.returnValue(of(undefined)) };
    TestBed.configureTestingModule({ providers: [{ provide: WaitsApi, useValue: api }, { provide: MessageService, useValue: { add: () => {} } }] });
    const f = TestBed.createComponent(MaterialWaitsComponent);
    f.componentRef.setInput('contract', 'c1');
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    return { api, el, press: (label: string) => { (Array.from(el.querySelectorAll('button')).find(b => b.textContent!.includes(label)) as HTMLButtonElement).click(); f.detectChanges(); } };
  }

  it('says what the sheets say, never an amount', () => {
    const { el } = open({});
    expect(el.textContent).toContain('5 personnes à l\'arrêt (attente)');
    expect(el.textContent).toContain('5 personnes au travail');
    expect(el.textContent).toContain('il n\'est pas sur la feuille, jour déjà compté');
    expect(el.textContent).toContain('10 journées d\'ouvrier à l\'arrêt');
    expect(el.textContent).not.toContain('TND');
  });

  it('one touch adds the days; a part may be chosen', () => {
    const { api, press } = open({});
    press('Ajouter 4 jours');
    expect(api.decide).toHaveBeenCalledWith('c1', 'r1', true, '2026-03-16', '2026-03-19', null);
    press('Seulement une partie');
    press('Ajouter ces jours');
    expect(api.decide).toHaveBeenCalledTimes(2);
  });

  it('nothing to press without the right, nothing at all without a request', () => {
    expect(open({ canDecide: false }).el.querySelectorAll('button').length).toBe(0);
    TestBed.resetTestingModule();
    expect(open({ lines: [] }).el.textContent!.trim()).toBe('');
  });

  it('a line that waits for a person is shown even when it is old', () => {
    const { el } = open({ lines: [...['a', 'b', 'c', 'd', 'e', 'f'].map(x => line(x)), late] });
    expect(el.querySelectorAll('.ask').length).toBe(1);
    expect(el.textContent).toContain('Voir les 7 demandes');
  });
});
