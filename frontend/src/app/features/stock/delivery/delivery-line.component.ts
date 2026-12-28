import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { num, qty } from '@app/features/field/site-day-words';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LeftLine } from '../reception.api';

/** What the person typed for one line. counted empty: « Conforme », the paper is right. shares: by place asked in the form. more (T316): all was received, and some came again. */
export interface TypedLine extends LeftLine { paper: string; counted: string; refused: string; reason: string; shares: Record<string, string>; more?: boolean }

export const typedLine = (l: LeftLine): TypedLine => ({ ...l, paper: l.left > 0 ? qty(l.left) : '', counted: '', refused: '', reason: '', shares: {} });
const value = (t: string): number => num(t) ?? 0;
/** Counted less refused: what enters the stock. */
export const accepted = (l: TypedLine): number => (num(l.counted) ?? value(l.paper)) - value(l.refused);
export const arrived = (l: TypedLine): boolean => (l.left > 0 || !!l.more) && (value(l.paper) > 0 || value(l.counted) > 0);

/** T316: how much of this line is above what the order still waits for. */
export const above = (l: TypedLine): number => arrived(l) ? Math.max(0, Math.round((accepted(l) - l.left) * 1000) / 1000) || 0 : 0;

/** What is wrong in this line, in words; empty when it can be sent. The server refuses the same cases. */
export function lineProblem(l: TypedLine): string {
  const said = (t: string) => `« ${l.item} » : ${t}`;
  if ([l.paper, l.counted, l.refused, ...Object.values(l.shares)].some(t => Number.isNaN(value(t)))) return said('une quantité n\'est pas un nombre.');
  if (!arrived(l)) return '';
  if (l.toCount && !l.counted.trim()) return said('écrivez la quantité comptée. Ce matériel se compte à chaque livraison.');
  if (accepted(l) < 0) return said('on ne refuse pas plus que ce qui est arrivé.');
  if (value(l.refused) > 0 && !l.reason.trim()) return said('dites pourquoi une partie est refusée.');
  if (Object.values(l.shares).reduce((s, t) => s + value(t), 0) > accepted(l)) return said('vous partagez plus que ce qui est accepté.');
  return '';
}

/** T316: not an error but a question, asked once before the save: a wrong key looks the same as a full truck. */
export const aboveQuestion = (l: TypedLine): string =>
  `« ${l.item} » : il reste ${qty(l.left)} ${l.uom} à recevoir, et vous en écrivez ${qty(accepted(l))}. C'est ${qty(above(l))} ${l.uom} de plus que la commande.`;

/** T143 (MV5 to MV7): one material of a delivery: the paper, what we count, what we refuse, and the part that goes to another place. */
@Component({
  selector: 'app-delivery-line',
  imports: [ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let l = line();
    <strong>{{ l.item }} @if (l.toCount && l.left > 0) { <em><hydra-icon name="late" /> À compter</em> }</strong>
    @if (l.left === 0 && !l.more) { <small>Déjà tout reçu</small> <div><hydra-button kind="quiet" icon="add" label="Il en est arrivé encore" (press)="set({ more: true })" /></div> }
    @else {
      <div class="two">
        <label>Sur le bon <span><input class="hy-input" inputmode="decimal" [attr.aria-label]="'Sur le bon, ' + l.item" [value]="l.paper" (input)="set({ paper: $any($event.target).value })" /> {{ l.uom }}</span></label>
        <label>Compté <span><input class="hy-input" inputmode="decimal" [attr.aria-label]="'Compté, ' + l.item" [placeholder]="l.toCount ? 'À écrire' : 'Conforme'" [value]="l.counted" (input)="set({ counted: $any($event.target).value })" /> {{ l.uom }}</span></label>
      </div>
      <small>Reste à recevoir : {{ qty(l.left) }} {{ l.uom }}{{ l.left === l.ordered ? '' : ' sur ' + qty(l.ordered) }}</small>
      @if (refusing() || l.refused) {
        <div class="two">
          <label>Refusé <span><input class="hy-input" inputmode="decimal" [attr.aria-label]="'Refusé, ' + l.item" [value]="l.refused" (input)="set({ refused: $any($event.target).value })" /> {{ l.uom }}</span></label>
          <label>Pourquoi <input class="hy-input" maxlength="200" placeholder="Ex. : cassé, mauvais diamètre" [attr.aria-label]="'Pourquoi refusé, ' + l.item" [value]="l.reason" (input)="set({ reason: $any($event.target).value })" /></label>
        </div>
      } @else { <div><hydra-button kind="quiet" icon="refused" label="Refuser une partie" (press)="refusing.set(true)" /></div> }
      @for (p of places(); track p.id) {
        <label class="share">dont {{ p.label }} <span><input class="hy-input" inputmode="decimal" placeholder="0" [attr.aria-label]="'Part pour ' + p.label + ', ' + l.item" [value]="l.shares[p.id] ?? ''" (input)="set({ shares: withShare(p.id, $any($event.target).value) })" /> {{ l.uom }}</span></label>
      }
      @if (extra() > 0) { <p class="gap"><hydra-icon name="late" /> {{ qty(extra()) }} {{ l.uom }} de plus que la commande : l'acheteur décidera.</p> }
      @if (missing() > 0) { <p class="gap"><hydra-icon name="late" /> {{ qty(missing()) }} {{ l.uom }} à réclamer au fournisseur.</p> }
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    strong { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--hy-1) var(--hy-3); overflow-wrap: anywhere; }
    em { color: var(--hy-wait); font-size: var(--hy-text-s); font-style: normal; }
    .two { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: var(--hy-3); }
    label { display: grid; gap: var(--hy-1); min-width: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    label span { display: flex; align-items: center; gap: var(--hy-1); font-weight: 500; }
    span input { min-width: 0; text-align: end; font-weight: 700; }
    .share { grid-template-columns: minmax(0, 1fr) 150px; align-items: center; }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    p { margin: 0; }
    .gap { display: flex; gap: var(--hy-1); color: var(--hy-wait); font-size: var(--hy-text-s); font-weight: 600; }
  `,
})
export class DeliveryLineComponent {
  readonly line = input.required<TypedLine>();
  /** The other places of this delivery. */
  readonly places = input<{ id: string; label: string }[]>([]);
  readonly changed = output<TypedLine>();
  protected readonly refusing = signal(false);
  protected readonly qty = qty;
  /** Only once something was typed: a line not counted yet is not a gap. */
  protected readonly missing = computed(() => { const l = this.line(); return l.counted.trim() || l.refused.trim() ? Math.max(0, value(l.paper) - accepted(l)) || 0 : 0; });
  protected readonly extra = computed(() => { const l = this.line(); return lineProblem(l) ? 0 : above(l); });
  protected set(p: Partial<TypedLine>): void { this.changed.emit({ ...this.line(), ...p }); }
  protected withShare(place: string, typed: string): Record<string, string> { return { ...this.line().shares, [place]: typed }; }
}
