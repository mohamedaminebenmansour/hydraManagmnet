import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpClient } from '@angular/common/http';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';
import { ClientFileComponent } from './client-file.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

type Code = 'TESTS' | 'PROVISIONAL' | 'PAPER' | 'RESERVES' | 'BILLS' | 'FINAL' | 'RETENTION' | 'CAUTIONS';
/** Mirrors tn.hydra.market.MarketClosing. */
export interface Closing {
  provisionalOn: string | null; warrantyMonths: number | null; finalOn: string | null; finalDue: string | null; held: number; canSay: boolean;
  steps: { code: Code; state: 'DONE' | 'TODO' | 'WAIT'; text: string; amount: number | null; count: number; day: string | null }[];
}
const WORDS: Record<Code, string> = { TESTS: 'Essais', PROVISIONAL: 'Réception provisoire', PAPER: 'PV de réception', RESERVES: 'Réserves du client', BILLS: 'Décomptes payés', FINAL: 'Réception définitive',
  RETENTION: 'Retenue de garantie', CAUTIONS: 'Cautions' };
const STATE: Record<string, { tone: Tone; label: string }> = { DONE: { tone: 'ok', label: 'Fait' }, TODO: { tone: 'bad', label: 'À faire' }, WAIT: { tone: 'wait', label: 'Attend' } };

/** T236 « Fin de chantier » (docs/modules/market/fin-de-chantier.md): the last steps in their order, the money each one holds, and the page that solves it. */
@Component({
  selector: 'app-closing',
  imports: [LoadingComponent, ButtonComponent, ClientFileComponent, DateInputComponent, ErrorComponent, FieldComponent, MoneyComponent, PanelComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire la fin du chantier." (retry)="load()" /> }
    @else if (data(); as d) {
      <div class="top"><p>@if (left()) { <strong>{{ left() }} chose{{ left() > 1 ? 's' : '' }} à faire</strong> pour être payé jusqu'au bout. } @else { <strong>Rien à faire aujourd'hui.</strong> }
          @if (d.held > 0) { Encore dehors : <strong><hydra-money [value]="d.held" /></strong> TND. }</p>
        @if (d.canSay) { <hydra-button icon="month" label="Dates de réception" (press)="edit()" /> }</div>
      <ol>@for (s of d.steps; track s.code) {
        <li><span class="what"><strong>{{ words[s.code] }}</strong><small>{{ s.text }}</small></span>
          @if (s.amount) { <b><hydra-money [value]="s.amount" /></b> }
          <hydra-status [tone]="state[s.state].tone" [label]="state[s.state].label" />
          @if (s.state !== 'DONE') { @switch (s.code) {
            @case ('TESTS') { <hydra-button kind="quiet" label="Voir les essais" (press)="go.emit('essais')" /> }
            @case ('PAPER') { <hydra-button kind="quiet" label="Ajouter le PV" [link]="'/projects/' + project() + '/register'" /> }
            @case ('RESERVES') { <hydra-button kind="quiet" label="Voir les réserves" link="/tickets" [params]="{ projectId: project(), type: 'RESERVE' }" /> }
            @case ('BILLS') { <hydra-button kind="quiet" label="Voir ce qui est dû" (press)="go.emit('attendu')" /> }
            @case ('RETENTION') { <hydra-button kind="quiet" label="Voir la retenue" (press)="go.emit('attendu')" /> }
            @case ('CAUTIONS') { <hydra-button kind="quiet" label="Voir les cautions" (press)="go.emit('attendu')" /> } } }
        </li> }</ol>
      <app-client-file [market]="market()" />
      <p class="hint">Les délais viennent de votre marché : HYDRA ne connaît pas la loi à votre place.</p>
    } @else { <hydra-loading shape="small" /> }
    <hydra-panel title="Dates de réception" kind="window" [(open)]="open">
      <div class="form">
        <hydra-field label="Réception provisoire" for="cl-first" [optional]="true" help="La date écrite sur le PV, ou la date prévue. Elle arrête aussi le délai et la pénalité."><hydra-date-input inputId="cl-first" [value]="first()" (valueChange)="first.set($event ?? '')" /></hydra-field>
        <hydra-field label="Délai de garantie, en mois" for="cl-months" [optional]="true" help="Écrit dans votre marché, entre les deux réceptions."><input #m id="cl-months" class="hy-input" inputmode="numeric" maxlength="3" [value]="months()" (input)="months.set(m.value)" /></hydra-field>
        <hydra-field label="Réception définitive" for="cl-last" [optional]="true"><hydra-date-input inputId="cl-last" [value]="last()" (valueChange)="last.set($event ?? '')" /></hydra-field>
        @if (problem()) { <p class="bad" role="alert">{{ problem() }}</p> }
      </div>
      <hydra-button foot label="Annuler" (press)="open.set(false)" />
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    p, ol { margin: 0; }
    .top { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-3); }
    ol { padding: 0; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); list-style: none; counter-reset: s; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-4); min-height: 64px; padding: var(--hy-3) var(--hy-4); counter-increment: s; }
    li + li { border-top: 1px solid var(--hy-line); }
    li::before { content: counter(s); flex: none; width: 1.5em; color: var(--hy-ink-2); font-weight: 700; }
    .what { display: grid; flex: 1 1 240px; min-width: 0; }
    small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .form { display: grid; gap: var(--hy-4); }
    .bad { color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 700px) { li { position: relative; padding-inline-start: calc(var(--hy-4) + 2em); } li::before { position: absolute; top: var(--hy-3); inset-inline-start: var(--hy-4); } .what { flex-basis: 100%; } }
  `,
})
export class ClosingComponent {
  readonly market = input.required<string>();
  readonly project = input.required<string>();
  /** Another reading of the market page: this one is read again. */
  readonly mark = input<unknown>();
  /** The tab of the market that solves a step. */
  readonly go = output<'essais' | 'attendu'>();
  private readonly http = inject(HttpClient);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  protected readonly data = signal<Closing | null>(null);
  protected readonly failed = signal(false);
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly first = signal('');
  protected readonly months = signal('');
  protected readonly last = signal('');
  protected readonly words = WORDS;
  protected readonly state = STATE;
  protected readonly left = computed(() => this.data()?.steps.filter(s => s.state === 'TODO').length ?? 0);

  constructor() { effect(() => { this.market(); this.mark(); untracked(() => this.load()); }); }

  private url(): string { return `/api/markets/${this.market()}/closing`; }
  protected load(): void {
    this.failed.set(false);
    this.http.get<Closing>(this.url()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: d => this.data.set(d), error: () => this.failed.set(true) });
  }
  protected edit(): void {
    const d = this.data()!;
    this.first.set(d.provisionalOn ?? '');
    this.months.set(d.warrantyMonths == null ? '' : String(d.warrantyMonths));
    this.last.set(d.finalOn ?? '');
    this.problem.set('');
    this.open.set(true);
  }
  protected save(): void {
    const m = this.months().trim();
    if (m && !/^\d{1,3}$/.test(m)) { this.problem.set('Le délai de garantie est un nombre de mois.'); return; }
    this.busy.set(true);
    this.http.put<void>(this.url(), { provisionalOn: this.first() || null, warrantyMonths: m ? Number(m) : null, finalOn: this.last() || null }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Dates enregistrées' }); this.load(); },
      error: err => { this.busy.set(false); this.problem.set(serverMessage(err, 'Rien n\'est enregistré. Réessayez.')); },
    });
  }
}
