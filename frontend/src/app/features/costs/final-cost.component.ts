import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ProjectService } from '@app/core/services/project.service';
import { nearDay } from '@app/shared/day-words';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { PickComponent } from '@app/shared/forms/pick.component';
import { GridColumn, GridComponent, StatusLook, moneyCell } from '@app/shared/list/grid.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { CostPaper, FinalCostApi, FinalCostPage, PAPER_LOOK, notCounted, paperLink } from './final-cost.api';

const MONTHS = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];
/** 2026-12-01 → décembre 2026. */
const monthName = (iso: string) => `${MONTHS[+iso.slice(5, 7) - 1]} ${iso.slice(0, 4)}`;

/** T413 « Coût à la fin »: four parts that add up, each one opens its papers; one of them is said by a person once a month. */
@Component({
  selector: 'app-final-cost',
  imports: [ButtonComponent, ErrorComponent, FieldComponent, GridComponent, LoadingComponent, MoneyInputComponent, PageComponent, PickComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Coût à la fin" sub="Quand le chantier sera fini, que restera-t-il pour nous ?">
      <div action><hydra-button label="Exporter Excel" icon="export" [busy]="exporting()" [disabled]="!page()" why="Les montants ne sont pas encore affichés." (press)="exportExcel()" /></div>
      <section class="stack">
        <hydra-field label="Chantier" for="fc-site"><hydra-pick inputId="fc-site" [options]="sites()" [chosen]="site()" [clearable]="false" placeholder="Choisir un chantier" (picked)="$event && choose($event.id)" /></hydra-field>
        @if (failed()) { <hydra-error [text]="failed()!" (retry)="load()" /> }
        @else if (page(); as p) {
          <p class="sum" [class.bad]="(p.margin ?? 0) < 0">
            @if (p.left === null) { <strong>Au moins {{ money(p.total) }} TND de coûts.</strong> <small>Personne n'a dit ce qui reste à acheter : la prévision attend ce montant.</small> }
            @else if (p.margin === null) { <strong>Prévision : {{ money(p.total) }} TND de coûts.</strong> <small>Ce chantier n'a pas de montant de marché client : rien à comparer.</small> }
            @else {
              <strong>Prévision : {{ p.margin < 0 ? 'une perte de ' + money(-p.margin) : money(p.margin) + ' TND pour nous' }}{{ p.margin < 0 ? ' TND' : '' }}{{ p.percent === null ? '' : ' (' + p.percent + '\\u00a0%)' }}.</strong>
              <small>{{ money(p.works) }} TND de travaux − {{ money(p.total) }} TND de coûts.</small>
            }
          </p>

          <ol class="parts">
            <li><a routerLink="/couts/depenses" [queryParams]="{ projectId: p.projectId }"><b>Dépensé</b> <small>Factures validées, dépenses directes et travail accepté{{ p.opened ? ', depuis le ' + day(p.opened) : '' }}</small></a> <span class="n">{{ money(p.spent) }}</span></li>
            <li><a href="#fc-papers" (click)="toPapers($event)"><b>Commandé, pas facturé</b> <small>{{ p.orders.length ? 'Commandes et contrats signés' : 'Aucune commande en attente de facture' }}</small></a> <span class="n">{{ money(p.ordered) }}</span></li>
            <li>
              <div><b>Reste à acheter</b>
                @if (p.said; as s) {
                  <small [class.look]="p.toSayAgain">{{ p.toSayAgain ? 'Dit pour ' + month(s.month) + ' : à redire.' : 'Dit par ' + s.by + ', ' + day(s.on) + '.' }} {{ s.note ?? '' }}</small>
                  @if (p.since > 0) { <small class="look">Depuis, {{ money(p.since) }} TND de plus dépensés ou commandés : ce montant est peut-être à baisser.</small> }
                } @else { <small>Tout ce qui n'est pas encore commandé, avec les salaires et le gasoil</small> }
              </div>
              <span class="n" [class.look]="p.left === null">{{ p.left === null ? 'pas dit' : money(p.left) }}</span>
            </li>
            <li><a href="#fc-papers" (click)="toPapers($event)"><b>Travaux en plus sans réponse</b> <small>{{ p.extras.length ? 'À notre charge tant que le client n\\'a pas dit oui. Une part est peut-être déjà dans « Dépensé »' : 'Aucun travail en attente du client' }}</small></a>
              <span class="n">{{ money(p.extra) }}</span></li>
            <li class="total"><b>{{ p.left === null ? 'Au moins' : 'Coût à la fin' }}</b> <span class="n">{{ money(p.total) }}</span></li>
          </ol>
          @if (missing()) { <p class="note look">{{ missing() }}</p> }
          @if (p.rule; as r) {
            <p class="note"><b>Pour comparer, la règle de trois :</b> {{ money(r.cost) }} TND de coûts, {{ money(r.amount) }} TND pour nous, si le reste coûte comme le début. Calculée sur {{ r.done }} % des travaux.</p>
          }

          @if (p.canSay) {
            <form class="say" aria-labelledby="fc-say" (submit)="$event.preventDefault(); say()">
              <h2 id="fc-say">Que reste-t-il à acheter ?</h2>
              <p class="note">Une fois par mois. Matériel, gasoil, salaires, locations : tout ce qui n'est ni dépensé ni commandé. Hors TVA.</p>
              <div class="fields">
                <hydra-field label="Montant" for="fc-amount" [error]="wrong()"><hydra-money-input inputId="fc-amount" [(value)]="amount" (unreadable)="unreadable.set($event)" /></hydra-field>
                <hydra-field label="Pour quoi" for="fc-note" [optional]="true"><input id="fc-note" class="hy-input" maxlength="300" placeholder="Sable, gasoil, salaires…" [value]="note()" (input)="note.set($any($event.target).value)" /></hydra-field>
                @if (p.whyFrom !== null) {
                  <hydra-field label="Pourquoi le coût à la fin a changé" for="fc-why" [help]="'Le mois dernier : ' + money(p.whyFrom) + ' TND'" [error]="whyError()">
                    <input id="fc-why" class="hy-input" maxlength="300" placeholder="Le prix du tube a monté" [value]="why()" (input)="why.set($any($event.target).value)" /></hydra-field>
                }
              </div>
              <hydra-button kind="main" type="submit" icon="ok" label="Enregistrer" [busy]="saving()" [disabled]="amount() === null" why="Écrivez le montant, 0 s'il ne reste rien." />
            </form>
          }

          <section id="fc-papers" class="stack" tabindex="-1" aria-labelledby="fc-p">
            <h2 id="fc-p">Les papiers</h2>
            <hydra-grid [columns]="paperColumns" [rows]="papers()" [total]="papers().length" [size]="500" [statusVisual]="look" emptyText="Aucune commande, aucun contrat et aucun travail en plus en attente." (rowClick)="open($event)" />
          </section>
          @if (p.months.length) {
            <section class="stack" aria-labelledby="fc-m">
              <h2 id="fc-m">Mois par mois</h2>
              <hydra-grid [columns]="monthColumns" [rows]="months()" [total]="months().length" [size]="500" emptyText="" />
            </section>
          }
        } @else if (loading()) { <hydra-loading /> }
      </section>
    </hydra-page>
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    p, ol, h2 { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    small { display: block; font-size: var(--hy-text-s); font-weight: 400; color: var(--hy-ink-2); }
    .sum { padding: var(--hy-4); border-inline-start: 4px solid var(--hy-brand); border-radius: var(--hy-r-l); background: var(--hy-brand-soft); font-size: var(--hy-text-l); }
    .sum.bad { border-color: var(--hy-bad); background: var(--hy-bad-soft); }
    .parts { padding: 0; list-style: none; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    li { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-4); padding: var(--hy-3) var(--hy-4); border-bottom: 1px solid var(--hy-line); }
    li:last-child { border-bottom: 0; }
    li a { display: block; padding-block: var(--hy-2); color: var(--hy-ink); text-decoration: none; }
    li a b { color: var(--hy-brand); }
    li a:hover b { text-decoration: underline; }
    .n { white-space: nowrap; font-weight: 700; font-variant-numeric: tabular-nums; }
    .total { background: var(--hy-ground); font-size: var(--hy-text-l); }
    .look, small.look, .n.look { color: var(--hy-wait); }
    .note { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .note.look { color: var(--hy-wait); }
    .say { display: grid; gap: var(--hy-3); justify-items: start; padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .fields { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--hy-3); width: 100%; }
    @media (max-width: 860px) { .fields { grid-template-columns: minmax(0, 1fr); } li { padding-inline: var(--hy-3); gap: var(--hy-3); } }
  `,
})
export class FinalCostComponent {
  private readonly api = inject(FinalCostApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;

  protected readonly paperColumns: GridColumn[] = [{ key: 'reference', label: 'Papier', sub: 'who', card: 'title' }, { key: 'kind', label: 'Quoi', kind: 'status' }, { key: 'day', label: 'Jour', kind: 'date' },
    { key: 'worth', label: 'En tout HT', kind: 'money' }, { key: 'said', label: 'Reste à venir HT', kind: 'num', card: 'amount' }];
  protected readonly monthColumns: GridColumn[] = [{ key: 'name', label: 'Mois', sub: 'by', card: 'title' }, { key: 'spent', label: 'Dépensé', kind: 'money' }, { key: 'ordered', label: 'Commandé', kind: 'money' },
    { key: 'left', label: 'Reste à acheter', kind: 'money' }, { key: 'extra', label: 'En plus', kind: 'money' }, { key: 'total', label: 'Coût à la fin', kind: 'money', card: 'amount' }, { key: 'margin', label: 'Pour nous', kind: 'money' }, { key: 'why', label: 'Pourquoi' }];
  protected readonly projects = signal<{ id: string; name: string }[]>([]);
  protected readonly project = signal<string | null>(null);
  protected readonly sites = computed(() => this.projects().map(p => ({ id: p.id, label: p.name })));
  protected readonly site = computed(() => this.projects().find(p => p.id === this.project())?.name ?? '');
  protected readonly page = signal<FinalCostPage | null>(null);
  protected readonly loading = signal(false);
  protected readonly failed = signal<string | null>(null);
  protected readonly exporting = signal(false);
  protected readonly saving = signal(false);
  protected readonly amount = signal<number | null>(null);
  protected readonly unreadable = signal(false);
  protected readonly note = signal('');
  protected readonly why = signal('');
  protected readonly whyError = signal('');
  protected readonly wrong = computed(() => this.unreadable() ? 'Ce n\'est pas un montant.' : '');
  protected readonly money = moneyCell;
  protected readonly day = nearDay;
  protected readonly month = monthName;
  protected readonly look = (s: string): StatusLook => PAPER_LOOK[s as CostPaper['kind']];
  protected readonly missing = computed(() => { const p = this.page(); return p ? notCounted([...p.orders, ...p.extras]) : ''; });
  protected readonly papers = computed(() => { const p = this.page(); return (p ? [...p.orders, ...p.extras] : []).map(x => ({ ...x, said: x.amount !== null ? moneyCell(x.amount) : x.why === 'NOT_SIGNED' ? 'pas signé' : 'sans prix' }) as unknown as Record<string, unknown>); });
  protected readonly months = computed(() => (this.page()?.months ?? []).map(m => ({ ...m, id: m.month, name: monthName(m.month), why: m.why ?? m.note ?? '' }) as unknown as Record<string, unknown>));

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { this.project.set(p.get('projectId')); this.load(); });
    inject(ProjectService).options().pipe(takeUntilDestroyed()).subscribe(list => {
      this.projects.set(list);
      if (!this.project() && list.length) this.choose(list[0].id, true);
    });
  }

  protected load(): void {
    this.request?.unsubscribe();
    const project = this.project();
    if (!project) return;
    this.page.set(null);
    this.loading.set(true);
    this.failed.set(null);
    this.request = this.api.page(project).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.loading.set(false); this.show(p); },
      error: (e: HttpErrorResponse) => { this.loading.set(false); this.failed.set(e.status === 404 ? 'Chantier introuvable, ou vous ne voyez pas ses coûts.' : 'Impossible de lire les coûts du chantier.'); },
    });
  }

  /** The figure said last is there to be changed, never to be typed again. */
  private show(p: FinalCostPage): void {
    this.page.set(p);
    this.amount.set(p.left);
    this.note.set(p.said?.note ?? '');
    this.why.set(p.toSayAgain ? '' : p.said?.why ?? '');
    this.whyError.set('');
  }

  protected say(): void {
    const amount = this.amount(), project = this.project();
    if (amount === null || this.unreadable() || this.saving() || !project) return;
    this.saving.set(true);
    this.api.say(project, { amount, note: this.note().trim() || null, why: this.why().trim() || null }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.saving.set(false); this.show(p); this.msgs.add({ severity: 'success', summary: 'Enregistré', detail: 'Le coût à la fin est à jour.' }); },
      error: (e: HttpErrorResponse) => {
        this.saving.set(false);
        const said = (e.error as { message?: string } | null)?.message ?? 'Réessayez dans un instant.';
        if ((e.error as { code?: string } | null)?.code === 'WHY_NEEDED') this.whyError.set(said);
        else this.msgs.add({ severity: 'error', summary: 'Pas enregistré', detail: said });
      },
    });
  }

  protected choose(projectId: string, replaceUrl = false): void { void this.router.navigate([], { relativeTo: this.route, queryParams: { projectId }, replaceUrl }); }

  protected toPapers(e: Event): void {
    e.preventDefault();
    const to = document.getElementById('fc-papers');
    to?.scrollIntoView({ block: 'start' });
    to?.focus({ preventScroll: true });
  }

  protected open(row: Record<string, unknown>): void {
    const to = paperLink(row as unknown as CostPaper);
    void this.router.navigate(to.link, { queryParams: to.params });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(this.project()!).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'cout-a-la-fin.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}
