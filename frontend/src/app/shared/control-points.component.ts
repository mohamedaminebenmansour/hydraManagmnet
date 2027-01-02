import { ChangeDetectionStrategy, Component, computed, input, model, output } from '@angular/core';
import { ControlMode, ControlPoint } from '@app/core/services/control.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { IconName } from '@app/shared/ui/icons';

const PLAIN = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 3 });
const LOOK: Record<Exclude<ControlMode, 'OFF'>, { word: string; icon: IconName }> = {
  WARN: { word: 'À vérifier', icon: 'late' }, REASON: { word: 'Motif demandé', icon: 'sign' }, SECOND: { word: 'Deuxième personne', icon: 'team' }, BLOCK: { word: 'Bloqué', icon: 'refused' },
};

/** T442: SECOND asks a reason too, and the server says if another person must confirm. */
const needs = (m: ControlMode) => m === 'REASON' || m === 'SECOND';

/** The action may be asked now: nothing blocked, and the reason written when one is needed. */
export function mayGoOn(points: readonly ControlPoint[], reason: string): boolean {
  return !points.some(p => p.mode === 'BLOCK') && (!points.some(p => needs(p.mode)) || reason.trim().length >= 3);
}

/**
 * What the checks of the company say before an action, the same on every screen (docs/modules/platform/controles.md CT3).
 * `<hydra-control-points [points]="preview.points" [(reason)]="reason" />`
 */
@Component({
  selector: 'hydra-control-points',
  imports: [ButtonComponent, FieldComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (rows().length) {
      <ul [attr.aria-label]="title()">
        @for (r of rows(); track $index) {
          <li [class]="r.mode.toLowerCase()"><span class="word"><hydra-icon [name]="r.icon" /> {{ r.word }}</span><span>{{ r.text }}
            @if (r.instead) { <hydra-button [label]="'Oui, ' + money(r.instead) + ' TND'" (press)="correct.emit(r.instead)" /> }</span></li>
        }
      </ul>
      @if (second()) { <p>Cela ne compte pas encore : une autre personne qui peut valider confirme, ou le gérant seul.</p> }
      @if (asks()) {
        <hydra-field label="Motif pour continuer" for="cp-reason" help="Votre entreprise demande une raison. Elle est gardée avec votre nom.">
          <textarea #t id="cp-reason" class="hy-input" rows="2" maxlength="500" [value]="reason()" (input)="reason.set(t.value)"></textarea>
        </hydra-field>
      }
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    :host:empty { display: none; }
    ul { display: grid; gap: var(--hy-1); margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: 150px minmax(0, 1fr); gap: var(--hy-1) var(--hy-3); padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); }
    li hydra-button { display: block; margin-top: var(--hy-2); }
    p { margin: 0; font-weight: 600; }
    .word { color: var(--hy-wait); font-weight: 700; }
    .block { background: var(--hy-bad-soft); }
    .block .word { color: var(--hy-bad); }
    @media (max-width: 640px) { li { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class ControlPointsComponent {
  readonly points = input.required<readonly ControlPoint[]>();
  readonly title = input('Contrôles avant de continuer');
  readonly reason = model('');
  /** T338: the person meant this amount. Every screen where an amount is typed listens. */
  readonly correct = output<number>();
  /** « 20 », as in the question, never « 20,000 »: it is read as twenty thousand by the very person who is asked. */
  protected readonly money = (v: number): string => PLAIN.format(v);
  protected readonly asks = computed(() => this.points().some(p => needs(p.mode)) && !this.points().some(p => p.mode === 'BLOCK'));
  protected readonly second = computed(() => this.points().some(p => p.mode === 'SECOND'));
  /** What stops first. */
  protected readonly rows = computed(() => (['BLOCK', 'SECOND', 'REASON', 'WARN'] as const).flatMap(m => this.points().filter(p => p.mode === m).map(p => ({ ...p, ...LOOK[m], text: p.text.replace(/« /g, '«\u00a0').replace(/ »/g, '\u00a0»') }))));
}
