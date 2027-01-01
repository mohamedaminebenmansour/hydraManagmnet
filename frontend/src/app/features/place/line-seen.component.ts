import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal, untracked, viewChild } from '@angular/core';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, catchError, debounceTime, of, switchMap } from 'rxjs';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { GroundChoiceComponent } from './ground-choice.component';
import { Near, Look, PlaceApi, WorkLine } from './place.api';
import { beforeSay, coverSay, holeSay } from './problem-words';
import { nothingNew, num, placeSay, qty } from './place-words';

/** T253 « Jusqu'où ? »: the step, the place, done. The photo of the day or the phone proposes the place; the person says yes. It starts where this step stopped last time. */
@Component({
  selector: 'app-line-seen',
  imports: [ArabicComponent, ButtonComponent, DatePipe, FieldComponent, GroundChoiceComponent, IconComponent, PanelComponent, PhotosComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Jusqu'où ?" [(open)]="open" [dirty]="to() !== null">
      @if (line(); as l) {
        <div class="form">
          @if (lines().length > 1) { <hydra-field label="Ligne" for="ls-line"><select #w id="ls-line" class="hy-input" (change)="other(w.value)">@for (x of lines(); track x.id) { <option [value]="x.id" [selected]="x.id === l.id">{{ x.name }}</option> }</select></hydra-field> }
          <div role="radiogroup" aria-label="Étape" class="steps">@for (s of l.steps; track s.label) { <button type="button" role="radio" [attr.aria-checked]="s.label === step()" [class.on]="s.label === step()" (click)="choose(s.label)">{{ s.label }}<hydra-ar [of]="s.label" /></button> }</div>
          @if (near().length) {
            <section aria-label="Proposé"><h3>Proposé</h3>
              @for (p of near(); track p.entryId ?? 'me') {
                <button type="button" class="near" [class.on]="picked() === p" [attr.aria-pressed]="picked() === p" (click)="take(p)">
                  @if (p.photo) { <img [src]="p.photo" alt="" loading="lazy" /> } @else { <hydra-icon name="here" /> }
                  <span><b>{{ p.words }}</b><small>{{ p.photo ? 'Photo du ' + (p.at | date: 'dd/MM, HH:mm') : 'Où vous êtes' }}, à {{ p.away }} m de la ligne</small></span></button>
              }</section>
          }
          <hydra-button icon="here" label="Où je suis" [busy]="looking()" (press)="here()" />
          @if (length() !== null) { <p class="say" [class.bad]="length()! <= 0" role="status">{{ length()! > 0 ? 'Environ ' + metres(length()!) + ' m de ' + step().toLowerCase() + ', de ' + place(start()) + ' à ' + place(to()!) : nothingNew(from() !== null) }}</p> }
          @if (asksGround() && length()! > 0) { <app-ground-choice [from]="start()" [to]="to()!" [points]="l.points" /> }
          @if (look(); as k) {
            @if (k.before.length) { <label class="told"><input #b type="checkbox" [checked]="withBefore()" (change)="withBefore.set(b.checked)" /><span><b>Dire fait aussi ce qui vient avant</b><small>{{ before(k) }}</small></span></label> }
            @if (k.hole; as h) {
              <section class="told hole" role="status"><span><b>Un trou reste derrière : {{ holes(h) }}</b><small>HYDRA le garde en vue. Pourquoi ? (si vous le savez)</small>
                <span class="why">@for (r of jumps(); track r) { <button type="button" [attr.aria-pressed]="why() === r" [class.on]="why() === r" (click)="why.set(why() === r ? '' : r)">{{ r }}</button> }</span></span></section>
            }
            @if (cover(k).length && k.rule) {
              <section class="told cover" role="status"><span><b>Avant de couvrir</b>@for (c of cover(k); track c) { <small>{{ c }}</small> }
                @if (k.rule === 'REASON') { <hydra-field label="Pourquoi continuer ?" for="ls-why"><input #y id="ls-why" class="hy-input" maxlength="200" placeholder="Ex. : essai prévu sur le tronçon complet" [value]="why()" (input)="why.set(y.value)" /></hydra-field> }</span></section>
            }
            @if (k.rock?.length) {
              <section class="told cover" role="status"><span><b>Du rocher sera caché, et personne ne l'a mesuré</b>@for (r of k.rock; track r.where) { <small>{{ metres(r.metres) }} m, {{ r.where }}</small> }
                <span class="why">@for (r of rockReasons; track r) { <button type="button" [attr.aria-pressed]="why() === r" [class.on]="why() === r" (click)="why.set(why() === r ? '' : r)">{{ r }}</button> }</span>
                @if (k.rule !== 'REASON') { <hydra-field label="Ou une autre raison" for="ls-rock" [optional]="true"><input #q id="ls-rock" class="hy-input" maxlength="200" [value]="why()" (input)="why.set(q.value)" /></hydra-field> }</span></section>
            }
          }
          <div class="two">
            <hydra-field label="Jusqu'au point" for="ls-to"><select #p id="ls-to" class="hy-input" (change)="point(p.value)"><option value="">Choisir</option>@for (x of l.points; track x.label) { <option [value]="x.label" [selected]="x.label === toPoint()">{{ x.label }}</option> }</select></hydra-field>
            <hydra-field label="Et après ce point (m)" for="ls-more" [optional]="true"><input #m id="ls-more" class="hy-input num" inputmode="decimal" [value]="more()" (input)="after(m.value)" /></hydra-field>
          </div>
          @if (moved()) {
            <hydra-field label="Depuis le point" for="ls-from"><select #f id="ls-from" class="hy-input" (change)="from.set(pkOf(f.value))">@for (x of l.points; track x.label) { <option [value]="x.label" [selected]="x.pk === start()">{{ x.label }}</option> }</select></hydra-field>
          } @else { <p>Depuis <b>{{ place(start()) }}</b>{{ from() === null ? ', où cette étape s\\'est arrêtée' : '' }}.</p> <hydra-button kind="quiet" icon="sign" label="Un autre endroit" (press)="moved.set(true)" /> }
          @if (gaps().length) { <div class="why">@for (h of gaps(); track h.from) { <hydra-button icon="line" [label]="'Remplir le trou : ' + holes(h)" (press)="fill(h)" /> }</div> }
          @if (!picked()?.entryId && !of()) { <hydra-photos label="Photo" hint="Elle montre ce qui sera bientôt sous la terre." [max]="1" [(files)]="files" /> }
        </div>
      }
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!(length()! > 0) || asksWhy()" [why]="length()! > 0 ? 'Écrivez pourquoi.' : 'Choisissez un morceau de la ligne.'" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .steps { display: grid; grid-template-columns: repeat(auto-fit, minmax(110px, 1fr)); gap: var(--hy-2); }
    button.near, .steps button { border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; }
    .steps button { min-height: 56px; padding: var(--hy-1); }
    .steps .on { border-color: var(--hy-brand); background: var(--hy-brand); color: var(--hy-on-brand); }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    h3 { margin: 0 0 var(--hy-2); font-size: var(--hy-text); }
    .near { display: flex; align-items: center; gap: var(--hy-3); width: 100%; min-height: 64px; margin-bottom: var(--hy-2); padding: var(--hy-1) var(--hy-2); text-align: left; }
    .near.on { border: 2px solid var(--hy-brand); background: var(--hy-brand-soft); }
    .near img { width: 56px; height: 56px; border-radius: var(--hy-r-s); object-fit: cover; }
    .near hydra-icon { font-size: var(--hy-title); color: var(--hy-brand-strong); }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: end; }
    .num { text-align: end; }
    p { margin: 0; }
    .say { padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-brand-soft); font-weight: 600; }
    .told { display: flex; align-items: start; gap: var(--hy-3); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); } .told > span { flex: 1; display: grid; gap: var(--hy-1); } .told input[type=checkbox] { flex: none; width: 22px; height: 22px; }
    .hole, .cover { background: var(--hy-wait-soft); }
    .why { display: flex; flex-wrap: wrap; gap: var(--hy-2); } .why button { min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text-s)/1.2 var(--hy-font); cursor: pointer; } .why .on { border-color: var(--hy-brand); background: var(--hy-brand); color: var(--hy-on-brand); }
    .bad { background: var(--hy-bad-soft); color: var(--hy-bad); }
  `,
})
export class LineSeenComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly lines = input<WorkLine[]>([]);
  /** Why a piece is left behind: the list of the company. */
  readonly jumps = input<string[]>([]);
  readonly saved = output<void>();
  /** T369: earth, rock and sand, where the ground is opened. */
  protected readonly ground = viewChild(GroundChoiceComponent);
  protected readonly asksGround = computed(() => !!this.line()?.steps.find(s => s.label === this.step())?.asksGround);
  protected readonly open = signal(false);
  protected readonly line = signal<WorkLine | null>(null);
  protected readonly step = signal('');
  protected readonly near = signal<Near[]>([]);
  protected readonly picked = signal<Near | null>(null);
  protected readonly of = signal<{ entryId: string; step: string; day: string } | null>(null);
  protected readonly toPoint = signal('');
  protected readonly more = signal('');
  protected readonly from = signal<number | null>(null);
  protected readonly moved = signal(false);
  protected readonly files = signal<File[]>([]);
  protected readonly looking = signal(false);
  protected readonly busy = signal(false);
  /** The same three as on the phone (PhoneWork.WHY). */
  protected readonly rockReasons = ['Le chantier ne pouvait pas attendre', 'Le client a déjà vu ce rocher', 'Le bureau est prévenu'];
  protected readonly nothingNew = nothingNew;
  protected readonly metres = (n: number) => qty(Math.round(n));
  protected readonly start = computed(() => this.from() ?? this.line()?.steps.find(s => s.label === this.step())?.next ?? 0);
  protected readonly to = computed(() => {
    const p = this.picked(), base = this.pkOf(this.toPoint()), add = num(this.more());
    return p ? p.pk : base === null || Number.isNaN(add) ? null : Math.min(base + (add ?? 0), this.line()!.to);
  });
  protected readonly length = computed(() => { const t = this.to(); return t === null ? null : t - this.start(); });
  /** SQ3 to SQ6: what follows, asked to the server while the person chooses. Without a network, nothing is said and « Enregistrer » still works. */
  protected readonly look = signal<Look | null>(null);
  protected readonly withBefore = signal(true);
  protected readonly why = signal('');
  protected readonly before = beforeSay;
  protected readonly cover = coverSay;
  protected readonly holes = (h: Parameters<typeof holeSay>[1]) => holeSay(this.line()?.points ?? [], h);
  protected readonly gaps = computed(() => this.line()?.steps.find(s => s.label === this.step())?.holes ?? []);
  protected readonly asksWhy = computed(() => { const k = this.look(); return !!k && (k.rule === 'REASON' && coverSay(k).length > 0 || !!k.rock?.length) && this.why().trim().length < 3; });
  private readonly asks = new Subject<{ line: string; step: string; from: number; to: number } | null>();
  private id = '';
  private stands: GeolocationCoordinates | null = null;

  constructor() {
    this.asks.pipe(debounceTime(250), switchMap(a => a ? this.api.ahead(a.line, a.step, a.from, a.to).pipe(catchError(() => of(null))) : of(null)), takeUntilDestroyed()).subscribe(k => this.look.set(k));
    effect(() => { const l = this.line(), step = this.step(), from = this.start(), to = this.to(), open = this.open(); untracked(() => { this.look.set(null); this.why.set(''); this.asks.next(open && l && step && to !== null && to > from ? { line: l.id, step, from, to } : null); }); });
  }

  /** The step used last on this line comes first: most evenings, nothing to choose. of (T395): a work already said on site, with its photo, that only needs its place. */
  show(l: WorkLine, of: { entryId: string; step: string; day: string } | null = null): void {
    const last = l.steps.flatMap(s => s.parts.filter(p => p.state === 'SEEN').map(p => ({ s: s.label, d: p.day }))).sort((a, b) => a.d.localeCompare(b.d)).at(-1);
    this.id = crypto.randomUUID();
    this.stands = null;
    this.of.set(of);
    this.line.set(l);
    this.step.set(l.steps.find(s => s.label === of?.step)?.label ?? last?.s ?? l.steps[0]?.label ?? '');
    this.near.set([]); this.picked.set(null); this.toPoint.set(''); this.more.set(''); this.from.set(null); this.moved.set(false); this.files.set([]); this.withBefore.set(true);
    this.open.set(true);
    if (l.points.some(p => p.lat !== null)) this.api.near(l.id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: n => { if (this.line() === l) this.near.update(x => [...x, ...n.filter((p, i) => n.findIndex(o => o.words === p.words) === i).slice(0, 2)]); }, error: () => undefined });
  }

  protected other(id: string): void { const l = this.lines().find(x => x.id === id); if (l) this.show(l, this.of()); }
  protected pkOf(label: string): number | null { return this.line()?.points.find(p => p.label === label)?.pk ?? null; }
  protected place(pk: number): string { return placeSay(this.line()?.points ?? [], pk); }
  protected choose(step: string): void { this.step.set(step); this.from.set(null); this.moved.set(false); }
  protected fill(h: { from: number; to: number }): void {
    const p = [...this.line()!.points].reverse().find(x => x.pk <= h.to + 0.05)!, more = Math.round((h.to - p.pk) * 10) / 10;
    this.from.set(h.from); this.picked.set(null); this.toPoint.set(p.label); this.more.set(more > 0 ? String(more).replace('.', ',') : '');
  }
  protected take(p: Near): void { this.picked.set(this.picked() === p ? null : p); this.toPoint.set(''); this.more.set(''); }
  protected point(label: string): void { this.picked.set(null); this.toPoint.set(label); }
  protected after(text: string): void { this.picked.set(null); this.more.set(text); }

  protected here(): void {
    const l = this.line()!, no = (summary: string) => { this.looking.set(false); this.msgs.add({ severity: 'warn', summary }); };
    if (!l.points.some(p => p.lat !== null)) return no('Cette ligne n\'a pas de positions : choisissez le point.');
    if (!navigator.geolocation) return no('Cet appareil ne donne pas sa position : choisissez le point.');
    this.looking.set(true);
    navigator.geolocation.getCurrentPosition(p => {
      this.api.near(l.id, { lat: p.coords.latitude, lng: p.coords.longitude }).pipe(takeUntilDestroyed(this.gone)).subscribe({
        next: ([n]) => {
          if (!n || n.away > 500) return no('Vous êtes loin de cette ligne : choisissez le point.');
          this.looking.set(false);
          this.stands = p.coords;
          this.near.update(x => [n, ...x.filter(o => o.entryId)]);
          this.picked.set(n);
        },
        error: () => no('Position reçue, mais pas de réseau. Choisissez le point.'),
      });
    }, () => no('Position refusée ou introuvable : choisissez le point.'), { enableHighAccuracy: true, timeout: 15000 });
  }

  protected save(): void {
    if (this.busy()) return;
    const p = this.picked(), me = p && !p.entryId ? this.stands : null;
    this.busy.set(true);
    this.api.seen(this.line()!.id, { id: this.id, step: this.step(), ...(this.of() ? { day: this.of()!.day } : {}), fromPk: this.from(), toPk: this.to()!, entryId: this.of()?.entryId ?? p?.entryId ?? null, lat: me ? round(me.latitude) : null, lng: me ? round(me.longitude) : null, accuracyM: me ? Math.round(me.accuracy) : null, withBefore: this.withBefore(), why: this.why().trim() || null, ...(this.ground() ? { grounds: this.ground()!.said() } : {}) },
      this.of() || p?.entryId ? null : this.files()[0] ?? null).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: r => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: r.added >= 1 ? `C'est noté : environ ${this.metres(r.added)} m de plus` : 'C\'est noté. Ces mètres étaient déjà dits.' }); this.saved.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}

const round = (d: number) => Math.round(d * 1e6) / 1e6;
