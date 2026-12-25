import { ChangeDetectionStrategy, Component, computed, model } from '@angular/core';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { FactRow, QUESTIONS } from './facts.api';

/** T177: one question of the contract being answered: a value, « rien n'est écrit », or nothing yet. */
@Component({
  selector: 'app-fact-row',
  imports: [ButtonComponent, DateInputComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let r = row(); @let q = question();
    <fieldset>
      <legend>{{ r.label }}</legend>
      <small>{{ q.hint }}</small>
      <div class="answer">
        @if (q.one; as one) {
          @for (c of one; track c[0]) { <label class="chip" [class.on]="r.answer === 'VALUE' && r.choice[0] === c[0]"><input type="radio" [name]="'f-' + r.kind" [checked]="r.answer === 'VALUE' && r.choice[0] === c[0]" (change)="patch({ answer: 'VALUE', choice: [c[0]] })" />{{ c[1] }}</label> }
        }
        @if (q.many; as many) {
          @for (c of many; track c[0]) { <label class="chip" [class.on]="r.choice.includes(c[0])"><input type="checkbox" [checked]="r.choice.includes(c[0])" (change)="turn(c[0])" />{{ c[1] }}</label> }
        }
        @if (r.kind === 'START' && r.choice[0] === 'DAY') { <hydra-date-input inputId="f-day" [value]="r.day" (valueChange)="patch({ day: $event })" /> }
        @if (r.choice[0] === 'LEVELS') {
          <div class="levels">
            @for (l of r.levels; track $index; let i = $index) {
              <span class="line">À partir de <input class="hy-input" inputmode="numeric" [attr.aria-label]="'Palier ' + (i + 1) + ', jours de retard'" [value]="l.from" (input)="level(i, { from: $any($event.target).value })" /> jours :
                <input class="hy-input" inputmode="decimal" [attr.aria-label]="'Palier ' + (i + 1) + ', part de la garantie'" [value]="l.rate" (input)="level(i, { rate: $any($event.target).value })" /> % de la garantie</span>
            }
            @if (r.levels.length < 6) { <hydra-button kind="quiet" icon="add" label="Ajouter un palier" (press)="patch({ levels: r.levels.concat({ from: '', rate: '' }) })" /> }
          </div>
        }
        @if (unit(); as u) {
          <span class="line"><input class="hy-input" inputmode="decimal" [id]="'f-' + r.kind" [attr.aria-label]="r.label + ', ' + u" [value]="r.number" (input)="number($any($event.target).value)" /> {{ u }}</span>
        }
        @if (r.kind === 'PAY' && r.choice[0] === 'CLIENT') {
          <span class="line">pour <input class="hy-input" inputmode="decimal" placeholder="100" aria-label="Part qui attend le client, %" [value]="r.share" (input)="patch({ share: $any($event.target).value })" /> % du montant, le reste après l'attachement</span>
        }
        <label class="chip" [class.on]="r.answer === 'NOTHING'"><input type="checkbox" [checked]="r.answer === 'NOTHING'" (change)="nothing()" />Rien n'est écrit</label>
        <span class="line page">Page <input class="hy-input" maxlength="20" [attr.aria-label]="'Page du papier, ' + r.label" [value]="r.page" (input)="patch({ page: $any($event.target).value })" /></span>
      </div>
    </fieldset>
  `,
  styles: `
    fieldset { display: grid; gap: var(--hy-1); min-width: 0; margin: 0; padding: var(--hy-2) 0 var(--hy-3); border: 0; border-bottom: 1px solid var(--hy-line); }
    legend { float: left; padding: 0; font-weight: 600; }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .answer { display: flex; flex-wrap: wrap; gap: var(--hy-2) var(--hy-3); align-items: center; }
    .chip { display: inline-flex; gap: var(--hy-2); align-items: center; min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); cursor: pointer; }
    .chip.on { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand-strong); font-weight: 600; }
    .chip:focus-within { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .line { display: inline-flex; flex-wrap: wrap; gap: var(--hy-1) var(--hy-2); align-items: center; }
    .line input { width: 90px; text-align: end; font-variant-numeric: tabular-nums; }
    .page { margin-inline-start: auto; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .page input { width: 80px; text-align: start; }
    .levels { display: grid; gap: var(--hy-2); justify-items: start; width: 100%; }
    @media (max-width: 640px) { .page { margin-inline-start: 0; } }
  `,
})
export class FactRowComponent {
  readonly row = model.required<FactRow>();
  protected readonly question = computed(() => QUESTIONS[this.row().kind]);
  /** The unit of the number asked now, null when no number is asked. */
  protected readonly unit = computed(() => { const q = this.question(), r = this.row(); return q.ways ? q.ways[r.choice[0]] ?? null : !q.unit || q.one && !r.choice.length ? null : q.unit; });

  protected patch(p: Partial<FactRow>): void { this.row.set({ ...this.row(), ...p }); }
  protected number(value: string): void { this.patch({ number: value, answer: value.trim() || this.question().one ? 'VALUE' : '' }); }
  protected nothing(): void { this.patch(this.row().answer === 'NOTHING' ? { answer: '' } : { answer: 'NOTHING', choice: [], number: '', day: '', share: '', levels: [{ from: '', rate: '' }] }); }

  protected turn(code: string): void {
    const choice = this.row().choice.includes(code) ? this.row().choice.filter(c => c !== code) : [...this.row().choice, code];
    this.patch({ choice, answer: choice.length ? 'VALUE' : '' });
  }

  protected level(i: number, p: Partial<{ from: string; rate: string }>): void { this.patch({ levels: this.row().levels.map((l, x) => (x === i ? { ...l, ...p } : l)) }); }
}
