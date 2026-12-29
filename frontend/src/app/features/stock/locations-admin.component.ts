import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ProjectService } from '@app/core/services/project.service';
import { StockService } from '@app/core/services/stock.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { listState } from '@app/shared/list/list-state';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { PlaceRow, StockListApi } from './list/stock-list.api';

const LOOKS: Record<string, StatusLook> = {
  ACTIVE: { label: 'Actif', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  INACTIVE: { label: 'Inactif', icon: 'pi-ban', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
};

/** /stock/emplacements: the central store and one store per chantier. A row opens what is inside. One central store per company: the server refuses a second one. */
@Component({
  selector: 'app-locations-admin',
  imports: [ButtonComponent, ChoiceComponent, FieldComponent, FilterBarComponent, FormsModule, GridComponent, PageComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Emplacements" sub="Le dépôt central, et un emplacement par chantier. Touchez une ligne pour voir ce qu'il contient.">
      <div action>@if (writes) { <hydra-button label="Nouvel emplacement" icon="add" kind="main" (press)="add()" /> }</div>
      <section class="stack">
        <hydra-filter-bar listKey="stock-places" [query]="list.query()" [filters]="filters()" [total]="list.total()" searchPlaceholder="Nom, code ou chantier…" [exporting]="list.exporting()"
                          (queryChange)="list.go($event)" (exportClick)="list.excel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="list.total()" [page]="list.query().page" [size]="list.query().size" [loading]="list.loading()" [error]="list.error()"
                    [filtered]="list.filtered()" [outside]="list.outside()" [statusVisual]="look" (clearFilters)="list.clear()" emptyText="Aucun emplacement. Créez d'abord le dépôt central."
                    (rowClick)="inside($event)" (pageChange)="list.toPage($event)" (retry)="list.load()" />
      </section>
    </hydra-page>
    <hydra-panel title="Nouvel emplacement" [(open)]="open" [dirty]="!!site || !!code">
      <form class="form" (ngSubmit)="save()">
        <hydra-choice label="Type" [options]="types" [value]="type()" (valueChange)="pick($event)" />
        @if (type() === 'SITE') {
          <hydra-field label="Chantier" for="place-site">
            <select id="place-site" class="hy-input" name="site" [(ngModel)]="site" (ngModelChange)="named()">
              <option [ngValue]="null">Choisir…</option>
              @for (s of sites(); track s.value) { <option [ngValue]="s.value">{{ s.label }}</option> }
            </select>
          </hydra-field>
        } @else { <p>Un seul dépôt central par entreprise.</p> }
        <hydra-field label="Nom" for="place-name"><input id="place-name" class="hy-input" name="name" maxlength="120" [placeholder]="type() === 'CENTRAL' ? 'Dépôt central' : 'Dépôt du chantier'" [(ngModel)]="name" /></hydra-field>
        <hydra-field label="Code" for="place-code" [optional]="true"><input id="place-code" class="hy-input" name="code" maxlength="40" placeholder="DEP-1" [(ngModel)]="code" /></hydra-field>
      </form>
      <div foot><hydra-button label="Créer" icon="approve" kind="main" [busy]="busy()" [disabled]="!name.trim() || (type() === 'SITE' && !site)" [why]="name.trim() ? 'Choisissez le chantier.' : 'Écrivez le nom.'" (press)="save()" /></div>
    </hydra-panel>
  `,
  styles: `
    .stack, .form { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .form { gap: var(--hy-4); }
    p { margin: 0; color: var(--hy-ink-2); }
  `,
})
export class LocationsAdminComponent {
  private readonly api = inject(StockListApi);
  private readonly stock = inject(StockService);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  protected readonly list = listState<PlaceRow>(['state', 'projectId'], p => this.api.places(p), { read: p => this.api.excel('places', p), name: 'emplacements' });
  protected readonly writes = inject(AuthService).can(PERM.STOCK_ADMIN);
  protected readonly look = (s: string): StatusLook => LOOKS[s];
  protected readonly types: ChoiceOption[] = [{ value: 'CENTRAL', label: 'Dépôt central', icon: 'stock' }, { value: 'SITE', label: 'Chantier', icon: 'site' }];
  protected readonly columns: GridColumn[] = [
    { key: 'name', label: 'Nom', sub: 'code', card: 'title' }, { key: 'place', label: 'Chantier', card: 'place' }, { key: 'articles', label: 'Articles en stock', kind: 'num', card: 'amount' }, { key: 'state', label: 'État', kind: 'status' },
  ];
  protected readonly rows = computed(() => this.list.items().map(r => ({ ...r, place: r.central ? 'Toute l\'entreprise' : r.projectName, state: r.active ? 'ACTIVE' : 'INACTIVE' }) as unknown as Record<string, unknown>));
  protected readonly sites = signal<{ value: string; label: string }[]>([]);
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'state', label: 'État', icon: 'pi-tag', kind: 'select', options: [{ value: 'ACTIVE', label: 'Actifs' }, { value: 'INACTIVE', label: 'Inactifs' }] },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: this.sites() },
  ]);
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly type = signal<string>('SITE');
  protected site: string | null = null;
  protected name = '';
  protected code = '';

  constructor() {
    inject(ProjectService).options().pipe(takeUntilDestroyed()).subscribe({ next: o => this.sites.set((o ?? []).map(p => ({ value: p.id, label: p.name }))), error: () => this.sites.set([]) });
  }

  protected add(): void {
    this.site = null;
    this.name = this.code = '';
    this.type.set(this.list.items().some(p => p.central) || this.list.filtered() ? 'SITE' : 'CENTRAL');
    if (this.type() === 'CENTRAL') this.name = 'Dépôt central';
    this.open.set(true);
  }

  protected pick(type: string): void { this.type.set(type); this.site = null; this.name = type === 'CENTRAL' ? 'Dépôt central' : ''; }

  /** The name follows the chantier until somebody writes one. */
  protected named(): void {
    const site = this.sites().find(s => s.value === this.site);
    if (site && (!this.name || this.name.startsWith('Dépôt '))) this.name = `Dépôt ${site.label}`;
  }

  protected inside(r: Record<string, unknown>): void { void this.router.navigate(['/stock/stocks'], { queryParams: { locationId: r['id'] } }); }

  protected save(): void {
    if (this.busy() || !this.name.trim() || (this.type() === 'SITE' && !this.site)) return;
    this.busy.set(true);
    this.stock.createLocation({ type: this.type() as 'CENTRAL' | 'SITE', projectId: this.type() === 'SITE' ? this.site : null, name: this.name.trim(), code: this.code.trim() || null })
      .pipe(takeUntilDestroyed(this.gone)).subscribe(place => {
        this.busy.set(false);
        if (!place) return;
        this.msgs.add({ severity: 'success', summary: 'Emplacement créé', detail: place.name });
        this.open.set(false);
        this.list.load();
      });
  }
}
