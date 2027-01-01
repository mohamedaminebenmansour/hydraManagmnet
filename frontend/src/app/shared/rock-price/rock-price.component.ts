import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { RockArticle, RockBook, RockPriceApi, RockPricePage, RockWay } from './rock-price.api';

const METRES = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 2 });

/**
 * T401 « Prix du rocher » (docs/modules/line/prix-du-rocher.md RP1, RP2): one answer for the client, one for each subcontractor, and they never meet. Which article pays the rock, never how much.
 * With `book`, the contract of the page alone; without, every contract of the chantier.
 */
@Component({
  selector: 'hydra-rock-price',
  imports: [ButtonComponent, ErrorComponent, FieldComponent, LoadingComponent, PanelComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire le prix du rocher." (retry)="load()" /> }
    @else if (page(); as p) {
      @if (books().length) {
        <section aria-label="Prix du rocher">
          <h2>Prix du rocher</h2>
          <p>{{ metres(p) }}</p>
          <ul>@for (b of books(); track b.id) {
            <li>
              <div class="head"><b><bdi>{{ b.name }}</bdi></b> <hydra-status [tone]="b.said ? 'ok' : 'off'" [label]="b.said ? (b.said.way === 'FULL' ? 'Prix entier' : 'Supplément') : 'Rien n\\'est dit'" />
                @if (b.canChange && !b.used) { <hydra-button [kind]="b.said || !rock(p) ? 'quiet' : 'plain'" icon="sign" [label]="b.said ? 'Changer' : 'Dire le prix'" (press)="show(b)" /> }</div>
              @if (b.said; as s) {
                <p>Payé par <b>{{ s.article.label }}</b>, {{ unit(s.article) }}.
                  {{ s.dig ? 'Ces mètres sont enlevés de « ' + s.dig.label + ' ».' : 'La fouille ordinaire reste payée entière.' }}</p>
              } @else { <p>Le contrat ne dit rien : HYDRA ne calcule pas le rocher.</p> }
              @for (n of b.notes; track n) { <p class="wait">{{ n }}</p> }
              @if (b.used) { <p>Du rocher est déjà sur un papier émis : ce prix ne change plus.</p> }
            </li>
          }</ul>
        </section>
      }
    } @else { <hydra-loading shape="small" /> }
    <hydra-panel title="Prix du rocher" [(open)]="open" [dirty]="dirty()">
      @if (at(); as b) {
        <div class="form">
          <p>Lisez-le dans le contrat : <bdi>{{ b.name }}</bdi>.</p>
          <div role="radiogroup" aria-label="Ce que dit le contrat" class="ways">
            <button type="button" role="radio" [attr.aria-checked]="way() === 'FULL'" [class.on]="way() === 'FULL'" (click)="pick('FULL')">Prix entier de la tranchée en rocher<small>Il remplace la fouille ordinaire sur ces mètres.</small></button>
            <button type="button" role="radio" [attr.aria-checked]="way() === 'SUPPLEMENT'" [class.on]="way() === 'SUPPLEMENT'" (click)="pick('SUPPLEMENT')">Supplément<small>Il s'ajoute à la fouille ordinaire.</small></button>
          </div>
          <hydra-field label="L'article qui paie le rocher" for="rp-rock" help="Au mètre ou au m³, comme cet article."><select #r id="rp-rock" class="hy-input" (change)="article.set(r.value); dirty.set(true)"><option value="" [selected]="!article()">Choisir…</option>@for (c of payable(); track c.id) { <option [value]="c.id" [selected]="c.id === article()">{{ c.label }} ({{ unit(c) }})</option> }</select></hydra-field>
          @if (way() === 'FULL') { <hydra-field label="L'article de la fouille ordinaire" for="rp-dig" help="Les mètres en rocher en sont enlevés : rien n'est payé deux fois."><select #d id="rp-dig" class="hy-input" (change)="dig.set(d.value); dirty.set(true)"><option value="" [selected]="!dig()">Choisir…</option>@for (c of payable(); track c.id) { @if (c.id !== article()) { <option [value]="c.id" [selected]="c.id === dig()">{{ c.label }} ({{ unit(c) }})</option> } }</select></hydra-field> }
          @if (!payable().length) { <p class="wait">Aucun article de ce contrat ne se paie au mètre ou au m³.</p> }
        </div>
      }
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!!missing()" [why]="missing()" (press)="save(false)" />
      @if (at()?.said) { <hydra-button foot kind="quiet" icon="remove" label="Le contrat ne dit rien" [busy]="busy()" (press)="save(true)" /> }
    </hydra-panel>
  `,
  styles: `
    section { display: grid; gap: var(--hy-2); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2, p, ul { margin: 0; } h2 { font-size: var(--hy-text-l); } p { color: var(--hy-ink-2); } p b { color: var(--hy-ink); } ul { padding: 0; list-style: none; }
    li { display: grid; gap: var(--hy-1); padding: var(--hy-3) 0; border-top: 1px solid var(--hy-line); overflow-wrap: anywhere; } .head { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); } .head b { flex: 0 1 auto; }
    .wait { color: var(--hy-wait); }
    .form { display: grid; gap: var(--hy-4); } .ways { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--hy-2); } small { display: block; margin-top: var(--hy-1); font-size: var(--hy-text-s); font-weight: 400; }
    .ways button { min-height: var(--hy-touch); padding: var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text)/1.3 var(--hy-font); text-align: start; cursor: pointer; }
    .ways .on { border-color: var(--hy-brand); background: var(--hy-brand); color: var(--hy-on-brand); } .ways button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
  `,
})
export class RockPriceComponent {
  private readonly api = inject(RockPriceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly projectId = input.required<string>();
  readonly book = input<string | null>(null);
  /** Any change of the page around: read again. */
  readonly mark = input<unknown>(null);
  protected readonly page = signal<RockPricePage | null>(null);
  protected readonly failed = signal(false);
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly dirty = signal(false);
  protected readonly at = signal<RockBook | null>(null);
  protected readonly way = signal<RockWay | null>(null);
  protected readonly article = signal('');
  protected readonly dig = signal('');
  /** Nothing to read here for who cannot write it, on a chantier without rock. */
  protected readonly books = computed(() => { const p = this.page(), one = this.book(); return !p ? [] : p.books.filter(b => (!one || b.id === one) && (this.rock(p) || b.said || b.canChange)); });
  protected readonly payable = computed(() => (this.at()?.choices ?? []).filter(c => c.unit));
  protected readonly missing = computed(() => !this.way() ? 'Dites si ce prix est entier, ou un supplément.' : !this.article() ? 'Choisissez l\'article qui paie le rocher.' : this.way() === 'FULL' && (!this.dig() || this.dig() === this.article()) ? 'Choisissez l\'article de la fouille ordinaire.' : '');

  constructor() { effect(() => { this.projectId(); this.mark(); untracked(() => this.load()); }); }

  protected unit(a: RockArticle): string { return a.unit === 'M3' ? 'au m³' : 'au mètre'; }
  protected rock(p: RockPricePage): boolean { return p.said + p.measured + p.accepted + p.refused > 0; }
  protected metres(p: RockPricePage): string {
    const said = ([['dit', p.said], ['mesuré, sans réponse du client', p.measured], ['accepté par le client', p.accepted], ['refusé', p.refused]] as const).filter(x => x[1] > 0).map(x => `${METRES.format(x[1])} m ${x[0]}`);
    return said.length ? `Rocher de ce chantier : ${said.join(', ')}. Seul le rocher accepté par le client est compté.` : 'Pas de rocher sur ce chantier pour le moment.';
  }
  protected load(): void {
    this.failed.set(false);
    this.api.page(this.projectId()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }
  protected show(b: RockBook): void {
    this.at.set(b); this.way.set(b.said?.way ?? null); this.article.set(b.said?.article.id ?? ''); this.dig.set(b.said?.dig?.id ?? ''); this.dirty.set(false);
    this.open.set(true);
  }
  protected pick(w: RockWay): void { this.way.set(w); this.dirty.set(true); }
  protected save(nothing: boolean): void {
    if (this.busy() || !nothing && this.missing()) return;
    this.busy.set(true);
    this.api.write({ projectId: this.projectId(), book: this.at()!.id, articleId: nothing ? null : this.article(), digArticleId: !nothing && this.way() === 'FULL' ? this.dig() : null, way: nothing ? null : this.way() }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.busy.set(false); this.page.set(p); this.open.set(false); this.msgs.add({ severity: 'success', summary: nothing ? 'Le prix est retiré' : 'Prix du rocher enregistré' }); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}
