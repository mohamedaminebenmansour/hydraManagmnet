import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal, untracked, viewChild } from '@angular/core';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { saveFile } from '@app/shared/list/list-state';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { TicketGiveComponent } from '@app/shared/ticket-give.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { todayInTunis } from '../field/site-day-words';
import { PlaceApi, PlacePage, Problem, ProblemFilter, ProblemPage } from './place.api';
import { qty } from './place-words';
import { lasts, lostSay, problemState, problemTone, stretchSay } from './problem-words';
import { ProblemFormComponent } from './problem-form.component';
import { ProblemSolveComponent } from './problem-solve.component';

/** T268, T269 (docs/modules/place/problemes.md): each problem with its place and its times, and what comes back. Numbers of the kind of problem, never of a person. */
@Component({
  selector: 'app-problems',
  imports: [ArabicComponent, ButtonComponent, DatePipe, EmptyComponent, ErrorComponent, LoadingComponent, ProblemFormComponent, ProblemSolveComponent, StatusComponent, TicketGiveComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="bar">
      @if (page().mayMessage) { <hydra-button kind="main" icon="problem" label="Signaler un problème" (press)="form().show(null)" /> }
      <label>Où <select #a class="hy-input" (change)="all.set(a.value === '1'); turn(0)"><option value="0" [selected]="!all()">Ce chantier</option><option value="1" [selected]="all()">Tous mes chantiers</option></select></label>
      <label>État <select #s class="hy-input" (change)="state.set(s.value); turn(0)"><option value="">Tous</option><option value="OPEN" [selected]="state() === 'OPEN'">Ouverts</option><option value="DONE" [selected]="state() === 'DONE'">Réglés</option></select></label>
      <label>Depuis <select #m class="hy-input" (change)="months.set(+m.value); turn(0)">@for (x of periods; track x.n) { <option [value]="x.n" [selected]="x.n === months()">{{ x.say }}</option> }</select></label>
      <hydra-button icon="export" label="Exporter Excel" [busy]="exporting()" [disabled]="!read()?.total" why="Aucun problème à exporter." (press)="excel()" />
    </div>
    @if (failed()) { <hydra-error text="Impossible de lire les problèmes." (retry)="load()" /> }
    @else if (read(); as r) {
      @if (r.counts.length) {
        <section class="card" aria-label="Ce qui revient"><h2>Ce qui revient<hydra-ar of="Ce qui revient" /></h2>
          <div class="wide"><table><thead><tr><th scope="col">Problème</th><th scope="col" class="num">Fois</th><th scope="col" class="num">Ouverts</th><th scope="col" class="num">Réglé d'habitude en</th><th scope="col" class="num">Heures perdues</th>@if (r.seesCost) { <th scope="col" class="num">Coût environ</th> }</tr></thead>
            <tbody>@for (c of r.counts; track c.kind) {
              <tr [class.on]="c.kind === kind()"><th scope="row"><button type="button" [attr.aria-pressed]="c.kind === kind()" (click)="kind.set(c.kind === kind() ? '' : c.kind); turn(0)">{{ c.kind }}</button></th>
                <td class="num">{{ c.all }}</td><td class="num">{{ c.open || '' }}</td><td class="num">{{ c.usualHours === null ? 'trop peu' : long(c.usualHours) }}</td><td class="num">{{ c.lostHours === null ? '' : num(c.lostHours) + ' h' }}</td>@if (r.seesCost) { <td class="num">{{ c.cost === null ? '' : num(c.cost) + ' TND' }}</td> }</tr>
            }</tbody></table></div>
          <p class="note">« D'habitude » : la moitié s'est réglée plus vite, l'autre moins vite. Moins de trois réglés : trop peu pour le dire.</p></section>
      }
      @if (kind()) { <p class="chosen">Seulement : <b>{{ kind() }}</b> <hydra-button kind="quiet" icon="close" label="Tout montrer" (press)="kind.set(''); turn(0)" /></p> }
      <ul>@for (p of r.items; track p.id) {
        <li class="card">
          <header><h3><bdi>{{ p.kind }}</bdi>@if (all()) { <small>{{ p.project }}</small> }</h3><hydra-status [tone]="tone(p)" [label]="stateOf(p)" /></header>
          @if (p.photo) { <a class="photo" [href]="p.photo" target="_blank" rel="noopener"><img [src]="p.photo" [alt]="'Photo du problème : ' + p.kind" loading="lazy" /></a> }
          @if (p.text) { <p>{{ p.text }}</p> }
          <p class="note">{{ p.happenedAt | date: 'dd/MM/yyyy, HH:mm' }}{{ where(p) }}{{ p.party ? ' · concerne ' + p.party : '' }} · dit par {{ p.who }}{{ p.forWhom ? ', pour ' + p.forWhom : '' }}</p>
          @if (p.solution) { <p class="solved"><b>Solution :</b> {{ p.solution }}</p> }
          @if (lost(p); as l) { <p class="note">{{ l }}</p> }
          <footer>
            @if (page().mayMessage) { @if (p.open) { @if (p.maySolve) { <hydra-button icon="ok" label="C'est réglé" (press)="solve().show(p)" /> } @if (p.mayGive) { <hydra-button icon="person" label="Confier à…" (press)="giving.set(p.id); give.set(true)" /> } } @else if (p.mine || page().mayPlan) { <hydra-button kind="quiet" icon="count" label="Heures et coût" (press)="solve().show(p)" /> } }
            <hydra-button kind="quiet" icon="open" [label]="p.photos ? 'Ouvrir, ' + p.photos + (p.photos > 1 ? ' photos' : ' photo') : 'Ouvrir'" [link]="'/tickets/' + p.id" />
          </footer></li>
      } @empty { <li><hydra-empty icon="problem" [text]="kind() || state() ? 'Aucun problème avec ce choix.' : 'Aucun problème noté. Une sorte, un endroit, une photo : HYDRA garde l\\'heure et la solution.'" /></li> }</ul>
      @if (r.total > r.size) {
        <div class="bar"><hydra-button icon="back" label="Plus récents" [disabled]="!at()" why="Vous voyez les plus récents." (press)="turn(at() - 1)" /><span>{{ at() * r.size + 1 }} à {{ last(r) }} sur {{ r.total }}</span><hydra-button icon="open" label="Plus anciens" [disabled]="last(r) >= r.total" why="Vous voyez les plus anciens." (press)="turn(at() + 1)" /></div>
      } @else if (r.total) { <p class="note">{{ r.total }} en tout</p> }
    } @else { <hydra-loading /> }
    <app-problem-form [page]="page()" (saved)="done()" />
    <app-problem-solve (saved)="done()" />
    <app-ticket-give [ticket]="giving()" [place]="true" [(open)]="give" (given)="done()" />
  `,
  styles: `
    :host { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    .bar { display: flex; flex-wrap: wrap; align-items: end; gap: var(--hy-3); } .bar span { align-self: center; }
    label { display: grid; gap: var(--hy-1); color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    .card { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    h2 { margin: 0; padding: var(--hy-3) var(--hy-4); font-size: var(--hy-text-l); }
    .wide { overflow-x: auto; }
    table { width: 100%; border-collapse: collapse; }
    th, td { padding: var(--hy-1) var(--hy-4); border-top: 1px solid var(--hy-line); text-align: left; white-space: nowrap; font-weight: 400; }
    thead th { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    .num { text-align: end; font-variant-numeric: tabular-nums; }
    tr.on { background: var(--hy-brand-soft); }
    th button { min-height: var(--hy-touch); padding: 0; border: 0; background: none; color: var(--hy-brand-strong); font: 600 var(--hy-text)/1.2 var(--hy-font); text-decoration: underline; text-align: left; cursor: pointer; }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    ul { display: grid; gap: var(--hy-3); margin: 0; padding: 0; list-style: none; }
    li.card { display: grid; gap: var(--hy-2); padding: var(--hy-3) var(--hy-4); }
    header { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: var(--hy-2); }
    h3, p { margin: 0; overflow-wrap: anywhere; } h3 { font-size: var(--hy-text); }
    small, .note { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; } small { display: block; }
    .card > .note { padding: var(--hy-2) var(--hy-4) var(--hy-3); } li.card > .note { padding: 0; }
    .photo { display: block; inline-size: fit-content; min-block-size: var(--hy-touch); } .photo img { display: block; max-block-size: 10rem; max-inline-size: 100%; border-radius: var(--hy-r); }
    .solved { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-ok-soft); }
    .chosen, footer { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
  `,
})
export class ProblemsComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly page = input.required<PlacePage>();
  readonly changed = output<void>();
  protected readonly form = viewChild.required(ProblemFormComponent);
  protected readonly solve = viewChild.required(ProblemSolveComponent);
  protected readonly periods = [{ n: 1, say: '1 mois' }, { n: 3, say: '3 mois' }, { n: 12, say: '12 mois' }, { n: 0, say: 'le début' }];
  /** PB10: the problem being given to somebody. */
  protected readonly giving = signal('');
  protected readonly give = signal(false);
  protected readonly all = signal(false);
  protected readonly state = signal('');
  protected readonly kind = signal('');
  protected readonly months = signal(12);
  protected readonly at = signal(0);
  protected readonly read = signal<ProblemPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly tone = problemTone;
  protected readonly stateOf = problemState;
  protected readonly lost = lostSay;
  protected readonly long = lasts;
  protected readonly num = qty;
  protected readonly last = (r: ProblemPage) => Math.min(r.total, r.page * r.size + r.items.length);
  private readonly site = computed(() => this.page().projectId);
  private request?: Subscription;

  constructor() { effect(() => { this.site(); untracked(() => this.turn(0)); }); }

  /** « , T1 de P5 à P6 ». A line of another chantier is not in this page: its distances are said. */
  protected where(p: Problem): string {
    if (p.piece) return ` · ${p.piece}`;
    if (!p.line || p.from === null) return '';
    const l = this.page().lines.find(x => x.id === p.lineId), to = p.to ?? p.from;
    return ` · ${p.line}, ${l ? stretchSay(l.points, p.from, to) : `au mètre ${qty(Math.round(p.from))}`}${p.step ? ` (${p.step.toLowerCase()})` : ''}`;
  }
  protected turn(at: number): void { this.at.set(at); this.load(); }
  protected load(): void {
    this.failed.set(false);
    this.request?.unsubscribe();
    this.request = this.api.problems(this.asked(), this.at()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: r => this.read.set(r), error: () => this.failed.set(true) });
  }
  protected done(): void { this.load(); this.changed.emit(); }
  protected excel(): void {
    this.exporting.set(true);
    this.api.problemsExcel(this.asked()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: f => { this.exporting.set(false); saveFile(f, `problemes-${todayInTunis()}.xlsx`); }, error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Le fichier n\'est pas arrivé. Réessayez.' }); } });
  }
  private asked(): ProblemFilter { return { projectId: this.all() ? '' : this.site()!, state: this.state(), kind: this.kind(), months: this.months() }; }
}
