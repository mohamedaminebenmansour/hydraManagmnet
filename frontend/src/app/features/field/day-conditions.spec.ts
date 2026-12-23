import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { DayFormComponent } from './day-form.component';
import { DaySheet, NewDay } from './site-day.api';
import { copiedConditions, linesOf, rowsOf, rowsProblem } from './site-day-words';

const offered = [{ id: 'c1', family: 'GROUND', label: 'Roche' }, { id: 'c2', family: 'WEATHER', label: 'Pluie' }];
const before = {
  day: { id: 's0', projectId: 'p1', projectName: 'PRJ-A', day: '2026-12-22', authorName: 'Personne A', note: null, version: 0, people: 3, peopleHours: 24, machines: 1, machineHours: 6, idle: 0, articles: null, canChange: true },
  lines: [
    { kind: 'PEOPLE', resourceId: 'r1', name: 'Poseur', quantity: 3, hours: 8, idleReason: null, articleId: null, article: null, fuel: null, contractId: 't1', team: 'ST-1' },
    { kind: 'MACHINE', resourceId: 'r2', name: 'Pelle', quantity: 1, hours: 6, idleReason: null, articleId: null, article: null, fuel: 80, contractId: null, team: null }],
  works: [], conditions: offered,
} as DaySheet;

describe('Fiche du jour: litres, whose people, conditions (T116)', () => {
  const none = new Set<string>();

  it('litres are for a machine, whole or with a comma', () => {
    const row = { name: 'Pelle', quantity: '1', hours: '6', idle: '' as const, article: '', team: '' };
    expect(linesOf([{ ...row, fuel: '85,5' }], 'MACHINE', '')[0].fuel).toBe(85.5);
    expect(linesOf([{ ...row, fuel: '85' }], 'PEOPLE', '')[0].fuel).toBeNull();
    expect(rowsProblem([{ ...row, fuel: 'plein' }], true)).toContain('litres');
    expect(rowsProblem([{ ...row, fuel: '' }], true)).toBe('');
  });

  it('a subcontractor no longer on the chantier is not copied', () => {
    expect(rowsOf(before, 'PEOPLE', '', none, new Set(['t1']))[0].team).toBe('t1');
    expect(rowsOf(before, 'PEOPLE', '', none)[0].team).toBe('');
  });

  it('the weather of yesterday is not copied, nor a retired word', () => {
    expect(copiedConditions(before, new Set(['c1', 'c2']))).toEqual(['c1']);
    expect(copiedConditions(before, none)).toEqual([]);
  });

  it('« Reprendre » keeps the team and the ground, never the litres', async () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    const f: ComponentFixture<DayFormComponent> = TestBed.createComponent(DayFormComponent), http = TestBed.inject(HttpTestingController);
    const press = (label: string) => { Array.from(document.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click(); f.detectChanges(); };
    f.componentInstance.show([{ id: 'p1', label: 'PRJ-A' }], '', '2026-12-23');
    http.expectOne('/api/site-days/start?projectId=p1&day=2026-12-23').flush({ today: null, before, resources: [], articles: [], teams: [{ id: 't1', label: 'ST-1' }], conditions: offered });
    f.detectChanges();
    press('Reprendre l\'équipe du 22/12/2026');
    press('Pluie');
    press('Enregistrer la fiche');
    const call = http.expectOne('/api/site-days');
    const sent = JSON.parse(await ((call.request.body as FormData).get('sheet') as Blob).text()) as NewDay;
    expect(sent.lines.map(l => [l.name, l.contractId, l.fuel])).toEqual([['Poseur', 't1', null], ['Pelle', null, null]]);
    expect(sent.conditions).toEqual(['c1', 'c2']);
    f.destroy();
    http.verify();
  });
});
