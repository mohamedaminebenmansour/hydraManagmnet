import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Observable, Subscription } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { DraftPaperComponent } from './draft-paper.component';
import { DraftPaper, MonthPapersApi, MonthPapersPage } from './month-papers.api';

/** T380 « Papiers du mois » (docs/modules/market/papiers-du-mois.md): what to pay each subcontractor and what to ask the client, from the work accepted on the chantier. It prepares drafts; a person validates and issues, elsewhere. */
@Component({
  selector: 'app-month-papers',
  imports: [ButtonComponent, DateInputComponent, DraftPaperComponent, EmptyComponent, ErrorComponent, FieldComponent, IconComponent, LoadingComponent, PageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Papiers du mois" sub="Les attachements et le décompte, préparés avec les travaux acceptés. Rien n'est validé ni émis ici.">
      @if (ready().length > 1) { <hydra-button action kind="main" icon="work" [label]="'Préparer les ' + ready().length + ' brouillons'" [busy]="busy() === ALL" (press)="prepare(ready(), ALL)" /> }
      @if (failed()) { <hydra-error text="Impossible de lire les papiers de ce chantier." (retry)="load()" /> }
      @else if (page(); as p) {
        @if (!p.projectId) { <hydra-empty icon="site" text="Aucun chantier où vous préparez des papiers." /> }
        @else {
          <div class="top">
            <hydra-field label="Chantier" for="mp-site"><select #s id="mp-site" class="hy-input" (change)="go({ chantier: s.value })">@for (x of p.sites; track x.id) { <option [value]="x.id" [selected]="x.id === p.projectId">{{ x.name }}</option> }</select></hydra-field>
            <hydra-field label="Jusqu'au" for="mp-end" help="Le dernier jour des travaux de ces papiers."><hydra-date-input inputId="mp-end" [value]="p.end" (valueChange)="day($event)" /></hydra-field>
          </div>
          @if (p.toVerify) { <p class="wait"><hydra-icon name="late" /> <span>{{ p.toVerify === 1 ? '1 saisie de travaux attend' : p.toVerify + ' saisies de travaux attendent' }} encore d'être vérifiée{{ p.toVerify > 1 ? 's' : '' }} : elle{{ p.toVerify > 1 ? 's' : '' }} n'{{ p.toVerify > 1 ? 'ont' : 'a' }} aucun effet sur ces papiers. <a routerLink="/avancement" [queryParams]="{ chantier: p.projectId, vue: 'verifier' }">Vérifier</a></span></p> }
          @for (x of papers(); track x.id) { <app-draft-paper [paper]="x" [busy]="busy() === x.id" [why]="refused(x.id)" (prepare)="prepare([x], x.id)" /> }
          @empty { <hydra-empty icon="document" text="Aucun contrat sur ce chantier : ni marché du client, ni sous-traitant." /> }
        }
      } @else { <hydra-loading /> }
    </hydra-page>
  `,
  styles: `
    .top { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 360px)); gap: var(--hy-3); align-items: start; } select { width: 100%; }
    app-draft-paper { display: block; margin-top: var(--hy-4); } .wait { display: flex; gap: var(--hy-2); margin: var(--hy-3) 0 0; color: var(--hy-wait); font-weight: 600; } .wait a { color: inherit; }
    @media (max-width: 560px) { .top { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class MonthPapersComponent {
  private readonly api = inject(MonthPapersApi);
  private readonly msgs = inject(MessageService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly gone = inject(DestroyRef);
  private request?: Subscription;
  private site = '';
  private end = '';
  protected readonly ALL = 'all';
  protected readonly page = signal<MonthPapersPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal('');
  protected readonly ready = computed(() => (this.page()?.papers ?? []).filter(p => p.state === 'READY'));

  /** What asks for something first; the order of the server else. */
  protected readonly papers = computed(() => { const all = this.page()?.papers ?? [], idle = (p: DraftPaper) => p.state === 'NOTHING' || p.state === 'LATER'; return [...all.filter(p => !idle(p)), ...all.filter(idle)]; });

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { this.site = p.get('chantier') ?? ''; this.end = p.get('au') ?? ''; this.load(); });
  }

  protected refused(id: string): string { return this.page()?.refused.find(r => r.id === id)?.why ?? ''; }
  /** An unfinished date is not asked. */
  protected day(end: string): void { if (end && end !== this.page()?.end) this.go({ au: end }); }
  protected go(change: Record<string, string>): void { this.page.set(null); void this.router.navigate([], { relativeTo: this.route, queryParams: change, queryParamsHandling: 'merge', replaceUrl: true }); }
  protected load(): void { this.failed.set(false); this.read(this.api.page(this.site, this.end), () => this.failed.set(true)); }
  protected prepare(papers: DraftPaper[], busy: string): void {
    const p = this.page();
    if (!p?.projectId || this.busy()) return;
    this.busy.set(busy);
    this.read(this.api.prepare(p.projectId, p.end, papers.map(x => x.id)), err => this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Aucun brouillon n\'est préparé. Réessayez.') }), now => {
      const made = papers.length - now.refused.length;
      if (made) this.msgs.add({ severity: 'success', summary: made === 1 ? 'Brouillon préparé' : `${made} brouillons préparés`, detail: 'À vérifier avec le papier signé, puis à valider ou à émettre.' });
    });
  }
  private read(from: Observable<MonthPapersPage>, bad: (err: unknown) => void, then?: (p: MonthPapersPage) => void): void {
    this.request?.unsubscribe();
    this.request = from.pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => { this.busy.set(''); this.page.set(p); then?.(p); }, error: err => { this.busy.set(''); bad(err); } });
  }
}
