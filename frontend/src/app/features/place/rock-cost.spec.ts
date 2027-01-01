import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { RockCostComponent } from './rock-cost.component';
import { RockCostPage, RockDay, RockDayKind, RockSide } from './rock-cost.api';
import { figures } from './rock-cost-words';

/** T402 (docs/modules/line/cout-du-rocher.md): rock beside earth, each figure opens its days, and what nobody said is « pas dit ». */
describe('what the rock took', () => {
  const side = (kind: RockDayKind, more: Partial<RockSide> = {}): RockSide => ({ kind, days: 0, metres: 0, perDay: null, hours: null, hoursDays: 0, hoursPerMetre: null, fuel: null, fuelDays: 0, litresPerMetre: null, ...more });
  const day = (d: string, more: Partial<RockDay>): RockDay => ({ day: d, kind: 'ROCK', rock: 0, earth: 0, unsaid: 0, hours: null, fuel: null, noFuel: 0, sheet: false, dug: [], machines: [], ...more });
  const page: RockCostPage = {
    months: ['2026-12'], month: null, noDay: { rock: 12, earth: 0, unsaid: 0 },
    sides: [side('ROCK', { days: 2, metres: 14, perDay: 7, hours: 16, hoursDays: 1, hoursPerMetre: 2, fuel: 60 }), side('EARTH', { days: 1, metres: 40, perDay: 40 }), side('MIXED'), side('UNSAID'), side('NO_METRES')],
    days: [
      day('2026-12-29', { rock: 6, dug: [{ line: 'Conduite 1', where: 'de P1 + 8 m à P1 + 14 m', kind: 'ROCK', metres: 6 }] }),
      day('2026-12-28', { rock: 8, hours: 16, fuel: 60, noFuel: 1, sheet: true, machines: [{ name: 'Brise-roche', count: 1, hours: 8, fuel: null, idle: null, article: null, counted: true }, { name: 'Camion', count: 1, hours: 5, fuel: 30, idle: null, article: 'Transport', counted: false }] }),
      day('2026-12-27', { kind: 'EARTH', earth: 40 }),
    ],
  };
  const show = (answer: RockCostPage | null) => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(RockCostComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('projectId', 'p1');
    f.detectChanges();
    const call = http.expectOne('/api/places/rocks/cost?projectId=p1');
    if (answer) call.flush(answer); else call.flush(null, { status: 500, statusText: 'x' });
    f.detectChanges();
    return { f, http, el: f.nativeElement as HTMLElement };
  };
  const words = (e: Element) => e.textContent!.replace(/\s+/g, ' ').trim();

  it('shows rock beside earth, and never 0 for what was not said', () => {
    const { el } = show(page), cards = Array.from(el.querySelectorAll('article'));
    expect(cards.map(c => c.getAttribute('aria-label'))).toEqual(['Rocher', 'Terre']);
    expect(words(el)).toContain('Un jour de rocher avance de 7 m, un jour de terre de 40 m.');
    expect(words(cards[0])).toContain('dit 1 jour sur 2');
    expect(words(cards[0])).toContain('au moins 60 L');
    expect(words(cards[1])).toContain("Heures d'engins" + 'pas dit');
    expect(words(cards[1])).not.toContain('0 h');
    expect(words(el)).toContain('12 m de rocher');
  });

  it('opens the days behind a figure', () => {
    const { f, el } = show(page);
    (el.querySelectorAll('article')[0].querySelectorAll('button')[2] as HTMLButtonElement).click();
    f.detectChanges(); TestBed.tick(); f.detectChanges();
    const panel = el.querySelector('dialog')!;
    expect(panel.getAttribute('aria-label')).toBe("Heures d'engins, jours de rocher : 16 h");
    expect(Array.from(panel.querySelectorAll('strong')).map(words)).toEqual(['pas dit', '16 h']);
    expect(Array.from(panel.querySelectorAll('li a')).map(a => a.getAttribute('href'))).toEqual(['/fiches/p1/2026-12-29', '/fiches/p1/2026-12-28']);
    expect(words(panel)).toContain('Pas de fiche du jour.');
    expect(words(panel)).toContain('Pas compté : Transport');
  });

  it('a month is asked again', () => {
    const { f, http, el } = show(page), s = el.querySelector('select')!;
    s.value = '2026-12';
    s.dispatchEvent(new Event('change'));
    f.detectChanges(); TestBed.tick();
    http.expectOne('/api/places/rocks/cost?projectId=p1&month=2026-12');
    expect(s.options[1].textContent).toBe('décembre 2026');
  });

  it('days without a metre say no metre, and an error can be tried again', () => {
    expect(figures(side('NO_METRES', { days: 1, hours: 7, hoursDays: 1 })).map(x => x.key)).toEqual(['days', 'hours', 'fuel']);
    expect(words(show(null).el)).toContain('Impossible de lire');
  });
});
