import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { InputTextModule } from 'primeng/inputtext';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { SelectModule } from 'primeng/select';
import { TextareaModule } from 'primeng/textarea';
import { DatePickerModule } from 'primeng/datepicker';
import { FileUploadModule } from 'primeng/fileupload';
import { ProgressBarModule } from 'primeng/progressbar';
import { MessageService } from 'primeng/api';
import { DocumentPickerDialogComponent } from './document-picker-dialog.component';

import { StockService } from '@app/core/services/stock.service';
import { ProjectService } from '@app/core/services/project.service';
import { DocumentService } from '@app/core/services/document.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import {
  StockItem, StockLocation, StockMoveType, StockDocKind,
  moveTypeVisual, STOCK_MOVE_TYPE_VISUAL, todayIso,
} from '@app/core/models/stock.model';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';

interface TypeOption { type: StockMoveType; label: string; icon: string; color: string; }

/**
 * MoveFormComponent — /stock/mouvements/new?type=IN
 *
 * Form for an entry, a transfer or an adjustment; « Sortie » leads to the exit form (T117). Field requirements are driven by the move-type matrix:
 *
 *   IN          → toLocationId required; fromLocationId null
 *   OUT         → fromLocationId required; toLocationId null
 *   DIRECT_USE  → same shape as OUT
 *   TRANSFER    → both required and distinct
 *   ADJUST      → fromLocationId required; qty may be NEGATIVE
 *
 * Optional document attach (BL / photo): shown when the move involves a
 * SITE location (so the file can be filed under the project's STOCK
 * folder). For CENTRAL-only moves, the picker is hidden (a hint tells
 * the user the file should be attached via the move history page later).
 *
 * URL query params (preselect from the Stock overview quick actions):
 *   ?type=IN&itemId=…&fromLocationId=…&toLocationId=…
 */
@Component({
    selector: 'app-move-form',
    imports: [PageComponent, ButtonComponent, FormsModule, RouterLink, InputTextModule, NumberInputComponent,
        SelectModule, TextareaModule, DatePickerModule, FileUploadModule, ProgressBarModule,
        DocumentPickerDialogComponent,
    ],
    templateUrl: './move-form.component.html',
    styleUrl: './move-form.component.scss'
})
export class MoveFormComponent implements OnInit {
  private stock = inject(StockService);
  private documentService = inject(DocumentService);
  private projectService = inject(ProjectService);
  private auth = inject(AuthService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);

  canAdmin = computed(() => this.auth.can(PERM.STOCK_ADMIN) || !!this.auth.me()?.isOwner);

  // ── Form state ──────────────────────────────────────────────────────
  moveType = signal<StockMoveType>('IN');
  // T340: signals behind the boxes. As plain fields, « Réceptionner » kept its first answer (no article) and did nothing.
  private readonly selectedItemId_ = signal<string | null>(null);
  get selectedItemId(): string | null { return this.selectedItemId_(); }
  set selectedItemId(v: string | null) { this.selectedItemId_.set(v); }
  qty: number | null = null;
  moveDate: Date = new Date();
  private readonly fromLocationId_ = signal<string | null>(null);
  get fromLocationId(): string | null { return this.fromLocationId_(); }
  set fromLocationId(v: string | null) { this.fromLocationId_.set(v); }
  private readonly toLocationId_ = signal<string | null>(null);
  get toLocationId(): string | null { return this.toLocationId_(); }
  set toLocationId(v: string | null) { this.toLocationId_.set(v); }
  note = '';

  pickedFile = signal<File | null>(null);
  uploadProgress = signal<number | null>(null);

  // "Pick existing" path — set when the user picks a doc from the picker dialog.
  selectedExistingDocId = signal<string | null>(null);
  selectedExistingDocName = signal<string | null>(null);
  pickerVisible = signal(false);

  // Project selector for CENTRAL-only IN moves (when no SITE location is involved).
  // When set, this overrides derivedProjectId for the document-attach flow.
  overrideProjectId = signal<string | null>(null);

  submitting = signal(false);
  private sent = false;
  /** T317: asks before « back » loses it. */
  dirty(): boolean { return !this.sent && (!!this.qty || !!this.note.trim() || !!this.pickedFile()); }

  // 50 MB upload limit (matches documents.component.ts)
  readonly maxFileSize = 50 * 1024 * 1024;

