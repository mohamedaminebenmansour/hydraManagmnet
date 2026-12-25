import { ChangeDetectionStrategy, Component, computed, input, model } from '@angular/core';
import { dateText } from '@app/shared/forms/date-text';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { SubAnswer, SubQuestion } from './sub-answer.api';

/**
 * T155 (FS1): « Pour quelle situation ? ». The situations of the subcontractor, what HYDRA proposes already ticked, « Pas encore validée » and « Autre chose ».
 * `<app-sub-answer [question]="q" [amount]="ttc()" [(answer)]="answer" />`
 */
@Component({
  selector: 'app-sub-answer',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <fieldset>
      <legend>Pour quelle situation ?</legend>
      <p class="hint">Contrat {{ question().contract }}. La facture ne s'ajoute pas au compte : elle prouve un travail déjà validé.</p>
      @for (s of rows(); track s.id) {
        <label [class.on]="s.on" [class.off]="s.taken">
          <input type="checkbox" [checked]="s.on" [disabled]="!!s.taken" (change)="toggle(s.id)" />
          <span><b>Situation n°{{ s.number }}</b> @if (s.opening) { (situation de départ) } <small>jusqu'au {{ day(s.periodEnd) }}{{ s.taken }}</small></span>
          <strong>{{ money(s.amount) }}</strong>
        </label>
      }
      <label [class.on]="waiting()">
        <input type="radio" [checked]="waiting()" (change)="answer.set({ situations: [], other: false })" />
        <span><b>Situation pas encore validée</b> <small>rien ne sera dû avant la validation du travail</small></span>
      </label>
      <label [class.on]="answer().other">
        <input type="radio" [checked]="answer().other" (change)="answer.set({ situations: [], other: true })" />
        <span><b>Autre chose</b> <small>une facture ordinaire, en plus de son contrat</small></span>
      </label>
      @if (gap(); as g) {
        <p class="gap" role="status"><hydra-icon name="late" /> {{ money(abs(g)) }} TND de {{ g > 0 ? 'plus' : 'moins' }} que {{ answer().situations.length > 1 ? 'les situations choisies' : 'la situation choisie' }}.</p>
      }
    </fieldset>
  `,
  styles: `
    fieldset { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-2); margin: 0; padding: 0; border: 0; }
    legend { padding: 0; margin-bottom: var(--hy-1); font-weight: 700; }
    label { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); padding: var(--hy-2) var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); cursor: pointer; }
    label:has(:focus-visible) { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    label span { flex: 1; min-width: 0; }
    label strong { white-space: nowrap; }
    input { flex: none; width: 20px; height: 20px; accent-color: var(--hy-brand); }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .on { border-color: var(--hy-brand); box-shadow: 0 0 0 1px var(--hy-brand); }
    .off { background: var(--hy-ground); color: var(--hy-ink-2); cursor: default; }
    .hint { margin: 0; color: var(--hy-ink-2); }
    .gap { display: flex; align-items: center; gap: var(--hy-2); margin: 0; color: var(--hy-wait); font-weight: 600; }
  `,
})
export class SubAnswerComponent {
  readonly question = input.required<SubQuestion>();
  /** The TTC of the invoice, to say the difference at once. */
  readonly amount = input<number | null>(null);
  readonly answer = model.required<SubAnswer>();

  protected readonly day = dateText;
  protected readonly money = moneyText;
  protected readonly abs = Math.abs;
  protected readonly waiting = computed(() => !this.answer().other && !this.answer().situations.length);
  /** The free ones first: those already invoiced are only there to be recognised. */
  protected readonly rows = computed(() => this.question().situations.filter(s => !s.opening || this.answer().situations.includes(s.id))
    .map(s => ({ ...s, on: this.answer().situations.includes(s.id), taken: s.invoice ? ` · déjà sur la facture ${s.invoice.reference ?? 'sans numéro'}` : '' }))
    .sort((a, b) => Number(!!a.taken) - Number(!!b.taken) || a.number - b.number));
  protected readonly gap = computed(() => {
    const chosen = this.question().situations.filter(s => this.answer().situations.includes(s.id));
    if (!chosen.length || !this.amount()) return null;
    return Math.round((this.amount()! - chosen.reduce((n, s) => n + s.amount, 0)) * 1000) / 1000 || null;
  });

  protected toggle(id: string): void {
    const now = this.answer().situations;
    this.answer.set({ situations: now.includes(id) ? now.filter(x => x !== id) : [...now, id], other: false });
  }
}
