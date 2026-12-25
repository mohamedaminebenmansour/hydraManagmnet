import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CashService } from '@app/core/services/cash.service';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { OperationResult } from './operation.api';
import { OperationStart } from './operation.state';
import { OperationFormComponent } from './operation-form.component';
import { OperationWentComponent } from './operation-went.component';

/** Where the amount comes from: one touch opens it (MP-06). */
export interface PayFrom { label: string; link: string }

/**
 * « Demander le paiement » beside a list: the same form, already filled. `<app-pay-panel [factureId]="id()" [(open)]="open" (paid)="reload()" />`
 * T149: `filled` instead of an invoice for a subcontractor's work whose invoice has not come.
 */
@Component({
  selector: 'app-pay-panel',
  imports: [OperationFormComponent, OperationWentComponent, PanelComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Demander le paiement" [(open)]="open" [dirty]="dirty()">
      @if (result(); as r) { <app-operation-went [result]="r" (closed)="open.set(false)" /> }
      @else if (open() && start(); as s) {
        @if (from(); as f) { <p><a [routerLink]="f.link">D'où vient ce chiffre : {{ f.label }}</a></p> }
        <app-operation-form [narrow]="true" [start]="s" (done)="done($event)" />
      }
    </hydra-panel>
  `,
  styles: `p { margin: 0 0 var(--hy-3); } a { color: var(--hy-brand-strong); font-weight: 600; }`,
})
export class PayPanelComponent {
  readonly factureId = input<string | null>(null);
  readonly filled = input<OperationStart | null>(null);
  readonly from = input<PayFrom | null>(null);
  readonly open = model(false);
  readonly paid = output<void>();
  private readonly form = viewChild(OperationFormComponent);
  private readonly cash = inject(CashService);
  protected readonly start = computed(() => this.factureId() ? { factureId: this.factureId() } : this.filled());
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