  readonly typeOptions: TypeOption[] = [
    { type: 'IN',         label: 'Entrée',       icon: STOCK_MOVE_TYPE_VISUAL['IN'].icon,        color: STOCK_MOVE_TYPE_VISUAL['IN'].color },
    { type: 'OUT',        label: 'Sortie',       icon: STOCK_MOVE_TYPE_VISUAL['OUT'].icon,       color: STOCK_MOVE_TYPE_VISUAL['OUT'].color },
    { type: 'TRANSFER',   label: 'Transfert',    icon: STOCK_MOVE_TYPE_VISUAL['TRANSFER'].icon,  color: STOCK_MOVE_TYPE_VISUAL['TRANSFER'].color },
    { type: 'ADJUST',     label: 'Ajustement',   icon: STOCK_MOVE_TYPE_VISUAL['ADJUST'].icon,    color: STOCK_MOVE_TYPE_VISUAL['ADJUST'].color },
  ];

  // ── Derived state ────────────────────────────────────────────────────
  itemOptions = computed(() => this.stock.items()
    .filter(i => i.active)
    .map(i => ({ id: i.id, label: `${i.name}${i.code ? ' (' + i.code + ')' : ''}` })));

  fromLocationOptions = computed(() => this.locationLabelList(this.availableLocations('from')));
  toLocationOptions = computed(() => this.locationLabelList(this.availableLocations('to')));

  selectedItem = computed<StockItem | undefined>(() =>
    this.stock.items().find(i => i.id === this.selectedItemId));

  /** Available locations for a given side, scoped by selected project (none here — all visible). */
  availableLocations(side: 'from' | 'to'): StockLocation[] {
    const locs = this.stock.locations().filter(l => l.active);
    if (this.moveType() === 'TRANSFER') {
      // For TRANSFER: from = any active loc, to = any active loc ≠ from
      if (side === 'from') return locs;
      return locs.filter(l => l.id !== this.fromLocationId);
    }
    // IN → to side only; OUT/DIRECT_USE/ADJUST → from side only
    return locs;
  }

  private locationLabelList(locs: StockLocation[]): { id: string; label: string }[] {
    return locs.map(l => ({
      id: l.id,
      label: `${l.name}${l.type === 'CENTRAL' ? ' (central)' : l.projectName ? ' · ' + l.projectName : ''}`,
    }));
  }

  needsFromLocation = computed(() =>
    ['OUT', 'DIRECT_USE', 'TRANSFER', 'ADJUST'].includes(this.moveType()));

  needsToLocation = computed(() =>
    ['IN', 'TRANSFER'].includes(this.moveType()));

  /** Project derived from the selected location (for document attach). */
  private derivedProjectId = computed<string | null>(() => {
    const from = this.stock.locationById(this.fromLocationId ?? '');
    const to = this.stock.locationById(this.toLocationId ?? '');
    if (from?.type === 'SITE' && from.projectId) return from.projectId;
    if (to?.type === 'SITE' && to.projectId) return to.projectId;
    return null;
  });

  /**
   * The document-attach section is shown for IN and TRANSFER moves when:
   *  - a SITE location is selected (projectId derived from it), OR
   *  - the user has manually selected a project (CENTRAL-only IN + overrideProjectId).
   * CENTRAL→CENTRAL TRANSFER is excluded (no project context possible).
   */
  canAttachDocument = computed(() => {
    if (this.moveType() !== 'IN' && this.moveType() !== 'TRANSFER') return false;
    // Block CENTRAL→CENTRAL TRANSFER (no project context)
    if (this.moveType() === 'TRANSFER') {
      const from = this.stock.locationById(this.fromLocationId ?? '');
      const to = this.stock.locationById(this.toLocationId ?? '');
      if (from?.type === 'CENTRAL' && to?.type === 'CENTRAL') return false;
    }
    return !!this.derivedProjectId() || !!this.overrideProjectId();
  });

  /** True when the move is IN at CENTRAL and a project must be manually selected. */
  needsProjectSelector = computed(() => {
    if (this.moveType() !== 'IN') return false;
    const to = this.stock.locationById(this.toLocationId ?? '');
    return to?.type === 'CENTRAL';
  });

  /** The projectId to use for document operations (derived from SITE OR user-selected). */
  effectiveProjectId = computed<string | null>(() =>
    this.derivedProjectId() ?? this.overrideProjectId());

  /** Writable signal for ngModel on the project selector (CENTRAL IN). */
  overrideProjectIdSignal = signal<string | null>(null);
  /** Two-way bound visible for the picker dialog (template uses this). */
  pickerVisibleSignal = signal(false);

