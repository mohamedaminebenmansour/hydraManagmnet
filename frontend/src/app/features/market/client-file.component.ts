import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { dateText } from '@app/shared/forms/date-text';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

type Code = 'TESTS' | 'AGREEMENTS' | 'PLANS' | 'RECORDS';
/** Mirrors tn.hydra.market.ClientFile. */
export interface ClientFilePage { parts: { code: Code; items: { name: string; detail: string | null; day: string | null; hasFile: boolean }[] }[]; files: number; missing: number }
const WORDS: Record<Code, string> = { TESTS: 'Essais conformes', AGREEMENTS: 'Matériel accepté par le client', PLANS: 'Plans', RECORDS: 'PV de réception' };

/** T239 « Dossier pour le client » (docs/modules/market/dossier-client.md): what he receives is read first, then downloaded in one file. */
@Component({
  selector: 'app-client-file',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="card"><span><strong>Dossier pour le client</strong><small>Les essais, le matériel accepté, les plans et les PV, en un seul fichier. Aucun prix.</small></span>
      <hydra-button icon="document" label="Préparer le dossier" (press)="open.set(true); load()" /></div>
    <hydra-panel title="Dossier pour le client" [(open)]="open">
      @if (failed()) { <hydra-error text="Impossible de préparer le dossier." (retry)="load()" /> }
      @else if (data(); as d) {
        <p>@if (d.files) { <strong>{{ d.files }} fichier{{ d.files > 1 ? 's' : '' }}</strong> et leur liste Excel. } @else { <strong>Aucun fichier à donner pour le moment.</strong> }
          @if (d.missing) { &ngsp;<span class="bad">{{ d.missing }} ligne{{ d.missing > 1 ? 's n\\'ont' : ' n\\'a' }} pas {{ d.missing > 1 ? 'leur' : 'son' }} papier.</span> }</p>
        @for (p of full(); track p.code) {
          <section><h3>{{ words[p.code] }} ({{ p.items.length }})</h3>
            <ul>@for (i of p.items; track $index) { <li [class.bad]="!i.hasFile"><hydra-icon [name]="i.hasFile ? 'ok' : 'late'" /><span>{{ i.name }}<small>{{ i.detail }}{{ i.detail && i.day ? ' · ' : '' }}{{ i.day ? day(i.day) : '' }}{{ i.hasFile ? '' : ' · papier absent' }}</small></span></li> }</ul></section>
        }
        @if (empty().length) { <p class="hint">Rien encore pour : {{ empty().join(', ') }}.</p> }
        <p class="hint">Regardez le dossier avant de l'envoyer : c'est vous qui l'envoyez, HYDRA n'envoie rien.</p>
      } @else { <hydra-loading shape="small" /> }
      <ng-container ngProjectAs="[foot]">@if (data()?.files) { <a class="get" [href]="url() + '/zip'" download><hydra-icon name="export" /> Télécharger le dossier</a> }</ng-container>
    </hydra-panel>
  `,
  styles: `
    .card { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .card > span { display: grid; flex: 1 1 240px; }
    small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    p, h3, ul { margin: 0; }
    section { margin-top: var(--hy-4); }
    h3 { font-size: var(--hy-text); }
    ul { padding: 0; list-style: none; }
    li { display: flex; gap: var(--hy-2); align-items: start; padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    li > span { display: grid; min-width: 0; overflow-wrap: anywhere; }
    .bad, .bad small { color: var(--hy-bad); }
    .hint { margin-top: var(--hy-4); }
    .get { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-4); border-radius: var(--hy-r); background: var(--hy-brand); color: var(--hy-surface); font-weight: 600; text-decoration: none; }
  `,
})
export class ClientFileComponent {
  readonly market = input.required<string>();
  private readonly http = inject(HttpClient);
  private readonly gone = inject(DestroyRef);
  protected readonly words = WORDS;
  protected readonly day = dateText;
  protected readonly open = signal(false);
  protected readonly failed = signal(false);
  protected readonly data = signal<ClientFilePage | null>(null);
  protected readonly url = computed(() => `/api/markets/${this.market()}/client-file`);
  protected readonly full = computed(() => this.data()?.parts.filter(p => p.items.length) ?? []);
  protected readonly empty = computed(() => this.data()?.parts.filter(p => !p.items.length).map(p => p.code === 'RECORDS' ? WORDS.RECORDS : WORDS[p.code].toLowerCase()) ?? []);

  constructor() { effect(() => { this.market(); untracked(() => { this.open.set(false); this.data.set(null); }); }); }

  protected load(): void {
    this.failed.set(false);
    this.http.get<ClientFilePage>(this.url()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: d => this.data.set(d), error: () => this.failed.set(true) });
  }
}
