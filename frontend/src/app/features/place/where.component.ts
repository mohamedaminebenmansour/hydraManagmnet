import { ChangeDetectionStrategy, Component, computed, effect, input, output, signal, untracked } from '@angular/core';
import { FieldComponent } from '@app/shared/forms/field.component';
import { WorkLine } from './place.api';
import { num, placeSay } from './place-words';

export interface Stretch { line: WorkLine; from: number; to: number }

/** A stretch of a line, said as the site says it: « de P5 + 20 m à P6 ». For a problem and for a difficult place. */
@Component({
  selector: 'app-where',
  imports: [FieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (lines().length > 1 || optional()) {
      <hydra-field label="Ligne" for="wh-line"><select #w id="wh-line" class="hy-input" (change)="other(w.value)">@if (optional()) { <option value="">Tout le chantier</option> }@for (x of lines(); track x.id) { <option [value]="x.id" [selected]="x.id === line()?.id">{{ x.name }}</option> }</select></hydra-field>
    }
    @if (line(); as l) {
      <div class="two">
        <hydra-field label="Depuis le point" for="wh-from"><select #f id="wh-from" class="hy-input" (change)="fromPoint.set(f.value)">@for (x of l.points; track x.label) { <option [value]="x.label" [selected]="x.label === fromPoint()">{{ x.label }}</option> }</select></hydra-field>
        <hydra-field label="Et après (m)" for="wh-fm" [optional]="true"><input #a id="wh-fm" class="hy-input num" inputmode="decimal" [value]="fromMore()" (input)="fromMore.set(a.value)" /></hydra-field>
        <hydra-field label="Jusqu'au point" for="wh-to"><select #t id="wh-to" class="hy-input" (change)="toPoint.set(t.value)">@for (x of l.points; track x.label) { <option [value]="x.label" [selected]="x.label === toPoint()">{{ x.label }}</option> }</select></hydra-field>
        <hydra-field label="Et après (m)" for="wh-tm" [optional]="true"><input #b id="wh-tm" class="hy-input num" inputmode="decimal" [value]="toMore()" (input)="toMore.set(b.value)" /></hydra-field>
      </div>
      <p role="status" [class.bad]="!value()">{{ value() ? say() : 'La fin est avant le début, ou un nombre ne se lit pas.' }}</p>
    }
  `,
  styles: `
    :host, .two { display: grid; gap: var(--hy-3); }
    .two { grid-template-columns: repeat(2, minmax(0, 1fr)); align-items: end; }
    .num { text-align: end; }
    p { margin: 0; font-weight: 600; } .bad { color: var(--hy-bad); }
  `,
})
export class WhereComponent {
  readonly lines = input.required<WorkLine[]>();
  readonly start = input<Stretch | null>(null);
  /** Without a line: the whole chantier. */
  readonly optional = input(false);
  /** undefined: cannot be read. null: no line. */
  readonly said = output<Stretch | null | undefined>();
  protected readonly line = signal<WorkLine | null>(null);
  protected readonly fromPoint = signal('');
  protected readonly fromMore = signal('');
  protected readonly toPoint = signal('');
  protected readonly toMore = signal('');
  protected readonly value = computed<Stretch | null>(() => {
    const l = this.line(), from = this.pk(this.fromPoint(), this.fromMore()), to = this.pk(this.toPoint(), this.toMore());
    return l && from !== null && to !== null && to >= from ? { line: l, from, to } : null;
  });
  protected readonly say = computed(() => { const v = this.value()!; return v.to - v.from < 0.5 ? `À ${placeSay(v.line.points, v.from)}` : `De ${placeSay(v.line.points, v.from)} à ${placeSay(v.line.points, v.to)}`; });

  constructor() {
    effect(() => { const s = this.start(), all = this.lines(); untracked(() => s ? this.set(s) : this.other(this.optional() ? '' : all[0]?.id ?? '')); });
    effect(() => { const v = this.value(), l = this.line(); untracked(() => this.said.emit(l ? v ?? undefined : null)); });
  }

  protected other(id: string): void { const l = this.lines().find(x => x.id === id) ?? null; if (l) this.set({ line: l, from: l.points[0].pk, to: l.points[0].pk }); else this.line.set(null); }
  private set(s: Stretch): void {
    const at = (pk: number) => { const p = [...s.line.points].reverse().find(x => x.pk <= pk + 0.05) ?? s.line.points[0], more = Math.round((pk - p.pk) * 10) / 10; return { p: p.label, more: more > 0 ? String(more).replace('.', ',') : '' }; };
    const a = at(s.from), b = at(s.to);
    this.line.set(s.line);
    this.fromPoint.set(a.p); this.fromMore.set(a.more); this.toPoint.set(b.p); this.toMore.set(b.more);
  }
  private pk(label: string, more: string): number | null {
    const p = this.line()?.points.find(x => x.label === label), add = num(more);
    return !p || Number.isNaN(add) || (add ?? 0) < 0 ? null : Math.min(p.pk + (add ?? 0), this.line()!.to);
  }
}
