import { Component, OnInit, ViewChild, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { TextareaModule } from 'primeng/textarea';
import { SelectModule } from 'primeng/select';
import { DialogModule } from 'primeng/dialog';
import { MultiSelectModule } from 'primeng/multiselect';
import { FileUpload, FileUploadModule } from 'primeng/fileupload';
import { ProgressBarModule } from 'primeng/progressbar';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { DocumentService } from '@app/core/services/document.service';
import { FolderService } from '@app/core/services/folder.service';
import { ProjectService } from '@app/core/services/project.service';
import { TicketService } from '@app/core/services/ticket.service';
import {
  DocType, DOC_TYPE_OPTS, DOC_TYPE_LABELS, Document
} from '@app/core/models/document.model';
import { Ticket } from '@app/core/models/ticket.model';
import { Folder, childFolders, folderTotalCount, folderTreeOptions } from '@app/core/models/folder.model';
import { EmptyStateComponent } from '@app/shared/empty-state.component';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { docStatusVisual } from '@app/shared/chantier-visual';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

@Component({
    selector: 'app-documents',
    imports: [LoadingComponent, ButtonComponent, FormsModule, InputTextModule, TextareaModule, SelectModule,
        DialogModule, MultiSelectModule, FileUploadModule,
        ProgressBarModule, EmptyStateComponent, LoadErrorComponent, GridComponent
    ],
    templateUrl: './documents.component.html',
    styleUrl: './documents.component.scss'
})
export class DocumentsComponent implements OnInit {
  private documentService = inject(DocumentService);
  private folderService = inject(FolderService);
  private projectService = inject(ProjectService);
  private ticketService = inject(TicketService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);

  folder = signal<Folder | null>(null);
  /** All folders of the chantier the user can see (for sub-folders, breadcrumb, picker). */
  allFolders = signal<Folder[]>([]);
  parentFolder = computed(() => {
    const pid = this.folder()?.parentId;
    return pid ? this.allFolders().find(f => f.id === pid) ?? null : null;
  });
  subFolders = computed(() => {
    const f = this.folder();
    return f ? childFolders(this.allFolders(), f.id) : [];
  });
  /** Upload target picker: main folder, then indented sub-folders. */
  folderOptions = computed(() => folderTreeOptions(this.allFolders()));
  uploadFolderId: string | null = null;
  documents = signal<Document[]>([]);
  total = signal(0);
  page = signal(0);
  readonly size = 50;
  readonly columns: GridColumn[] = [
    { key: 'title', label: 'Titre', sub: 'reference', card: 'title' }, { key: 'typeWord', label: 'Type' }, { key: 'currentRev', label: 'Révision' },
    { key: 'status', label: 'État', kind: 'status' }, { key: 'words', label: 'Mots clés' }, { key: 'day', label: 'Date', kind: 'date' },
  ];
  readonly rows = computed(() => this.documents().map(d => ({ id: d.id, title: d.title, reference: d.reference, typeWord: DOC_TYPE_LABELS[d.docType ?? ''] ?? '—',
    currentRev: d.currentRev ?? '—', status: d.status, words: d.tags.join(', ') || '—', day: d.createdAt }) as Record<string, unknown>));
  loading = signal(true);
  notFound = signal(false);
  foldersError = signal(false);
  documentsError = signal(false);

  showUploadDialog = false;
  uploadTitle = '';
  uploadDescription = '';
  uploadDocType: DocType | null = null;
  uploadRevision = '';
  uploadTicketId: string | null = null;
  uploadTags: string[] = [];
  tagOptions = signal<string[]>([]);
  ticketOptions = signal<Ticket[]>([]);
  docTypeOpts = DOC_TYPE_OPTS;

  uploadProgress = signal(0);
  uploading = signal(false);
  @ViewChild('fileUpload') fileUpload?: FileUpload;

  projectId: string | null = null;
  folderId: string | null = null;

  // Defaults to true so the button shows optimistically; refined by /me.
  // A 403/network error keeps it true — the backend still enforces on upload.
  projectCanUpload = signal(true);

  canUpload = computed(() => this.auth.can(PERM.DOCUMENT_UPLOAD) && this.projectCanUpload());

  ngOnInit(): void {
    // paramMap (not snapshot): opening a sub-folder reuses this component.
    this.route.paramMap.subscribe(params => {
      const projectChanged = params.get('projectId') !== this.projectId;
      this.projectId = params.get('projectId');
      this.folderId = params.get('folderId');
      if (!this.folderId || !this.projectId) {
        this.notFound.set(true); this.loading.set(false); return;
      }
      this.notFound.set(false);
      this.page.set(0);
      this.loadFolders();
      this.loadDocuments();
      if (projectChanged) {
        this.projectService.myPermissions(this.projectId).subscribe({
          next: p => this.projectCanUpload.set(!!p?.canUpload),
          error: () => this.projectCanUpload.set(false) // non-member → cannot upload
        });
        this.loadOptions();
      }
    });
  }

  loadFolders(): void {
    if (!this.projectId) { return; }
    this.foldersError.set(false);
    this.folderService.listByProject(this.projectId).subscribe({
      next: list => {
        this.allFolders.set(list ?? []);
        const found = (list ?? []).find(f => f.id === this.folderId) ?? null;
        this.folder.set(found);
        if (!found) { this.notFound.set(true); }
      },
      error: (err) => {
        // 403 / 404: really not visible. Anything else: a load error, with retry.
        if (err.status === 403 || err.status === 404) { this.notFound.set(true); }
        else { this.foldersError.set(true); }
      }
    });
  }

  openFolder(f: Folder): void {
    if (this.projectId) { this.router.navigate(['/projects', this.projectId, 'folders', f.id]); }
  }

  subFolderCount(f: Folder): number {
    return folderTotalCount(this.allFolders(), f);
  }

  loadDocuments(): void {
    if (!this.projectId) { return; }
    this.loading.set(true);
    this.documentsError.set(false);
    this.documentService.search(this.projectId, { folderId: this.folderId, page: this.page(), size: this.size }).subscribe({
      next: page => { this.documents.set(page.items ?? []); this.total.set(page.total ?? 0); this.loading.set(false); },
      error: err => {
        // List failure (incl. 500): shown as an error with retry, never as "no document".
        this.documents.set([]);
        this.documentsError.set(true);
        this.loading.set(false);
      }
    });
  }

  /**
   * Extract the human-readable message from an API error body.
   * The backend always answers JSON (GlobalExceptionHandler):
   * { code, message } — older paths may carry detail instead.
   */
  private apiErrMsg(err: any, fallback: string): string {
    const b = err?.error;
    if (typeof b === 'string' && b.trim()) { return b; }
    const m = b?.message ?? b?.detail ?? b?.code ?? err?.message;
    return (typeof m === 'string' && m.trim()) ? m : fallback;
  }

  private loadOptions(): void {
    this.documentService.tags().subscribe({
      next: t => this.tagOptions.set((t ?? []).map(x => x.name)),
      error: () => this.tagOptions.set([])
    });
    if (this.projectId) {
      this.ticketService.list({ projectId: this.projectId }).subscribe({
        next: list => this.ticketOptions.set(list ?? []),
        error: () => this.ticketOptions.set([])
      });
    }
  }

  readonly dsv = docStatusVisual;

  toPage(page: number): void { this.page.set(page); this.loadDocuments(); }

  back(): void {
    this.router.navigate(this.projectId ? ['/projects', this.projectId] : ['/projects']);
  }

  view(row: Record<string, unknown>): void {
    this.router.navigate(['/documents', row['id']]);
  }

  // ── upload (document + first revision) ─────────────────────────────
  openUpload(): void {
    this.uploadTitle = '';
    this.uploadDescription = '';
    this.uploadDocType = null;
    this.uploadRevision = '';
    this.uploadTicketId = null;
    this.uploadTags = [];
    this.uploadFolderId = this.folderId; // default: the open folder
    this.showUploadDialog = true;
  }

  private validateFile(file: File): string | null {
    if (file.size === 0) { return 'Le fichier sélectionné est vide.'; }
    const maxSize = 20 * 1024 * 1024; // 20 Mo
    if (file.size > maxSize) { return 'Fichier trop volumineux (max 20 Mo).'; }
    const allowed = ['.pdf', '.doc', '.docx', '.xls', '.xlsx', '.png', '.jpg', '.jpeg', '.gif', '.webp'];
    const ext = '.' + file.name.split('.').pop()?.toLowerCase();
    if (!allowed.includes(ext)) { return 'Type de fichier non autorisé (' + allowed.join(', ') + ').'; }
    return null;
  }

  onUploadFile(event: { files: File[] }): void {
    const file = event?.files?.[0];
    const targetFolderId = this.uploadFolderId ?? this.folderId;
    if (!file || !this.projectId || !targetFolderId) { return; }

    const validationErr = this.validateFile(file);
    if (validationErr) {
      this.msgs.add({ severity: 'error', summary: 'Fichier invalide', detail: validationErr });
      this.fileUpload?.clear();
      return;
    }

    if (!this.uploadTitle.trim() || !this.uploadDocType) {
      this.msgs.add({ severity: 'warn', summary: 'Titre et type requis' });
      this.fileUpload?.clear();
      return;
    }
    this.uploading.set(true);
    this.uploadProgress.set(0);

    const form = new FormData();
    form.append('file', file, file.name);
    form.append('title', this.uploadTitle.trim());
    form.append('docType', this.uploadDocType);
    if (this.uploadRevision.trim()) { form.append('revision', this.uploadRevision.trim()); }
    if (this.uploadTicketId) { form.append('ticketId', this.uploadTicketId); }
    if (this.uploadDescription.trim()) { form.append('description', this.uploadDescription.trim()); }
    this.uploadTags.forEach(t => form.append('tagNames', t));

    this.documentService.upload(this.projectId, targetFolderId, form).subscribe({
      next: ev => {
        if (ev.type === 'progress') { this.uploadProgress.set(ev.percent); }
        else if (ev.type === 'done') {
          this.uploadProgress.set(100);
          const elsewhere = targetFolderId !== this.folderId
            ? ' — dans « ' + (this.allFolders().find(f => f.id === targetFolderId)?.name ?? 'autre dossier') + ' »'
            : '';
          this.msgs.add({ severity: 'success', summary: 'Document téléversé', detail: ev.result.reference + elsewhere });
          this.uploading.set(false);
          this.fileUpload?.clear();
          this.showUploadDialog = false;
          this.loadDocuments();
          this.loadFolders(); // counts
        }
      },
      error: err => {
        this.uploading.set(false);
        this.fileUpload?.clear();
        this.msgs.add({ severity: 'error', summary: 'Erreur',
          detail: this.apiErrMsg(err, err.status === 413
            ? 'Fichier trop volumineux (max 50 Mo)'
            : 'Téléversement impossible') });
      }
    });
  }
}
