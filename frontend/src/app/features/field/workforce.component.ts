import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { qty, todayInTunis } from './site-day-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

export interface TradeHours { name: string; people: number | null; hours: number; amount: number | null }
export interface Trade extends TradeHours { lent: number; team: number; lentAmount: number | null }
export interface TradeWork {
  articleId: string | null; label: string; unit: string | null; trades: TradeHours[]; hours: number; days: number; quantity: number | null; perDay: number | null; before: number | null;
  hoursPerUnit: number | null; amount: number | null;
}
export interface Workforce {
  sites: { id: string; name: string }[]; projectId: string | null; month: string; seesCost: boolean; trades: Trade[]; works: TradeWork[];
  totals: { hours: number; lent: number; team: number; amount: number | null; lentAmount: number | null; unpriced: number; paid: number | null };
}

const MONTHS = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];
/** « 2026-11 » and −1 → « 2026-10 ». */
export function monthPlus(month: string, n: number): string {
  const [y, m] = month.split('-').map(Number), i = y * 12 + m - 1 + n;
  return `${Math.floor(i / 12)}-${String(i % 12 + 1).padStart(2, '0')}`;
}
export function monthName(month: string): string { const [y, m] = month.split('-').map(Number); return `${MONTHS[m - 1]} ${y}`; }

/** « poseur », 4 → « poseurs »; « chef d'équipe », 2 → « chefs d'équipe ». */
function plural(name: string, n: number): string { return n < 2 ? name : name.replace(/^\S*[^\ssxz](?=\s|$)/, w => w + 's'); }

/** « 4 poseurs · 64 h · 96 ml »: a trade and a number, never a person. */
export function tradeLine(w: TradeWork): string {
  return [...w.trades.map(t => `${qty(t.people ?? 0)} ${plural(t.name.charAt(0).toLowerCase() + t.name.slice(1), t.people ?? 0)}`), `${qty(w.hours)} h`, ...(w.quantity ? [`${qty(w.quantity)} ${(w.unit ?? '').toLowerCase()}`] : [])].join(' · ');
}

export function tradeText(t: Trade): string {
  return [t.people === null ? '' : `${qty(t.people)} par jour en moyenne`, t.lent ? `${qty(t.lent)} h prêtées` : '', t.team ? `${qty(t.team)} h d'un sous-traitant` : ''].filter(Boolean).join(' · ');
}

/** A fact about the work, with the month before beside it. HYDRA judges nobody. */
export function outputLine(w: TradeWork): string {
  if (w.perDay === null) return w.articleId ? 'Rendement inconnu : pas de quantité acceptée les jours des fiches.' : '';
  const unit = (w.unit ?? '').toLowerCase();
  return `${qty(w.perDay)} ${unit} par jour de travail` + (w.before === null ? '.' : `, ${qty(w.before)} ${unit} le mois d'avant.`);
}

