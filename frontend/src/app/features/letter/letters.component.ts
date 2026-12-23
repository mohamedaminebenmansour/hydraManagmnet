import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { LetterFormComponent } from './letter-form.component';
import { LetterPanelComponent } from './letter-panel.component';
import { LetterRulesComponent } from './letter-rules.component';
import { Ask, Letter, LetterApi, LetterOptions } from './letter.api';
import { STATES, letterLook } from './letter-words';

const KEYS = ['project', 'state', 'direction'];

/** T95 « Courriers »: the register of the letters sent and received. `?courrier=` opens one; `?modele=STOP&arret=` or `&ordre=` prepares one from another page. */
@Component({
  selector: 'app-letters',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, LetterFormComponent, LetterPanelComponent, LetterRulesComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Courriers" sub="Un numéro pour chaque courrier, et la copie avec le cachet : c'est elle qui prouve la date.">
      <div action class="acts">
        @if (admin) { <hydra-button icon="settings" label="Règles" (press)="settings().show()" /> }
        @if (options()?.projects?.length && write) {
          <hydra-button icon="todo" label="Courrier reçu" (press)="form().show(options()!, null, null, null, 'IN')" />
          <hydra-button kind="main" icon="add" label="Écrire un courrier" (press)="form().show(options()!, null)" />
        }
      </div>
      <section class="stack">
        <hydra-filter-bar listKey="letters" [query]="query()" [filters]="filters()" [total]="total()" [defaultViews]="views" searchPlaceholder="N°, objet, correspondant…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()" (clearFilters)="go(clear())"
                    [statusVisual]="look" emptyText="Aucun courrier ici." (rowClick)="show($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
      </section>
    </hydra-page>
    <app-letter-form (saved)="opened($event)" />
    <app-letter-panel (changed)="load()" (edit)="form().show(options()!, $event)" (reply)="form().show(options()!, null, $event)" />
    <app-letter-rules (saved)="readOptions()" />
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); } .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }`,
})
export class LettersComponent {
  private readonly api = inject(LetterApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly auth = inject(AuthService);
  protected readonly admin = this.auth.can(PERM.ORG_SETTINGS);
  protected readonly write = this.auth.can(PERM.LETTER_WRITE);
  protected readonly form = viewChild.required(LetterFormComponent);
  protected readonly panel = viewChild.required(LetterPanelComponent);
  protected readonly settings = viewChild.required(LetterRulesComponent);
  private request: Subscription | null = null;
  private ask: Ask | null = null;

  protected readonly look = letterLook;
  protected readonly views: ListView[] = [{ name: 'Sans cachet', params: { state: 'TO_PROVE' } }, { name: 'Sans réponse', params: { state: 'WAITING' } }, { name: 'À répondre', params: { state: 'TO_ANSWER' } }];
  protected readonly columns: GridColumn[] = [
    { key: 'shown', label: 'État', kind: 'status' }, { key: 'numberText', label: 'N°', sub: 'way' }, { key: 'subject', label: 'Objet', sub: 'partyName' }, { key: 'projectName', label: 'Chantier' },
    { key: 'datedOn', label: 'Daté du', kind: 'date' }, { key: 'receivedOn', label: 'Cachet ou arrivée', kind: 'date' }, { key: 'due', label: 'À faire avant le', kind: 'date' }, { key: 'watch', label: 'À regarder' },
  ];
  protected readonly options = signal<LetterOptions | null>(null);
  protected readonly query = signal<ListQuery>(emptyQuery());
  private readonly letters = signal<Letter[]>([]);
  protected readonly total = signal(0);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => this.letters().map(l => ({
    ...l, shown: l.cancelReason ? 'CANCELLED' : l.state, numberText: l.number ?? 'Sans numéro', way: l.direction === 'OUT' ? 'Envoyé' : 'Reçu', watch: l.late ? 'En retard' : l.cancelReason ?? (l.replies ? 'Réponse : ' + l.replies : '—'),
  }) as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => {
    const names = new Set([...(this.options()?.projects ?? []).map(p => p.label), ...this.letters().map(l => l.projectName)]);
    return [
      { key: 'state', label: 'État', icon: 'pi-filter', kind: 'multi', options: [...Object.entries(STATES).map(([value, s]) => ({ value, label: s.label })), { value: 'LATE', label: 'En retard' }] },
      { key: 'direction', label: 'Sens', icon: 'pi-arrow-right-arrow-left', kind: 'multi', options: [{ value: 'OUT', label: 'Envoyé' }, { value: 'IN', label: 'Reçu' }] },
      { key: 'project', label: 'Chantier', icon: 'pi-building', kind: 'multi', options: [...names].sort().map(v => ({ value: v, label: v })) },
    ];
  });

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, KEYS));
      this.load();
      const id = p.get('courrier'), code = p.get('modele');
      if (id) this.api.letter(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: l => this.panel().show(l), error: () => {} });
      if (code) { this.ask = { code, stopId: p.get('arret') ?? undefined, orderId: p.get('ordre') ?? undefined, claimId: p.get('reclamation') ?? undefined }; this.prepare(); }
      if (id || code) this.go(this.query(), true);
    });
    this.readOptions();
  }

  /** A letter asked by another page opens when both the page and its lists are ready. */
  private prepare(): void {
    const o = this.options();
    if (!this.ask || !o) return;
    this.form().show(o, null, null, this.ask);
    this.ask = null;
  }

  protected readOptions(): void { this.api.options().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: o => { this.options.set(o); this.prepare(); }, error: () => this.options.set(null) }); }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.request = this.api.list(toApiParams(this.query())).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.letters.set(p.items); this.total.set(p.total); this.loading.set(false); },
      error: () => { this.letters.set([]); this.total.set(0); this.loading.set(false); this.error.set(true); },
    });
  }

  protected go(q: ListQuery, replaceUrl = false): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q), replaceUrl }); }
  protected clear(): ListQuery { return cleared(this.query()); }
  protected show(r: Record<string, unknown>): void { const l = this.letters().find(x => x.id === r['id']); if (l) this.panel().show(l); }
  protected opened(l: Letter): void { this.load(); this.panel().show(l); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'registre-des-courriers.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
