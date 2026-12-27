import { freshness, ticketTone } from './place-words';
import { arrivalSay } from './problem-words';
import { MapMessage, MapPhoto, PlacePage, Special, WorkLine } from './place.api';
import type { Marker, Track } from './site-map.component';
import { Place } from './mercator';

/** T274 (docs/modules/place/carte.md): what the map shows, by layers. Pure: the page keeps the choices, the map draws. */
export type Layer = 'work' | 'problems' | 'photos' | 'specials' | 'messages';
export const LAYERS: { key: Layer; label: string }[] = [{ key: 'work', label: 'Avancement' }, { key: 'problems', label: 'Problèmes' }, { key: 'specials', label: 'À préparer' }, { key: 'photos', label: 'Photos' }, { key: 'messages', label: 'Messages' }];

const KEY = 'hydra.map.layers';
const isProblem = (m: MapMessage) => m.type === 'PROBLEME' || m.type === 'RESERVE';

/** Position of a distance on the line, or null. */
export function placeAt(l: WorkLine, pk: number): Place | null {
  const i = Math.max(1, l.points.findIndex(p => p.pk >= pk - 0.01)), a = l.points[i - 1], b = l.points[i];
  if (!a || !b || a.lat === null || a.lng === null || b.lat === null || b.lng === null) return null;
  const t = Math.max(0, Math.min(1, (pk - a.pk) / (b.pk - a.pk || 1)));
  return { lat: a.lat + t * (b.lat - a.lat), lng: a.lng + t * (b.lng - a.lng) };
}

export function counts(p: PlacePage): Record<Layer, number> {
  const spots = p.spots ?? [];
  return { work: p.lines.filter(l => l.points.some(x => x.lat !== null)).length, problems: spots.filter(isProblem).length, messages: spots.filter(m => !isProblem(m)).length, photos: p.photos.length, specials: p.specials.filter(s => s.lineId).length };
}

/** CA2: closed the first time when there are too many to be read. The choice of the person is kept on this device. */
export function firstLayers(p: PlacePage, kept: string | null = localStorage.getItem(KEY)): Layer[] {
  const known = LAYERS.map(l => l.key);
  if (kept !== null) return kept.split(',').filter((k): k is Layer => known.includes(k as Layer));
  const n = counts(p);
  return known.filter(k => k !== 'photos' && k !== 'messages' || n[k] <= 40);
}
export function keepLayers(open: readonly Layer[]): void { try { localStorage.setItem(KEY, open.join(',')); } catch { /* a private window keeps nothing */ } }

const photo = (p: MapPhoto): Marker => ({ id: p.entryId, lat: p.lat, lng: p.lng, icon: 'photo', look: freshness(p.at), say: `Photo de ${p.who}${p.title ? ' : ' + p.title : ''}` });
const message = (m: MapMessage): Marker => ({ id: m.ticketId, lat: m.lat, lng: m.lng, icon: isProblem(m) ? 'problem' : 'claim', look: ticketTone(m) as 'bad' | 'info' | 'ok', say: `${isProblem(m) ? 'Problème' : 'Message'} : ${m.title}` });
function special(s: Special, lines: readonly WorkLine[]): Marker[] {
  const l = lines.find(x => x.id === s.lineId), at = l && placeAt(l, (s.from! + s.to!) / 2);
  return at ? [{ id: s.id, ...at, icon: 'start', look: s.ready === s.needs.length ? 'ok' : s.state === 'THERE' ? 'bad' : 'wait', say: `${s.kind} ${s.where}. ${arrivalSay(s)}` }] : [];
}

/** days: how old a photo or a solved problem may be. */
export function markersOf(p: PlacePage, open: readonly Layer[], days: number, now = Date.now()): Marker[] {
  const young = (at: string) => now - Date.parse(at) < days * 86_400_000, on = (l: Layer) => open.includes(l), spots = p.spots ?? [];
  return [
    ...(p.position ? [{ id: 'site', ...p.position, icon: 'site' as const, look: 'site' as const, say: 'Le chantier' }] : []),
    ...(on('problems') ? spots.filter(m => isProblem(m) && (m.open || young(m.at))).map(message) : []),
    ...(on('specials') ? p.specials.flatMap(s => special(s, p.lines)) : []),
    ...(on('messages') ? spots.filter(m => !isProblem(m) && (m.open || young(m.at))).map(message) : []),
    ...(on('photos') ? p.photos.filter(x => young(x.at)).map(photo) : []),
  ];
}

/** CA6: the plan in grey, then the step chosen: seen, measured, and what was left behind. A line without positions is not drawn. */
export function tracksOf(l: WorkLine, step: string): Track[] {
  const pts = l.points.filter(p => p.lat !== null && p.lng !== null).map(p => ({ pk: p.pk, lat: p.lat!, lng: p.lng! }));
  if (pts.length < 2) return [];
  const cut = (from: number, to: number): Place[] => [placeAt(l, from), ...pts.filter(p => p.pk > from && p.pk < to), placeAt(l, to)].filter((x): x is Place => x !== null);
  const best = l.steps.find(s => s.label === step) ?? furthest(l);
  const parts = (best?.parts ?? []).filter(p => p.state !== 'PENDING').map(p => ({ id: `${l.id}:${p.id}`, points: cut(p.from, p.to), look: p.state === 'SEEN' ? 'seen' as const : 'done' as const })).sort((a, b) => b.look.localeCompare(a.look));
  return [{ id: l.id, points: pts, look: 'plan' }, ...parts, ...(best?.holes ?? []).map(h => ({ id: `${l.id}:hole:${h.from}`, points: cut(h.from, h.to), look: 'hole' as const }))];
}
/** The step that went furthest: « Tranchée » on most days. */
export function furthest(l: WorkLine) { return [...l.steps].sort((a, b) => b.seen + b.accepted - a.seen - a.accepted)[0]; }
