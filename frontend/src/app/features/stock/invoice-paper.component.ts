import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

/** T362: the PDF or the photo of an invoice, joined from its page by who writes invoices; a file already in the folder is the second way. */
@Component({
  selector: 'app-invoice-paper',
  imports: [ButtonComponent, FieldComponent, FileInputComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-button kind="quiet" icon="document" label="Joindre la facture" (press)="file.set(null); open.set(true)" />
    <hydra-panel title="Joindre la facture" [(open)]="open" [dirty]="!!file()">
      <div class="form">
        <hydra-field label="Le papier de la facture" for="ip-file"><hydra-file-input inputId="ip-file" [(file)]="file" /></hydra-field>
        <div><hydra-button kind="quiet" icon="folder" label="Il est déjà dans le dossier du chantier" (press)="open.set(false); folder.emit()" /></div>
      </div>
      <hydra-button foot kind="main" icon="ok" label="Joindre" [busy]="busy()" [disabled]="!file()" why="Choisissez le PDF ou la photo." (press)="save()" />
    </hydra-panel>
  `,
  styles: `.form { display: grid; gap: var(--hy-4); }`,
})
export class InvoicePaperComponent {
  private readonly http = inject(HttpClient);
  private readonly msgs = inject(MessageService);
  readonly invoiceId = input.required<string>();
  readonly joined = output<void>();
  readonly folder = output<void>();
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly file = signal<File | null>(null);

  protected save(): void {
    const file = this.file();
    if (!file || this.busy()) return;
    const form = new FormData();
    form.append('file', file, file.name);
    this.busy.set(true);
    this.http.post(`/api/factures/${this.invoiceId()}/file`, form).subscribe({
      next: () => { this.busy.set(false); this.file.set(null); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Facture jointe' }); this.joined.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'La facture n\'est pas jointe. Réessayez.') }); },
    });
  }
}
