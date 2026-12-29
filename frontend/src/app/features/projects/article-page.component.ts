import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { ArticleDoc, ArticlePage, ArticlePageApi, docLink, share } from './article-page.api';
import { ArticleGapsComponent, QuantitiesApi, QuantityRow } from './article-gaps.component';
import { ArticlePictureComponent } from './article-picture.component';
import { qtyText } from './article-hand.api';
import { PriceElsewhereComponent } from './price-elsewhere.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * T115 « Page d'un article » (docs/modules/project/page-article.md): planned, laid, billed, spent, hours, material and payments of one article of the bordereau.
 * It only reads, the picture of the phone apart: each figure is the one of its own page, and each part appears only with the right of that page.
 */
@Component({
  selector: 'app-article-page',
  imports: [LoadingComponent, ArticleGapsComponent, ArticlePictureComponent, ButtonComponent, ErrorComponent, IconComponent, MoneyComponent, PageComponent, RouterLink, PriceElsewhereComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-page title="Article"><hydra-error text="Impossible de lire cet article." (retry)="load()" /></hydra-page> }
    @else if (page(); as p) {
      <hydra-page [title]="(p.head.articleNo ? p.head.articleNo + ' — ' : '') + p.head.designation" [sub]="p.head.projectName + (p.head.lot ? ' · ' + p.head.lot : '')">
        <hydra-button action icon="site" label="Le bordereau du chantier" [link]="'/projects/' + p.head.projectId" [params]="{ onglet: 'bordereau' }" />
        <div class="page">
          @if (p.head.stoppedOn) { <p class="note"><hydra-icon name="refused" /> Article arrêté le {{ date(p.head.stoppedOn) }}.</p> }
          @if (!p.head.inBordereau) { <p class="note"><hydra-icon name="info" /> Cet article n'est plus dans le bordereau actif.</p> }
          <dl class="tiles">
            <div><dt>Prévu</dt><dd>{{ qty(p.head.quantity) }} <small>{{ p.head.unit }}</small></dd>
              @if (p.head.unitPrice != null) { <p>à {{ money(p.head.unitPrice) }} = {{ money(p.head.amount) }} TND HT{{ p.head.provisional ? ' (prix provisoire)' : '' }}</p> }</div>
            @if (p.laid; as l) { <div><dt>Fait et accepté</dt><dd>{{ qty(l.quantity) }} <small>{{ p.head.unit }}</small></dd>
              @if (laidShare() != null) { <span class="bar" [class.over]="laidShare()! > 100"><i [style.width.%]="laidShare()! > 100 ? 100 : laidShare()"></i></span><p>{{ laidShare() }} % du prévu</p> }
              @if (l.waiting) { <p class="wait">{{ qty(l.waiting) }} {{ p.head.unit }} à vérifier</p> }</div> }
            @if (sides(); as s) { @if (s.dueAmount !== null) { <div><dt>Dû aux sous-traitants</dt><dd>{{ s.due === null ? '—' : qty(s.due) }} <small>{{ p.head.unit }}</small></dd><p>{{ money(s.dueAmount) }} TND, prix des contrats</p></div> } }
            @if (p.billed; as b) {
              <div><dt>Facturé au client</dt><dd>{{ qty(b.quantity) }} <small>{{ p.head.unit }}</small></dd>
                @if (b.amountHt != null) { <p>{{ money(b.amountHt) }} TND HT</p> }
                @if (b.opening) { <p>dont {{ qty(b.opening) }} avant HYDRA</p> }
                @if (toBill() > 0) { <p class="wait">{{ qty(toBill()) }} {{ p.head.unit }} faits, pas encore facturés</p> }</div>
            }
            @if (p.cost; as c) {
              <div><dt>Dépensé</dt><dd><hydra-money [value]="c.cost" />&nbsp;<small>TND HT</small></dd>
                @if (c.perUnit != null) { <p>{{ money(c.perUnit) }} pour 1 {{ p.head.unit }} fait</p> }
                <p>{{ money(c.paid) }} déjà payés</p></div>
            }
          </dl>
          @if (sides()?.gaps?.length) { <section aria-label="Écarts de quantité"><h2>Écarts de quantité</h2><app-article-gaps [gaps]="sides()!.gaps" /></section> }
          @if (p.result && !p.result.billed) { <p class="note"><hydra-icon name="info" /> Rien n'est encore facturé au client sur cet article : le résultat viendra avec le premier décompte.</p> }
          @else if (p.result; as r) {
            <p class="result" [class.bad]="r.margin < 0"><hydra-icon [name]="r.margin < 0 ? 'late' : 'ok'" />
              <span>Facturé {{ money(r.billed) }} − dépensé {{ money(r.cost) }} = <strong>{{ money(r.margin) }} TND HT</strong>.
                {{ p.billed!.quantity === p.laid?.quantity ? '' : 'À lire avec prudence : les quantités faites et facturées ne sont pas égales.' }}</span></p>
          }
          <div class="cards">
            @if (p.cost; as c) {
              <section>
                <h2>Dépenses par nature</h2>
                @if (c.natures.length) {
                  <table><thead><tr><th>Nature</th><th>Réalisé</th><th>Payé</th></tr></thead><tbody>
                    @for (n of c.natures; track n.label) { <tr><td>{{ n.label }}</td><td>{{ money(n.cost) }}</td><td>{{ money(n.paid) }}</td></tr> }
                  </tbody></table>
                } @else { <p class="none">Aucune dépense n'est placée sur cet article. On la place dans « Coûts par lot » ou sur la facture.</p> }
              </section>
            }
            @if (p.time; as t) {
            <section>
              <h2>Temps passé</h2>
              @if (t.works.length) {
                <p><strong>{{ qty(t.peopleHours) }} h</strong> de personnes et <strong>{{ qty(t.machineHours) }} h</strong> d'engins, sur {{ t.days }} {{ t.days > 1 ? 'jours' : 'jour' }}.</p>
                @if (t.teamHours) { <p>Dont {{ qty(t.teamHours) }} h par des sous-traitants. Leurs heures n'ont pas de repère en TND : elles sont payées par leur contrat.</p> }
                @if (t.fuel) { <p>{{ qty(t.fuel) }} litres de gasoil mis dans les engins.</p> }
                @if (t.perUnit != null) { <p>{{ qty(t.perUnit) }} h de personnes pour 1 {{ p.head.unit }} fait.</p> }
                <table><thead><tr><th>Métier ou engin</th><th>Heures</th>@if (p.cost) { <th>Repère TND</th> }</tr></thead><tbody>
                  @for (w of t.works; track $index) { <tr><td>{{ w.name }}{{ w.team ? ' (' + w.team + ')' : '' }}</td><td>{{ qty(w.hours) }}</td>@if (p.cost) { <td>{{ money(w.amount) }}</td> }</tr> }
                </tbody></table>
                @if (t.amount != null) { <p class="none">{{ money(t.amount) }} TND d'après le coût d'une heure. C'est un repère : il n'est pas ajouté aux dépenses, car les salaires et les locations passent déjà par les paiements.</p> }
                @if (t.withoutCost) { <p class="none">{{ t.withoutCost }} {{ t.withoutCost > 1 ? 'lignes' : 'ligne' }} sans coût d'une heure (« Fiches du jour », « Métiers et engins »).</p> }
              } @else { <p class="none">Aucune heure. Elles viennent des fiches du jour.</p> }
            </section>
            }
            @if (p.laid; as l) {
            <section>
              <h2>Qui l'a fait</h2>
              @for (x of l.teams; track x.name) { <p class="line"><span>{{ x.name ?? 'Notre équipe, ou pas dit' }}</span><strong>{{ qty(x.quantity) }} {{ p.head.unit }}</strong></p> }
              @empty { <p class="none">Aucune quantité acceptée.</p> }
              @if (l.first) { <p class="none">Du {{ date(l.first) }} au {{ date(l.last) }}, {{ l.days }} {{ l.days > 1 ? 'jours' : 'jour' }} avec une quantité.</p> }
            </section>
            }
            @if (p.contracts?.length) {
              <section>
                <h2>Sous-traitants</h2>
                @for (c of p.contracts; track c.id) { <p class="line"><a [routerLink]="['/sous-traitants', c.id]">{{ c.party }}</a><strong>{{ qty(c.done) }} validés sur {{ qty(c.quantity) }} {{ c.unit }}</strong></p> }
              </section>
            }
            @if (p.materials?.length) {
              <section>
                <h2>Matériel</h2>
                @for (m of p.materials; track m.name) {
                  <p class="line"><span>{{ m.name }}<em>{{ qty(m.perUnit) }} {{ m.unit }} pour 1 {{ p.head.unit }}</em></span><strong>{{ qty(m.needed) }} {{ m.unit }} prévus</strong>
                    <span class="none">{{ qty(m.received) }} {{ m.unit }} reçus sur le chantier, tous articles</span></p>
                }
              </section>
            }
            @if (p.exits?.length) {
              <section>
                <h2>Sorti du dépôt pour cet article</h2>
                @for (x of p.exits; track x.name + x.unit) {
                  <p class="line"><span>{{ x.name }}</span><strong>{{ qty(x.used) }} {{ x.unit }}</strong>@if (x.lost) { <span class="bad">{{ qty(x.lost) }} {{ x.unit }} perdus</span> }</p>
                }
              </section>
            }
          </div>
          @if (p.cost?.documents?.length) {
            <section>
              <h2>Factures, commandes et paiements</h2>
              <div class="scroll"><table><thead><tr><th>Date</th><th>Document</th><th>Tiers</th><th>Part</th><th>Engagé</th><th>Réalisé</th><th>Payé</th></tr></thead><tbody>
                @for (d of p.cost!.documents; track d.kind + d.id + $index) {
                  <tr><td>{{ date(d.date) }}</td><td>@if (opens(d)) { <a [routerLink]="link(d)">{{ d.kindLabel }} {{ d.reference }}</a> } @else { {{ d.kindLabel }} {{ d.reference }} }</td><td>{{ d.party ?? '—' }}</td>
                    <td>{{ qty(d.percent) }} %</td><td>{{ money(d.committed) }}</td><td>{{ money(d.cost) }}</td><td>{{ money(d.paid) }}</td></tr>
                }
              </tbody></table></div>
            </section>
          }
          <app-price-elsewhere [projectId]="p.head.projectId" [articleId]="p.head.articleId" />
          <app-article-picture [projectId]="p.head.projectId" [articleId]="p.head.articleId" />
        </div>
      </hydra-page>
    } @else { <hydra-loading shape="page" /> }
  `,
  styles: `
    .page { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    h2, p, dl, dd { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    .tiles, .cards { display: grid; gap: var(--hy-3); align-items: start; }
    .tiles { grid-template-columns: repeat(auto-fit, minmax(min(210px, 100%), 1fr)); align-items: stretch; }
    .cards { grid-template-columns: repeat(auto-fit, minmax(min(340px, 100%), 1fr)); }
    .tiles > div, section { display: grid; gap: var(--hy-2); align-content: start; padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    dt { color: var(--hy-ink-2); font-weight: 600; }
    dd { font-size: var(--hy-title); font-weight: 700; line-height: 1.1; font-variant-numeric: tabular-nums; }
    dd small { font-size: var(--hy-text); font-weight: 500; }
    small, em, .none, .tiles p { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-style: normal; }
    em { display: block; }
    .tiles p.wait { color: var(--hy-wait); font-weight: 600; }
    .bar { display: block; height: 8px; border-radius: var(--hy-r-s); background: var(--hy-ground); overflow: hidden; }
    .bar i { display: block; height: 100%; background: var(--hy-brand); }
    .bar.over i { background: var(--hy-bad); }
    .note, .result { display: flex; gap: var(--hy-2); padding: var(--hy-3); border-radius: var(--hy-r); font-weight: 500; }
    .note { background: var(--hy-wait-soft); color: var(--hy-wait); }
    .result { background: var(--hy-ok-soft); }
    .result.bad { background: var(--hy-bad-soft); }
    .line { display: flex; flex-wrap: wrap; gap: var(--hy-1) var(--hy-3); }
    .line > :first-child { flex: 1 1 140px; min-width: 0; overflow-wrap: anywhere; }
    span.bad { color: var(--hy-bad); font-weight: 600; }
    a { color: var(--hy-brand); font-weight: 600; }
    .scroll { overflow-x: auto; }
    table { width: 100%; border-collapse: collapse; }
    th, td { padding: var(--hy-1) var(--hy-2); border-bottom: 1px solid var(--hy-line); text-align: end; white-space: nowrap; font-variant-numeric: tabular-nums; }
    th { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    th:first-child, td:first-child, .scroll th:nth-child(-n + 3), .scroll td:nth-child(-n + 3) { text-align: start; white-space: normal; }
  `,
})
export class ArticlePageComponent {
  private readonly api = inject(ArticlePageApi);
  private readonly gone = inject(DestroyRef);
  private readonly auth = inject(AuthService);
  private ids: [string, string] = ['', ''];
  protected readonly page = signal<ArticlePage | null>(null);
  protected readonly failed = signal(false);
  /** T158: due to the subcontractors, and the gaps. The page stays whole without it. */
  protected readonly sides = signal<QuantityRow | null>(null);
  private readonly quantities = inject(QuantitiesApi);
  protected readonly laidShare = computed(() => { const p = this.page(); return p?.laid ? share(p.laid.quantity, p.head.quantity) : null; });
  /** Accepted on site since HYDRA, and not billed: the part billed before HYDRA is not among the quantities of the site. */
  protected readonly toBill = computed(() => { const p = this.page(); return p?.billed && p.laid ? p.laid.quantity + p.billed.opening - p.billed.quantity : 0; });
  protected readonly date = dateText;
  protected readonly money = moneyText;
  protected readonly qty = (v: number | null): string => v == null ? '—' : qtyText(v);
  protected readonly link = docLink;

  constructor() {
    inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed()).subscribe(p => { this.ids = [p.get('id') ?? '', p.get('articleId') ?? '']; this.load(); });
  }

  protected load(): void {
    this.failed.set(false);
    this.sides.set(null);
    this.quantities.read(...this.ids).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: q => this.sides.set(q.rows[0] ?? null), error: () => this.sides.set(null) });
    this.api.read(...this.ids).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => this.page.set(p), error: () => { this.page.set(null); this.failed.set(true); } });
  }

  /** The document opens only for who has the right of its page. */
  protected opens(d: ArticleDoc): boolean {
    return this.auth.can({ BC: PERM.PURCHASE_READ, FACTURE: PERM.INVOICE_READ, SUBCONTRACT: PERM.SUBCONTRACT_READ, MOVEMENT: PERM.CASH_READ }[d.kind]);
  }
}
