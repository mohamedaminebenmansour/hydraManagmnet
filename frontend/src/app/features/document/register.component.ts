import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { DOC_TYPE_LABELS, DOC_TYPE_OPTS, DocStatus, DocType, Document } from '@app/core/models/document.model';
import { DocumentService } from '@app/core/services/document.service';
import { docStatusVisual } from '@app/shared/chantier-visual';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';

const STATUSES: DocStatus[] = ['DRAFT', 'IN_REVIEW', 'APPROVED', 'REJECTED', 'SUPERSEDED', 'ARCHIVED'];

/** /projects/:id/register: every document of the chantier in one list, whatever its folder. A row opens the document. */
@Component({
  selector: 'app-register',
  imports: [ButtonComponent, FormsModule, GridComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Registre des documents" sub="Tous les documents du chantier, dans tous ses dossiers.">
      <hydra-button action label="Chantier" icon="back" kind="quiet" [link]="'/projects/' + projectId" [params]="{ onglet: 'dossiers' }" />
      <form class="filters" (ngSubmit)="filter()">
        <input class="hy-input" type="search" name="q" aria-label="Rechercher" placeholder="Référence ou titre…" [(ngModel)]="q" />
        <select class="hy-input" name="type" aria-label="Type" [(ngModel)]="type" (ngModelChange)="filter()">
          <option [ngValue]="null">Tous les types</option>
          @for (t of types; track t.value) { <option [ngValue]="t.value">{{ t.label }}</option> }
        </select>
        <select class="hy-input" name="status" aria-label="État" [(ngModel)]="status" (ngModelChange)="filter()">
          <option [ngValue]="null">Tous les états</option>
          @for (s of statuses; track s) { <option [ngValue]="s">{{ look(s).label }}</option> }
        </select>
        <hydra-button type="submit" label="Rechercher" icon="search" />
      </form>
      <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="page()" [size]="size" [loading]="loading()" [error]="error()" [statusVisual]="look" [filtered]="filtered()"
                  (clearFilters)="clear()" emptyText="Aucun document dans ce chantier." (rowClick)="open($event)" (pageChange)="page.set($event); load()" (retry)="load()" />
    </hydra-page>
  `,
  styles: `
    .filters { display: grid; grid-template-columns: minmax(0, 2fr) minmax(0, 1fr) minmax(0, 1fr) auto; gap: var(--hy-2); margin-bottom: var(--hy-3); }
    @media (max-width: 700px) { .filters { grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); } .filters input { grid-column: 1 / -1; } }
  `,
})
export class RegisterComponent {
  private readonly documents = inject(DocumentService);
  private readonly router = inject(Router);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  protected readonly projectId = inject(ActivatedRoute).snapshot.paramMap.get('id')!;

  protected readonly size = 50;
  protected readonly types = DOC_TYPE_OPTS;
  protected readonly statuses = STATUSES;
  protected readonly look = docStatusVisual;
  protected readonly columns: GridColumn[] = [
    { key: 'title', label: 'Titre', sub: 'reference', card: 'title' }, { key: 'typeWord', label: 'Type' }, { key: 'currentRev', label: 'Révision' },
    { key: 'status', label: 'État', kind: 'status' }, { key: 'words', label: 'Mots clés' }, { key: 'day', label: 'Date', kind: 'date' },
  ];
  protected q = '';
  protected type: DocType | null = null;
  protected status: DocStatus | null = null;
  protected readonly page = signal(0);
  protected readonly total = signal(0);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly filtered = signal(false);
  private readonly items = signal<Document[]>([]);
  protected readonly rows = computed(() => this.items().map(d => ({ id: d.id, title: d.title, reference: d.reference, typeWord: DOC_TYPE_LABELS[d.docType ?? ''] ?? '—', currentRev: d.currentRev ?? '—',
    status: d.status, words: d.tags.join(', ') || '—', day: d.createdAt }) as Record<string, unknown>));

  constructor() { this.load(); }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.filtered.set(!!(this.q.trim() || this.type || this.status));
    this.request = this.documents.search(this.projectId, { q: this.q.trim() || null, type: this.type, status: this.status, page: this.page(), size: this.size }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.items.set(p.items ?? []); this.total.set(p.total ?? 0); this.loading.set(false); },
      error: () => { this.items.set([]); this.loading.set(false); this.error.set(true); },
    });
  }

  protected filter(): void { this.page.set(0); this.load(); }
  protected clear(): void { this.q = ''; this.type = null; this.status = null; this.filter(); }
  protected open(r: Record<string, unknown>): void { void this.router.navigate(['/documents', r['id']]); }
}
