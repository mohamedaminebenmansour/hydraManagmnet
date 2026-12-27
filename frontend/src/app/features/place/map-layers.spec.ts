import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { siteSign } from './evening-map.component';
import { counts, firstLayers, markersOf, placeAt, tracksOf } from './map-layers';
import { CLOSEST, alongLine, group } from './mercator';
import { EveningSite, Look, MapPhoto, PlacePage, Problem, Special, WorkLine } from './place.api';
import { arrivalSay, beforeSay, coverSay, holeSay, instant, lasts, lostSay, problemState, specialState } from './problem-words';
import { Marker, SiteMapComponent } from './site-map.component';

const NOW = Date.parse('2026-12-27T12:00:00Z');
const line = (over: Partial<WorkLine> = {}): WorkLine => ({
  id: 'l', name: 'T1', from: 0, to: 200, started: true, version: 0,
  points: [{ label: 'P1', pk: 0, lat: 36.8, lng: 10.18 }, { label: 'P2', pk: 100, lat: 36.8009, lng: 10.18 }, { label: 'P3', pk: 200, lat: 36.8018, lng: 10.18 }],
  steps: [
    { label: 'Tranchée', seen: 160, today: 0, pending: 0, accepted: 0, next: 200, holes: [{ from: 80, to: 120, metres: 40, since: '2026-12-20', why: 'Rocher' }], parts: [{ id: 'a', state: 'SEEN', from: 0, to: 80, day: '2026-12-19', who: 'MO-A', photo: null, mine: true }, { id: 'b', state: 'SEEN', from: 120, to: 200, day: '2026-12-20', who: 'MO-A', photo: null, mine: true }] },
    { label: 'Pose', seen: 0, today: 0, pending: 0, accepted: 0, next: 0, holes: [], parts: [] },
  ], ...over,
});
const special = (over: Partial<Special> = {}): Special => ({ id: 's', lineId: 'l', kind: 'Rocher', from: 140, to: 160, where: 'de P2 + 40 m à P2 + 60 m', note: null, needs: [{ id: 'n', label: 'Brise-roche', ready: false, who: null }, { id: 'm', label: 'Sable', ready: true, who: 'MO-A' }], ready: 1, state: 'SOON', metres: 140, days: 3, perDay: 50, mine: true, ...over });
const photo = (i: number): MapPhoto => ({ entryId: `p${i}`, url: '/x', lat: 36.8, lng: 10.18, accuracy: 8, at: '2026-12-26T10:00:00Z', who: 'MO-A', title: '' }) as unknown as MapPhoto;
const page = (over: Partial<PlacePage> = {}): PlacePage => ({ projectId: 'p', position: null, photos: [], spots: [], lines: [line()], specials: [special()], ...over }) as unknown as PlacePage;
const problem = (over: Partial<Problem> = {}): Problem => ({ open: false, urgent: false, hours: 20, lostHours: null, cost: null, ...over }) as Problem;

