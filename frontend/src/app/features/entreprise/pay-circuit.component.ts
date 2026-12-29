import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { roleLabel } from '@app/core/models/process.model';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { moneyText } from '@app/shared/ui/money.component';
import { CircuitChoice, CircuitCode, CircuitEffect, CircuitModel, CircuitPage, CircuitRow, PayCircuitApi } from './pay-circuit.api';

/** The least that has to be said: 1 000 and not 1 000,000. */
const short = (n: number) => moneyText(n).replace(/,000$/, '');

/** « 6 paiements du mois dernier auraient demandé le gérant » (DP-D). */
export function effectText(e: CircuitEffect): string {
  if (!e.payments) return 'Aucun paiement validé ces 30 derniers jours : rien à comparer.';
  const n = (x: number, one: string, many: string) => `${x} ${x === 1 ? one : many}`;
  const all = `Sur ${n(e.payments, 'paiement', 'paiements')} des 30 derniers jours, ${n(e.owner, 'aurait demandé', 'auraient demandé')} le gérant`;
  return e.owner === e.ownerNow ? `${all}, comme aujourd'hui.` : `${all}. Aujourd'hui : ${e.ownerNow}.`;
}

export function rowText(r: CircuitRow, before: CircuitRow | undefined): string {
  return r.upTo != null ? `Jusqu'à ${short(r.upTo)} TND` : before?.upTo != null ? `Au-dessus de ${short(before.upTo)} TND` : 'Tous les montants';
}

