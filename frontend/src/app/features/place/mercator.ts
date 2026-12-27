/** The arithmetic of a web map (the projection every tile server uses). Pure: no library, no address. */
export interface Place { lat: number; lng: number }
export interface Pixel { x: number; y: number }
export const TILE = 256, CLOSEST = 19, FARTHEST = 3;

export function project(p: Place, zoom: number): Pixel {
  const size = TILE * 2 ** zoom, s = Math.sin(Math.max(-85, Math.min(85, p.lat)) * Math.PI / 180);
  return { x: (p.lng + 180) / 360 * size, y: (0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI)) * size };
}
export function unproject(p: Pixel, zoom: number): Place {
  const size = TILE * 2 ** zoom, n = Math.PI - 2 * Math.PI * p.y / size;
  return { lat: Math.atan(Math.sinh(n)) * 180 / Math.PI, lng: p.x / size * 360 - 180 };
}

/** Center and zoom that show every place, with a margin. One place alone: near, about 300 m wide. */
export function fit(places: readonly Place[], width: number, height: number): { center: Place; zoom: number } | null {
  if (!places.length) return null;
  const lats = places.map(p => p.lat), lngs = places.map(p => p.lng);
  const box = [{ lat: Math.max(...lats), lng: Math.min(...lngs) }, { lat: Math.min(...lats), lng: Math.max(...lngs) }];
  let zoom = CLOSEST - 1;
  for (; zoom > FARTHEST; zoom--) {
    const a = project(box[0], zoom), b = project(box[1], zoom);
    if (b.x - a.x <= Math.max(40, width - 90) && b.y - a.y <= Math.max(40, height - 90)) break;
  }
  const a = project(box[0], zoom), b = project(box[1], zoom);
  return { center: unproject({ x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 }, zoom), zoom };
}

/** A round length for the scale, and its width in pixels. */
export function scale(lat: number, zoom: number, room = 110): { metres: number; width: number } {
  const one = 40_075_016 * Math.cos(lat * Math.PI / 180) / (TILE * 2 ** zoom), max = one * room, power = 10 ** Math.floor(Math.log10(max)), metres = [5, 2, 1].map(n => n * power).find(n => n <= max) ?? power;
  return { metres, width: metres / one };
}
export const scaleSay = (m: number) => m >= 1000 ? `${m / 1000} km` : `${m} m`;

export interface TileAt { key: string; url: string; left: number; top: number }
export function tilesFor(center: Place, zoom: number, width: number, height: number): TileAt[] {
  const c = project(center, zoom), x0 = c.x - width / 2, y0 = c.y - height / 2, all = 2 ** zoom, out: TileAt[] = [];
  for (let x = Math.floor(x0 / TILE); x * TILE < x0 + width; x++) {
    for (let y = Math.max(0, Math.floor(y0 / TILE)); y * TILE < y0 + height && y < all; y++) {
      const wrapped = ((x % all) + all) % all;
      out.push({ key: `${zoom}/${x}/${y}`, url: `https://tile.openstreetmap.org/${zoom}/${wrapped}/${y}.png`, left: Math.round(x * TILE - x0), top: Math.round(y * TILE - y0) });
    }
  }
  return out;
}

/** CA3: points nearer than a finger become one. In pixels of the world at this zoom, so moving the map changes nothing. */
export const FINGER = 44;
export interface Group<T> { x: number; y: number; items: T[] }
export function group<T extends Place>(items: readonly T[], zoom: number, near = FINGER): Group<T>[] {
  const out: Group<T>[] = [], cells = new Map<string, Group<T>[]>(), cell = (n: number) => Math.floor(n / near);
  for (const item of items) {
    const p = project(item, zoom), cx = cell(p.x), cy = cell(p.y);
    let best: Group<T> | null = null, far = near;
    for (let i = cx - 1; i <= cx + 1; i++) for (let j = cy - 1; j <= cy + 1; j++) for (const g of cells.get(`${i}/${j}`) ?? []) {
      const d = Math.hypot(g.x - p.x, g.y - p.y);
      if (d < far) { best = g; far = d; }
    }
    if (best) { best.items.push(item); continue; }
    const made: Group<T> = { x: p.x, y: p.y, items: [item] }, key = `${cx}/${cy}`;
    out.push(made);
    cells.set(key, [...cells.get(key) ?? [], made]);
  }
  return out;
}

/** Metres of one pixel at this place. */
export const metresOf = (lat: number, zoom: number) => 40_075_016 * Math.cos(lat * Math.PI / 180) / (TILE * 2 ** zoom);

/** Where a touch falls on a line: the distance along it and how far beside. Null: the line has no positions. */
export function alongLine(points: readonly { pk: number; lat: number | null; lng: number | null }[], at: Place): { pk: number; away: number } | null {
  const k = Math.cos(at.lat * Math.PI / 180) * 111_195, m = 111_195;
  let best: { pk: number; away: number } | null = null;
  for (let i = 1; i < points.length; i++) {
    const a = points[i - 1], b = points[i];
    if (a.lat === null || a.lng === null || b.lat === null || b.lng === null) continue;
    const ax = (a.lng - at.lng) * k, ay = (a.lat - at.lat) * m, dx = (b.lng - a.lng) * k, dy = (b.lat - a.lat) * m, all = dx * dx + dy * dy, t = all ? Math.max(0, Math.min(1, -(ax * dx + ay * dy) / all)) : 0;
    const away = Math.hypot(ax + t * dx, ay + t * dy);
    if (!best || away < best.away) best = { pk: a.pk + t * (b.pk - a.pk), away };
  }
  return best;
}
