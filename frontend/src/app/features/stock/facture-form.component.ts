import { ChangeDetectionStrategy, Component, inject, viewChild } from '@angular/core';
import { Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Unsaved } from '@app/shared/forms/leave.guard';
import { PageComponent } from '@app/shared/ui/page.component';
import { InvoiceFormComponent } from './invoice/invoice-form.component';

export { factureMissing } from './invoice/invoice-line';

/** « Nouvelle facture ». Once saved, the invoice opens on its comparison, where it is validated. */
@Component({
  selector: 'app-facture-form',
  imports: [InvoiceFormComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(window:beforeunload)': 'dirty() && $event.preventDefault()' },
  template: `
    <hydra-page title="Nouvelle facture" sub="Recopiez la facture du fournisseur. HYDRA la compare avec ce qui a été reçu.">
      <app-invoice-form (done)="done($event)" />
    </hydra-page>
  `,
})
export class FactureFormComponent implements Unsaved {
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly form = viewChild(InvoiceFormComponent);

  dirty(): boolean { return this.form()?.dirty() ?? false; }

  protected done(id: string): void {
    this.msgs.add({ severity: 'success', summary: 'Facture enregistrée', detail: 'Regardez la comparaison, puis validez.' });
    void this.router.navigate(['/stock/factures', id]);
  }
}
