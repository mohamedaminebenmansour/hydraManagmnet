import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { localDay } from '@app/core/models/payable.model';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { qty } from '../field/site-day-words';
import { DoneStretch, SimpleStretch, StretchApi, StretchPage } from './stretch.api';
import { StretchGroupComponent } from './stretch-group.component';

/** T379 « À vérifier »: what the site said on a line and that waits, then the last ones accepted with the figure of the site, of the plan and the one kept. */
@Component({
  selector: 'app-stretch-list',
  imports: [ButtonComponent, EmptyComponent, ErrorComponent, FieldComponent, IconComponent, LoadingComponent, PanelComponent, RouterLink, StretchGroupComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire ce qui attend." (retry)="load()" /> }
    @else if (data(); as d) {
      @if (simple().length > 1) { <app-stretch-group [items]="simple()" (done)="load()" /> @if (alone().length) { <h2>À regarder un par un</h2> } }
      @if (d.waiting.length) {
        <ul class="wait">@for (w of alone(); track w.entryId) { <li>
          @if (w.photo) { <img [src]="w.photo" alt="" loading="lazy" /> } @else { <span class="none" aria-hidden="true"><hydra-icon name="line" /></span> }
          <span class="what"><strong>{{ w.step }}, {{ num(w.metres) }} m</strong><span><bdi>{{ w.line }}</bdi> : {{ w.where }}</span><small>{{ w.who }}, le {{ day(w.at) }}{{ w.correction ? ', une correction' : '' }}@if (w.quantity !== null) { · dit {{ num(w.quantity) }} {{ w.uom }} }</small></span>
          @if (d.mayCheck) { @if (w.mine) { <small class="mine">Envoyé par vous : une autre personne vérifie.</small> } @else if (apart()[w.entryId]; as y) { <small class="mine">{{ y }}</small> } <hydra-button [kind]="w.mine ? 'quiet' : 'main'" icon="count" label="Vérifier" [link]="'/morceau/' + w.entryId" /> }
        </li> }</ul>
      } @else { <hydra-empty icon="ok" text="Rien n'attend. Les morceaux que le chantier dit au téléphone arrivent ici." /> }
      @if (d.done.length) {
        <h2>Derniers morceaux vérifiés</h2>
        @for (c of d.done; track c.entryId) {
          <article [class.off]="!counts(c)"><header><span><strong>{{ c.step }}, {{ num(c.metres) }} m</strong><small><bdi>{{ c.line }}</bdi> : {{ c.where }}</small></span><small>{{ c.by }}, le {{ day(c.at) }}{{ c.team ? ' · fait par ' + c.team : '' }}</small></header>
            @if (c.said !== c.metres) { <p>Le chantier avait dit {{ num(c.said) }} m.</p> }
            <ul>@for (a of c.articles; track a.entryId) { <li><a [routerLink]="'/terrain/' + a.entryId"><bdi>{{ a.label }}</bdi></a><span class="three"><small>chantier {{ num(a.said) }} · plan {{ num(a.planned) }}</small><b>{{ num(a.quantity) }} {{ a.unit }}</b>@if (!a.counts) { <small class="gone">ne compte plus</small> }</span></li> }</ul>
            @if (c.reason) { <p>Pourquoi : {{ c.reason }}</p> }
            @if (d.mayCheck && counts(c)) { <hydra-button kind="quiet" icon="close" label="Annuler tout ce morceau" (press)="ask(c)" /> }
          </article>
        }
      }
    } @else { <hydra-loading /> }
    <hydra-panel title="Annuler ce morceau" [(open)]="open" [dirty]="!!why()">
      <p>Tous ses articles ne compteront plus. Rien n'est effacé, et un papier déjà signé ne change pas.</p>
      <hydra-field label="Pourquoi" for="sl-why"><input #w id="sl-why" class="hy-input" maxlength="300" [value]="why()" (input)="why.set(w.value)" /></hydra-field>
      <hydra-button foot kind="danger" icon="close" label="Annuler ce morceau" [busy]="busy()" [disabled]="!why().trim()" why="Dites pourquoi, en une phrase." (press)="cancel()" />
    </hydra-panel>
  `,
  styles: `
    :host, ul { display: grid; gap: var(--hy-3); grid-template-columns: minmax(0, 1fr); } h2, p, ul { margin: 0; } h2 { margin-top: var(--hy-3); font-size: var(--hy-text-l); } ul { padding: 0; list-style: none; }
    .wait li, article { padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .wait li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); } img, .none { flex: none; width: 72px; height: 72px; border-radius: var(--hy-r-s); object-fit: cover; } .none { display: grid; place-items: center; background: var(--hy-info-soft); }
    .what { display: grid; flex: 1 1 180px; min-width: 0; overflow-wrap: anywhere; } small { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; } .mine { flex-basis: 100%; order: 1; }
    article { display: grid; gap: var(--hy-2); justify-items: start; } article > * { width: 100%; } article > hydra-button { width: auto; } .off { opacity: .7; } header { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--hy-1) var(--hy-3); } header span { display: grid; min-width: 0; }
    article ul { gap: 0; } article li { display: flex; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-2) 0; border-top: 1px solid var(--hy-line); } article a { min-width: 0; color: var(--hy-brand); font-weight: 600; } .three { display: grid; flex: none; justify-items: end; font-variant-numeric: tabular-nums; } .gone { color: var(--hy-bad); }
    a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
  `,
})
export class StretchListComponent {
  private readonly api = inject(StretchApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly projectId = input.required<string>();
  protected readonly data = signal<StretchPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly why = signal('');
  private chosen = '';
  protected readonly num = qty;
  /** T436: what goes in one press, and why the others do not. Empty until the server answered; the list works without it. */
  protected readonly simple = signal<SimpleStretch[]>([]);
  protected readonly apart = signal<Record<string, string>>({});
  protected readonly alone = computed(() => { const together = this.simple().length > 1 ? this.simple().map(s => s.entryId) : []; return (this.data()?.waiting ?? []).filter(w => !together.includes(w.entryId)); });
  protected day(at: string): string { return dateText(localDay(new Date(at))); }
  protected counts(c: DoneStretch): boolean { return c.articles.some(a => a.counts); }

  constructor() { effect(() => { this.projectId(); untracked(() => { this.data.set(null); this.load(); }); }); }

  protected load(): void { this.failed.set(false); this.api.page(this.projectId()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: d => { this.data.set(d); this.sort(d); }, error: () => this.failed.set(true) }); }
  private sort(d: StretchPage): void {
    this.simple.set([]); this.apart.set({});
    if (!d.mayCheck || d.waiting.filter(w => !w.mine).length < 2) return;
    this.api.group(this.projectId()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: g => { this.simple.set(g.simple); this.apart.set(Object.fromEntries(g.apart.map(a => [a.entryId, a.why]))); }, error: () => undefined });
  }
  protected ask(c: DoneStretch): void { this.chosen = c.entryId; this.why.set(''); this.open.set(true); }
  protected cancel(): void {
    if (this.busy() || !this.why().trim()) return;
    this.busy.set(true);
    this.api.cancel(this.chosen, this.why().trim()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Morceau annulé' }); this.load(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est annulé. Réessayez.') }); },
    });
  }
}