describe('the map with a lot on it', () => {
  it('makes one sign of what is under a finger, and none of what is apart', () => {
    const at = (lat: number) => ({ lat, lng: 10.18 });
    expect(group([at(36.8), at(36.8), at(36.9)], 12).map(g => g.items.length).sort()).toEqual([1, 2]);
    expect(group([at(36.8), at(36.9)], 5).length).toBe(1);
    expect(group([], 12)).toEqual([]);
  });

  it('stays quick with five thousand photos', () => {
    const many = Array.from({ length: 5000 }, (_, i) => ({ lat: 36.8 + (i % 70) / 1000, lng: 10.18 + Math.floor(i / 70) / 1000 })), from = performance.now(), groups = group(many, 14);
    expect(performance.now() - from).toBeLessThan(500);
    expect(groups.reduce((n, g) => n + g.items.length, 0)).withContext('nothing is lost').toBe(5000);
    expect(groups.length).toBeLessThan(1500);
  });

  it('knows the metre touched on a line, and how far beside it', () => {
    const hit = alongLine(line().points, { lat: 36.80045, lng: 10.1801 })!;
    expect(Math.round(hit.pk)).toBe(50);
    expect(Math.round(hit.away)).toBe(9);
    expect(alongLine([{ pk: 0, lat: null, lng: null }, { pk: 5, lat: 1, lng: 1 }], { lat: 1, lng: 1 })).toBeNull();
  });

  it('closes photos and messages the first time when they are too many, then keeps the choice', () => {
    expect(firstLayers(page(), null)).toEqual(['work', 'problems', 'specials', 'photos', 'messages']);
    expect(firstLayers(page({ photos: Array.from({ length: 41 }, (_, i) => photo(i)) }), null)).toEqual(['work', 'problems', 'specials', 'messages']);
    expect(firstLayers(page(), 'photos,gone')).toEqual(['photos']);
    expect(firstLayers(page(), '')).withContext('all closed is a choice too').toEqual([]);
  });

  it('shows a layer or not, an open problem always, a solved one only when it is young', () => {
    const spot = (id: string, open: boolean, at: string, type = 'PROBLEME') => ({ ticketId: id, lat: 36.8, lng: 10.18, title: id, type, open, at, priority: 'NORMAL' });
    const p = page({ photos: [photo(1)], spots: [spot('old-open', true, '2026-10-01T10:00:00Z'), spot('old-solved', false, '2026-10-01T10:00:00Z'), spot('order', true, '2026-12-26T10:00:00Z', 'QUESTION')] as never });
    expect(markersOf(p, ['problems'], 31, NOW).map(m => m.id)).toEqual(['old-open']);
    expect(markersOf(p, ['messages', 'photos'], 31, NOW).map(m => m.id)).toEqual(['order', 'p1']);
    expect(markersOf(p, ['specials'], 31, NOW)[0].say).toContain('Le travail est à 140 m');
    expect(counts(p)).toEqual({ work: 1, problems: 2, messages: 1, photos: 1, specials: 1 });
  });

  it('draws the step chosen with its hole, else the step that went furthest', () => {
    expect(tracksOf(line(), '').map(t => t.look)).toEqual(['plan', 'seen', 'seen', 'hole']);
    expect(tracksOf(line(), 'Pose').map(t => t.look)).toEqual(['plan']);
    expect(placeAt(line(), 50)!.lat).toBeCloseTo(36.80045, 6);
    expect(tracksOf(line({ points: line().points.map(x => ({ ...x, lat: null })) }), '')).toEqual([]);
  });

  it('opens a group by going nearer, and lists what is truly at one place', () => {
    TestBed.configureTestingModule({ imports: [SiteMapComponent], providers: [provideRouter([])] });
    const f = TestBed.createComponent(SiteMapComponent), el: HTMLElement = f.nativeElement, listed: string[][] = [], picked: string[] = [];
    const m = (id: string, look: Marker['look']): Marker => ({ id, lat: 36.8, lng: 10.18, icon: 'photo', look, say: id });
    f.componentRef.setInput('markers', [m('a', 'ok'), m('b', 'bad')]);
    f.componentRef.setInput('start', { lat: 36.8, lng: 10.18 });
    f.componentInstance.several.subscribe(x => listed.push(x));
    f.componentInstance.pick.subscribe(x => picked.push(x));
    f.detectChanges();
    const pins = el.querySelectorAll<HTMLButtonElement>('.pin');
    expect(pins.length).toBe(1);
    expect(pins[0].textContent!.trim()).toBe('2');
    expect(pins[0].className).withContext('the colour of the worst').toContain('bad');
    pins[0].click();
    expect(listed).toEqual([['a', 'b']]);
    expect(picked).toEqual([]);
    expect(CLOSEST).toBeGreaterThan(15);
  });
});

