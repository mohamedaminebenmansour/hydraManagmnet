import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { PageComponent } from '@app/shared/ui/page.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PictureComponent, PictureName } from '@app/shared/ui/picture.component';
import { StockService } from '@app/core/services/stock.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { OrgBalanceRow, formatQty } from '@app/core/models/stock.model';

/** /stock: the three movements in one press, the pages of the stock, and what there is in total per article. */
@Component({
    selector: 'app-stock-hub',
    imports: [RouterLink, PageComponent, ButtonComponent, ListRowComponent, EmptyComponent, LoadingComponent, PictureComponent],
    template: `
    <hydra-page title="Stock et matériel" [sub]="itemCount() + ' article(s) dans ' + locationCount() + ' emplacement(s)'">
      @if (canMove()) {
        <nav class="tiles" aria-label="Écrire un mouvement">
          @for (a of acts; track a.label) {
            <a [routerLink]="a.path" [queryParams]="a.params"><hydra-picture [name]="a.picture" /><strong>{{ a.label }}</strong><span>{{ a.hint }}</span></a>
          }
        </nav>
      }

      <div class="list">
        <hydra-list-row icon="stock" title="Voir le stock" detail="Par article et par emplacement" link="/stock/stocks" />
        <hydra-list-row icon="history" title="Historique des mouvements" detail="Entrées, sorties, transferts" link="/stock/mouvements" />
        @if (canAdmin()) {
          <hydra-list-row icon="sort" title="Articles" detail="Le répertoire et les autres noms" link="/stock/articles" />
          <hydra-list-row icon="site" title="Emplacements" detail="Dépôt central et chantiers" link="/stock/emplacements" />
        }
      </div>

      <h2>Ce qu'il y a en stock</h2>
      <div class="list">
        @if (loading()) {
          <hydra-loading />
        } @else if (orgSummary().length === 0) {
          <hydra-empty icon="stock" text="Aucun article en stock pour le moment." />
          @if (canAdmin()) { <p class="add"><hydra-button icon="add" label="Ajouter un article" link="/stock/articles" /></p> }
        } @else {
          <table>
            <thead><tr><th>Article</th><th class="num">Quantité totale</th><th>Unité</th></tr></thead>
            <tbody>
              @for (row of orgSummary(); track row.itemId) {
                <tr>
                  <td>{{ row.itemName }}@if (row.itemCode) { <small>{{ row.itemCode }}</small> }</td>
                  <td class="num"><strong>{{ formatQty(row.totalQty) }}</strong></td>
                  <td>{{ row.uom }}</td>
                </tr>
              }
            </tbody>
          </table>
        }
      </div>
    </hydra-page>
  `,
    styles: [`
    h2 { margin: var(--hy-5) 0 var(--hy-2); font-size: var(--hy-text-l); }
    .list { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    .add { margin: 0 0 var(--hy-5); text-align: center; }
    .tiles { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--hy-3); margin-bottom: var(--hy-4); }
    .tiles a { display: grid; justify-items: center; align-content: start; gap: var(--hy-1); padding: var(--hy-4) var(--hy-2); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l);
      background: var(--hy-surface); color: var(--hy-ink); text-align: center; text-decoration: none; overflow-wrap: anywhere; }
    .tiles a:hover { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    .tiles a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    .tiles strong { font-size: var(--hy-text-l); }
    .tiles span, small { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    small { display: block; }
    table { width: 100%; border-collapse: collapse; }
    th, td { padding: var(--hy-3) var(--hy-4); border-bottom: 1px solid var(--hy-line); text-align: left; }
    th { font-size: var(--hy-text-s); color: var(--hy-ink-2); background: var(--hy-ground); }
    tr:last-child td { border-bottom: 0; }
    .num { text-align: right; font-variant-numeric: tabular-nums; }
    @media (max-width: 640px) { .tiles { gap: var(--hy-2); } .tiles span { display: none; } }
  `]
})
export class StockHubComponent implements OnInit {
  private stock = inject(StockService);
  private auth = inject(AuthService);

  loading = signal(true);
  orgSummary = signal<OrgBalanceRow[]>([]);

  canMove = computed(() => this.auth.can(PERM.STOCK_MOVE) || !!this.auth.me()?.isOwner);
  canAdmin = computed(() => this.auth.can(PERM.STOCK_ADMIN) || !!this.auth.me()?.isOwner);

  itemCount = computed(() => this.stock.items().length);
  locationCount = computed(() => this.stock.locations().length);

  readonly acts: { label: string; hint: string; picture: PictureName; path: string; params: Record<string, string> }[] = [
    { label: 'Entrée', hint: 'Réceptionner un article', picture: 'delivery', path: '/stock/mouvements/new', params: { type: 'IN' } },
    { label: 'Sortie', hint: 'Pour un article, ou une perte', picture: 'stockout', path: '/stock/sorties/new', params: {} },
    { label: 'Transfert', hint: 'Déplacer entre emplacements', picture: 'transfer', path: '/stock/mouvements/new', params: { type: 'TRANSFER' } },
  ];

  formatQty = formatQty;

  ngOnInit(): void {
    // Load items + locations into the shared cache (cheap, fills the hero counts)
    this.stock.loadItems().subscribe();
    this.stock.loadLocations().subscribe();
    // Load the org-wide summary for the table
    this.stock.orgSummary().subscribe(rows => {
      this.orgSummary.set(rows);
      this.loading.set(false);
    });
  }
}
