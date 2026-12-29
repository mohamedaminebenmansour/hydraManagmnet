import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { UserService } from '@app/core/services/user.service';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { listState } from '@app/shared/list/list-state';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { CLOSED, NOTHING_MORE, actionLabel, actionLook, detailText, entityLook, factsText } from './audit-words';
import { JournalApi, JournalLine } from './journal.api';

const WHEN = new Intl.DateTimeFormat('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });

/** The day, some days ago, as the address writes it. */
function day(ago: number): string {
  const d = new Date();
  d.setDate(d.getDate() - ago);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** /audit: all that was done in the company, by whom and when. Filtered, paged, counted and exported by the server (T222). */
@Component({
  selector: 'app-audit',
  imports: [FilterBarComponent, GridComponent, PageComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Journal d'activité" sub="Tout ce qui a été fait dans l'entreprise, par qui et quand.">
      <section class="stack">
        <hydra-filter-bar listKey="journal" [query]="list.query()" [filters]="filters()" [defaultViews]="views" [total]="list.total()" searchPlaceholder="Personne, action, numéro, nom…" [exporting]="list.exporting()"
                          (queryChange)="list.go($event)" (exportClick)="list.excel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="list.total()" [page]="list.query().page" [size]="list.query().size" [loading]="list.loading()" [error]="list.error()"
                    [filtered]="list.filtered()" [outside]="list.outside()" [statusVisual]="look" (clearFilters)="list.clear()" emptyText="Aucune activité ici."
                    (rowClick)="show($event)" (pageChange)="list.toPage($event)" (retry)="list.load()" />
      </section>
    </hydra-page>
    <hydra-panel [title]="one() ? look(one()!['action']).label : 'Activité'" [(open)]="open">
      @if (one(); as r) {
        <dl>
          <dt>Quand</dt><dd>{{ r['when'] }}</dd>
          <dt>Qui</dt><dd>{{ r['who'] }}</dd>
          <dt>Sur quoi</dt><dd>{{ r['what'] }}</dd>
          <dt>Détails</dt>
          <dd>@for (x of r['all']; track $index) { <p>{{ x }}</p> } @empty { @if (!r['closed']) { <p>{{ nothing }}</p> } } @if (r['closed']) { <p>{{ closed }}</p> }</dd>
        </dl>
      }
    </hydra-panel>
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    dl { display: grid; grid-template-columns: auto minmax(0, 1fr); gap: var(--hy-2) var(--hy-4); margin: 0; }
    dt { color: var(--hy-ink-2); }
    dd { margin: 0; font-weight: 600; overflow-wrap: anywhere; }
    dd p { margin: 0 0 var(--hy-1); }
  `,
})
export class AuditComponent {
  private readonly api = inject(JournalApi);
  protected readonly list = listState<JournalLine>(['action', 'entityType', 'userId', 'from', 'to'], p => this.api.read(p), { read: p => this.api.excel(p), name: 'journal' });
  protected readonly look = actionLook;
  protected readonly nothing = NOTHING_MORE;
  protected readonly closed = CLOSED;
  protected readonly views: ListView[] = [{ name: 'Aujourd\'hui', params: { from: day(0), to: day(0) } }, { name: '7 derniers jours', params: { from: day(6), to: day(0) } }];
  protected readonly columns: GridColumn[] = [
    { key: 'when', label: 'Quand', card: 'amount' }, { key: 'who', label: 'Qui', card: 'title' }, { key: 'action', label: 'Action', kind: 'status' }, { key: 'what', label: 'Sur quoi', card: 'place' }, { key: 'facts', label: 'Détails' },
  ];
  protected readonly rows = computed(() => this.list.items().map(e => ({
    when: WHEN.format(new Date(e.createdAt)).replace(',', ''), who: e.userFullName ?? 'HYDRA', action: e.action, what: entityLook(e.entityType).label, facts: factsText(e), all: [detailText(e.details), ...(e.changes ?? [])].filter(Boolean), closed: !!e.closed,
  }) as Record<string, unknown>));
  protected readonly open = signal(false);
  protected readonly one = signal<Record<string, any> | null>(null);
  private readonly choices = signal<{ actions: string[]; entityTypes: string[] }>({ actions: [], entityTypes: [] });
  private readonly people = signal<{ value: string; label: string }[]>([]);
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'entityType', label: 'Sur quoi', icon: 'pi-folder', kind: 'select', options: sorted(this.choices().entityTypes, t => entityLook(t).label) },
    { key: 'action', label: 'Action', icon: 'pi-bolt', kind: 'select', options: sorted(this.choices().actions, actionLabel) },
    ...(this.people().length ? [{ key: 'userId', label: 'Personne', icon: 'pi-user', kind: 'select' as const, options: this.people() }] : []),
    { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' }, { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
  ]);

  constructor() {
    const auth = inject(AuthService);
    this.api.choices().pipe(takeUntilDestroyed()).subscribe({ next: c => this.choices.set(c), error: () => undefined });
    if (auth.can(PERM.USER_CREATE) || auth.can(PERM.USER_UPDATE) || auth.can(PERM.ROLE_ASSIGN)) {
      inject(UserService).list().pipe(takeUntilDestroyed()).subscribe({ next: all => this.people.set(all.map(u => ({ value: u.id, label: u.fullName }))), error: () => undefined });
    }
  }

  protected show(r: Record<string, unknown>): void { this.one.set(r); this.open.set(true); }
}

function sorted(codes: string[], word: (code: string) => string): { value: string; label: string }[] {
  return codes.map(value => ({ value, label: word(value) })).sort((a, b) => a.label.localeCompare(b.label, 'fr'));
}
