import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, forkJoin, map, of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PRICE_FOLDER, folderTotalCount } from '@app/core/models/folder.model';
import { ProjectFolder } from '@app/core/models/project.model';
import { PERM } from '@app/core/permissions';
import { FolderAccessService } from '@app/core/services/folder-access.service';
import { ProjectService } from '@app/core/services/project.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { FolderAccessDialogComponent } from './folder-access-dialog.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** Tab « Dossiers » of a chantier: the main folders; the sub-folders are inside. Who manages the chantier also sets who may open each one. */
@Component({
  selector: 'app-site-folders',
  imports: [LoadingComponent, ButtonComponent, EmptyComponent, ErrorComponent, FolderAccessDialogComponent, ListRowComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire les dossiers du chantier." (retry)="load()" /> }
    @else if (folders(); as all) {
      <p class="all"><hydra-button label="Tous les documents" icon="document" kind="quiet" [link]="'/projects/' + siteId() + '/register'" /></p>
      <div class="card">
        @for (f of main(); track f.id) {
          <div class="line">
            <hydra-list-row icon="folder" [title]="f.name" [detail]="detail(f)" [link]="'/projects/' + siteId() + '/folders/' + f.id" />
            @if (canConfigure()) { <hydra-button [label]="access(f)" icon="rights" kind="quiet" (press)="target.set(f); open.set(true)" /> }
          </div>
        } @empty { <hydra-empty icon="folder" text="Aucun dossier dans ce chantier." /> }
      </div>
    } @else { <hydra-loading shape="small" /> }
    @if (target(); as f) {
      <app-folder-access-dialog [visible]="open()" (visibleChange)="open.set($event)" [projectId]="siteId()" [folder]="f" (saved)="open.set(false); target.set(null); loadRules()" />
    }
  `,
  styles: `
    .all { display: flex; justify-content: flex-end; margin: 0 0 var(--hy-2); }
    .card { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    .line { display: flex; flex-wrap: wrap; align-items: center; border-bottom: 1px solid var(--hy-line); }
    .line:last-child { border-bottom: 0; }
    .line hydra-list-row { flex: 1 1 260px; min-width: 0; border-bottom: 0; }
  `,
})
export class SiteFoldersComponent implements OnInit {
  private readonly projects = inject(ProjectService);
  private readonly rights = inject(FolderAccessService);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);
  readonly siteId = input.required<string>();

  protected readonly folders = signal<ProjectFolder[] | null>(null);
  protected readonly failed = signal(false);
  protected readonly rules = signal<Partial<Record<string, number>>>({});
  protected readonly target = signal<ProjectFolder | null>(null);
  protected readonly open = signal(false);
  /** The main folders, a sub-folder opened without its main folder, and the folder of the prices, which has its own rights. */
  protected readonly main = computed(() => {
    const all = this.folders() ?? [], ids = new Set(all.map(f => f.id));
    const top = all.filter(f => !f.parentId || !ids.has(f.parentId)), prices = all.find(f => f.code === PRICE_FOLDER);
    return top.flatMap(f => prices && prices.parentId === f.id ? [f, prices] : [f]);
  });
  protected readonly canConfigure = computed(() => this.auth.can(PERM.PROJECT_ASSIGN) || this.auth.can(PERM.PROJECT_MANAGE));

  ngOnInit(): void { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.projects.listFolders(this.siteId()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: list => { this.folders.set(list ?? []); this.loadRules(); },
      error: () => this.failed.set(true),
    });
  }

  /** The number of rules by role, only for who can change them. */
  protected loadRules(): void {
    const ids = this.main().map(f => f.id);
    if (!this.canConfigure() || !ids.length) return;
    forkJoin(ids.map(id => this.rights.list(this.siteId(), id).pipe(map(r => [id, r.filter(a => a.userId == null).length] as const), catchError(() => of([id, 0] as const)))))
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe(r => this.rules.set(Object.fromEntries(r)));
  }

  protected detail(f: ProjectFolder): string {
    const n = folderTotalCount(this.folders() ?? [], f);
    if (f.code === PRICE_FOLDER) return ['Prix du client, accès à part', n === 1 ? '1 document' : `${n || 'Aucun'} document${n ? 's' : ''}`].join(' · ');
    return [f.code, n === 0 ? 'Aucun document' : n === 1 ? '1 document' : `${n} documents`].filter(Boolean).join(' · ');
  }

  protected access(f: ProjectFolder): string {
    const n = this.rules()[f.id] ?? 0;
    return n ? `Accès : ${n === 1 ? '1 règle' : `${n} règles`}` : 'Accès';
  }
}
