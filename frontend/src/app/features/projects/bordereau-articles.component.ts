import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { ArticleAnswer, ArticleMatch, BordereauService, GoneArticle, NewArticleLine } from '@app/core/services/bordereau.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

interface Card { line: NewArticleLine; olds: GoneArticle[] }

/**
 * T87 (docs/modules/project/identite-article.md): « Articles à confirmer ». A new version of the bordereau may write an article differently: HYDRA
 * proposes the old one, a person says « le même » or « un autre ». Nothing is shown when there is nothing to say.
 */
@Component({
  selector: 'app-bordereau-articles',
  imports: [ButtonComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (match(); as m) {
      @if (m.toConfirm || lost().length || answered().length) {
        <p class="bar" [class.wait]="m.toConfirm || lost().length">
          <hydra-icon [name]="m.toConfirm || lost().length ? 'late' : 'info'" />
          <span>{{ sentence() }}</span>
          <hydra-button [kind]="m.toConfirm ? 'main' : 'quiet'" icon="open" [label]="m.toConfirm && canWrite() ? 'Répondre' : 'Voir'" (press)="open.set(true)" />
        </p>
      }
      <hydra-panel title="Articles à confirmer" [(open)]="open">
        <div class="stack">
          <p class="hint">Un article garde son histoire (décomptes, chantier, dépenses, sous-traitants) même s'il change de nom ou de numéro.
            HYDRA propose ; c'est vous qui dites si c'est le même.</p>
          @if (canWrite() && sure().length > 1) {
            <hydra-button icon="approve" [label]="'Le même article pour les ' + sure().length + ' dont les mots sont identiques'" [busy]="busy()" (press)="allSure()" />
          }
          @for (c of cards(); track c.line.lineId) {
            <article class="card">
              <header>
                <span class="tag">Nouvelle version</span>
                <strong>{{ name(c.line) }}</strong>
                <small>{{ detail(c.line) }}</small>
              </header>
              <p class="rule"><hydra-icon name="info" /> {{ c.line.rule }}</p>
              @for (o of c.olds; track o.articleId) {
                <div class="old">
                  <span class="tag">Avant</span>
                  <strong>{{ name(o) }}</strong>
                  <small>{{ detail(o) }}</small>
                  @if (uses(o); as u) { <small class="uses">{{ u }}</small> }
                  @if (canWrite()) { <hydra-button kind="main" icon="approve" label="Le même article" [busy]="busy()" (press)="answer([{ lineId: c.line.lineId, articleId: o.articleId }])" /> }
                </div>
              }
              @if (canWrite()) { <hydra-button icon="add" label="Un autre article" [busy]="busy()" (press)="answer([{ lineId: c.line.lineId, articleId: null }])" /> }
            </article>
          } @empty { <p class="done"><hydra-icon name="ok" /> Rien à confirmer.</p> }

          @if (gone().length) {
            <h3>Partis du bordereau</h3>
            @for (g of gone(); track g.articleId) {
              <div class="old">
                <strong>{{ name(g) }}</strong>
                <small>{{ detail(g) }}</small>
                @if (uses(g); as u) { <small class="uses">{{ u }}. Tout reste compté.</small> }
                @if (canWrite() && free().length) {
                  <label class="pick">C'est maintenant
                    <select #s class="hy-input" (change)="s.value && answer([{ lineId: s.value, articleId: g.articleId }])">
                      <option value="">Aucun article de cette version</option>
                      @for (l of free(); track l.lineId) { <option [value]="l.lineId">{{ name(l) }} ({{ l.unit ?? 'sans unité' }})</option> }
                    </select>
                  </label>
                }
              </div>
            }
          }
          @if (answered().length) {
            <h3>Déjà répondu</h3>
            @for (l of answered(); track l.lineId) {
              <div class="old">
                <strong>{{ name(l) }}</strong>
                <small>{{ l.state === 'LINKED' ? 'Le même article que « ' + l.was + ' »' : 'Un autre article' }}</small>
                @if (canWrite() && l.state === 'LINKED') { <hydra-button kind="quiet" icon="redo" label="Ce n'est pas le même" [busy]="busy()" (press)="answer([{ lineId: l.lineId, articleId: null }])" /> }
              </div>
            }
          }
        </div>
      </hydra-panel>
    } @else if (failed()) {
      <p class="bar wait"><hydra-icon name="late" /><span>Impossible de vérifier les articles de cette version.</span><hydra-button icon="retry" label="Réessayer" (press)="load()" /></p>
    }
  `,
  styles: `
    .bar { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); margin: 0 0 var(--hy-3); padding: var(--hy-2) var(--hy-3);
      border-radius: var(--hy-r); background: var(--hy-ground); }
    .bar.wait { background: var(--hy-wait-soft); color: var(--hy-wait); font-weight: 600; }
    .bar span { flex: 1 1 240px; }
    .stack { display: grid; gap: var(--hy-3); justify-items: start; }
    .stack > * { justify-self: stretch; }
    .hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .card { display: grid; gap: var(--hy-2); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); justify-items: start; }
    .card > header, .old { display: grid; gap: 2px; justify-items: start; }
    .old { justify-self: stretch; padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-ground); }
    .old hydra-button { margin-block-start: var(--hy-1); }
    .tag { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-variant-numeric: tabular-nums; }
    .uses { color: var(--hy-ink); font-weight: 600; }
    .rule, .done { display: flex; align-items: center; gap: var(--hy-1); margin: 0; font-size: var(--hy-text-s); color: var(--hy-info); }
    .done { color: var(--hy-ok); font-size: var(--hy-text); }
    h3 { margin: var(--hy-2) 0 0; font-size: var(--hy-text); }
    .pick { display: grid; gap: 2px; justify-self: stretch; font-size: var(--hy-text-s); }
  `,
})
export class BordereauArticlesComponent {
  readonly projectId = input.required<string>();
  readonly versionId = input.required<string>();
  /** Read again when it changes: the lines shown by the tab. */
  readonly stamp = input<unknown>();
  readonly canWrite = input(false);
  readonly changed = output<void>();

  private readonly api = inject(BordereauService);
  private readonly msgs = inject(MessageService);

  protected readonly open = signal(false);
  protected readonly match = signal<ArticleMatch | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);

  protected readonly cards = computed<Card[]>(() => {
    const m = this.match();
    return (m?.lines ?? []).filter(l => l.state === 'TO_CONFIRM')
      .map(line => ({ line, olds: line.proposed.map(id => m!.missing.find(x => x.articleId === id)).filter((x): x is GoneArticle => !!x) }));
  });
  protected readonly sure = computed(() => this.cards().filter(c => c.line.sure));
  /** Gone, and not proposed in a card above. */
  protected readonly gone = computed(() => {
    const asked = new Set(this.cards().flatMap(c => c.line.proposed));
    return (this.match()?.missing ?? []).filter(g => !asked.has(g.articleId));
  });
  protected readonly lost = computed(() => this.gone().filter(g => g.uses.used));
  protected readonly free = computed(() => (this.match()?.lines ?? []).filter(l => l.state === 'NEW' || l.state === 'SEPARATE'));
  protected readonly answered = computed(() => (this.match()?.lines ?? []).filter(l => l.state === 'LINKED' || l.state === 'SEPARATE'));
  protected readonly sentence = computed(() => {
    const m = this.match(), lost = this.lost().length;
    if (!m) return '';
    if (m.toConfirm) return (m.toConfirm === 1 ? '1 article ressemble à un ancien article' : `${m.toConfirm} articles ressemblent à d'anciens articles`)
      + ' : est-ce le même ?' + (m.blocking ? ' Répondez avant d\'activer.' : '');
    if (lost) return lost === 1 ? '1 article déjà utilisé n\'est plus dans cette version. Il reste compté.' : `${lost} articles déjà utilisés ne sont plus dans cette version. Ils restent comptés.`;
    return 'Les articles de cette version sont reliés aux anciens.';
  });

  constructor() {
    effect(() => { this.projectId(); this.versionId(); this.stamp(); this.load(); });
  }

  protected load(): void {
    const version = this.versionId();
    this.failed.set(false);
    this.api.articles(this.projectId(), version).subscribe({
      next: m => { if (version === this.versionId()) this.match.set(m); },
      error: () => { this.match.set(null); this.failed.set(true); },
    });
  }

  protected allSure(): void { this.answer(this.sure().map(c => ({ lineId: c.line.lineId, articleId: c.line.proposed[0] }))); }

  protected answer(answers: ArticleAnswer[]): void {
    this.busy.set(true);
    this.api.answerArticles(this.projectId(), this.versionId(), answers).subscribe({
      next: m => { this.match.set(m); this.busy.set(false); this.changed.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Réponse non enregistrée', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); this.load(); },
    });
  }

  protected name(a: { articleNo: string | null; designation: string }): string { return (a.articleNo ? a.articleNo + ' — ' : '') + a.designation; }

  protected detail(a: { section: string; unit: string | null; quantity: number | null; unitPrice: number | null }): string {
    const amount = a.quantity == null ? null : `${qty(a.quantity)} ${a.unit ?? ''}`.trim() + (a.unitPrice == null ? '' : ` à ${moneyText(a.unitPrice)}`);
    return [a.section, amount].filter(Boolean).join(' · ');
  }

  protected uses(g: GoneArticle): string {
    const u = g.uses, unit = g.unit ? ' ' + g.unit : '';
    return [u.billed ? `${qty(u.billed)}${unit} décomptés` : '', u.laid ? `${qty(u.laid)}${unit} acceptés sur le chantier` : '',
      u.expenses ? (u.expenses === 1 ? '1 dépense' : `${u.expenses} dépenses`) : '', u.contracts ? (u.contracts === 1 ? '1 contrat de sous-traitance' : `${u.contracts} contrats de sous-traitance`) : '']
      .filter(Boolean).join(', ');
  }
}

function qty(n: number): string { return new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 4 }).format(n); }
