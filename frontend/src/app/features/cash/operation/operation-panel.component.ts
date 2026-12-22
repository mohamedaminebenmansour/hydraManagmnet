import { ChangeDetectionStrategy, Component, computed, effect, inject, linkedSignal, signal, untracked, viewChild } from '@angular/core';
import { CashService } from '@app/core/services/cash.service';
import { OperationPanelService } from '@app/core/services/operation-panel.service';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { OperationResult } from './operation.api';
import { OperationFormComponent } from './operation-form.component';
import { startOf } from './operation-start';
import { OperationWentComponent } from './operation-went.component';

/** The one money form in a panel above any page (T71). Once in the application, in the frame of the pages. */
@Component({
  selector: 'app-operation-panel',
  imports: [OperationFormComponent, OperationWentComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="title()" [open]="open()" (openChange)="$event || close()" [dirty]="dirty()">
      @if (start(); as s) {
        @if (result(); as r) { <app-operation-went [result]="r" [again]="true" (closed)="close()" (another)="again()" /> }
        @else { <app-operation-form [narrow]="true" [start]="s" (done)="done($event)" /> }
      }
    </hydra-panel>
  `,
})
export class OperationPanelComponent {
  private readonly panel = inject(OperationPanelService);
  private readonly cash = inject(CashService);
  private readonly form = viewChild(OperationFormComponent);
  protected readonly open = computed(() => this.panel.asked() !== null);
  protected readonly start = linkedSignal(() => { const q = this.panel.asked(); return q && startOf(q); });
  protected readonly result = signal<OperationResult | null>(null);
  protected readonly dirty = computed(() => !this.result() && (this.form()?.s.dirty() ?? false));
  protected readonly title = computed(() => (this.result() ? 'C\'est enregistré' : this.start()?.redoId ? 'Refaire le paiement' : 'Nouvelle opération'));
  private wrote = false;

  constructor() {
    // « Voir l'opération » leaves the page: the frame closes the panel, and the next one starts empty.
    effect(() => { if (!this.open()) untracked(() => { this.result.set(null); this.wrote = false; }); });
  }

  protected done(r: OperationResult): void {
    this.result.set(r);
    this.wrote = true;
    this.cash.invalidatePots();
  }

  protected again(): void {
    this.start.set({ kind: 'OUT' });
    this.result.set(null);
  }

  /** The page behind reads its figures again only when the panel closes: it would jump under the answer. */
  protected close(): void {
    if (this.wrote) this.panel.saved.update(n => n + 1);
    this.panel.asked.set(null);
  }
}
