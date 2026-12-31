import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { firstLayers, markersOf, rockTracks } from './map-layers';
import { PlacePage, RockPiece } from './place.api';
import { RockListComponent } from './rock-list.component';
import { mondays, rockTotals } from './rock-words';

/** T399 (docs/modules/place/rocher.md RC8 to RC12): one list, read by the map, by the line and by the page. */
describe('the rock and its four states', () => {
  const points = [{ label: 'P1', pk: 0, lat: 36.8, lng: 10.18 }, { label: 'P2', pk: 100, lat: 36.8009, lng: 10.18 }, { label: 'P3', pk: 200, lat: 36.8018, lng: 10.181 }];
  const piece = (id: string, state: RockPiece['state'], from: number, to: number, more: object = {}): RockPiece => ({
    id, seenId: state === 'SAID' ? null : 's' + id, lineId: 'l1', line: 'Conduite 1', state, from, to, metres: to - from, where: `de P1 + ${from} m à P1 + ${to} m`, said: 20, saidBy: 'Ali Exemple', saidOn: '2026-12-28', measuredBy: state === 'SAID' ? null : 'Sami Exemple',
    measuredOn: state === 'SAID' ? null : '2026-12-29', agent: null, answeredOn: null, reason: null, paper: null, covered: false, why: null, photos: [{ url: '/x', what: 'Début', proof: 'Sans position.' }], ...more });
  const page = (rockPieces: RockPiece[], mayPlan = true) => ({ projectId: 'p1', lines: [{ id: 'l1', name: 'Conduite 1', from: 0, to: 200, points, steps: [] }], rockPieces, mayPlan, spots: [], photos: [], specials: [], position: null }) as unknown as PlacePage;
  const all = [piece('a', 'SAID', 10, 30), piece('b', 'MEASURED', 50, 65), piece('c', 'ACCEPTED', 90, 120, { agent: 'Agent du client', answeredOn: '2026-12-29' }), piece('d', 'REFUSED', 150, 160, { agent: 'Agent du client', answeredOn: '2026-12-29', reason: 'Terrain dur' })];
  const show = (p: PlacePage) => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    const f = TestBed.createComponent(RockListComponent);
    f.componentRef.setInput('page', p);
    f.detectChanges();
    return { f, el: f.nativeElement as HTMLElement };
  };
  const button = (el: HTMLElement, name: string) => Array.from(el.querySelectorAll('button')).filter(b => b.textContent!.trim().startsWith(name));

  it('the metres of the map equal those of the list', () => {
    const p = page(all), onMap = rockTracks(p), length = (id: string) => { const t = onMap.find(x => x.id.startsWith(`l1:${id}:`))!; return t.points.length; };
    expect(rockTotals(p).map(t => [t.state, t.metres])).toEqual([['SAID', 20], ['MEASURED', 15], ['ACCEPTED', 30], ['REFUSED', 10]]);
    expect(onMap.filter(t => t.look === 'rock').length).toBe(all.length);
    expect(length('c')).withContext('it passes P2: the corner of the line is kept').toBe(3);
    const { el } = show(p);
    expect(Array.from(el.querySelectorAll('.key span')).map(x => x.textContent!.trim().replace(/\s+/g, ' '))).toEqual(['Dit 20 m', 'Mesuré 15 m', 'Accepté 30 m', 'Refusé 10 m']);
    expect(Array.from(el.querySelectorAll('article strong')).map(x => x.textContent!.trim())).toEqual(['20 m', '15 m', '30 m', '10 m']);
  });

  it('a state is a colour and a pattern, and a word on the map', () => {
    expect(new Set(rockTracks(page(all)).map(t => t.look)).size).toBe(6);
    expect(markersOf(page(all), ['rock'], 31).map(m => m.say)).toEqual(['Rocher dit, 20 m, de P1 + 10 m à P1 + 30 m', 'Rocher mesuré, 15 m, de P1 + 50 m à P1 + 65 m', 'Rocher accepté, 30 m, de P1 + 90 m à P1 + 120 m', 'Rocher refusé, 10 m, de P1 + 150 m à P1 + 160 m']);
  });

  it('is shown to a person whose choice of layers is from before', () => {
    expect(firstLayers(page(all), 'work')).toEqual(['work', 'rock']);
    expect(firstLayers(page(all), 'work,v2')).toEqual(['work']);
  });

  it('is measured from what the site said', () => {
    const { f, el } = show(page([all[0]]));
    expect(el.textContent).toContain('Dit par Ali Exemple');
    button(el, 'Mesurer')[0].click();
    f.detectChanges(); TestBed.tick(); f.detectChanges();
    button(document.body, 'Enregistrer la mesure')[0].click();
    const sent = TestBed.inject(HttpTestingController).expectOne('/api/places/rocks/measures').request.body;
    expect([sent.piece, sent.from, sent.to]).toEqual(['a', 10, 30]);
  });

  it('is answered with a name, and a refusal with its reason', () => {
    const { f, el } = show(page([all[1]]));
    button(el, 'La réponse du client')[0].click();
    f.detectChanges();
    const type = (id: string, v: string) => { const i = document.getElementById(id) as HTMLInputElement; i.value = v; i.dispatchEvent(new Event('input')); f.detectChanges(); };
    const save = () => { button(document.body, 'Enregistrer la réponse')[0].click(); f.detectChanges(); };
    const http = TestBed.inject(HttpTestingController);
    button(document.body, 'Refusé')[0].click(); f.detectChanges();
    type('ra-agent', 'Agent du client');
    save();
    http.expectNone('/api/places/rocks/answers');
    type('ra-why', 'Terrain dur');
    save();
    expect(http.expectOne('/api/places/rocks/answers').request.body instanceof FormData).toBeTrue();
  });

  it('prints the page of a week, this one first', () => {
    expect(mondays('2026-12-31', 2)).toEqual(['2026-12-28', '2026-12-21']);
    expect(show(page(all)).el.querySelector<HTMLAnchorElement>('a.pdf')!.href).toContain('/api/places/rocks/page?projectId=p1&day=');
  });

  it('gives no button to who only reads', () => { expect(show(page(all, false)).el.querySelectorAll('article button').length).toBe(0); });
});
