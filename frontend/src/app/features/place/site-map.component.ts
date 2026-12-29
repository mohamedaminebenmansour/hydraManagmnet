import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, afterNextRender, computed, effect, inject, input, output, signal, untracked, viewChild } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { IconName } from '@app/shared/ui/icons';
import { CLOSEST, FARTHEST, Place, fit, group, metresOf, project, scale, scaleSay, tilesFor, unproject } from './mercator';

export interface Marker extends Place { id: string; icon: IconName; say: string; look: 'new' | 'week' | 'old' | 'bad' | 'info' | 'ok' | 'wait' | 'site' }
/** T399: the rock is told by its black edge; its state by a colour and by a pattern: dots, dashes, dash and dot, full. */
export type RockLook = 'rock' | 'rock-under' | 'rock-said' | 'rock-measured' | 'rock-refused' | 'rock-accepted';
export interface Track { id: string; points: Place[]; look: 'plan' | 'seen' | 'done' | 'hole' | RockLook }

/** A group has the colour of what must be seen first. */
const WORST: Marker['look'][] = ['bad', 'wait', 'info', 'new', 'week', 'old', 'ok', 'site'];

/**
 * T250: a small map without a library: photos, messages and lines at their place. Streets behind it only when the company chose it (OpenStreetMap, its name always written);
 * without them, a plain ground with its scale is enough to see what is beside what. Everything on it is also in the list under it.
 */
