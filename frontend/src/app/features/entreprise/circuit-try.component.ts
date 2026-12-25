import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { ProjectService } from '@app/core/services/project.service';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ChainComponent, ChainLink } from '@app/shared/ui/chain.component';
import { SizeChoice, SizeCircuitApi, TryAnswer, TryStop } from './size-circuit.api';

const TONE: Record<TryStop['state'], ChainLink['tone']> = { WAITS: 'wait', DECIDES: 'ok', PASSED: 'none', NOT_ASKED: 'none' };

/** One stop of the chain: the role, then the real people and what happens there. */
export function stopLink(s: TryStop): ChainLink {
  const who = s.people.length ? s.people.join(', ') : '';
  const what = s.state === 'DECIDES' ? `Décide. ${s.why ?? ''}` : s.state === 'NOT_ASKED' ? 'Pas dérangé.' : s.state === 'WAITS' ? `Valide, puis la demande monte. ${s.why ?? ''}` : s.why ?? 'Passé.';
  return { title: s.label, tone: TONE[s.state], detail: (who && s.state !== 'PASSED' ? `${who} : ` : '') + what.trim() };
}

/** « Essayer » (T163): an invented request, played by the engine itself with the people of a real chantier. Writes nothing. */
@Component({
  selector: 'app-circuit-try',
  imports: [ChainComponent, FieldComponent, MoneyInputComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h3>Essayer</h3>
    <p class="hint">Une commande inventée, 600 m de tuyau, avec les vraies personnes d'un chantier. Rien n'est enregistré.</p>
    <div class="ask">
      <hydra-field label="Chantier" for="ct-site"><hydra-pick inputId="ct-site" [options]="sites()" [chosen]="site()?.label ?? ''" [clearable]="false" (picked)="pickSite($event)" /></hydra-field>
      <hydra-field label="Demandé par" for="ct-who" [optional]="true"><hydra-pick inputId="ct-who" [options]="people()" [chosen]="who()?.label ?? ''" placeholder="Un acheteur" (picked)="who.set($event)" /></hydra-field>
      <hydra-field label="Montant (TND)" for="ct-sum"><hydra-money-input inputId="ct-sum" [value]="amount()" (valueChange)="amount.set($event)" /></hydra-field>
    </div>
    <label class="doubt"><input type="checkbox" [checked]="doubt()" (change)="doubt.set(!doubt())" /> Un contrôle signale quelque chose (déjà commandé, plus que le besoin…)</label>
    @if (problem(); as why) { <p class="bad" role="alert">{{ why }}</p> }
    @else if (answer(); as a) {
      <div aria-live="polite">
        @if (a.direct) { <p class="direct">Personne n'est dérangé : ce montant part sans visa.</p> }
        @else { <hydra-chain [steps]="links()" [column]="true" /> }
      </div>
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    h3, p { margin: 0; }
    h3 { font-size: var(--hy-text-l); }
    .hint { color: var(--hy-ink-2); }
    .ask { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(220px, 100%), 1fr)); gap: var(--hy-4); align-items: start; }
    .doubt { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); cursor: pointer; }
    .doubt input { flex: none; width: 20px; height: 20px; margin: 0; accent-color: var(--hy-brand); }
    .direct { font-weight: 600; }
    .bad { color: var(--hy-bad); font-weight: 600; }
  `,
})
export class CircuitTryComponent {
  private readonly api = inject(SizeCircuitApi);
  /** What is on the screen, saved or not. Null while it has a mistake. */
  readonly circuit = input.required<SizeChoice | null>();
  protected readonly sites = signal<PickOption[]>([]);
  protected readonly people = signal<PickOption[]>([]);
  protected readonly site = signal<PickOption | null>(null);
  protected readonly who = signal<PickOption | null>(null);
  protected readonly amount = signal<number | null>(36000);
  protected readonly doubt = signal(false);
  protected readonly answer = signal<TryAnswer | null>(null);
  protected readonly problem = signal('');
  protected readonly links = computed(() => (this.answer()?.stops ?? []).map(stopLink));
  private turn = 0;

  constructor() {
    inject(ProjectService).list().subscribe({
      next: list => { this.sites.set(list.map(p => ({ id: p.id, label: p.name }))); if (this.sites().length) this.pickSite(this.sites()[0]); },
      error: () => this.problem.set('Impossible de lire les chantiers.'),
    });
    effect(() => {
      const circuit = this.circuit(), site = this.site(), who = this.who(), amount = this.amount(), doubt = this.doubt();
      untracked(() => {
        const mine = ++this.turn;                    // the answer of an older question is not shown under a newer one
        if (!circuit || !site || amount == null) { this.answer.set(null); return; }
        this.api.play({ circuit, projectId: site.id, askerId: who?.id ?? null, amount, doubt }).subscribe({
          next: a => { if (mine === this.turn) { this.problem.set(''); this.answer.set(a); } },
          error: err => { if (mine === this.turn) { this.answer.set(null); this.problem.set(serverMessage(err, 'Impossible d\'essayer pour le moment.')); } },
        });
      });
    });
  }

  protected pickSite(s: PickOption | null): void {
    if (!s) return;
    this.site.set(s);
    this.who.set(null);
    this.api.people(s.id).subscribe({ next: list => { if (this.site()?.id === s.id) this.people.set(list.map(p => ({ id: p.id, label: p.name }))); }, error: () => this.people.set([]) });
  }
}
