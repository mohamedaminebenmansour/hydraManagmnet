import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { HttpClient } from '@angular/common/http';
import { AlertComponent } from '@app/shared/ui/alert.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { RoleCreateComponent } from './role-create.component';
import { RoleRow, SCOPE_WORDS } from './role-scope';

/** « Rôles et accès »: one line per role, who holds it and what it opens. A role is copied from its own page. */
@Component({
  selector: 'app-roles',
  imports: [AlertComponent, ButtonComponent, ErrorComponent, ListRowComponent, LoadingComponent, PageComponent, RoleCreateComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Rôles et accès" sub="Un rôle dit ce qu'une personne peut faire, et sur quels chantiers.">
      <div action class="acts">
        <hydra-button icon="rights" label="Qui peut faire quoi" link="/roles/matrice" />
        <hydra-button kind="main" icon="add" label="Nouveau rôle" (press)="creating.set(true)" />
      </div>
      @if (failed()) { <hydra-error text="Impossible de lire les rôles." (retry)="load()" /> }
      @else if (roles(); as all) {
        @if (toCheck().length; as n) {
          <hydra-alert tone="info" [title]="n === 1 ? '1 rôle de votre société voit tous les chantiers' : n + ' rôles de votre société voient tous les chantiers'"
                       text="Vérifiez que c'est voulu. Pour limiter un rôle, ouvrez-le et choisissez « Chantiers affectés ».">
            <hydra-button [icon]="onlyToCheck() ? 'close' : 'read'" [label]="onlyToCheck() ? 'Voir tous les rôles' : 'Voir ces rôles'" (press)="onlyToCheck.set(!onlyToCheck())" />
          </hydra-alert>
        }
        @if (own().length) {
          <h2>Rôles de votre société</h2>
          <div class="list">@for (r of own(); track r.id) { <hydra-list-row icon="person" [title]="r.label" [detail]="said(r)" [link]="'/roles/' + r.id" /> }</div>
        }
        @if (!onlyToCheck()) {
          <h2>Rôles de HYDRA</h2>
          <p>Prêts à servir. Pour en changer un, ouvrez-le et copiez-le.</p>
          <div class="list">@for (r of ready(); track r.id) { <hydra-list-row icon="rights" [title]="r.label" [detail]="said(r)" [link]="'/roles/' + r.id" /> }</div>
        }
      } @else { <hydra-loading /> }
      <app-role-create [(open)]="creating" (created)="router.navigate(['/roles', $event])" />
    </hydra-page>
  `,
  styles: `
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    h2 { margin: var(--hy-5) 0 var(--hy-2); font-size: var(--hy-text-l); }
    p { margin: 0 0 var(--hy-2); color: var(--hy-ink-2); }
    .list { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
  `,
})
export class RolesComponent {
  private readonly http = inject(HttpClient);
  protected readonly router = inject(Router);

  protected readonly roles = signal<RoleRow[] | null>(null);
  protected readonly failed = signal(false);
  protected readonly creating = signal(false);
  protected readonly onlyToCheck = signal(false);
  /** Roles of the company that open every chantier: HYDRA changes none, the gérant looks (T154). */
  protected readonly toCheck = computed(() => (this.roles() ?? []).filter(r => !r.isSystem && r.scope === 'ALL'));
  protected readonly own = computed(() => (this.onlyToCheck() ? this.toCheck() : (this.roles() ?? []).filter(r => !r.isSystem)));
  protected readonly ready = computed(() => (this.roles() ?? []).filter(r => r.isSystem));

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.http.get<RoleRow[]>('/api/roles').subscribe({ next: r => this.roles.set(r ?? []), error: () => this.failed.set(true) });
  }

  protected said(r: RoleRow): string {
    const people = r.userCount === 0 ? 'Personne' : r.userCount === 1 ? '1 personne' : `${r.userCount} personnes`;
    return `${people} · ${SCOPE_WORDS[r.scope]} · ${r.permissions.length} droits`;
  }
}
