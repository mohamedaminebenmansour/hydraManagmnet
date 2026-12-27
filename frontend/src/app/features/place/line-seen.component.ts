import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Near, PlaceApi, WorkLine } from './place.api';
import { nothingNew, num, placeSay, qty } from './place-words';

/** T253 « Jusqu'où ? »: the step, the place, done. The photo of the day or the phone proposes the place; the person says yes. It starts where this step stopped last time. */
@Component({
  selector: 'app-line-seen',
  imports: [ArabicComponent, ButtonComponent, DatePipe, FieldComponent, IconComponent, PanelComponent, PhotosComponent],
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
          <div class="two">
            <hydra-field label="Jusqu'au point" for="ls-to"><select #p id="ls-to" class="hy-input" (change)="point(p.value)"><option value="">Choisir</option>@for (x of l.points; track x.label) { <option [value]="x.label" [selected]="x.label === toPoint()">{{ x.label }}</option> }</select></hydra-field>
            <hydra-field label="Et après ce point (m)" for="ls-more" [optional]="true"><input #m id="ls-more" class="hy-input num" inputmode="decimal" [value]="more()" (input)="after(m.value)" /></hydra-field>
          </div>
          @if (moved()) {
            <hydra-field label="Depuis le point" for="ls-from"><select #f id="ls-from" class="hy-input" (change)="from.set(pkOf(f.value))">@for (x of l.points; track x.label) { <option [value]="x.label" [selected]="x.pk === start()">{{ x.label }}</option> }</select></hydra-field>
          } @else { <p>Depuis <b>{{ place(start()) }}</b>, où cette étape s'est arrêtée.</p> <hydra-button kind="quiet" icon="sign" label="Un autre endroit" (press)="moved.set(true)" /> }
          @if (!picked()?.entryId) { <hydra-photos label="Photo" hint="Elle montre ce qui sera bientôt sous la terre." [max]="1" [(files)]="files" /> }
        </div>
      }
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!(length()! > 0)" (press)="save()" />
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
    .bad { background: var(--hy-bad-soft); color: var(--hy-bad); }
  `,
})
export class LineSeenComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly lines = input<WorkLine[]>([]);
  readonly saved = output<void>();
  protected readonly open = signal(false);
  protected readonly line = signal<WorkLine | null>(null);
  protected readonly step = signal('');
  protected readonly near = signal<Near[]>([]);
  protected readonly picked = signal<Near | null>(null);
  protected readonly toPoint = signal('');
  protected readonly more = signal('');
  protected readonly from = signal<number | null>(null);
  protected readonly moved = signal(false);
  protected readonly files = signal<File[]>([]);
  protected readonly looking = signal(false);
  protected readonly busy = signal(false);
  protected readonly nothingNew = nothingNew;
  protected readonly metres = (n: number) => qty(Math.round(n));
  protected readonly start = computed(() => this.from() ?? this.line()?.steps.find(s => s.label === this.step())?.next ?? 0);
  protected readonly to = computed(() => {
    const p = this.picked(), base = this.pkOf(this.toPoint()), add = num(this.more());
    return p ? p.pk : base === null || Number.isNaN(add) ? null : Math.min(base + (add ?? 0), this.line()!.to);
  });
  protected readonly length = computed(() => { const t = this.to(); return t === null ? null : t - this.start(); });
  private id = '';
  private stands: GeolocationCoordinates | null = null;

  /** The step used last on this line comes first: most evenings, nothing to choose. */
  show(l: WorkLine): void {
    const last = l.steps.flatMap(s => s.parts.filter(p => p.state === 'SEEN').map(p => ({ s: s.label, d: p.day }))).sort((a, b) => a.d.localeCompare(b.d)).at(-1);
    this.id = crypto.randomUUID();
    this.stands = null;
    this.line.set(l);
    this.step.set(last?.s ?? l.steps[0]?.label ?? '');
    this.near.set([]); this.picked.set(null); this.toPoint.set(''); this.more.set(''); this.from.set(null); this.moved.set(false); this.files.set([]);
    this.open.set(true);
    if (l.points.some(p => p.lat !== null)) this.api.near(l.id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: n => { if (this.line() === l) this.near.update(x => [...x, ...n.filter((p, i) => n.findIndex(o => o.words === p.words) === i).slice(0, 2)]); }, error: () => undefined });
  }

  protected other(id: string): void { const l = this.lines().find(x => x.id === id); if (l) this.show(l); }
  protected pkOf(label: string): number | null { return this.line()?.points.find(p => p.label === label)?.pk ?? null; }
  protected place(pk: number): string { return placeSay(this.line()?.points ?? [], pk); }
  protected choose(step: string): void { this.step.set(step); this.from.set(null); this.moved.set(false); }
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
    this.api.seen(this.line()!.id, { id: this.id, step: this.step(), fromPk: this.from(), toPk: this.to()!, entryId: p?.entryId ?? null, lat: me ? round(me.latitude) : null, lng: me ? round(me.longitude) : null, accuracyM: me ? Math.round(me.accuracy) : null },
      p?.entryId ? null : this.files()[0] ?? null).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: r => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: r.added >= 1 ? `C'est noté : environ ${this.metres(r.added)} m de plus` : 'C\'est noté. Ces mètres étaient déjà dits.' }); this.saved.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}

const round = (d: number) => Math.round(d * 1e6) / 1e6;
