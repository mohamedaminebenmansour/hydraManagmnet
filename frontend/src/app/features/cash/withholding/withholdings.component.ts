import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { TabsComponent } from '@app/shared/ui/tabs.component';
import { GivenCertificatesComponent } from './given-certificates.component';
import { ReceivedCertificatesComponent } from './received-certificates.component';
import { StateDebtComponent } from './state-debt.component';
import { ClientBoard, Register, WithholdingApi } from './withholding.api';
import { dayText, monthText } from './withholding-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const PAGE = '/tresorerie/retenues';

/** « Retenues à la source » (docs/modules/cash/retenue-a-la-source.md): what we owe the State, and the papers to give and to receive. */
@Component({
  selector: 'app-withholdings',
  imports: [LoadingComponent, ErrorComponent, GivenCertificatesComponent, PageComponent, ReceivedCertificatesComponent, StateDebtComponent, TabsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Retenues à la source" sub="L'impôt gardé sur les paiements : à verser à l'État, avec une attestation pour chaque fournisseur.">
      <div class="stack">
        @if (sentence().length) { <section class="sentence" aria-label="En une phrase">@for (s of sentence(); track s) { <p>{{ s }}</p> }</section> }
        <hydra-tabs label="Retenues à la source" [tabs]="tabs()" [current]="tab()" />
        @if (failed()) { <hydra-error text="Impossible de lire les retenues." (retry)="load()" /> }
        @else if (tab() === 'recevoir') {
          @if (clients(); as c) { <app-received-certificates [board]="c" [query]="query()" [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" (changed)="load()" /> }
        } @else if (register(); as r) {
          @if (tab() === 'donner') { <app-given-certificates [lines]="r.lines" [wrong]="r.wrong" [query]="query()" [canWrite]="canWrite" [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" (changed)="load()" /> }
          @else { <app-state-debt [months]="r.months" [canWrite]="canWrite" (changed)="load()" /> }
        } @else { <hydra-loading shape="page" /> }
      </div>
    </hydra-page>
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    .sentence { display: grid; gap: var(--hy-1); padding: var(--hy-4); border-inline-start: 4px solid var(--hy-brand); border-radius: var(--hy-r-l); background: var(--hy-brand-soft); }
    .sentence p { margin: 0; }
    .sentence p:first-child { font-size: var(--hy-text-l); font-weight: 700; }
  `,
})
export class WithholdingsComponent {
  private readonly api = inject(WithholdingApi);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);

  protected readonly canWrite = this.auth.can(PERM.CASH_SUBMIT);
  private readonly seesClients = this.auth.can(PERM.MARKET_READ);
  protected readonly register = signal<Register | null>(null);
  protected readonly clients = signal<ClientBoard | null>(null);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly tab = signal('verser');
  protected readonly query = signal<ListQuery>(emptyQuery());

  protected readonly tabs = computed(() => {
    const give = (this.register()?.toCertify ?? 0) + (this.register()?.wrong.length ?? 0), claim = (this.clients()?.rows ?? []).filter(r => r.state === 'TO_CLAIM' || r.state === 'GAP').length;
    const count = (label: string, n: number) => (n ? `${label} (${n})` : label);
    return [
      { key: 'verser', label: "À verser à l'État", link: PAGE },
      { key: 'donner', label: count('Attestations à donner', give), link: PAGE, params: { vue: 'donner' } },
      ...(this.seesClients ? [{ key: 'recevoir', label: count('Attestations à recevoir', claim), link: PAGE, params: { vue: 'recevoir' } }] : []),
    ];
  });

  /** What to do, the most urgent first. */
  protected readonly sentence = computed(() => {
    const r = this.register(), missing = this.clients()?.missing ?? 0;
    if (!r) return [];
    const next = [...r.months].reverse().find(m => m.left > 0);
    return [
      next ? `${moneyText(next.left)} TND à verser pour ${monthText(next.month)}, ${next.state === 'LATE' ? 'en retard depuis le' : 'avant le'} ${dayText(next.dueOn)}.` : "Rien à verser à l'État.",
      ...(r.wrong.length ? [`${r.wrong.length} attestation${r.wrong.length > 1 ? 's' : ''} à refaire : un paiement a été annulé après.`] : []),
      ...(r.toCertify ? [`${r.toCertify} paiement${r.toCertify > 1 ? 's attendent' : ' attend'} une attestation.`] : []),
      ...(missing > 0 ? [`${moneyText(missing)} TND gardés par vos clients sans attestation : réclamez-la, sinon cet impôt est perdu.`] : []),
    ];
  });

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const view = p.get('vue');
      this.tab.set(view === 'donner' || view === 'recevoir' && this.seesClients ? view : 'verser');
      this.query.set(fromParams(p, this.tab() === 'donner' ? ['state', 'month'] : ['state']));
    });
    this.load();
  }

  protected load(): void {
    this.failed.set(false);
    this.api.register().subscribe({ next: r => this.register.set(r), error: () => this.failed.set(true) });
    if (this.seesClients) this.api.clients().subscribe({ next: c => this.clients.set(c), error: () => { if (this.tab() === 'recevoir') this.failed.set(true); } });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: { vue: this.tab(), ...toParams(q) } }); }

  protected exportExcel(): void {
    const ours = this.tab() === 'donner', params = toApiParams(this.query(), false);
    this.exporting.set(true);
    (ours ? this.api.export(params) : this.api.exportClients(params)).subscribe({
      next: r => {
        const url = URL.createObjectURL(r.body!);
        triggerBrowserDownload(url, ours ? 'retenues-a-la-source.xlsx' : 'attestations-a-recevoir.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
