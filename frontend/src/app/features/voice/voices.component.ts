import { ChangeDetectionStrategy, Component, DestroyRef, Injector, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { takeShared } from '@app/core/shared-files';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { AlertComponent } from '@app/shared/ui/alert.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { VoiceNewComponent } from './voice-new.component';
import { VoicePanelComponent } from './voice-panel.component';
import { VoiceSettingsComponent } from './voice-settings.component';
import { VoiceApi, VoiceRow, VoiceSource, VoiceStart } from './voice.api';
import { VOICE_KINDS, VOICE_SOURCES, VOICE_STATES, dayHour, voiceLook, voiceState, whatCame } from './voice-words';

const KEYS = ['state', 'view', 'projectId', 'who', 'kind', 'source', 'urgent', 'from', 'to'];
const DOORS: Record<string, VoiceSource> = { 1: 'SAID', whatsapp: 'WHATSAPP', appel: 'CALL' };

/**
 * T176 « À écouter »: what the site says, by voice, by WhatsApp or by phone. One line each, who waits the longest first; one press on a line plays it.
 * `?nouveau=1|whatsapp|appel` opens a form, `?message=` one message, `?reglage=1` « Qui écoute ? ». A file shared from WhatsApp opens the form with it.
 */
@Component({
  selector: 'app-voices',
  imports: [AlertComponent, ButtonComponent, FilterBarComponent, GridComponent, PageComponent, VoiceNewComponent, VoicePanelComponent, VoiceSettingsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="À écouter" sub="Ce que le chantier dit : voix, WhatsApp, appels. Chaque message a quelqu'un, et dit ce qu'il est devenu.">
      @if (says) { <hydra-button action kind="main" icon="voice" label="Dire" (press)="add('SAID')" /> }
      @if (says) { <hydra-button action icon="upload" label="Ajouter une voix WhatsApp" (press)="add('WHATSAPP')" /> }
      @if (says) { <hydra-button action icon="person" label="Noter un appel" (press)="add('CALL')" /> }
      @if (listens) { <hydra-button action kind="quiet" icon="settings" label="Qui écoute ?" (press)="settings().show()" /> }
      <section class="stack">
        @if (listens && start()?.named === false) { <hydra-alert tone="info" title="Personne n'est nommé pour écouter." text="Tous ceux qui ont le droit voient chaque message. « Qui écoute ? » nomme une personne." /> }
        <hydra-filter-bar listKey="site-messages" [query]="query()" [filters]="filters()" [total]="total()" [defaultViews]="views" searchPlaceholder="Personne, chantier ou mot écrit…"
                          [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size" [filtered]="filtered()" (clearFilters)="go(clear())"
                    [loading]="loading()" [error]="error()" [statusVisual]="look" [emptyText]="says ? 'Aucun message. Appuyez sur « Dire » et parlez : la personne qui écoute est prévenue.' : 'Aucun message.'"
                    (rowClick)="show($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
      </section>
    </hydra-page>
    <app-voice-new (sent)="sent($event)" />
    <app-voice-panel [list]="list()" [start]="start()" (changed)="load()" />
    <app-voice-settings (saved)="again()" />
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }`,
})
export class VoicesComponent {
  private readonly api = inject(VoiceApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly injector = inject(Injector);
  private readonly gone = inject(DestroyRef);
  private readonly auth = inject(AuthService);
  protected readonly listens = this.auth.can(PERM.VOICE_LISTEN);
  protected readonly says = this.listens || this.auth.can(PERM.FIELD_CREATE);
  private readonly form = viewChild.required(VoiceNewComponent);
  private readonly panel = viewChild.required(VoicePanelComponent);
  protected readonly settings = viewChild.required(VoiceSettingsComponent);

  protected readonly look = voiceLook;
  protected readonly views: ListView[] = [{ name: 'À écouter par moi', params: { view: 'todo' } }, { name: 'Mes messages', params: { view: 'mine' } }, { name: 'Pas terminés', params: { state: 'WAITING' } }, { name: 'En retard', params: { state: 'LATE' } }];
  protected readonly columns: GridColumn[] = [
    { key: 'look', label: 'État', kind: 'status' }, { key: 'who', label: 'Qui, et où ça en est', sub: 'line' }, { key: 'came', label: 'Ce qui est arrivé' }, { key: 'about', label: 'De quoi' },
    { key: 'said', label: 'Dit le', kind: 'mono' }, { key: 'projectName', label: 'Chantier' },
  ];
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly list = signal<VoiceRow[]>([]);
  protected readonly rows = computed(() => this.list().map(r => ({ ...r, look: voiceState(r), who: (r.kind === 'DANGER' ? 'Danger : ' : r.urgent ? 'Urgent : ' : '') + r.sender, came: whatCame(r),
    line: voiceState(r) === 'OPEN' ? whatCame(r) : r.where,
    about: VOICE_KINDS.find(k => k.value === r.kind)?.label ?? '', said: dayHour(r.saidAt) })) as unknown as Record<string, unknown>[]);
  protected readonly total = signal(0);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly start = signal<VoiceStart | null>(null);
  protected readonly filters = computed<FilterDef[]>(() => {
    const s = this.start(), people = (kind: string) => (s?.senders ?? []).filter(x => x.kind === kind && x.id).map(x => ({ value: x.id!, label: x.label }));
    const sites = new Map([...(s?.sites ?? []).map(x => [x.id, x.label] as const), ...this.list().map(r => [r.projectId, r.projectName] as const)]);
    return [
      { key: 'state', label: 'État', icon: 'pi-filter', kind: 'select', options: Object.entries(VOICE_STATES).filter(([v]) => v !== 'HEARD').map(([value, v]) => ({ value, label: v.label })) },
      { key: 'view', label: 'Les miens', icon: 'pi-user', kind: 'select', options: [{ value: 'todo', label: 'À écouter par moi' }, { value: 'mine', label: 'Dits ou ajoutés par moi' }] },
      { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: [...sites].map(([value, label]) => ({ value, label })) },
      { key: 'who', label: 'Qui a parlé', icon: 'pi-user', kind: 'select', options: [...people('PARTY').map(p => ({ ...p, label: p.label + ' (sous-traitant)' })), ...people('USER')] },
      { key: 'kind', label: 'De quoi', icon: 'pi-tag', kind: 'select', options: [...VOICE_KINDS.map(k => ({ value: k.value, label: k.label })), { value: 'NONE', label: 'Pas encore dit' }] },
      { key: 'source', label: 'Par', icon: 'pi-send', kind: 'select', options: Object.entries(VOICE_SOURCES).map(([value, label]) => ({ value, label })) },
      { key: 'urgent', label: 'Urgent', icon: 'pi-exclamation-triangle', kind: 'select', options: [{ value: 'true', label: 'Urgents seulement' }] },
      { key: 'from', label: 'Dit depuis le', icon: 'pi-calendar', kind: 'date' }, { key: 'to', label: 'Jusqu\'au', icon: 'pi-calendar', kind: 'date' },
    ];
  });
  private request: Subscription | null = null;
  /** The form asked by the address, opened once the chantiers and the people are read. */
  private asked: { source: VoiceSource; site: string; shared?: { files: File[]; text: string } } | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, KEYS));
      this.load();
      const id = p.get('message'), door = p.get('nouveau'), shared = p.get('partage'), settings = p.get('reglage');
      if (id) afterNextRender(() => this.panel().show(id), { injector: this.injector });
      if (door && this.says) { this.asked = { source: DOORS[door] ?? 'SAID', site: p.get('chantier') ?? '' }; this.openAsked(); }
      if (shared === 'perdu') this.msgs.add({ severity: 'warn', summary: 'Partage non reçu', detail: 'Enregistrez la voix dans le téléphone, puis « Ajouter une voix WhatsApp ».', life: 9000 });
      if (settings && this.listens) afterNextRender(() => this.settings().show(), { injector: this.injector });
      if (id || door || shared || settings) this.go(this.query(), true);
    });
    if (this.says) this.again();
    if (this.says) void takeShared().then(s => { if (s.files.length || s.text) { this.asked = { source: 'WHATSAPP', site: '', shared: s }; this.openAsked(); } }).catch(() => {});
  }

  /** The chantiers, the people who speak, and whether somebody is named. */
  protected again(): void {
    this.api.start().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: s => { this.start.set(s); this.openAsked(); }, error: () => { this.msgs.add({ severity: 'error', summary: 'Les chantiers ne se chargent pas', detail: 'Rechargez la page.' }); } });
  }
  private openAsked(): void {
    const a = this.asked, start = this.start();
    if (!a || !start) return;
    this.asked = null;
    afterNextRender(() => this.form().show(a.source, start, a.site, a.shared), { injector: this.injector });
  }

  protected add(source: VoiceSource): void { this.asked = { source, site: this.query().f['projectId']?.[0] ?? '' }; this.openAsked(); }
  protected sent(open: string): void { this.load(); this.again(); if (open) this.panel().show(open); }
  protected show(r: Record<string, unknown>): void { this.panel().show(String(r['id']), true); }
  protected go(q: ListQuery, replaceUrl = false): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q), replaceUrl }); }
  protected clear(): ListQuery { return cleared(this.query()); }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.request = this.api.list(toApiParams(this.query())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.list.set(p.items); this.total.set(p.total); this.loading.set(false); },
      error: () => { this.list.set([]); this.total.set(0); this.error.set(true); this.loading.set(false); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'messages-du-chantier.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
