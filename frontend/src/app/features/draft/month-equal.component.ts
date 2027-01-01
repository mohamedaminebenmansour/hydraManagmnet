import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { IconName } from '@app/shared/ui/icons';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { EqualPage, EqualRow, EqualState, MonthEqualApi } from './month-equal.api';

const GROUPS: { state: EqualState; title: string; icon: IconName }[] = [
  { state: 'DIFFERENT', title: 'Ce qui fait la différence', icon: 'late' }, { state: 'UNKNOWN', title: 'Pas comparé', icon: 'info' },
  { state: 'WAITS', title: 'En attente, c\'est normal', icon: 'waiting' }, { state: 'EQUAL', title: 'Égal', icon: 'ok' },
];

/** T412 « Égal ou pas » (docs/modules/market/egal.md): the chantier, its papers and the money say the same thing, or the line that does not. It changes nothing. */
@Component({
  selector: 'app-month-equal',
  imports: [ButtonComponent, DateInputComponent, EmptyComponent, ErrorComponent, FieldComponent, IconComponent, LoadingComponent, PageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Égal ou pas ?" sub="Le chantier, les papiers et l'argent disent-ils la même chose ?">
      <hydra-button action icon="export" label="Exporter Excel" [busy]="exporting()" [disabled]="!page()?.rows?.length" (press)="excel()" />
      @if (failed()) { <hydra-error text="Impossible de comparer ce chantier." (retry)="load()" /> }
      @else if (page(); as p) {
        @if (!p.projectId) { <hydra-empty icon="site" text="Aucun chantier dont vous lisez les contrats." /> }
        @else {
          <div class="top">
            <hydra-field label="Chantier" for="eq-site"><select #s id="eq-site" class="hy-input" (change)="go({ chantier: s.value })">@for (x of p.sites; track x.id) { <option [value]="x.id" [selected]="x.id === p.projectId">{{ x.name }}</option> }</select></hydra-field>
            <hydra-field label="Travaux jusqu'au" for="eq-end" help="L'argent est compté jusqu'à aujourd'hui."><hydra-date-input inputId="eq-end" [value]="p.end" (valueChange)="day($event)" /></hydra-field>
          </div>
          <section class="verdict" [class]="p.verdict" role="status">
            <hydra-icon [name]="says().icon" />
            <div><h2>{{ says().title }}</h2><p>{{ says().text }}</p>@if (only(); as o) { <p>{{ o }}</p> }</div>
          </section>
          @if (p.toVerify) { <p class="wait"><hydra-icon name="late" /> <span>{{ p.toVerify === 1 ? '1 saisie de travaux attend d\\'être vérifiée' : p.toVerify + ' saisies de travaux attendent d\\'être vérifiées' }} : pas encore dans la comparaison. <a routerLink="/avancement" [queryParams]="{ chantier: p.projectId, vue: 'verifier' }">Vérifier</a></span></p> }
          @for (g of groups(); track g.state) {
            <section [class]="g.state">
              <h3><hydra-icon [name]="g.icon" /> {{ g.title }} ({{ g.rows.length }})</h3>
              <ul>
                @for (r of g.rows; track $index) {
                  <li>
                    <div class="who"><strong>{{ r.label }}</strong><span>{{ r.name }}{{ r.client ? ', client' : '' }}</span></div>
                    @if (r.unit) { <dl>
                      <div><dt>{{ r.part === 'WORK' ? 'Chantier' : r.part === 'MONEY' ? 'Demandé' : 'Gardé' }}</dt><dd>{{ figure(r.left, r) }}</dd></div>
                      <div><dt>{{ r.part === 'WORK' ? 'Papiers' : r.part === 'MONEY' ? (r.client ? 'Reçu' : 'Payé') : 'Rendu' }}</dt><dd>{{ figure(r.right, r) }}</dd></div>
                      @if (r.gap) { <div class="gap"><dt>Écart</dt><dd>{{ signed(r.gap, r) }}@if (r.part === 'WORK' && r.amount) { <small>{{ money(r.amount) }} HT</small> }</dd></div> }
                    </dl> }
                    @if (r.why) { <p>{{ r.why }}</p> }
                    @if (r.state !== 'EQUAL' && r.contract) { <hydra-button kind="quiet" icon="open" [label]="r.client ? 'Ouvrir le marché' : 'Ouvrir son contrat'" [link]="(r.client ? '/marches/' : '/sous-traitants/') + r.contract" /> }
                  </li>
                }
              </ul>
            </section>
          }
        }
      } @else { <hydra-loading /> }
    </hydra-page>
  `,
  styles: `
    .top { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 360px)); gap: var(--hy-3); align-items: start; } select { width: 100%; }
    .verdict { display: flex; align-items: center; gap: var(--hy-4); margin-top: var(--hy-4); padding: var(--hy-4); border-radius: var(--hy-r-l); background: var(--hy-ground); } .verdict hydra-icon { font-size: var(--hy-title-l); }
    .verdict h2 { margin: 0; font-size: var(--hy-title); } .verdict p { margin: var(--hy-1) 0 0; color: var(--hy-ink); }
    .verdict.EQUAL { background: var(--hy-ok-soft); color: var(--hy-ok); } .verdict.DIFFERENT { background: var(--hy-bad-soft); color: var(--hy-bad); } .verdict.PARTLY { background: var(--hy-wait-soft); color: var(--hy-wait); }
    .wait { display: flex; gap: var(--hy-2); margin: var(--hy-3) 0 0; color: var(--hy-wait); font-weight: 600; } .wait a { color: inherit; }
    h3 { display: flex; align-items: center; gap: var(--hy-2); margin: var(--hy-5) 0 var(--hy-2); font-size: var(--hy-text-l); } ul { margin: 0; padding: 0; list-style: none; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .DIFFERENT h3 { color: var(--hy-bad); } .EQUAL h3 { color: var(--hy-ok); } .UNKNOWN h3 { color: var(--hy-wait); }
    li { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1.4fr); gap: var(--hy-2) var(--hy-4); align-items: center; padding: var(--hy-3) var(--hy-4); border-bottom: 1px solid var(--hy-line); } li:last-child { border-bottom: 0; }
    .who strong, .who span { display: block; overflow-wrap: anywhere; } .who span, dt, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); } li > p { margin: 0; grid-column: 1; } li > hydra-button { justify-self: end; grid-column: 2; }
    dl { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--hy-3); margin: 0; text-align: right; } dd { margin: 0; font-weight: 600; font-variant-numeric: tabular-nums; } small { display: block; font-weight: 400; } .DIFFERENT .gap dd { color: var(--hy-bad); }
    @media (max-width: 700px) { li { grid-template-columns: minmax(0, 1fr); } li > p, li > hydra-button { grid-column: 1; justify-self: start; } dl { text-align: left; gap: var(--hy-2); } .top { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class MonthEqualComponent {
  private readonly api = inject(MonthEqualApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly gone = inject(DestroyRef);
  private readonly msgs = inject(MessageService);
  private request?: Subscription;
  private site = '';
  private end = '';
  protected readonly page = signal<EqualPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly groups = computed(() => GROUPS.map(g => ({ ...g, rows: (this.page()?.rows ?? []).filter(r => r.state === g.state) })).filter(g => g.rows.length));
  protected readonly exporting = signal(false);
  /** The answer is only about what this person may read. */
  protected readonly only = computed(() => { const p = this.page(); return !p || p.client === p.subs ? '' : p.client ? 'Pour le client seulement : vous ne lisez pas les sous-traitants.' : 'Pour les sous-traitants seulement : vous ne lisez pas le marché du client.'; });
  protected readonly says = computed<{ icon: IconName; title: string; text: string }>(() => {
    const rows = this.page()?.rows ?? [], worst = rows[0], n = rows.filter(r => r.state === 'DIFFERENT').length;
    switch (this.page()?.verdict) {
      case 'EQUAL': return { icon: 'ok', title: 'Égal', text: rows.length ? 'Chaque travail accepté est sur un papier, et chaque paiement est dans un compte.' : 'Rien n\'a commencé sur ces contrats : rien à comparer.' };
      case 'DIFFERENT': return { icon: 'late', title: 'Pas égal', text: `${n === 1 ? 'Une ligne fait' : n + ' lignes font'} la différence. D'abord : « ${worst.label} », ${worst.name}.` };
      case 'PARTLY': return { icon: 'info', title: 'Pas tout comparé', text: 'Rien de différent, mais le chantier ne dit rien de certaines lignes : elles sont écrites plus bas.' };
      default: return { icon: 'document', title: 'Rien à comparer', text: 'Aucun contrat sur ce chantier : ni marché du client, ni sous-traitant.' };
    }
  });

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { this.site = p.get('chantier') ?? ''; this.end = p.get('au') ?? ''; this.load(); });
  }

  protected figure(v: number | null, r: EqualRow): string { return v == null ? 'pas dit' : r.part === 'WORK' ? `${v.toLocaleString('fr-FR', { maximumFractionDigits: 4 })} ${r.unit}` : this.money(v); }
  protected signed(v: number, r: EqualRow): string { return (v > 0 ? '+ ' : '− ') + this.figure(Math.abs(v), r); }
  protected money(v: number): string { return `${v.toLocaleString('fr-FR', { minimumFractionDigits: 3, maximumFractionDigits: 3 })} TND`; }
  /** An unfinished date is not asked. */
  protected day(end: string): void { if (end && end !== this.page()?.end) this.go({ au: end }); }
  protected go(change: Record<string, string>): void { this.page.set(null); void this.router.navigate([], { relativeTo: this.route, queryParams: change, queryParamsHandling: 'merge', replaceUrl: true }); }
  protected excel(): void {
    const p = this.page();
    if (!p?.projectId) return;
    this.exporting.set(true);
    this.api.excel(p.projectId, p.end).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => { const url = URL.createObjectURL(blob); triggerBrowserDownload(url, `egal-${p.end}.xlsx`); setTimeout(() => URL.revokeObjectURL(url), 10_000); this.exporting.set(false); },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
  protected load(): void {
    this.failed.set(false);
    this.request?.unsubscribe();
    this.request = this.api.page(this.site, this.end).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }
}
