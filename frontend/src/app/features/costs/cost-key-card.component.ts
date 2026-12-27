import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CostService } from '@app/core/services/cost.service';
import { CostKeyState, CostKind, costStateLook, natureLabel, placeLabel } from '@app/core/models/cost.model';
import { CostKeyDialogComponent } from './cost-key-dialog.component';
import { ButtonComponent } from '@app/shared/ui/button.component';

/** V1.7 — « Imputation » on an order, an invoice or a payment. Shows nothing to a person without a cost permission. */
@Component({
    selector: 'app-cost-key-card',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [ButtonComponent, CostKeyDialogComponent],
    template: `
    @if (state(); as s) {
      <section class="ck" aria-label="Imputation">
        <div class="top">
          <strong><i class="pi pi-sitemap" aria-hidden="true"></i> Imputation</strong>
          @if (s.follows) {
            <span class="muted">Ce paiement suit l'imputation de ses factures.</span>
          } @else {
            @let k = look(s.shares.length ? 'OK' : 'TODO');
            <span class="chip" [style.--c]="k.color" [style.--s]="k.soft"><i class="pi" [class]="k.icon" aria-hidden="true"></i> {{ k.label }}</span>
            @if (s.source === 'ORDER') { <span class="muted">Reprise du bon de commande</span> }
          }
          @if (s.canEdit) {
            <hydra-button [label]="s.shares.length ? 'Modifier' : 'Imputer'" icon="sign" (press)="open.set(true)" />
          }
        </div>
        @if (s.shares.length) {
          <ul>
            @for (x of s.shares; track $index) {
              <li>
                @if (s.shares.length > 1) { <b>{{ x.percent.toLocaleString('fr-FR') }} %</b> }
                @if (x.projectId !== s.projectId) { {{ x.projectName }} · }
                {{ place(x.place, x.lot) }}@if (x.article) { · {{ x.article }} } · {{ nature(x.nature) }}
              </li>
            }
          </ul>
        }
        <app-cost-key-dialog [state]="s" [(visible)]="open" (saved)="state.set($event)" />
      </section>
    }
  `,
    styles: [`
    .ck { border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: var(--hy-3) 14px; margin-bottom: var(--hy-4); background: var(--hy-surface); }
    .top { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
    .top button { margin-inline-start: auto; }
    .muted { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .chip { display: inline-flex; align-items: center; gap: 5px; padding: 3px 10px; border-radius: 999px; font-size: var(--hy-text-s);
            font-weight: 700; background: var(--s); color: var(--c); }
    ul { list-style: none; margin: var(--hy-2) 0 0; padding: 0; display: flex; flex-direction: column; gap: var(--hy-1); font-size: var(--hy-text); }
  `]
})
export class CostKeyCardComponent {
  private costs = inject(CostService);
  private auth = inject(AuthService);

  kind = input.required<CostKind>();
  docId = input.required<string>();
  state = signal<CostKeyState | null>(null);
  open = signal(false);
  readonly look = costStateLook;
  readonly place = placeLabel;
  readonly nature = natureLabel;

  constructor() {
    effect(onCleanup => {
      const kind = this.kind();
      const id = this.docId();
      if (!this.auth.can(PERM.COST_READ) && !this.auth.can(PERM.COST_ASSIGN)) return;
      // 404 = not an expense (a cash box refill) or not visible: the card stays hidden.
      const sub = this.costs.key(kind, id).subscribe({ next: s => this.state.set(s), error: () => this.state.set(null) });
      onCleanup(() => sub.unsubscribe());
    });
  }
}
