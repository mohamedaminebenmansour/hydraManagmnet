import { Component, computed, inject, signal, Input, Output, EventEmitter, OnChanges } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { DialogModule } from 'primeng/dialog';
import { MessageService } from 'primeng/api';

import { DocumentService } from '@app/core/services/document.service';
import { StockService } from '@app/core/services/stock.service';
import { Document, mapDocument } from '@app/core/models/document.model';
import { StockDocKind } from '@app/core/models/stock.model';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * DocumentPickerDialogComponent — reusable picker for existing project documents.
 *
 * Scope: lists documents in the project's STOCK/BL folder (05.01 BL) only.
 * The caller passes a projectId; the dialog resolves-or-creates the BL folder
 * via GET /api/stock/doc-folder?projectId=&kind=BL, then lists documents in
 * that folder via GET /api/projects/{projectId}/documents?folderId=.
 *
 * Emits `picked` with the selected documentId. The caller is responsible for
 * calling POST /api/stock/moves (with documentId) or POST /moves/{id}/documents
 * (junction link) depending on the use case.
 *
 * Pattern mirrors folder-access-dialog.component.ts (@Input/@Output shape).
 */
@Component({
    selector: 'app-document-picker-dialog',
    imports: [LoadingComponent, ButtonComponent, FormsModule, InputTextModule, DialogModule],
    template: `
    <p-dialog header="Choisir un document existant" [(visible)]="visible" [modal]="true"
              [style]="{ width: '600px' }" (onHide)="onHide()">
      <div class="dpd">
        @if (loading()) {
          <hydra-loading shape="small" />
        } @else if (error()) {
          <div class="dpd-error">
            <i class="pi pi-exclamation-triangle"></i>
            {{ error() }}
          </div>
        } @else if (documents().length === 0) {
          <div class="dpd-empty">
            <i class="pi pi-folder-open"></i>
            <p>Aucun document dans le dossier <strong>STOCK / {{ kind }}</strong> de ce projet.</p>
            <small>Téléversez un nouveau fichier depuis le formulaire de mouvement, ou ajoutez d'abord un document dans le dossier du projet.</small>
          </div>
        } @else {
          <div class="dpd-search">
            <i class="pi pi-search"></i>
            <input pInputText [(ngModel)]="search" placeholder="Filtrer par titre ou référence…" />
          </div>
          <ul class="dpd-list">
            @for (d of filtered(); track d.id) {
              <li (click)="pick(d)" [class.selected]="selectedId() === d.id">
                <span class="dpd-icon"><i class="pi pi-file-o"></i></span>
                <div class="dpd-info">
                  <div class="dpd-title">{{ d.title || 'Sans titre' }}</div>
                  <div class="dpd-meta">
                    @if (d.reference) { <span class="dpd-ref">{{ d.reference }}</span> }
                    <span class="dpd-type">{{ d.docType }}</span>
                  </div>
                </div>
                <i class="pi pi-check dpd-check"></i>
              </li>
            }
          </ul>
        }
      </div>
      <ng-template pTemplate="footer">
        <hydra-button label="Annuler" kind="quiet" (press)="cancel()" />
        <hydra-button label="Lier ce document" icon="link" kind="main" [disabled]="!selectedId()" why="Choisissez un document." (press)="confirm()" />
      </ng-template>
    </p-dialog>
  `,
    styles: [`
    .dpd { display: flex; flex-direction: column; gap: var(--hy-3); min-height: 200px; }
    .dpd-empty, .dpd-error {
      text-align: center; padding: 30px 20px; color: var(--hy-ink-2);
      display: flex; flex-direction: column; align-items: center; gap: var(--hy-2);
    }
    .dpd-empty i { font-size: 2rem; color: var(--hy-ink-2); }
    .dpd-error { color: var(--hy-bad); }
    .dpd-error i { color: var(--hy-bad); }
    .dpd-empty small { color: var(--hy-ink-2); }
    .dpd-search {
      display: flex; align-items: center; gap: var(--hy-2);
      background: var(--hy-ground); border: 1px solid var(--hy-line);
      border-radius: var(--hy-r-s); padding: 0 var(--hy-3);
    }
    .dpd-search i { color: var(--hy-ink-2); }
    .dpd-search input { border: none; background: transparent; padding: 9px 0; width: 100%; outline: none; }
    .dpd-list { list-style: none; padding: 0; margin: 0; max-height: 320px; overflow-y: auto;
      display: flex; flex-direction: column; gap: 6px; }
    .dpd-list li {
      display: flex; align-items: center; gap: var(--hy-3);
      padding: 10px var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r);
      cursor: pointer; transition: all .12s ease;
    }
    .dpd-list li:hover { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    .dpd-list li.selected { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    .dpd-icon {
      width: 36px; height: 36px; border-radius: var(--hy-r-s);
      background: var(--hy-ground); color: var(--hy-brand);
      display: grid; place-items: center; font-size: var(--hy-text); flex-shrink: 0;
    }
    .dpd-info { flex: 1; min-width: 0; }
    .dpd-title { font-weight: 600; font-size: var(--hy-text); overflow: hidden;
      text-overflow: ellipsis; white-space: nowrap; }
    .dpd-meta { display: flex; gap: var(--hy-2); font-size: var(--hy-text-s); color: var(--hy-ink-2); margin-top: 2px; }
    .dpd-ref { font-family: 'Courier New', monospace; }
    .dpd-type { color: var(--hy-brand); font-weight: 600; }
    .dpd-check { color: var(--hy-brand); opacity: 0; }
    .dpd-list li.selected .dpd-check { opacity: 1; }
  `]
})
export class DocumentPickerDialogComponent implements OnChanges {
  private documentService = inject(DocumentService);
  private stock = inject(StockService);
  private msgs = inject(MessageService);