describe('the words of the problems and of the order', () => {
  it('says durations as people do', () => {
    expect([0.5, 5, 47, 72].map(lasts)).toEqual(['moins d\'une heure', '5 h', '47 h', '3 jours']);
    expect(problemState(problem())).toBe('Réglé en 20 h');
    expect(problemState(problem({ open: true, hours: 72 }))).toBe('Ouvert depuis 3 jours');
  });

  it('never says zero for what nobody knows', () => {
    expect(lostSay(problem())).toBe('');
    expect(lostSay(problem({ lostHours: 12, cost: 350 }))).toBe('12 h perdues, environ 350 TND');
    expect(lostSay(problem({ lostHours: 0 }))).toBe('0 h perdues');
  });

  it('says once what comes before, and what is about to be covered', () => {
    const look: Look = { from: 0, to: 100, added: 100, before: [{ step: 'Tranchée', metres: 60, where: 'de P1 à P2' }], tests: [{ step: 'Essai', metres: 100, where: 'de P1 à P2' }], photos: [{ step: 'Pose', metres: 50, where: 'de P1 à P2' }], hole: null, rule: 'WARN' };
    expect(beforeSay(look)).toBe('Tranchée de P1 à P2 (60 m)');
    expect(coverSay(look)).toEqual(['« Essai » pas encore noté de P1 à P2 (100 m)', 'Pas de photo de l\'étape « Pose » de P1 à P2 (50 m)']);
    expect(holeSay(line().points, { from: 80, to: 120, metres: 40, since: '', why: null })).toBe('40 m laissés de P1 + 80 m à P2 + 20 m');
  });

  it('says when the work arrives, and with which speed', () => {
    expect(arrivalSay(special())).toBe('Le travail est à 140 m, environ dans 3 jours de travail (50 m par jour)');
    expect(arrivalSay(special({ days: null, perDay: null }))).toBe('Le travail est à 140 m');
    expect(arrivalSay(special({ state: 'THERE' }))).toBe('Le travail y est, et tout n\'est pas prêt');
    expect(arrivalSay(special({ state: 'FAR', metres: null }))).toBe('Le travail n\'a pas commencé sur cette ligne');
    expect(specialState(special())).toBe('1 prêt sur 2');
    expect(specialState(special({ ready: 2 }))).toBe('Prêt');
  });

  it('speaks of the level under for a piece of a reservoir, and never puts it on the map of a line', () => {
    const wall = special({ lineId: null, pieceId: 'c', from: null, to: null, metres: null, days: null, perDay: null, where: 'Réservoir, Voile 2', state: 'SOON' });
    expect(arrivalSay(wall)).toBe('Le travail peut arriver ici maintenant');
    expect(arrivalSay({ ...wall, state: 'FAR' })).toBe('Rien n\'a commencé juste dessous');
    expect(arrivalSay({ ...wall, state: 'THERE' })).toContain('tout n\'est pas prêt');
    expect(arrivalSay({ ...wall, state: 'THERE', ready: 2 })).toBe('Le travail a commencé ici');
    const p = page({ specials: [special(), wall] });
    expect(counts(p).specials).toBe(1);
    expect(markersOf(p, ['specials'], 31, NOW).length).toBe(1);
  });

  it('reads an hour of Tunis', () => {
    expect(instant('2026-12-27', '14:30')).toBe('2026-12-27T13:30:00.000Z');
    expect(instant('2026-12-27', '9h')).toBe('2026-12-27T08:00:00.000Z');
    expect(instant('2026-12-27', '')).toBe('2026-12-27T11:00:00.000Z');
    expect(instant('2026-12-27', '25:00')).toBeNull();
    expect(instant('', '14:30')).toBeNull();
  });

  it('gives one sign to each chantier in the evening', () => {
    const site = (over: Partial<EveningSite>) => ({ name: 'PRJ-A', news: true, alerts: [], waiting: [], more: 0, ...over }) as unknown as EveningSite;
    expect(siteSign(site({ alerts: [{} as never] })).look).toBe('bad');
    expect(siteSign(site({ news: false })).look).toBe('old');
    expect(siteSign(site({})).look).toBe('info');
    expect(siteSign(site({ alerts: [{} as never] })).say).toBe('PRJ-A : 1 chose à regarder');
  });
});