/** T156 (docs/modules/cash/demander-un-paiement.md): three ready circuits, chosen in one press, whose effect is said before saving. */
@Component({
  selector: 'app-pay-circuit',
  imports: [ButtonComponent, ErrorComponent, FieldComponent, LoadingComponent, MoneyInputComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire qui valide les paiements." (retry)="load()" /> }
    @else if (page(); as p) {
      <fieldset>
        <legend>Qui valide un paiement ?</legend>
        <div class="cards">
          @for (m of p.models; track m.code) {
            <label class="card" [class.on]="model() === m.code">
              <span class="name"><input type="radio" name="pay-circuit" [checked]="model() === m.code" (change)="pick(m)" /><strong>{{ m.label }}</strong>
                @if (p.chosen === m.code) { <hydra-status tone="ok" label="En place" /> }
                @else if (!p.chosen && m.code === 'EQUILIBREE') { <hydra-status tone="info" label="Conseillée" /> }</span>
              <span>{{ m.help }}</span>
            </label>
          }
          <label class="card" [class.on]="model() === null">
            <span class="name"><input type="radio" name="pay-circuit" [checked]="model() === null" (change)="pick(null)" /><strong>Le gérant valide tout</strong>
              @if (!p.chosen) { <hydra-status tone="ok" label="En place" /> }</span>
            <span>La finance prépare, le gérant approuve chaque paiement, la finance paie.</span>
          </label>
        </div>
      </fieldset>

      @if (current(); as m) {
        <div class="limits">
          @if (m.code === 'EQUILIBREE') {
            <hydra-field label="La finance paie seule jusqu'à (TND)" for="pc-finance">
              <hydra-money-input inputId="pc-finance" [value]="finance()" (valueChange)="limit('finance', $event)" />
            </hydra-field>
          }
          <hydra-field label="Le gérant décide au-dessus de (TND)" for="pc-owner">
            <hydra-money-input inputId="pc-owner" [value]="owner()" (valueChange)="limit('owner', $event)" />
          </hydra-field>
        </div>
        @if (problem(); as why) { <p class="bad" role="alert">{{ why }}</p> }
        @else {
          <ul aria-label="Les étapes, par montant">
            @for (r of rows(); track $index) {
              <li><strong>{{ rowText(r, rows()[$index - 1]) }}</strong><span>{{ people(r) }}</span></li>
            }
          </ul>
          @if (effect(); as e) {
            <p class="effect" role="status">{{ effectText(e) }}</p>
            @if (e.nobody) {
              <p class="warn">{{ e.nobody === 1 ? '1 chantier n\\'a' : e.nobody + ' chantiers n\\'ont' }} pas de chef de projet : le gérant y dira que le travail est fait.</p>
            }
          }
        }
        <p class="hint">Le montant comparé est le total payé au même tiers, sur le même chantier, en 30 jours. Les paiements sans tiers s'additionnent aussi. Un paiement déjà demandé garde son circuit.</p>
      }
      @if (p.own.length) { <p class="warn">Vos propres circuits passent d'abord : {{ p.own.join(', ') }}. Ils se règlent dans « Modèles ».</p> }
      <div class="acts"><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!changed() || !!problem()" [why]="problem() ? 'Corrigez la ligne en rouge.' : 'Changez un choix pour enregistrer.'" (press)="save()" /></div>
    } @else { <hydra-loading /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-4); }
    fieldset { margin: 0; padding: 0; border: 0; min-width: 0; }
    legend { padding: 0 0 var(--hy-3); font-size: var(--hy-text-l); font-weight: 600; }
    .cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(240px, 100%), 1fr)); gap: var(--hy-3); }
    .card { display: grid; gap: var(--hy-2); align-content: start; padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink-2); cursor: pointer; }
    .card.on { border-color: var(--hy-brand); box-shadow: inset 0 0 0 1px var(--hy-brand); }
    .name { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); color: var(--hy-ink); }
    input[type=radio] { flex: none; width: 20px; height: 20px; margin: 0; accent-color: var(--hy-brand); }
    .limits { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(240px, 100%), 280px)); gap: var(--hy-4); }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(180px, 1fr) 3fr; gap: var(--hy-1) var(--hy-3); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    p { margin: 0; }
    .hint { color: var(--hy-ink-2); }
    .effect { font-weight: 600; }
    .bad { color: var(--hy-bad); font-weight: 600; }
    .warn { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .acts { display: flex; }
    @media (max-width: 860px) { li { grid-template-columns: 1fr; } }
  `,
})
export class PayCircuitComponent {
  private readonly api = inject(PayCircuitApi);
  private readonly msgs = inject(MessageService);
  protected readonly page = signal<CircuitPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly model = signal<CircuitCode | null>(null);
  protected readonly finance = signal<number | null>(null);
  protected readonly owner = signal<number | null>(null);
  protected readonly effect = signal<CircuitEffect | null>(null);
  protected readonly current = computed(() => this.page()?.models.find(m => m.code === this.model()) ?? null);
  protected readonly rows = computed(() => this.effect()?.rows ?? this.current()?.rows ?? []);
  protected readonly problem = computed(() => {
    const m = this.current(), owner = this.owner(), finance = this.finance();
    if (!m) return '';
    if (!owner) return 'Écrivez à partir de quel montant le gérant décide.';
    if (m.code === 'EQUILIBREE' && (finance == null || finance > owner)) return 'Le montant du gérant doit être plus grand que celui de la finance.';
    return '';
  });
  protected readonly changed = computed(() => {
    const p = this.page();
    return !!p && (p.chosen !== this.model() || !!p.chosen && (p.ownerAbove !== this.owner() || p.chosen === 'EQUILIBREE' && p.financeUpTo !== this.finance()));
  });
  protected readonly effectText = effectText;
  protected readonly rowText = rowText;

  constructor() { this.load(); }

  protected people(r: CircuitRow): string {
    return r.steps.map(s => `${s.name} (${roleLabel(s.role)})`).join(', puis ');
  }

  protected pick(m: CircuitModel | null): void {
    const p = this.page();
    const mine = !!m && p?.chosen === m.code;
    this.model.set(m?.code ?? null);
    this.finance.set(mine ? p!.financeUpTo : m?.financeUpTo ?? null);
    this.owner.set(mine ? p!.ownerAbove : m?.ownerAbove ?? null);
    this.ask();
  }

  protected limit(which: 'finance' | 'owner', value: number | null): void {
    this[which].set(value);
    this.ask();
  }

  protected load(): void {
    this.failed.set(false);
    this.api.page().subscribe({ next: p => this.show(p), error: () => this.failed.set(true) });
  }

  protected save(): void {
    this.busy.set(true);
    this.api.choose(this.choice()).subscribe({
      next: p => { this.busy.set(false); this.show(p); this.msgs.add({ severity: 'success', summary: 'Enregistré', detail: 'Compte dès la prochaine demande de paiement.' }); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  private show(p: CircuitPage): void {
    this.page.set(p);
    this.pick(p.models.find(m => m.code === p.chosen) ?? null);
  }

  /** The effect of an older choice must not be shown under a newer one. */
  private ask(): void {
    this.effect.set(null);
    if (!this.model() || this.problem()) return;
    const asked = this.choice();
    this.api.effect(asked).subscribe({
      next: e => { if (JSON.stringify(asked) === JSON.stringify(this.choice())) this.effect.set(e); },
      error: () => this.effect.set(null),
    });
  }

  private choice(): CircuitChoice { return { model: this.model(), financeUpTo: this.finance(), ownerAbove: this.owner() }; }
}
