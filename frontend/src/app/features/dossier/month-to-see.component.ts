import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { monthName, monthPlus } from '@app/features/field/workforce.component';
import { todayInTunis } from '@app/features/field/site-day-words';
import { dossierLink } from '@app/shared/chain/dossier-link.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { DossierApi, MonthToSee, SeeGroup, SeeLine, hourText, saveBlob } from './dossier.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const GROUPS: { key: SeeGroup; title: string; help: string; none: string }[] = [
  { key: 'ALONE', title: 'Une seule personne a tout fait', help: 'La même personne a saisi et validé. Ce n\'est pas une faute : regardez les plus gros montants.', none: 'Chaque acte a été vu par deux personnes.' },
  { key: 'NO_PAPER', title: 'Payé sans papier', help: 'Aucune facture, aucun ticket, aucun document.', none: 'Chaque paiement a son papier.' },
  { key: 'LIMIT', title: 'Limites et règles changées', help: 'Qui peut payer combien, et ce que HYDRA demande.', none: 'Aucune règle changée.' },
  { key: 'CORRECTED', title: 'Corrigé ou annulé', help: 'L\'ancienne écriture reste visible dans son dossier.', none: 'Aucune correction.' },
];
const FEW = 10;

/** T159 (DO8) « À regarder ce mois »: four questions on the month, for who does not follow the accounts. Each line opens its dossier. */
@Component({
  selector: 'app-month-to-see',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, PageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="À regarder ce mois" sub="Quatre questions sur l'argent du mois. HYDRA montre, vous décidez.">
      <hydra-button action icon="export" label="Exporter Excel" [busy]="exporting()" [disabled]="!page()?.lines?.length" (press)="excel()" />
      <div class="month" role="group" aria-label="Mois">
        <hydra-button icon="back" label="Avant" (press)="go(-1)" /><strong aria-live="polite">{{ name(month()) }}</strong><hydra-button icon="open" label="Après" [disabled]="month() >= now" (press)="go(1)" />
      </div>
      @if (failed()) { <hydra-error text="Impossible de lire ce mois." (retry)="load()" /> }
      @else if (page(); as p) {
        <p class="say">{{ p.payments }} {{ p.payments > 1 ? 'paiements' : 'paiement' }} ce mois : {{ money(p.paid) }} TND.</p>
        @for (g of groups(); track g.key) {
          <section [attr.aria-label]="g.title">
            <h2>{{ g.title }} <b>{{ g.lines.length }}</b></h2>
            @if (g.lines.length) {
              <p class="help">{{ g.help }}@if (g.sum) { Total : {{ money(g.sum) }} TND. }</p>
              <ul>@for (l of g.shown; track $index) {
                <li><span class="what"><strong>@if (l.kind && l.id) { <a [routerLink]="link(l)">{{ l.title }}</a> } @else { {{ l.title }} }</strong><span>{{ l.detail }}</span>
                  <small>{{ hour(l.at) }}{{ l.who ? ' · ' + l.who : '' }}{{ l.project ? ' · ' + l.project : '' }}</small></span>
                  @if (l.amount !== null) { <b class="sum">{{ money(l.amount) }} TND</b> }</li>
              }</ul>
              @if (g.shown.length < g.lines.length) { <hydra-button icon="open" [label]="'Voir les ' + g.lines.length + ' lignes'" (press)="open(g.key)" /> }
            } @else { <p class="help">{{ g.none }}</p> }
          </section>
        }
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
  `,
  styles: `
    .month { display: flex; gap: var(--hy-2); align-items: center; }
    .month strong { min-width: 9em; text-align: center; }
    .say { margin: var(--hy-4) 0 0; font-weight: 600; }
    section { margin-top: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    h2 b { color: var(--hy-ink-2); font-weight: 600; }
    .help, small { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--hy-1) var(--hy-4); padding: var(--hy-3) 0; border-bottom: 1px solid var(--hy-line); }
    li:last-child { border-bottom: 0; }
    .what { display: grid; flex: 1 1 260px; min-width: 0; overflow-wrap: anywhere; }
    .sum { margin-inline-start: auto; font-variant-numeric: tabular-nums; white-space: nowrap; }
    a { color: var(--hy-brand); }
    @media (max-width: 560px) { .month { justify-content: space-between; } .month strong { min-width: 0; } }
  `,
})
export class MonthToSeeComponent {
  private readonly api = inject(DossierApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  protected readonly now = todayInTunis().slice(0, 7);
  protected readonly month = signal(this.now);
  protected readonly page = signal<MonthToSee | null>(null);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  private readonly whole = signal<SeeGroup[]>([]);
  protected readonly money = moneyText;
  protected readonly hour = hourText;
  protected readonly name = monthName;
  protected readonly groups = computed(() => GROUPS.map(g => {
    const lines = (this.page()?.lines ?? []).filter(l => l.group === g.key);
    return { ...g, lines, shown: this.whole().includes(g.key) ? lines : lines.slice(0, FEW), sum: g.key === 'CORRECTED' ? 0 : lines.reduce((n, l) => n + (l.kind === 'PAYMENT' ? l.amount ?? 0 : 0), 0) };
  }));

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { const m = p.get('mois') ?? ''; this.month.set(/^\d{4}-(0[1-9]|1[0-2])$/.test(m) ? m : this.now); this.load(); });
  }

  protected link(l: SeeLine): string { return dossierLink(l.kind!, l.id!); }
  protected open(k: SeeGroup): void { this.whole.update(w => [...w, k]); }
  protected go(n: number): void { void this.router.navigate([], { relativeTo: this.route, queryParams: { mois: monthPlus(this.month(), n) }, replaceUrl: true }); }

  protected load(): void {
    this.request?.unsubscribe();
    this.failed.set(false);
    this.page.set(null);
    this.whole.set([]);
    this.request = this.api.month(this.month()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }

  protected excel(): void {
    this.exporting.set(true);
    this.api.export(this.month()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: f => { this.exporting.set(false); saveBlob(f, `a-regarder-${this.month()}.xlsx`); },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: "L'export n'a pas marché. Réessayez." }); },
    });
  }
}
