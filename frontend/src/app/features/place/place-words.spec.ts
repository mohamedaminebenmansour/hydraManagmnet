import { EveningSite, LinePoint, Piece, Structure, WorkLine } from './place.api';
import { fit, project, scale, tilesFor, unproject } from './mercator';
import { closedSay, levelsSay, pointsText, alertLine, eveningSay, eveningText, newsSay, nextStep, nothingNew, pkSay, placeSay, reached, readSpot, ring, siteText, span, stepSay, structureSay, ticks, waitSay, workSay } from './place-words';

const site = (over: Partial<EveningSite> = {}): EveningSite => ({ projectId: 'p', name: 'PRJ-A', news: true, lastNews: '2026-12-27T15:00:00Z', sheet: true, people: 6, hours: 48, works: [], photos: 0, deliveries: [], voices: null, alerts: [], more: 0, waiting: [], ...over });
const point = (label: string, pk: number): LinePoint => ({ label, pk, lat: null, lng: null });
const line = (n: number): WorkLine => ({ id: 'l', name: 'T1', from: 0, to: (n - 1) * 50, points: Array.from({ length: n }, (_, i) => point(`P${i + 1}`, i * 50)), steps: [], started: false, version: 0 });
const piece = (id: string, over: Partial<Piece> = {}): Piece => ({ id, label: id, kind: 'WALL', level: 1, steelKg: 100, formM2: 10, concreteM3: 2, steps: [], below: [], ...over });
const done = (step: 'STEEL' | 'FORM' | 'POUR' | 'DONE') => ({ id: step, step, day: '2026-12-26', who: 'MO-A', photo: null, why: null, mine: false });

describe('« Ce soir » in words', () => {
  it('says « environ » for what was seen, never for what was measured', () => {
    expect(workSay({ what: 'Pose, T1', quantity: 60, unit: 'm', exact: false })).toBe('Pose, T1 : environ 60 m');
    expect(workSay({ what: 'Pose', quantity: 58.5, unit: 'ML', exact: true })).toBe('Pose : 58,5 ML');
  });

  it('says who closed the day, on the page and in the text (T374)', () => {
    const s = site({ closed: { by: 'MO-A', at: '2026-12-29T16:42:00Z' } });
    expect(closedSay(s)).toBe('Journée fermée par MO-A à 17:42');
    expect(siteText(s, '2026-12-29')).toContain('Journée fermée par MO-A à 17:42.');
    expect(closedSay(site())).toBe('');
  });

  it('says the silence, and since when', () => {
    expect(newsSay(site(), '2026-12-27')).toBe('');
    expect(newsSay(site({ news: false, lastNews: '2026-12-26T10:00:00Z' }), '2026-12-27')).toBe('Aucune nouvelle. La dernière : hier');
    expect(newsSay(site({ news: false, lastNews: '2026-12-22T10:00:00Z' }), '2026-12-27')).toBe('Aucune nouvelle depuis 5 jours');
    expect(newsSay(site({ news: false, lastNews: null }), '2026-12-27')).toBe('Aucune nouvelle pour l\'instant');
    expect(eveningSay({ day: '2026-12-27', today: true, total: 3, silent: 1, sites: [] })).toBe('1 chantier sur 3 sans nouvelle');
  });

  it('writes a text to paste, without an empty line for what did not happen', () => {
    const s = site({ works: [{ what: 'Pose, T1', quantity: 60, unit: 'm', exact: false }], alerts: [{ kind: 'STOCK', id: 'i', what: 'Tube 110', days: 2, late: false }] });
    expect(siteText(s, '2026-12-27')).toBe('*PRJ-A*\nPrésents : 6 personnes, 48 h\n• Pose, T1 : environ 60 m\n! Tube 110, il reste environ 2 jours');
    expect(eveningText({ day: '2026-12-27', today: true, total: 1, silent: 0, sites: [s] }).startsWith('Chantiers, 27/12/2026\n\n*PRJ-A*')).toBeTrue();
  });

  it('opens each alert where it is solved, and says who waits with facts', () => {
    expect(alertLine({ kind: 'MACHINE', id: 'm1', what: 'Pelle 1', days: 3, late: false })).toEqual(jasmine.objectContaining({ link: '/engins/m1', say: 'en panne depuis 3 jours' }));
    expect(alertLine({ kind: 'STOCK', id: 'i', what: 'Tube', days: 0, late: false }).say).toBe('il reste moins d\'un jour');
    const wait = { id: 'w', who: 'ST-1', what: 'Tube, 40 ML', asked: '2026-12-20', answered: null, needed: null, turn: 'DECIDE' as const, days: 7 };
    expect(waitSay(wait)).toBe('demandé le 20/12/2026, sans réponse depuis 7 jours');
    expect(waitSay({ ...wait, answered: '2026-12-22', turn: 'SERVE', days: 5 })).toBe('demandé le 20/12/2026, accepté le 22/12/2026, pas encore livré (5 jours)');
  });
});