@Component({
  selector: 'app-site-map',
  imports: [ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div #box class="map" [class.aim]="aiming()" role="application" tabindex="0" aria-label="Carte du chantier. Flèches pour bouger, plus et moins pour changer la taille."
         (pointerdown)="down($event)" (pointermove)="move($event)" (pointerup)="up($event)" (pointercancel)="drag = null" (wheel)="wheel($event)" (keydown)="key($event)">
      @if (background()) { @for (t of tiles(); track t.key) { <img [src]="t.url" [style.left.px]="t.left" [style.top.px]="t.top" width="256" height="256" alt="" draggable="false" referrerpolicy="strict-origin-when-cross-origin" /> } }
      <svg aria-hidden="true">@for (t of paths(); track t.id) { <polyline [attr.points]="t.points" [attr.class]="t.look" /> }</svg>
      @for (m of placed(); track m.id) {
        <button type="button" [class]="'pin ' + m.look" [class.on]="m.on" [class.many]="m.n > 1" [style.left.px]="m.x" [style.top.px]="m.y" [attr.aria-label]="m.say" [title]="m.say" (pointerdown)="$event.stopPropagation()" (click)="open(m.ids)">
          @if (m.n > 1) { <b>{{ m.n }}</b> } @else { <hydra-icon [name]="m.icon" /> }</button>
      }
      @if (target(); as t) { <span class="target" [style.left.px]="t.x" [style.top.px]="t.y"><hydra-icon name="here" /></span> }
      <span class="scale" [style.width.px]="ruler().width">{{ ruler().say }}</span>
      @if (background()) { <a class="credit" href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">© OpenStreetMap</a> }
    </div>
    <div class="acts">
      <hydra-button label="Plus près" [disabled]="zoom() >= max" (press)="near(1)" /><hydra-button label="Plus loin" [disabled]="zoom() <= min" (press)="near(-1)" />
      <hydra-button kind="quiet" icon="map" label="Tout voir" (press)="all()" />
    </div>
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); }
    .map { position: relative; height: clamp(300px, 52vh, 520px); overflow: hidden; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-brand-50, var(--hy-ground)); cursor: grab; touch-action: none; user-select: none; }
    .map:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .aim { cursor: crosshair; outline: 3px solid var(--hy-focus); }
    img { position: absolute; max-width: none; }
    svg { position: absolute; inset: 0; width: 100%; height: 100%; pointer-events: none; }
    polyline { fill: none; stroke-linecap: round; stroke-linejoin: round; }
    .plan { stroke: var(--hy-ink-2); stroke-width: 4; stroke-opacity: .55; }
    .seen { stroke: var(--hy-brand); stroke-width: 7; }
    .done { stroke: var(--hy-ok); stroke-width: 7; }
    .hole { stroke: var(--hy-wait); stroke-width: 7; stroke-dasharray: 1 11; }
    .rock { stroke: var(--hy-ink); stroke-width: 15; stroke-linecap: butt; } .rock-under { stroke: var(--hy-surface); stroke-width: 10; stroke-linecap: butt; }
    .rock-said, .rock-measured, .rock-refused, .rock-accepted { stroke-width: 10; stroke-linecap: butt; }
    .rock-said { stroke: var(--hy-ink-2); stroke-dasharray: 4 6; } .rock-measured { stroke: var(--hy-wait); stroke-dasharray: 16 6; } .rock-refused { stroke: var(--hy-bad); stroke-dasharray: 12 4 3 4; } .rock-accepted { stroke: var(--hy-ok); }
    .pin { position: absolute; display: grid; place-items: center; width: 34px; height: 34px; margin: -17px 0 0 -17px; padding: 0; border: 2px solid var(--hy-surface); border-radius: 50%; background: var(--hy-brand); color: var(--hy-on-brand);
      box-shadow: var(--hy-shadow); cursor: pointer; font-size: var(--hy-text); }
    .aim .pin { pointer-events: none; }
    .pin:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    .on { z-index: 2; transform: scale(1.3); }
    .week { background: var(--hy-surface); border-color: var(--hy-brand); color: var(--hy-brand-strong); }
    .old { background: var(--hy-surface); border-color: var(--hy-field-line); color: var(--hy-ink-2); }
    .bad { background: var(--hy-bad); border-radius: var(--hy-r-s); } .info { background: var(--hy-info); border-radius: var(--hy-r-s); } .ok { background: var(--hy-ok); border-radius: var(--hy-r-s); }
    .wait { background: var(--hy-wait); border-radius: var(--hy-r-s); }
    .site { background: var(--hy-ink); }
    .many { width: 40px; height: 40px; margin: -20px 0 0 -20px; border-width: 3px; border-radius: 50%; } .many b { font-size: var(--hy-text); }
    .target { position: absolute; margin: -30px 0 0 -13px; color: var(--hy-bad); font-size: var(--hy-title); pointer-events: none; }
    .scale { position: absolute; left: var(--hy-3); bottom: var(--hy-3); padding: 0 0 2px; border: solid var(--hy-ink); border-width: 0 2px 2px; background: var(--hy-surface); color: var(--hy-ink); font-size: var(--hy-text-s); font-weight: 600; text-align: center; pointer-events: none; }
    .credit { position: absolute; right: 0; bottom: 0; padding: 2px var(--hy-2); background: var(--hy-surface); color: var(--hy-ink); font-size: var(--hy-text-s); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class SiteMapComponent {
  readonly markers = input.required<Marker[]>();
  readonly tracks = input<Track[]>([]);
  /** Shown when there is nothing else on the map. */
  readonly start = input<Place | null>(null);
  readonly background = input(false);
  readonly chosen = input('');
  /** The next touch says a place. */
  readonly aiming = input(false);
  readonly aimed = input<Place | null>(null);
  readonly pick = output<string>();
  /** Points at the same place, or already at the closest view: the page shows their list. */
  readonly several = output<string[]>();
  /** A touch on the ground: the place, and the metres under a finger. */
  readonly ground = output<{ at: Place; reach: number }>();
  readonly touched = output<Place>();

  private readonly box = viewChild.required<ElementRef<HTMLElement>>('box');
  private readonly size = signal({ w: 0, h: 0 });
  private readonly center = signal<Place>({ lat: 36.8, lng: 10.18 });
  protected readonly zoom = signal(16);
  protected readonly max = CLOSEST;
  protected readonly min = FARTHEST;
  protected drag: { x: number; y: number; from: { x: number; y: number }; far: boolean } | null = null;
  private fitted = '';

  private readonly corner = computed(() => { const c = project(this.center(), this.zoom()), s = this.size(); return { x: c.x - s.w / 2, y: c.y - s.h / 2 }; });
  private at(p: Place): { x: number; y: number } { const q = project(p, this.zoom()), c = this.corner(); return { x: Math.round(q.x - c.x), y: Math.round(q.y - c.y) }; }
  /** CA3: grouped once for a zoom, then only what is in the window is drawn. The site itself never hides in a group. */
  private readonly groups = computed(() => { const alone = this.markers().filter(m => m.id === 'site'); return [...alone.map(m => ({ ...project(m, this.zoom()), items: [m] })), ...group(this.markers().filter(m => m.id !== 'site'), this.zoom())]; });
  protected readonly placed = computed(() => {
    const c = this.corner(), s = this.size(), chosen = this.chosen();
    return this.groups().map(g => {
      const worst = [...g.items].sort((a, b) => WORST.indexOf(a.look) - WORST.indexOf(b.look))[0], n = g.items.length;
      return { id: g.items[0].id, ids: g.items.map(i => i.id), n, icon: worst.icon, look: worst.look, on: g.items.some(i => i.id === chosen), x: Math.round(g.x - c.x), y: Math.round(g.y - c.y), say: n > 1 ? `${n} choses ici : toucher pour voir` : worst.say };
    }).filter(m => m.x > -20 && m.y > -20 && m.x < s.w + 20 && m.y < s.h + 20);
  });
  protected readonly paths = computed(() => this.tracks().map(t => ({ id: t.id, look: t.look, points: t.points.map(p => { const a = this.at(p); return `${a.x},${a.y}`; }).join(' ') })));
  protected readonly target = computed(() => { const a = this.aimed(); return a ? this.at(a) : null; });
  protected readonly tiles = computed(() => this.size().w ? tilesFor(this.center(), this.zoom(), this.size().w, this.size().h) : []);
  protected readonly ruler = computed(() => { const s = scale(this.center().lat, this.zoom()); return { width: s.width, say: scaleSay(s.metres) }; });

  constructor() {
    const gone = inject(DestroyRef);
    afterNextRender(() => {
      const el = this.box().nativeElement, look = new ResizeObserver(() => this.size.set({ w: el.clientWidth, h: el.clientHeight }));
      look.observe(el);
      gone.onDestroy(() => look.disconnect());
    });
    // Another chantier: the map goes there. A photo that arrives later does not move what the person looks at.
    effect(() => {
      const key = JSON.stringify([this.start(), this.tracks().map(t => t.id.split(':')[0]), this.markers().length ? this.markers()[0].id : '']), ready = this.size().w > 0;
      if (ready && key !== this.fitted) { this.fitted = key; untracked(() => this.all()); }
    });
  }

  protected all(): void {
    const start = this.start(), places = [...this.markers(), ...this.tracks().flatMap(t => t.points), ...(start ? [start] : [])], f = fit(places, this.size().w, this.size().h);
    if (f) { this.center.set(f.center); this.zoom.set(f.zoom); }
  }
  /** A group opens by going nearer; when that cannot part it, its list is shown. */
  protected open(ids: string[]): void {
    if (ids.length === 1) return this.pick.emit(ids[0]);
    const inside = this.markers().filter(m => ids.includes(m.id)), f = fit(inside, this.size().w, this.size().h), next = f ? Math.min(CLOSEST, Math.max(f.zoom, this.zoom() + 1)) : CLOSEST;
    if (this.zoom() >= CLOSEST || group(inside, CLOSEST).length === 1) return this.several.emit(ids);
    this.center.set(f!.center);
    this.zoom.set(next);
  }
  protected near(n: number, x = this.size().w / 2, y = this.size().h / 2): void {
    const next = Math.max(FARTHEST, Math.min(CLOSEST, this.zoom() + n)), here = this.place(x, y);
    if (next === this.zoom()) return;
    const p = project(here, next);
    this.zoom.set(next);
    this.center.set(unproject({ x: p.x - x + this.size().w / 2, y: p.y - y + this.size().h / 2 }, next));
  }
  private place(x: number, y: number): Place { const c = this.corner(); return unproject({ x: c.x + x, y: c.y + y }, this.zoom()); }
  private shift(x: number, y: number): void { const c = project(this.center(), this.zoom()); this.center.set(unproject({ x: c.x + x, y: c.y + y }, this.zoom())); }

  protected down(e: PointerEvent): void { this.drag = { x: e.clientX, y: e.clientY, from: project(this.center(), this.zoom()), far: false }; this.box().nativeElement.setPointerCapture(e.pointerId); }
  protected move(e: PointerEvent): void {
    const d = this.drag;
    if (!d) return;
    const x = e.clientX - d.x, y = e.clientY - d.y;
    d.far ||= Math.hypot(x, y) > 6;                                              // a finger is never perfectly still
    if (d.far) this.center.set(unproject({ x: d.from.x - x, y: d.from.y - y }, this.zoom()));
  }
  protected up(e: PointerEvent): void {
    const still = this.drag && !this.drag.far, r = this.box().nativeElement.getBoundingClientRect();
    this.drag = null;
    if (!still) return;
    const at = this.place(e.clientX - r.left, e.clientY - r.top);
    if (this.aiming()) this.touched.emit(at); else this.ground.emit({ at, reach: metresOf(at.lat, this.zoom()) * 18 });
  }
  protected wheel(e: WheelEvent): void {
    if (!e.ctrlKey && document.activeElement !== this.box().nativeElement) return;   // the page keeps its scroll until the map is chosen
    e.preventDefault();
    const r = this.box().nativeElement.getBoundingClientRect();
    this.near(e.deltaY < 0 ? 1 : -1, e.clientX - r.left, e.clientY - r.top);
  }
  protected key(e: KeyboardEvent): void {
    if (e.target !== this.box().nativeElement) return;
    const step = 60, act: Record<string, () => void> = { ArrowLeft: () => this.shift(-step, 0), ArrowRight: () => this.shift(step, 0), ArrowUp: () => this.shift(0, -step), ArrowDown: () => this.shift(0, step), '+': () => this.near(1), '-': () => this.near(-1),
      Enter: () => { if (this.aiming()) this.touched.emit(this.center()); } };
    if (act[e.key]) { e.preventDefault(); act[e.key](); }
  }
}
