import { ChangeDetectionStrategy, Component, computed, inject, input, model, output, viewChild } from '@angular/core';
import { MessageService } from 'primeng/api';
import { CashService } from '@app/core/services/cash.service';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { OperationResult, SENT } from './operation.api';
import { OperationFormComponent } from './operation-form.component';

/** « Payer » from an invoice: the same form beside the list, already filled. `<app-pay-panel [factureId]="id()" [(open)]="open" (paid)="reload()" />` */
@Component({
  selector: 'app-pay-panel',
  imports: [OperationFormComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Payer la facture" [(open)]="open" [dirty]="dirty()">
      @if (open() && start(); as s) { <app-operation-form [narrow]="true" [start]="s" (done)="done($event)" /> }
    </hydra-panel>
  `,
})
export class PayPanelComponent {
  readonly factureId = input<string | null>(null);
  readonly open = model(false);
  readonly paid = output<void>();
  private readonly form = viewChild(OperationFormComponent);
  private readonly msgs = inject(MessageService);
  private readonly cash = inject(CashService);
  protected readonly start = computed(() => this.factureId() ? { factureId: this.factureId() } : null);
  protected readonly dirty = computed(() => this.form()?.s.dirty() ?? false);

  protected done(r: OperationResult): void {
    this.open.set(false);
    this.msgs.add({ severity: 'success', summary: SENT[r.state] });
    for (const w of r.warnings) this.msgs.add({ severity: 'warn', summary: 'À vérifier', detail: w, life: 10000 });
    this.cash.invalidatePots();
    this.paid.emit();
  }
}