  /** Sync the ngModel signal → the overrideProjectId computed chain. */
  onOverrideProjectChange(ev: any): void {
    const val = ev?.value ?? null;
    this.overrideProjectIdSignal.set(val);
    this.overrideProjectId.set(val);
  }

  /** Project options for the CENTRAL-IN selector (reuse ProjectService). */
  projectOptions = signal<{ id: string; name: string }[]>([]);
  private loadProjectOptions(): void {
    this.projectService.options().subscribe(opts => {
      this.projectOptions.set((opts ?? []).map(o => ({ id: o.id, name: o.name })));
    });
  }

  submitLabel = computed(() => {
    const v = this.mtv(this.moveType());
    return v.verb;
  });

  // ── Helpers ─────────────────────────────────────────────────────────
  mtv = moveTypeVisual;

  ngOnInit(): void {
    this.stock.loadItems().subscribe();
    this.stock.loadLocations().subscribe();
    this.loadProjectOptions();

    // Read query params (?type=IN&itemId=…&fromLocationId=…&toLocationId=…)
    this.route.queryParams.subscribe(p => {
      const t = String(p['type'] ?? 'IN').toUpperCase() as StockMoveType;
      if (t === 'OUT' || t === 'DIRECT_USE') { this.toExit(p['fromLocationId'], p['itemId']); return; }
      if (['IN', 'TRANSFER', 'ADJUST'].includes(t)) {
        this.moveType.set(t);
      }
      this.selectedItemId = p['itemId'] ?? null;
      this.fromLocationId = p['fromLocationId'] ?? null;
      this.toLocationId = p['toLocationId'] ?? null;
      // Auto-fill uom from selected item
      if (this.selectedItemId) {
        this.onItemChange();
      }
    });
  }

  /** T117: an exit says its article and who took it, on its own form. An old link lands there too. */
  private toExit(depot = this.fromLocationId, materiel = this.selectedItemId): void {
    void this.router.navigate(['/stock/sorties/new'], { queryParams: { depot, materiel }, replaceUrl: true });
  }

  selectType(t: StockMoveType): void {
    if (t === 'OUT') { this.toExit(); return; }
    this.moveType.set(t);
    // Reset location fields that don't apply to the new type
    if (!this.needsFromLocation()) this.fromLocationId = null;
    if (!this.needsToLocation()) this.toLocationId = null;
  }

  onItemChange(): void {
    // No-op for now (uom is read off the item at submit time)
  }

  onLocationChange(): void {
    // canAttachDocument recomputes by itself.
  }

  onPickFile(ev: any): void {
    const f: File = ev?.files?.[0];
    if (f) this.pickedFile.set(f);
  }

  clearFile(): void {
    this.pickedFile.set(null);
    this.uploadProgress.set(null);
  }

  /** Open the existing-document picker (scoped to the project's STOCK/BL folder). */
  openPicker(): void {
    if (!this.effectiveProjectId()) {
      this.msgs.add({
        severity: 'warn', summary: 'Projet requis',
        detail: 'Sélectionnez d\'abord un projet pour le justificatif.',
      });
      return;
    }
    this.pickerVisible.set(true);
  }

  /** Called when the picker emits a selected documentId. */
  onDocPicked(docId: string): void {
    this.selectedExistingDocId.set(docId);
    // Clear any picked file (mutually exclusive)
    this.pickedFile.set(null);
    this.uploadProgress.set(null);
    // Try to show a friendly name — fetch is optional, id is enough for the API
    this.selectedExistingDocName.set(null);
    this.msgs.add({
      severity: 'info', summary: 'Document sélectionné',
      detail: 'Le document existant sera lié au mouvement à la création.',
    });
  }

  clearExistingDoc(): void {
    this.selectedExistingDocId.set(null);
    this.selectedExistingDocName.set(null);
  }

  // ── Validation ──────────────────────────────────────────────────────
  // A method, not a computed: qty, the item and the stores are plain fields (ngModel), so a computed kept its first answer and
  // « Sortir » stayed disabled when the quantity was typed last.
  validationError(): string | null {
    if (!this.selectedItemId) return 'Veuillez sélectionner un article.';
    if (this.qty == null || this.qty === 0) return 'Veuillez saisir une quantité non nulle.';
    if (this.moveType() !== 'ADJUST' && this.qty <= 0) return 'La quantité doit être positive.';
    if (this.needsFromLocation() && !this.fromLocationId) {
      return 'Veuillez sélectionner l\'emplacement source.';
    }
    if (this.needsToLocation() && !this.toLocationId) {
      return 'Veuillez sélectionner l\'emplacement de destination.';
    }
    if (this.moveType() === 'TRANSFER' && this.fromLocationId === this.toLocationId) {
      return 'Les emplacements source et destination doivent être différents.';
    }
    return null;
  }

