import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { Router } from '@angular/router';
import { CashService } from '@app/core/services/cash.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { MoneyChainComponent } from './money-chain.component';
import { MoneyPanel } from './money-panel.service';
import { OperationFormComponent } from './operation-form.component';
import { OperationResult, SENT } from './operation.api';

/** T69: the one money form beside any page, then the answer: what was saved, what to check, and where the money went. */
@Component({
  selector: 'app-money-panel',
  imports: [ButtonComponent, IconComponent, MoneyChainComponent, OperationFormComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="saved() ? 'Enregistré' : panel.start()?.redoId ? 'Refaire le paiement' : 'Nouvelle opération'" [open]="open()" (openChange)="!$event && close()" [dirty]="dirty()">
      @if (saved(); as r) {
        <div class="answer">
          <p class="ok" role="status"><hydra-icon name="ok" /> <b>{{ sent[r.state] }}</b></p>
          @for (w of r.warnings; track w) { <p class="warn"><hydra-icon name="late" /> <span><b>À vérifier.</b> {{ w }}</span></p> }
          <app-money-chain [id]="r.id" />
          <div class="acts">
            <hydra-button icon="add" label="Autre opération" (press)="again()" />
            <hydra-button icon="open" label="Voir l'opération" (press)="see(r.id)" />
            <hydra-button kind="main" icon="ok" label="Terminé" (press)="close()" />
          </div>
        </div>
      } @else if (panel.start(); as s) {
        <app-operation-form [narrow]="true" [start]="s" (done)="done($event)" />
      }
    </hydra-panel>
  `,
  styles: `
    .answer { display: grid; gap: var(--hy-3); }
    p { display: flex; gap: var(--hy-2); margin: 0; padding: var(--hy-3); border-radius: var(--hy-r-s); }
    p hydra-icon { margin-top: 3px; }
    .ok { background: var(--hy-ok-soft); } .ok hydra-icon { color: var(--hy-ok); }
    .warn { background: var(--hy-wait-soft); } .warn hydra-icon, .warn b { color: var(--hy-wait); }
    .acts { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--hy-2); }
  `,
})
export class MoneyPanelComponent {
  protected readonly panel = inject(MoneyPanel);
  private readonly cash = inject(CashService);
  private readonly router = inject(Router);
  private readonly form = viewChild(OperationFormComponent);
  protected readonly sent = SENT;
  protected readonly saved = signal<OperationResult | null>(null);
  protected readonly open = computed(() => !!this.panel.start());
  protected readonly dirty = computed(() => !this.saved() && (this.form()?.s.dirty() ?? false));
  private changed = false;

  protected done(r: OperationResult): void {
    this.changed = true;
    this.cash.invalidatePots();
    this.saved.set(r);
  }

  /** The same kind and chantier, nothing else: a second payment is not the first one. */
  protected again(): void {
    const s = this.panel.start();
    this.panel.start.set({ kind: s?.kind, projectId: s?.projectId, fromPotId: s?.fromPotId, toPotId: s?.toPotId });
    this.saved.set(null);
  }

  protected see(id: string): void {
    this.reset();
    void this.router.navigate(['/tresorerie/operations', id]);
  }

  /** The page behind is read again: it shows the new figures. */
  protected close(): void {
    if (this.changed) this.panel.refresh();
    this.reset();
  }

  private reset(): void {
    this.panel.start.set(null);
    this.saved.set(null);
    this.changed = false;
  }
}
