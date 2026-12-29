import { Component, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { DocumentService } from '@app/core/services/document.service';
import { FolderService } from '@app/core/services/folder.service';
import { ProjectService } from '@app/core/services/project.service';
import { DOC_TYPE_LABELS, Document } from '@app/core/models/document.model';
import { Folder, childFolders, folderTotalCount } from '@app/core/models/folder.model';
import { EmptyStateComponent } from '@app/shared/empty-state.component';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { docStatusVisual } from '@app/shared/chantier-visual';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { DocumentAddComponent } from './document-add.component';

@Component({
    selector: 'app-documents',
    imports: [LoadingComponent, ButtonComponent, DocumentAddComponent, EmptyStateComponent, LoadErrorComponent, GridComponent],
    templateUrl: './documents.component.html',
    styleUrl: './documents.component.scss'
})
export class DocumentsComponent implements OnInit {
  private documentService = inject(DocumentService);
  private folderService = inject(FolderService);
  private projectService = inject(ProjectService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private auth = inject(AuthService);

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

  protected readonly add = viewChild(DocumentAddComponent);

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

  readonly dsv = docStatusVisual;

  toPage(page: number): void { this.page.set(page); this.loadDocuments(); }

  back(): void {
    this.router.navigate(this.projectId ? ['/projects', this.projectId] : ['/projects']);
  }

  view(row: Record<string, unknown>): void {
    this.router.navigate(['/documents', row['id']]);
  }
}
