import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { ArrivalProblem } from '@app/core/models/site-entry.model';
import { PERM } from '@app/core/permissions';
import { StatusComponent } from '@app/shared/ui/status.component';

/** T391 (docs/modules/field/arrivee.md AR11): who has the problem of this truck, and what was answered to the site. */
@Component({
  selector: 'app-arrival-problem',
  imports: [RouterLink, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let p = problem();
    <hydra-status [tone]="p.open ? 'wait' : 'ok'" [label]="p.open ? 'Attend une réponse' : 'Réponse donnée au chantier'" />
    <span>{{ text() }}</span>
    @if (mayRead) { <a [routerLink]="['/tickets', p.id]">{{ p.open ? 'Répondre au chantier' : 'Voir le signalement' }}</a> }
  `,
  styles: `
    :host { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-3); margin: 0 0 var(--hy-4); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    span { overflow-wrap: anywhere; }
    a { display: inline-flex; align-items: center; min-height: var(--hy-touch); font-weight: 600; }
  `,
})
export class ArrivalProblemComponent {
  readonly problem = input.required<ArrivalProblem>();
  protected readonly mayRead = inject(AuthService).can(PERM.TICKET_READ);
  protected readonly text = computed(() => {
    const p = this.problem();
    if (!p.open) return p.answer ? `« ${p.answer} »` : '';
    return `${p.has ? `${p.has} s'en occupe.` : 'Personne ne l\'a encore : confiez-le.'}${p.told ? ` ${p.told} est prévenu aussi.` : ''}`;
  });
}