/** T170 (HM1 to HM6) « Heures par métier »: one chantier, one month, added up from the sheets of the day. */
@Component({
  selector: 'app-workforce',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, FieldComponent, PageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Heures par métier" sub="Qui a travaillé ce mois, sur quoi. Calculé avec les fiches du jour.">
      <hydra-button action icon="export" label="Exporter Excel" [busy]="exporting()" [disabled]="!page()?.trades?.length" (press)="excel()" />
      <div class="pick">
        @if (page()?.sites?.length) {
          <hydra-field label="Chantier" for="wf-site"><select #s id="wf-site" class="hy-input" (change)="go({ chantier: s.value })">
            @for (x of page()!.sites; track x.id) { <option [value]="x.id" [selected]="x.id === page()!.projectId">{{ x.name }}</option> }</select></hydra-field>
        }
        <div class="month" role="group" aria-label="Mois">
          <hydra-button icon="back" label="Avant" (press)="go({ mois: plus(-1) })" /><strong aria-live="polite">{{ name(month()) }}</strong>
          <hydra-button icon="open" label="Après" [disabled]="month() >= now" (press)="go({ mois: plus(1) })" />
        </div>
      </div>
      @if (failed()) { <hydra-error text="Impossible de lire les heures." (retry)="load()" /> }
      @else if (page(); as p) {
        @if (!p.trades.length) { <p class="empty">Aucune heure en {{ name(p.month) }}. Les heures viennent des <a routerLink="/fiches">fiches du jour</a>.</p> }
        @else {
          <dl class="kpis">
            <div><dt>Nos heures, pour nous</dt><dd>{{ num(p.totals.hours) }} h</dd>@if (p.totals.amount !== null) { <small>{{ money(p.totals.amount) }} TND</small> }</div>
            <div><dt>Prêtées à un sous-traitant</dt><dd>{{ num(p.totals.lent) }} h</dd>@if (p.totals.lentAmount !== null) { <small>{{ money(p.totals.lentAmount) }} TND</small> }</div>
            <div><dt>Heures des sous-traitants</dt><dd>{{ num(p.totals.team) }} h</dd><small>payées par leur contrat</small></div>
          </dl>
          @if (p.seesCost) {
            <p class="say">Main-d'œuvre dans « Coûts » pour {{ name(p.month) }} : <a routerLink="/couts/depenses" [queryParams]="{ projectId: p.projectId, nature: 'MAIN_OEUVRE' }">{{ money(p.totals.paid ?? 0) }} TND</a>.
              @if (p.totals.unpriced) { <span class="wait">{{ num(p.totals.unpriced) }} h n'ont pas de coût : écrivez-le dans « Fiches du jour », « Métiers et engins ».</span> }
              @else { Heures × coût d'une heure : {{ money((p.totals.amount ?? 0) + (p.totals.lentAmount ?? 0)) }} TND. }
              <small>Le premier est ce qui est payé ou facturé, le second un calcul. Ils ne s'ajoutent jamais.</small></p>
          }
          <section aria-label="Par travail"><h2>Par travail</h2>
            <ul>@for (w of p.works; track w.articleId) {
              <li><span class="what"><strong>@if (w.articleId && canArticle()) { <a [routerLink]="['/projects', p.projectId, 'articles', w.articleId]">{{ w.label }}</a> } @else { {{ w.label }} }</strong>
                <span>{{ line(w) }}</span>@if (output(w)) { <small>{{ output(w) }}</small> }</span>
                <span class="end">{{ w.days }} {{ w.days > 1 ? 'jours' : 'jour' }}@if (w.hoursPerUnit !== null) { <small>{{ num(w.hoursPerUnit) }} h par {{ (w.unit ?? '').toLowerCase() }}</small> }
                  @if (w.amount !== null) { <b>{{ money(w.amount) }} TND</b> }</span></li>
            }</ul></section>
          <section aria-label="Par métier"><h2>Par métier</h2>
            <ul>@for (t of p.trades; track t.name) {
              <li><span class="what"><strong>{{ t.name }}</strong><small>{{ tradeText(t) }}</small></span>
                <span class="end"><b>{{ num(t.hours) }} h</b>@if (t.amount !== null) { <small>{{ money(t.amount) }} TND</small> }</span></li>
            }</ul></section>
        }
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
  `,
  styles: `
    .pick { display: flex; flex-wrap: wrap; gap: var(--hy-3) var(--hy-5); align-items: end; margin-bottom: var(--hy-4); }
    .pick hydra-field { flex: 0 1 320px; }
    .pick select { width: 100%; }
    .month { display: flex; gap: var(--hy-2); align-items: center; }
    .month strong { min-width: 9em; text-align: center; }
    .kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--hy-3); margin: 0; }
    .kpis div, section { padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    dt, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dd { margin: 0; font-size: var(--hy-text-l); font-weight: 700; }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    small { display: block; font-weight: 400; }
    section { margin-top: var(--hy-4); }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--hy-1) var(--hy-4); padding: var(--hy-3) 0; border-bottom: 1px solid var(--hy-line); }
    li:last-child { border-bottom: 0; padding-bottom: 0; }
    .what { display: grid; flex: 1 1 240px; min-width: 0; overflow-wrap: anywhere; }
    .end { text-align: end; }
    .end b { display: block; font-variant-numeric: tabular-nums; }
    .wait { color: var(--hy-wait); font-weight: 600; }
    @media (max-width: 560px) { .pick hydra-field { flex: 1 1 100%; } .month { width: 100%; justify-content: space-between; } .month strong { min-width: 0; } .end { margin-inline-start: auto; } }
  `,
})
export class WorkforceComponent {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  protected readonly now = todayInTunis().slice(0, 7);
  protected readonly month = signal(this.now);
  protected readonly site = signal('');
  protected readonly page = signal<Workforce | null>(null);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly canArticle = computed(() => this.auth.can(PERM.PROJECT_READ));
  protected readonly money = moneyText;
  protected readonly num = qty;
  protected readonly name = monthName;
  protected readonly line = tradeLine;
  protected readonly tradeText = tradeText;
  protected readonly output = outputLine;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const m = p.get('mois') ?? '';
      this.month.set(/^\d{4}-(0[1-9]|1[0-2])$/.test(m) ? m : this.now);
      this.site.set(p.get('chantier') ?? '');
      this.load();
    });
  }

  protected plus(n: number): string { return monthPlus(this.month(), n); }
  protected go(queryParams: Record<string, string>): void { void this.router.navigate([], { relativeTo: this.route, queryParams, queryParamsHandling: 'merge' }); }
  private params(): Record<string, string> { return { month: this.month(), ...(this.site() ? { projectId: this.site() } : {}) }; }

  protected load(): void {
    this.request?.unsubscribe();
    this.failed.set(false);
    this.request = this.http.get<Workforce>('/api/workforce', { params: this.params() }).pipe(takeUntilDestroyed(this.gone))
      .subscribe({ next: p => this.page.set(p), error: () => { this.page.set(null); this.failed.set(true); } });
  }

  protected excel(): void {
    this.exporting.set(true);
    this.http.get('/api/workforce/export', { params: this.params(), responseType: 'blob' }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => { const url = URL.createObjectURL(blob); triggerBrowserDownload(url, `heures-${this.month()}.xlsx`); setTimeout(() => URL.revokeObjectURL(url), 10_000); this.exporting.set(false); },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
