import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { BordereauLine } from '@app/core/models/bordereau.model';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { readMoney } from '@app/shared/forms/money-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ArticleAddComponent } from './article-add.component';
import { ArticleCardComponent } from './article-card.component';
import { ArticleHandApi, ArticleMark, HandPage, HandResult, qtyText } from './article-hand.api';

/**
 * T91 (docs/modules/project/articles-a-la-main.md): the bordereau changed by hand. A sentence says what the draft changes and when an avenant is needed; one button
 * adds an article. The tab asks this component for the marks of its lines and opens the card of one of them.
 */
@Component({
  selector: 'app-bordereau-hand',
  imports: [ArticleAddComponent, ArticleCardComponent, ButtonComponent, FieldComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) {
      <p class="bar wait"><hydra-icon name="late" /><span>Impossible de lire ce qui a changé dans cette version.</span><hydra-button icon="retry" label="Réessayer" (press)="load()" /></p>
    } @else if (sentence() || canAdd()) {
      <div class="bar" [class.wait]="page()?.change?.over">
        @if (sentence()) { <hydra-icon [name]="page()?.change?.over ? 'late' : 'info'" /> }
        <span>{{ sentence() }}</span>
        @if (page()?.change?.initial != null && canWrite()) { <hydra-button kind="quiet" icon="taxes" [label]="limitLabel()" (press)="askLimit()" /> }
        @if (canAdd()) { <hydra-button icon="add" label="Ajouter un article" [disabled]="!!versionId() && !page()" (press)="add()" /> }
      </div>
    }
    <app-article-add [projectId]="projectId()" [page]="page()" (added)="done($event, $event.lineIds.length === 1 ? 'Article ajouté' : $event.lineIds.length + ' articles ajoutés')" />
    <app-article-card [projectId]="projectId()" [canWrite]="canAdd()" [active]="page()?.status === 'ACTIVE'" (changed)="done($event, 'Article changé')" />
    <hydra-panel kind="window" title="Alerte avenant" [(open)]="limitOpen">
      <hydra-field label="Prévenir à partir de (% du montant initial)" for="art-limit" help="En plus ou en moins. Vide : jamais. HYDRA prévient, il ne bloque pas." [error]="limitError()">
        <input id="art-limit" class="hy-input" inputmode="decimal" [value]="limitText()" (input)="limitText.set($any($event.target).value)" />
      </hydra-field>
      <hydra-button foot label="Annuler" (press)="limitOpen.set(false)" />
      <hydra-button foot kind="main" icon="approve" label="Enregistrer" (press)="saveLimit()" />
    </hydra-panel>
  `,
  styles: `
    .bar { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); margin: 0 0 var(--hy-3); padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-ground); }
    .bar.wait { background: var(--hy-wait-soft); color: var(--hy-wait); font-weight: 600; }
    .bar span { flex: 1 1 240px; font-variant-numeric: tabular-nums; }
  `,
})
export class BordereauHandComponent {
  readonly projectId = input.required<string>();
  /** null: no bordereau yet. */
  readonly versionId = input<string | null>(null);
  /** Read again when it changes: the lines shown by the tab. */
  readonly stamp = input<unknown>();
  readonly canWrite = input(false);
  /** The version to show after a change. */
  readonly moved = output<string>();

  private readonly api = inject(ArticleHandApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private readonly form = viewChild.required(ArticleAddComponent);
  private readonly card = viewChild.required(ArticleCardComponent);

  protected readonly page = signal<HandPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly limitOpen = signal(false);
  protected readonly limitText = signal('');
  protected readonly limitError = signal('');
  readonly marks = computed(() => new Map<string, ArticleMark>((this.page()?.marks ?? []).map(m => [m.lineId, m])));
  readonly canAdd = computed(() => this.canWrite() && (!this.versionId() || this.page()?.status !== 'ARCHIVED'));
  protected readonly limitLabel = computed(() => { const l = this.page()?.change.limit; return l == null ? 'Sans alerte avenant' : `Alerte avenant à ${qtyText(l)} %`; });
  protected readonly sentence = computed(() => {
    const c = this.page()?.change;
    if (!c) return '';
    const out: string[] = [];
    const what = [count(c.added, 'ajouté'), count(c.removed, 'retiré'), count(c.changed, 'changé')].filter(Boolean).join(', ');
    if (c.amount == null) return what ? `Ce brouillon : ${what}.` : '';                      // the prices of the client are not for this person
    if (c.before != null) {
      out.push(what ? `Ce brouillon : ${what}. ` + (c.before === c.amount ? `Le marché reste à ${moneyText(c.amount)} TND HT.` : `Marché ${moneyText(c.before)} → ${moneyText(c.amount)} TND HT.`) : 'Ce brouillon est encore pareil au bordereau actif.');
    }
    if (c.percent && (c.over || c.before != null)) out.push(`${c.percent > 0 ? '+' : '−'}${qtyText(Math.abs(c.percent))} % par rapport au montant initial${c.over ? ' : un avenant est à signer avec le client.' : '.'}`);
    if (c.provisional) out.push(`${c.provisional === 1 ? '1 prix provisoire' : `${c.provisional} prix provisoires`} hors du marché : ${moneyText(c.provisionalAmount ?? 0)} TND HT.`);
    return out.join(' ');
  });

  constructor() {
    effect(() => { this.projectId(); this.versionId(); this.stamp(); this.load(); });
  }

  /** section: the title of the series clicked in the tab. */
  add(section?: string): void { this.form().start(section); }

  openLine(line: BordereauLine): void {
    const mark = this.marks().get(line.id);
    if (mark) this.card().show(line, mark);
  }

  protected load(): void {
    const version = this.versionId();
    this.failed.set(false);
    if (!version) { this.page.set(null); return; }
    this.api.page(this.projectId(), version).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { if (version === this.versionId()) this.page.set(p); },
      error: () => { this.page.set(null); this.failed.set(true); },
    });
  }

  protected done(r: HandResult | null, what: string): void {
    if (!r) { this.load(); this.msgs.add({ severity: 'success', summary: what }); return; }
    this.msgs.add({ severity: 'success', summary: what, detail: r.prepared ? `HYDRA a préparé le brouillon « ${r.label} ». Vérifiez-le, puis activez-le.` : `Dans le brouillon « ${r.label} ».`, life: 8000 });
    this.moved.emit(r.versionId);
  }

  protected askLimit(): void {
    const l = this.page()?.change.limit;
    this.limitText.set(l == null ? '' : String(l).replace('.', ','));
    this.limitError.set('');
    this.limitOpen.set(true);
  }

  protected saveLimit(): void {
    const n = readMoney(this.limitText().replace('%', ''));
    if (n === undefined) { this.limitError.set('Un nombre, par exemple 20.'); return; }
    this.api.limit(this.projectId(), n).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.limitOpen.set(false); this.load(); },
      error: e => this.limitError.set(serverMessage(e, 'Le seuil n\'est pas enregistré. Réessayez.')),
    });
  }
}

function count(n: number, word: string): string { return n ? `${n} ${n === 1 ? 'article ' + word : 'articles ' + word + 's'}` : ''; }
