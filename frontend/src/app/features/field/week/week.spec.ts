import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { todayInTunis } from '../site-day-words';
import { WeekPage, WeekTask } from './week.api';
import { WeekComponent } from './week.component';
import { blockLine, byWho, daysSay, keptSay, mondayOf, quantitySay, weekName, weekSay } from './week-words';

const task = (id: string, more: Partial<WeekTask> = {}): WeekTask => ({ id, what: 'Travail ' + id, articleId: null, teamId: null, contractId: null, who: 'Équipe 1', days: 63, quantity: null, uom: null, written: null,
  missing: null, missingBy: null, missingByName: null, result: null, cause: null, resultBy: null, version: 0, mayAnswer: true, ...more });
const week = mondayOf(todayInTunis());
const PAGE: WeekPage = { sites: [{ id: 'p1', name: 'PRJ-A' }], projectId: 'p1', week, to: week, tasks: [task('1'), task('2', { missing: 'Tampons fonte' })], sees: [], left: 2, kept: [], causes: [], mayWrite: true,
  teams: [], contracts: [], people: [], articles: [], causeList: ['Pluie', 'Engin en panne'] };

/** T228, T234, T235 « La semaine ». Invented data only. */
describe('La semaine (T228, T234, T235)', () => {
  it('finds the Monday, also on a Sunday and over a new year', () => {
    expect(mondayOf('2026-12-27')).toBe('2026-12-21');
    expect(mondayOf('2027-01-01')).toBe('2026-12-28');
    expect(mondayOf('2026-12-28', 1)).toBe('2027-01-04');
    expect(weekName('2027-01-04', '2026-12-30')).toBe('Semaine prochaine');
  });

  it('says the days and the quantities in words', () => {
    expect(daysSay(63)).toBe('lundi à samedi');
    expect(daysSay(5)).toBe('lundi, mercredi');
    expect(quantitySay(task('1', { quantity: 120, uom: 'ml', written: 48 }))).toBe('48 sur 120 ml');
    expect(quantitySay(task('1', { quantity: 120, uom: 'ml' }))).toBe('120 ml prévus');
    expect(weekSay([task('1', { result: 'DONE' }), task('2', { missing: 'Tube' })])).toBe('2 travaux, 1 fait, 1 sans réponse, 1 à débloquer');
  });

  it('puts the work that nobody has at the end, and counts promises, never people', () => {
    expect(byWho([task('1', { who: null }), task('2'), task('3', { who: 'ST-1' })]).map(g => g.who)).toEqual(['Équipe 1', 'ST-1', 'Personne n\'est choisi']);
    expect(keptSay({ kept: [], causes: [] })).toBe('');
    expect(keptSay({ kept: [{ week: 'a', promised: 6, kept: 3 }, { week: 'b', promised: 4, kept: 4 }], causes: [] })).toBe('Sur 2 semaines : 7 travaux faits sur 10 promis (70 %).');
  });

  it('what can stop the work opens the page that solves it', () => {
    expect(blockLine({ kind: 'MACHINE', id: 'm1', what: 'Pelle 1 : flexible', since: '2026-12-22', late: true })).toEqual(jasmine.objectContaining({ link: '/engins/m1', detail: 'Engin en panne, depuis le 22/12/2026', late: '' }));
    expect(blockLine({ kind: 'DELIVERY', id: 'o1', what: 'BC-1', since: '2026-12-22', late: true })).toEqual(jasmine.objectContaining({ link: '/stock/commandes/o1', late: 'En retard' }));
  });

  function open(page: WeekPage) {
    TestBed.configureTestingModule({ imports: [WeekComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(WeekComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne(r => r.url === '/api/site-week').flush(page);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    return { f, http, el, press: (label: string) => { Array.from(el.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click(); f.detectChanges(); } };
  }

  it('« Pas fait » asks why before it is sent; « Fait » does not', () => {
    const { http, press } = open(PAGE);
    press('Pas fait');
    http.expectNone(r => r.url.includes('/answer'));
    press('Pluie');
    expect(http.expectOne('/api/site-week/tasks/1/answer').request.body).toEqual({ result: 'NOT', cause: 'Pluie', version: 0 });
  });

  it('who only reads sees no button', () => {
    const { el } = open({ ...PAGE, mayWrite: false, tasks: [task('1', { mayAnswer: false })] });
    expect(el.textContent).not.toMatch(/Ajouter un travail|Pas fait|Modifier|reprendre/);
  });
});
