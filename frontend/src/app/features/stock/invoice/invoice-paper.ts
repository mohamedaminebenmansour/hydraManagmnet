import { Injectable, inject } from '@angular/core';
import { firstValueFrom, lastValueFrom } from 'rxjs';
import { DocumentService } from '@app/core/services/document.service';
import { StockService } from '@app/core/services/stock.service';

/** Sends the paper of an invoice to the folder 05.03 FACTURE of the chantier. One per form. */
@Injectable()
export class InvoicePaper {
  private readonly stock = inject(StockService);
  private readonly documents = inject(DocumentService);
  private sent: { file: File; projectId: string; id: string } | null = null;

  /** null: there is no paper. undefined: it failed. Kept after a refusal, so the same paper is not sent twice. */
  async send(file: File | null, projectId: string, reference: string): Promise<string | null | undefined> {
    if (!file) return null;
    if (this.sent?.file === file && this.sent.projectId === projectId) return this.sent.id;
    try {
      const folder = await firstValueFrom(this.stock.ensureStockFolder(projectId, 'FACTURE'));
      if (!folder?.folderId) return undefined;
      const form = new FormData();
      form.append('file', file, file.name);
      form.append('title', 'Facture ' + reference);
      form.append('docType', 'FACTURE');
      const end = await lastValueFrom(this.documents.upload(projectId, folder.folderId, form));
      const id = end.type === 'done' ? end.result?.id : undefined;
      if (id) this.sent = { file, projectId, id };
      return id || undefined;
    } catch {
      return undefined;
    }
  }
}
