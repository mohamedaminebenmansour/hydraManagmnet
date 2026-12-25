import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { DayPageComponent } from './day-page.component';

const sheet = (id: string, teamName: string | null, canChange: boolean) => ({ day: { id, day: '2026-12-23', authorName: 'Personne ' + id, note: null, version: 0, peopleHours: 16, machineHours: 0, canChange,
  teamId: teamName ? 'k-' + id : null, teamName }, works: [], lines: [{ kind: 'PEOPLE', name: 'Poseur', quantity: 2, hours: 8, idleReason: null, fuel: null, article: null, team: null }] });

describe('The day of a chantier with teams (T162)', () => {
  const open = (o: object) => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { can: () => true } },
      { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ projectId: 'p1', day: '2026-12-23' })) } }] });
    const f = TestBed.createComponent(DayPageComponent);
    TestBed.inject(HttpTestingController).expectOne(r => r.url === '/api/site-days/day').flush({ projectId: 'p1', projectName: 'PRJ-A', day: '2026-12-23', works: [], photos: [], deliveries: null, stops: [], sheet: null, others: [], ...o });
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    return { text: el.textContent!.replace(/\s+/g, ' '), links: Array.from(el.querySelectorAll('a')).filter(a => a.href.includes('nouveau=1') && a.href.includes('/fiches?')).map(a => [a.textContent!.trim(), new URL(a.href).searchParams.get('equipe')]) };
  };

  it('shows one block per sheet, and « Changer » only on the sheets this person may change', () => {
    const { text, links } = open({ sheet: sheet('A', null, false), others: [sheet('B', 'Pose A', true)] });
    expect(text).toContain('Tout le chantier');
    expect(text).toContain('Équipe Pose A');
    expect(text).toContain('Fiche écrite par Personne A.');
    expect(text).toContain('Fiche de Pose A écrite par Personne B.');
    expect(text).not.toContain('{{');
    expect(links).toEqual([['Écrire une fiche', null], ['Changer', 'k-B']]);
  });

  it('a chantier without teams looks as before', () => {
    const { text, links } = open({ sheet: sheet('A', null, true) });
    expect(text).not.toContain('Tout le chantier');
    expect(links).toEqual([['Changer la fiche', 'WHOLE']]);
  });
});
