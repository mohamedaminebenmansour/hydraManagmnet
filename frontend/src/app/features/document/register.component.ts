import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { map } from 'rxjs';
import { DOC_TYPE_LABELS, DOC_TYPE_OPTS, DocStatus, DocType, Document } from '@app/core/models/document.model';
import { DocumentService } from '@app/core/services/document.service';
import { docStatusVisual } from '@app/shared/chantier-visual';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListParams, listState } from '@app/shared/list/list-state';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';

const STATUSES: DocStatus[] = ['DRAFT', 'IN_REVIEW', 'APPROVED', 'REJECTED', 'SUPERSEDED', 'ARCHIVED'];

/** /projects/:id/register: every document of the chantier in one list, whatever its folder. A row opens the document. */
@Component({
  selector: 'app-register',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Registre des documents" sub="Tous les documents du chantier, dans tous ses dossiers.">
      <hydra-button action label="Chantier" icon="back" kind="quiet" [link]="'/projects/' + projectId" [params]="{ onglet: 'dossiers' }" />
      <section class="stack">
        <hydra-filter-bar listKey="register" [query]="list.query()" [filters]="filters" [total]="list.total()" searchPlaceholder="Référence ou titre…" [exporting]="list.exporting()"
                          (queryChange)="list.go($event)" (exportClick)="list.excel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="list.total()" [page]="list.query().page" [size]="list.query().size" [loading]="list.loading()" [error]="list.error()" [statusVisual]="look"
                    [filtered]="list.filtered()" [outside]="list.outside()" (clearFilters)="list.clear()" emptyText="Aucun document dans ce chantier." (rowClick)="open($event)" (pageChange)="list.toPage($event)" (retry)="list.load()" />
      </section>
    </hydra-page>
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }`,
})
export class RegisterComponent {
  private readonly documents = inject(DocumentService);
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  protected readonly projectId = inject(ActivatedRoute).snapshot.paramMap.get('id')!;
  protected readonly list = listState<Document>(['type', 'status'], p => this.read(p),
    { read: params => this.http.get(`/api/projects/${this.projectId}/documents/export`, { params, responseType: 'blob' }), name: 'registre' });

  protected readonly look = docStatusVisual;
  protected readonly filters: FilterDef[] = [
    { key: 'type', label: 'Type', icon: 'pi-file', kind: 'select', options: DOC_TYPE_OPTS }, { key: 'status', label: 'État', icon: 'pi-tag', kind: 'select', options: STATUSES.map(value => ({ value, label: docStatusVisual(value).label })) },
  ];
  protected readonly columns: GridColumn[] = [
    { key: 'title', label: 'Titre', sub: 'reference', card: 'title' }, { key: 'typeWord', label: 'Type' }, { key: 'currentRev', label: 'Révision' },
    { key: 'status', label: 'État', kind: 'status' }, { key: 'words', label: 'Mots clés' }, { key: 'day', label: 'Date', kind: 'date' },
  ];
  protected readonly rows = computed(() => this.list.items().map(d => ({ id: d.id, title: d.title, reference: d.reference, typeWord: DOC_TYPE_LABELS[d.docType ?? ''] ?? '—', currentRev: d.currentRev ?? '—',
    status: d.status, words: d.tags.join(', ') || '—', day: d.createdAt }) as Record<string, unknown>));

  private read(p: ListParams) {
    const one = (k: string) => { const v = p[k]; return (Array.isArray(v) ? v[0] : v) || null; };
    return this.documents.search(this.projectId, { q: one('q'), type: one('type') as DocType | null, status: one('status') as DocStatus | null, page: Number(p['page']), size: Number(p['size']) })
      .pipe(map(r => ({ items: r.items ?? [], total: r.total ?? 0 })));
  }

  protected open(r: Record<string, unknown>): void { void this.router.navigate(['/documents', r['id']]); }
}