  canSubmit(): boolean { return !this.submitting() && this.validationError() === null; }

  // ── Submit ──────────────────────────────────────────────────────────
  async submit(): Promise<void> {
    if (this.validationError()) return;
    this.submitting.set(true);

    const item = this.selectedItem();
    if (!item) {
      this.submitting.set(false);
      return;
    }

    let documentId: string | null = null;
    let uploadedDocProjectId: string | null = null;

    // Path A: user picked a file → upload it first
    if (this.canAttachDocument() && this.pickedFile() && this.effectiveProjectId()) {
      uploadedDocProjectId = this.effectiveProjectId()!;
      documentId = await this.uploadDocument(uploadedDocProjectId, this.pickedFile()!);
      if (!documentId) {
        this.submitting.set(false);
        return; // upload failed — toast already shown
      }
    }

    // Path B: user picked an existing document → use its id directly (no upload)
    if (this.canAttachDocument() && this.selectedExistingDocId() && !this.pickedFile()) {
      documentId = this.selectedExistingDocId();
    }

    const body = {
      moveType: this.moveType(),
      qty: this.qty!,
      uom: item.uom,
      moveDate: this.toIsoDate(this.moveDate),
      fromLocationId: this.fromLocationId ?? null,
      toLocationId: this.toLocationId ?? null,
      itemId: this.selectedItemId!,
      documentId,
      note: this.note.trim() || null,
    };

    this.stock.postMove(body).subscribe(move => {
      this.submitting.set(false);
      if (move) {
        this.msgs.add({
          severity: 'success',
          summary: this.mtv(move.moveType).label + ' enregistrée',
          detail: `${move.itemName} — ${move.qty} ${move.uom}`,
        });
        this.sent = true;
        this.router.navigate(['/stock/mouvements']);
      } else if (uploadedDocProjectId && documentId) {
        // COMPENSATION: upload succeeded but postMove failed → orphaned document.
        // The doc is filed under the project's STOCK/BL folder and can be linked
        // later from the Historique. Be explicit — do not silently swallow.
        this.msgs.add({
          severity: 'warn',
          summary: 'Pièce téléversée mais le mouvement a échoué',
          detail: `La pièce « ${this.pickedFile()?.name ?? 'BL'} » est dans le dossier STOCK/BL du projet. Le mouvement n'a pas été créé. Vous pourrez lier cette pièce depuis l'historique une fois le mouvement créé.`,
          life: 12000,
        });
      }
    });
  }

  /** Resolve-or-create the STOCK/BL folder, then upload the file via the
   *  existing documents API. Returns the new documentId, or null on error. */
  private async uploadDocument(projectId: string, file: File): Promise<string | null> {
    this.uploadProgress.set(0);

    // Step 1: resolve-or-create the stock subfolder
    const folder = await this.stock.ensureStockFolder(projectId, 'BL' as StockDocKind).toPromise();
    if (!folder?.folderId) {
      this.uploadProgress.set(null);
      return null;
    }

    // Step 2: build FormData and upload via the existing document API
    const form = new FormData();
    form.append('file', file, file.name);
    form.append('title', `BL — ${file.name}`);
    form.append('docType', 'BON_LIVRAISON');

    return new Promise<string | null>(resolve => {
      this.documentService.upload(projectId, folder.folderId, form).subscribe({
        next: ev => {
          if (ev.type === 'progress') {
            this.uploadProgress.set(ev.percent);
          } else if (ev.type === 'done') {
            this.uploadProgress.set(100);
            this.msgs.add({
              severity: 'info', summary: 'Pièce jointe',
              detail: `BL enregistré dans le dossier STOCK du projet`,
            });
            resolve(ev.result?.id ?? null);
          }
        },
        error: () => {
          this.uploadProgress.set(null);
          this.msgs.add({
            severity: 'error', summary: 'Échec upload',
            detail: 'La pièce n\'a pas pu être enregistrée',
          });
          resolve(null);
        },
      });
    });
  }

  /** The day chosen in Tunis. toISOString() would give the day before (midnight here is 23:00 UTC). */
  private toIsoDate(d: Date): string {
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  }
}