  /** Project whose STOCK/BL folder will be listed. */
  @Input({ required: true }) projectId!: string;
  /** Folder kind: 'BL' (default), 'BC', 'FACTURE', 'AUTRE'. Controls which subfolder is listed. */
  @Input() kind: string = 'BL';
  /** Two-way bound visibility (p-dialog pattern). */
  @Input() visible: boolean = false;
  /** Emitted when the user confirms a selection. */
  @Output() picked = new EventEmitter<string>();
  /** Emitted when the dialog closes without a selection. */
  @Output() visibleChange = new EventEmitter<boolean>();

  loading = signal(true);
  error = signal<string | null>(null);
  documents = signal<Document[]>([]);
  selectedId = signal<string | null>(null);
  // T340: a signal behind the box. As a plain field, the list kept its first answer and the words typed filtered nothing.
  private readonly search_ = signal<string>('');
  get search(): string { return this.search_(); }
  set search(v: string) { this.search_.set(v); }

  filtered = computed(() => {
    const q = this.search.trim().toLowerCase();
    return this.documents().filter(d => {
      if (!q) return true;
      return (d.title ?? '').toLowerCase().includes(q) ||
             (d.reference ?? '').toLowerCase().includes(q);
    });
  });

  ngOnChanges(): void {
    if (this.visible && this.projectId) {
      this.loadDocuments();
    }
  }

  /** Resolve-or-create the STOCK/BL folder, then list its documents. */
  private loadDocuments(): void {
    this.loading.set(true);
    this.error.set(null);
    this.documents.set([]);
    this.selectedId.set(null);
    this.search = '';

    this.stock.ensureStockFolder(this.projectId, (this.kind || 'BL') as StockDocKind).subscribe(folder => {
      if (!folder?.folderId) {
        this.loading.set(false);
        this.error.set('Impossible de résoudre le dossier STOCK / ' + (this.kind || 'BL') + ' du projet.');
        return;
      }
      // List documents in that folder (size 50 — enough for a picker)
      this.documentService.search(this.projectId, {
        folderId: folder.folderId,
        size: 50,
      }).subscribe({
        next: page => {
          this.documents.set(page.items ?? []);
          this.loading.set(false);
        },
        error: () => {
          this.loading.set(false);
          this.error.set('Impossible de charger les documents du dossier STOCK / ' + (this.kind || 'BL') + '.');
        },
      });
    });
  }

  pick(d: Document): void {
    this.selectedId.set(d.id);
  }

  confirm(): void {
    const id = this.selectedId();
    if (!id) return;
    this.picked.emit(id);
    this.visible = false;
    this.visibleChange.emit(false);
  }

  cancel(): void {
    this.visible = false;
    this.visibleChange.emit(false);
  }

  onHide(): void {
    this.visible = false;
    this.visibleChange.emit(false);
  }
}
