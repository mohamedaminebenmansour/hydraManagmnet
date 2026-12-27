import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { moneyText } from '@app/shared/ui/money.component';

/** Mirrors tn.hydra.article.PriceElsewhere. */
export interface ElsewhereRow { side: 'SOLD' | 'BOUGHT'; projectId: string; project: string; party: string | null; contractId: string | null; designation: string; unit: string; quantity: number | null; price: number; day: string }
export interface ElsewherePage { sold: boolean; bought: boolean; rows: ElsewhereRow[]; more: boolean }

/** T240 « Ce prix ailleurs » (docs/modules/project/prix-ailleurs.md). Nothing elsewhere, or no right: no block. */
@Component({
  selector: 'app-price-elsewhere',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (sides().length) {
      <section aria-labelledby="pe-title"><h2 id="pe-title">Ce prix ailleurs</h2>
        <p class="hint">Mêmes mots et même unité, sur vos autres chantiers. Prix HT, pour comparer avant de signer.</p>
        <div class="two">
          @for (s of sides(); track s.title) {
            <div><h3>{{ s.title }}</h3><p>{{ s.range }}</p>
              <ul>@for (r of s.rows; track $index) {
                <li><span>@if (r.contractId) { <a [routerLink]="['/sous-traitants', r.contractId]">{{ r.party }}</a> } @else { <a [routerLink]="['/projects', r.projectId]">{{ r.project }}</a> }
                  <small>{{ r.contractId ? r.project + ' · ' : '' }}{{ r.quantity === null ? '' : num(r.quantity) + ' ' + r.unit + ' · ' }}{{ day(r.day) }}</small></span><strong>{{ money(r.price) }}</strong></li> }</ul></div>
          }
        </div>
        @if (more()) { <p class="hint">Les 30 plus récents.</p> }
      </section>
    }
  `,
  styles: `
    section { display: grid; gap: var(--hy-2); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2, h3, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    h3 { font-size: var(--hy-text); }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(300px, 100%), 1fr)); gap: var(--hy-4); }
    ul { padding: 0; list-style: none; }
    li { display: flex; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    li > span { min-width: 0; overflow-wrap: anywhere; }
    a { color: var(--hy-brand); font-weight: 600; }
    small { display: block; }
    small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    strong { white-space: nowrap; font-variant-numeric: tabular-nums; }
  `,
})
export class PriceElsewhereComponent {
  readonly projectId = input.required<string>();
  readonly articleId = input.required<string>();
  private readonly http = inject(HttpClient);
  private readonly page = signal<ElsewherePage | null>(null);
  protected readonly more = computed(() => !!this.page()?.more);
  protected readonly money = moneyText;
  protected readonly num = qty;
  protected readonly day = dateText;
  protected readonly sides = computed(() => (['SOLD', 'BOUGHT'] as const).map(side => {
    const rows = this.page()?.rows.filter(r => r.side === side) ?? [], prices = rows.map(r => r.price), low = Math.min(...prices), high = Math.max(...prices), unit = rows[0]?.unit;
    return { title: side === 'SOLD' ? 'Vendu au client' : 'Payé à un sous-traitant', rows, range: low === high ? `${moneyText(low)} TND pour 1 ${unit}` : `De ${moneyText(low)} à ${moneyText(high)} TND pour 1 ${unit}` };
  }).filter(s => s.rows.length));

  constructor() {
    effect(stop => {
      const url = `/api/projects/${this.projectId()}/articles/${this.articleId()}/prices-elsewhere`;
      // Only a help: without an answer the page of the article is complete.
      const call = this.http.get<ElsewherePage>(url).subscribe({ next: p => this.page.set(p), error: () => this.page.set(null) });
      stop(() => call.unsubscribe());
    });
  }
}
