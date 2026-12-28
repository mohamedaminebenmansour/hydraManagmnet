import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked, viewChild } from '@angular/core';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { CautionFormComponent } from './caution-form.component';
import { CAUTIONS, Coming, ComingApi, When } from './coming.api';
import { ExpectedDateComponent } from './expected-date.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T65, tab « À recevoir » of a market: the bills, the retention and the cautions still to come, each with its date or the reason there is none. */
@Component({
  selector: 'app-money-to-come',
  imports: [LoadingComponent, ButtonComponent, CautionFormComponent, ErrorComponent, ExpectedDateComponent, MoneyComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire l'argent attendu." (retry)="load()" /> }
    @else if (data(); as d) {
      <h2>Décomptes et avance</h2>
      @if (!d.bills.length) { <p class="hint">Rien à attendre : tout ce qui est émis est payé.</p> }
      <ul>
        @for (b of d.bills; track b.refId) {
          <li>
            <span><strong>{{ b.label }}</strong><small>{{ b.when.why }}</small></span>
            <b><hydra-money [value]="b.amount" /></b>
            <hydra-status [tone]="tone(b.when)" [label]="date(b.when)" />
            @if (d.canSay) { <hydra-button icon="month" [label]="b.when.said ? 'Changer la date' : 'Donner une date'" (press)="dates().showBill(market(), b)" /> }
          </li>
        }
      </ul>

      <h2>Retenue de garantie</h2>
      <ul>
        <li>
          <span><strong>À récupérer</strong><small>Gardée par le client : {{ kept() }} · {{ d.retention.left > 0 ? d.retention.when.why : 'rien à récupérer' }}</small></span>
          <b><hydra-money [value]="d.retention.left" /></b>
          @if (d.retention.left > 0) { <hydra-status [tone]="tone(d.retention.when)" [label]="date(d.retention.when)" /> } @else { <span></span> }
          @if (d.canSay) { <hydra-button icon="month" label="Réception et date" (press)="dates().showRetention(market(), d.retention)" /> }
        </li>
      </ul>
      @if (d.canMark && d.retention.left > 0) { <p class="hint">Le client l'a rendue ? Saisissez l'entrée d'argent, puis touchez-la dans « Encaissements » pour dire que c'est la retenue.</p> }

      <div class="title"><h2>Cautions</h2>@if (d.canSay) { <hydra-button icon="add" label="Ajouter une caution" (press)="form().show(market(), null)" /> }</div>
      @if (!d.cautions.length) { <p class="hint">Aucune caution saisie. Une caution oubliée coûte sa commission chaque trimestre, et garde votre argent si la banque l'a bloqué.</p> }
      <ul>
        @for (c of d.cautions; track c.id) {
          <li [class.done]="c.releasedOn">
            <span><strong>{{ names[c.kind] }}</strong><small>{{ c.bank ?? 'Banque non saisie' }}{{ c.reference ? ' · ' + c.reference : '' }} · argent bloqué <hydra-money [value]="c.blocked" /></small></span>
            <b><hydra-money [value]="c.amount" /></b>
            @if (c.releasedOn) { <hydra-status tone="ok" [label]="'Récupérée le ' + day(c.releasedOn)" /> } @else { <hydra-status [tone]="tone(c.when)" [label]="date(c.when)" /> }
            @if (d.canSay) { <hydra-button icon="sign" label="Modifier" (press)="form().show(market(), c)" /> }
          </li>
        }
      </ul>
      <p class="hint">Avec une date, ces sommes sont dans « Argent, Prévision ». Sans date, la prévision les montre à part et ne les compte pas.</p>
    } @else { <hydra-loading shape="small" /> }
    <app-expected-date (saved)="load()" />
    <app-caution-form (saved)="load()" />
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    .title { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: var(--hy-2); }
    ul { display: grid; gap: var(--hy-2); padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 1fr) 9rem 12rem 13rem; gap: var(--hy-3); align-items: center; padding: var(--hy-3); border: 1px solid var(--hy-line);
      border-radius: var(--hy-r); background: var(--hy-surface); }
    li.done { opacity: .75; }
    li b { text-align: end; }
    li hydra-button { justify-self: end; }
    b { font-variant-numeric: tabular-nums; }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    @media (max-width: 760px) { li { grid-template-columns: minmax(0, 1fr); justify-items: start; } li hydra-button { justify-self: start; } }
  `,
})
export class MoneyToComeComponent {
  readonly market = input.required<string>();
  /** Another reading of the market page: this one is read again. */
  readonly mark = input<unknown>();
  private readonly api = inject(ComingApi);
  protected readonly dates = viewChild.required(ExpectedDateComponent);
  protected readonly form = viewChild.required(CautionFormComponent);
  protected readonly names = CAUTIONS;
  protected readonly data = signal<Coming | null>(null);
  protected readonly failed = signal(false);
  protected readonly day = dateText;
  protected readonly date = (w: When) => (w.date ? 'Attendu le ' + dateText(w.date) : w.passed ? 'Date passée' : 'Date inconnue');
  protected readonly tone = (w: When) => (w.date ? 'info' : w.passed ? 'bad' : 'wait') as 'info' | 'bad' | 'wait';
  protected readonly kept = computed(() => { const r = this.data()!.retention, m = (v: number) => v.toLocaleString('fr-FR', { minimumFractionDigits: 3 }) + ' TND'; return m(r.kept) + (r.back ? `, déjà rendue : ${m(r.back)}` : ''); });

  constructor() {
    effect(() => { this.market(); this.mark(); untracked(() => this.load()); });
  }

  protected load(): void {
    this.failed.set(false);
    this.api.read(this.market()).subscribe({ next: d => this.data.set(d), error: () => { this.data.set(null); this.failed.set(true); } });
  }
}