describe('a line in words', () => {
  it('speaks in points', () => {
    const pts = line(5).points;
    expect(pkSay(1352)).toBe('1+352');
    expect(placeSay(pts, 100)).toBe('P3');
    expect(placeSay(pts, 108)).toBe('P3 + 8 m');
  });

  it('says « rien de nouveau » when the same place is said twice, not that the person is wrong', () => {
    expect(nothingNew(false)).toContain('Rien de nouveau');
    expect(nothingNew(true)).toContain('avant le début');
  });

  it('says seen, measured and accepted apart', () => {
    expect(stepSay({ label: 'Pose', seen: 100, today: 20, pending: 0, accepted: 50, next: 100, parts: [] }, line(5))).toBe('environ 100 m sur 200 m · dont 20 m aujourd\'hui · 50 m mesurés et acceptés');
    expect(stepSay({ label: 'Pose', seen: 0, today: 0, pending: 0, accepted: 0, next: 0, parts: [] }, line(5))).toBe('pas commencé');
  });

  it('stays inside the strip, and never writes more marks than fit', () => {
    expect(span(line(5), 50, 100)).toEqual({ left: 25, width: 25 });
    const marks = ticks(line(80), 9);
    expect(marks.length).toBeLessThan(11);
    expect([marks[0].label, marks.at(-1)!.label]).toEqual(['P1', 'P80']);
  });
});

describe('a structure in its pieces', () => {
  it('proposes the step after the furthest one', () => {
    expect(nextStep(piece('a'))).toBe('STEEL');
    expect(nextStep(piece('a', { steps: [done('STEEL'), done('FORM')] }))).toBe('POUR');
    expect(reached(piece('a', { steps: [done('POUR')] }))).toBe('POUR');
    expect(nextStep(piece('a', { steps: [done('DONE')] }))).toBeNull();
  });

  it('counts what is poured from the plan, and draws one part for each piece of wall', () => {
    const s: Structure = { id: 's', ouvrageId: 'o', name: 'R1', shape: 'ROUND', version: 0, pieces: [piece('Radier', { kind: 'BASE', level: 0, steps: [done('STEEL'), done('POUR')] }), piece('V1'), piece('V2'), piece('V3', { level: 2 })] };
    expect(structureSay(s)).toBe('1 sur 4 morceaux coulés · 2 m³ de béton sur 8 · 100 kg d\'acier posés sur 400');
    expect(ring(s).map(r => r.piece.id)).toEqual(['Radier', 'V1', 'V2', 'V3']);
  });
});

describe('a map without a library', () => {
  it('reads the two numbers however they were copied', () => {
    expect(readSpot('36.8065, 10.1815')).toEqual({ lat: 36.8065, lng: 10.1815 });
    expect(readSpot('36,8065 ; 10,1815')).toEqual({ lat: 36.8065, lng: 10.1815 });
    expect(readSpot('36,8065 10,1815')).toEqual({ lat: 36.8065, lng: 10.1815 });
    expect(readSpot('36.8065,10.1815')).toEqual({ lat: 36.8065, lng: 10.1815 });
    expect(readSpot('Tunis')).toBeNull();
    expect(readSpot('36.8')).toBeNull();
  });

  it('goes to a pixel and back, and holds every place it must show', () => {
    const p = { lat: 36.8, lng: 10.18 }, back = unproject(project(p, 17), 17);
    expect(back.lat).toBeCloseTo(p.lat, 6);
    expect(back.lng).toBeCloseTo(p.lng, 6);
    const places = [p, { lat: 36.81, lng: 10.2 }], f = fit(places, 800, 500)!, c = project(f.center, f.zoom);
    for (const x of places) { const q = project(x, f.zoom); expect(Math.abs(q.x - c.x)).toBeLessThan(400); expect(Math.abs(q.y - c.y)).toBeLessThan(250); }
    expect(fit([], 800, 500)).toBeNull();
  });

  it('says a length that is right on the ground', () => {
    const s = scale(36.8, 17), east = unproject({ x: project({ lat: 36.8, lng: 10 }, 17).x + s.width, y: project({ lat: 36.8, lng: 10 }, 17).y }, 17);
    const metres = (east.lng - 10) * Math.PI / 180 * 6378137 * Math.cos(36.8 * Math.PI / 180);
    expect(metres).toBeCloseTo(s.metres, 0);
    expect(tilesFor({ lat: 36.8, lng: 10.18 }, 17, 512, 512).length).toBeGreaterThanOrEqual(4);
  });

  it('the levels come back in the box with their titles, and are said in one sentence (T361)', () => {
    const levels = [{ ...point('P1', 0), ground: 50.2, pipe: 48.9 }, { ...point('P2', 50), depth: 1.75, diameter: 160 }, point('P3', 90)];
    expect(pointsText(levels).split('\n')).toEqual(["Point\tDistance\tLatitude\tLongitude\tTN\tFil d'eau\tProfondeur\tDiamètre", 'P1\t0\t\t\t50.2\t48.9\t\t', 'P2\t50\t\t\t\t\t1.75\t160', 'P3\t90\t\t\t\t\t\t']);
    expect(pointsText([point('P1', 0), point('P2', 50)])).withContext('a line without levels, as before').toBe('P1\t0\nP2\t50');
    expect([levelsSay(levels), levelsSay([point('P1', 0)])]).toEqual(['Niveaux de 2 points sur 3 : profondeur de 1,30 à 1,75 m.', '']);
  });
});
