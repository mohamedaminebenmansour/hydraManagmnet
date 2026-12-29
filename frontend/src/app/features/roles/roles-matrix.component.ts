import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { PERM_GROUPS, PERM_SENTENCES } from '@app/core/permissions';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { RoleRow, SCOPE_WORDS } from './role-scope';
import { csvCell } from '../../shared/csv-cell';

/** « Peut voir les documents » → « Voir les documents »: a column of a hundred « Peut » says nothing. */
export const rightText = (code: string): string => { const s = (PERM_SENTENCES[code] ?? code).replace(/^Peut /, ''); return s[0].toUpperCase() + s.slice(1); };

export function matrixCsv(roles: RoleRow[]): string {
  const lines = [['Droit', ...roles.map(r => r.label)], ['Chantiers visibles', ...roles.map(r => SCOPE_WORDS[r.scope])],
    ...PERM_GROUPS.flatMap(g => g.ids.map(p => [rightText(p), ...roles.map(r => (r.permissions.includes(p) ? 'Oui' : ''))]))];
  return '\uFEFF' + lines.map(l => l.map(csvCell).join(';')).join('\r\n');
}

/** Who may do what: every right against every role. Read only; a role is changed on its own page. On a phone, one role at a time. */
@Component({
  selector: 'app-roles-matrix',
  imports: [ButtonComponent, ErrorComponent, FieldComponent, IconComponent, LoadingComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Qui peut faire quoi" sub="Chaque droit, rôle par rôle. Un rôle se change sur sa page.">
      <div action class="acts">
        <hydra-button kind="quiet" icon="back" label="Rôles" link="/roles" />
        <hydra-button icon="export" label="Exporter" [disabled]="!roles()?.length" why="Les rôles arrivent." (press)="save()" />
      </div>
      @if (failed()) { <hydra-error text="Impossible de lire les rôles." (retry)="load()" /> }
      @else if (roles(); as all) {
        <div class="top">
          <hydra-field label="Chercher un droit" for="rm-q"><input #q id="rm-q" class="hy-input" type="search" placeholder="Facture, stock, valider…" [value]="search()" (input)="search.set(q.value)" /></hydra-field>
          <hydra-field class="phone" label="Rôle" for="rm-role">
            <select #s id="rm-role" class="hy-input" (change)="one.set(s.value)">@for (r of all; track r.id) { <option [value]="r.id" [selected]="r.id === one()">{{ r.label }}</option> }</select>
          </hydra-field>
        </div>
        @if (!groups().length) { <p>Aucun droit ne porte ce mot.</p> }
        @else {
          <div class="scroll" tabindex="0" role="region" aria-label="Droits par rôle">
            <table>
              <thead><tr><th scope="col">Droit</th>@for (r of all; track r.id) { <th scope="col" [class.off]="r.id !== one()">{{ r.label }}</th> }</tr></thead>
              <tbody>
                <tr><th scope="row">Chantiers visibles</th>@for (r of all; track r.id) { <td class="words" [class.off]="r.id !== one()">{{ r.scope === 'ALL' ? 'Tous' : 'Les siens' }}</td> }</tr>
              </tbody>
              @for (g of groups(); track g.key) {
                <tbody>
                  <tr class="group"><th scope="rowgroup" [attr.colspan]="all.length + 1"><span>{{ g.title }}</span></th></tr>
                  @for (p of g.ids; track p) {
                    <tr><th scope="row">{{ text(p) }}</th>
                      @for (r of all; track r.id) { <td [class.off]="r.id !== one()">@if (r.permissions.includes(p)) { <hydra-icon name="ok" /><span class="sr">Oui</span> } @else { <span class="sr">Non</span> }</td> }</tr>
                  }
                </tbody>
              }
            </table>
          </div>
        }
      } @else { <hydra-loading /> }
    </hydra-page>
  `,
  styles: `
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .top { display: grid; grid-template-columns: minmax(0, 360px); gap: var(--hy-3); margin-bottom: var(--hy-3); }
    .phone { display: none; }
    .scroll { position: relative; max-height: 75vh; overflow: auto; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .scroll:focus-visible { outline: 3px solid var(--hy-focus); }
    table { border-collapse: separate; border-spacing: 0; font-size: var(--hy-text-s); }
    th, td { padding: var(--hy-2) var(--hy-3); border-bottom: 1px solid var(--hy-line); text-align: center; }
    thead th { position: sticky; top: 0; z-index: 1; min-width: 92px; background: var(--hy-ground); vertical-align: bottom; font-weight: 600; }
    tr > th:first-child { position: sticky; left: 0; z-index: 1; min-width: 280px; background: var(--hy-surface); text-align: start; font-weight: 500; }
    thead tr > th:first-child { z-index: 2; background: var(--hy-ground); }
    tbody tr:hover > th:first-child, tbody tr:hover > td { background: var(--hy-brand-soft); }
    .group > th:first-child { background: var(--hy-ground); font-weight: 700; }
    .group span { position: sticky; left: var(--hy-3); }
    td { color: var(--hy-ok); font-size: var(--hy-text-l); }
    .words { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    p { margin: 0; color: var(--hy-ink-2); }
    .sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    @media (max-width: 760px) {
      .phone { display: block; }
      .off { display: none; }
      .scroll { max-height: none; }
      table { width: 100%; }
      tr > th:first-child { min-width: 0; }
    }
  `,
})
export class RolesMatrixComponent {
  private readonly http = inject(HttpClient);

  protected readonly roles = signal<RoleRow[] | null>(null);
  protected readonly failed = signal(false);
  protected readonly search = signal('');
  /** The role a phone shows. */
  protected readonly one = signal('');
  protected readonly text = rightText;
  protected readonly groups = computed(() => {
    const q = this.search().trim().toLowerCase();
    return PERM_GROUPS.map(g => ({ ...g, ids: g.ids.filter(p => rightText(p).toLowerCase().includes(q)) })).filter(g => g.ids.length);
  });

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.http.get<RoleRow[]>('/api/roles').subscribe({
      next: list => {
        const sorted = [...(list ?? [])].sort((a, b) => Number(a.isSystem) - Number(b.isSystem) || a.label.localeCompare(b.label, 'fr'));
        this.roles.set(sorted);
        this.one.set(sorted[0]?.id ?? '');
      },
      error: () => this.failed.set(true),
    });
  }

  protected save(): void {
    const url = URL.createObjectURL(new Blob([matrixCsv(this.roles()!)], { type: 'text/csv;charset=utf-8' }));
    const a = Object.assign(document.createElement('a'), { href: url, download: 'droits-par-role.csv' });
    a.click();
    URL.revokeObjectURL(url);
  }
}
