import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked, viewChild } from '@angular/core';
import { CashService } from '@app/core/services/cash.service';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { OperationResult } from './operation.api';
import { OperationFormComponent } from './operation-form.component';
import { OperationWentComponent } from './operation-went.component';

/** « Payer » from an invoice: the same form beside the list, already filled. `<app-pay-panel [factureId]="id()" [(open)]="open" (paid)="reload()" />` */
@Component({
  selector: 'app-pay-panel',
  imports: [OperationFormComponent, OperationWentComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Payer la facture" [(open)]="open" [dirty]="dirty()">
      @if (result(); as r) { <app-operation-went [result]="r" (closed)="open.set(false)" /> }
      @else if (open() && start(); as s) { <app-operation-form [narrow]="true" [start]="s" (done)="done($event)" /> }
    </hydra-panel>
  `,
})
export class PayPanelComponent {
  readonly factureId = input<string | null>(null);
  readonly open = model(false);
  readonly paid = output<void>();
  private readonly form = viewChild(OperationFormComponent);
  private readonly cash = inject(CashService);
  protected readonly start = computed(() => this.factureId() ? { factureId: this.factureId() } : null);
  protected readonly dirty = computed(() => !this.result() && (this.form()?.s.dirty() ?? false));

  /** What was just sent, until the panel closes: « Où c'est allé » (T71). */
  protected readonly result = signal<OperationResult | null>(null);

  constructor() {
    effect(() => { if (!this.open()) untracked(() => this.result.set(null)); });
  }

  protected done(r: OperationResult): void {
    this.result.set(r);
    this.cash.invalidatePots();
    this.paid.emit();
  }
}
