import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { qtyText } from '../invoice/match.api';
import { Cell, Compared, NeedLine, Offer, QuoteApi } from './quote.api';
import { saveSheet } from './quotes.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const day = (d: string | null) => d ? d.split('-').reverse().join('/') : '—';

/** The quotes of a need side by side (DV7 to DV9, DV12): the cost of OUR quantity with the transport. HYDRA sorts and says; the person chooses. */
@Component({
  selector: 'app-compare',
  imports: [LoadingComponent, ButtonComponent, EmptyComponent, ErrorComponent, IconComponent, PageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let d = data();
    <hydra-page [title]="d?.request?.object ?? 'Comparaison'" [sub]="d ? d.request.projectName + (d.request.neededOn ? ', nécessaire le ' + day(d.request.neededOn) : '') : ''">
      @if (d && writes && !d.request.cancelled) { <hydra-button action kind="main" icon="add" label="Ajouter un devis" link="/stock/devis/new" [params]="{ besoin: d.request.id }" /> }
      @if (failed()) { <hydra-error text="Impossible de lire ce besoin." (retry)="load()" /> }
      @else if (!d) { <hydra-loading shape="page" /> }
      @else {
        <div class="stack">
          @if (d.request.cancelled) { <p class="say"><hydra-icon name="refused" /> <span>Ce besoin est annulé. Ses devis restent dans la liste des devis.</span></p> }
          @if (d.drafts.length) {
            <p class="say wait"><hydra-icon name="sign" /> <span>{{ d.drafts.length }} devis en brouillon, pas encore comparé{{ d.drafts.length > 1 ? 's' : '' }} :
              @for (x of d.drafts; track x.id) { <a [routerLink]="['/stock/devis', x.id]">{{ x.supplier }}{{ x.number ? ' ' + x.number : '' }}</a>{{ $last ? '' : ', ' }} }</span></p>
          }
          @if (!d.columns.length) { <div class="card"><hydra-empty text="Aucun devis vérifié pour ce besoin." /></div> }
          @else {
            <div class="scroll" tabindex="0" role="region" aria-label="Comparaison des devis">
              <table>
                <thead><tr><th scope="col">Article</th>
                  @for (o of d.columns; track o.quoteId) {
                    <th scope="col" [class.best]="o.best"><a [routerLink]="['/stock/devis', o.quoteId]">{{ o.supplier }}</a><small>{{ o.number || 'Sans numéro' }}</small>
                      @if (o.best) { <span class="tag"><hydra-icon name="ok" /> Le moins cher, complet</span> }</th>
                  }</tr></thead>
                <tbody>
                  @for (n of d.request.lines; track n.id) {
                    <tr><th scope="row">{{ n.item }}<small>{{ qty(n.quantity) }} {{ n.unit }}</small></th>
                      @for (o of d.columns; track o.quoteId) {
                        @let c = cell(o, n);
                        <td [class.low]="c?.cheapest" [class.best]="o.best" [attr.data-label]="o.supplier">
                          @if (c?.cost != null) { <strong>{{ money(c!.cost) }}</strong><small>{{ money(c!.price) }} / {{ n.unit }}{{ c!.cheapest && d.columns.length > 1 ? ', le plus bas' : '' }}</small>
                            @if (c!.shortOf != null) { <small class="wait">Le devis est pour {{ qty(c!.shortOf!) }} {{ n.unit }}</small> } }
                          @else { <span class="none">Pas dans ce devis</span> }
                        </td>
                      }</tr>
                  }
                </tbody>
                <tfoot>
                  <tr><th scope="row">Transport</th>@for (o of d.columns; track o.quoteId) { <td [class.best]="o.best" [attr.data-label]="o.supplier">@if (o.transport == null) { <span class="wait">Non précisé</span> } @else { {{ o.transport ? money(o.transport) : 'Inclus' }} }</td> }</tr>
                  <tr class="total"><th scope="row">Coût HT pour nos quantités</th>@for (o of d.columns; track o.quoteId) { <td [class.best]="o.best" [attr.data-label]="o.supplier"><strong>{{ money(o.total ?? o.goods) }}</strong>
                    @if (o.missing) { <small class="bad">{{ o.missing }} article{{ o.missing > 1 ? 's' : '' }} en moins</small> }
                    @if (o.transport == null) { <small class="wait">Sans le transport</small> }
                    @if (o.toLink) { <small class="wait">{{ o.toLink }} ligne{{ o.toLink > 1 ? 's' : '' }} à relier</small> }</td> }</tr>
                  <tr><th scope="row">Livraison</th>@for (o of d.columns; track o.quoteId) { <td [class.best]="o.best" [attr.data-label]="o.supplier">{{ o.deliveryDays == null ? 'Non précisée' : o.deliveryDays + ' jours' }}
                    @if (o.arrives) { <small [class.bad]="o.late">{{ o.late ? 'Trop tard : ' : 'Vers le ' }}{{ day(o.arrives) }}</small> }</td> }</tr>
                  <tr><th scope="row">Paiement</th>@for (o of d.columns; track o.quoteId) { <td [class.best]="o.best" [attr.data-label]="o.supplier">{{ o.paymentDays == null ? 'Non précisé' : o.paymentDays === 0 ? 'Au comptant' : o.paymentDays + ' jours' }}</td> }</tr>
                  <tr><th scope="row">Validité</th>@for (o of d.columns; track o.quoteId) { <td [class.best]="o.best" [attr.data-label]="o.supplier"><span [class.bad]="o.expired">{{ o.expired ? 'Expiré le ' : '' }}{{ day(o.validUntil) }}</span></td> }</tr>
                </tfoot>
              </table>
            </div>
            @if (d.split; as s) {
              <section class="card"><h2>En partageant la commande : {{ money(s.total) }} TND</h2>
                <p>{{ s.saves > 0 ? 'Soit ' + money(s.saves) + ' TND de moins que le meilleur devis seul, mais ' + s.parts.length + ' commandes et ' + s.parts.length + ' livraisons.' : 'Aucun fournisseur ne propose tout.' }}</p>
                <ul>@for (p of s.parts; track p.quoteId) { <li><strong>{{ p.supplier }}</strong> : {{ p.items.join(', ') }} ({{ money(p.goods) }}{{ p.transport ? ' + ' + money(p.transport) + ' de transport' : '' }})</li> }</ul></section>
            }
          }
          <div class="acts">
            @if (d.columns.length) { <hydra-button icon="export" label="Exporter Excel" [busy]="exporting()" (press)="exportExcel()" /> }
            @if (writes && !d.request.cancelled) {
              <hydra-button icon="sign" label="Modifier le besoin" [link]="'/stock/a-comparer/' + d.request.id + '/modifier'" />
              <hydra-button kind="quiet" icon="remove" label="Annuler le besoin" (press)="cancel()" />
            }
          </div>
        </div>
      }
    </hydra-page>
  `,
  styleUrl: './compare.component.scss',
})
export class CompareComponent {
  private readonly api = inject(QuoteApi);
  private readonly asker = inject(AskService);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly id = inject(ActivatedRoute).snapshot.paramMap.get('id')!;

  protected readonly writes = inject(AuthService).can(PERM.PURCHASE_WRITE);
  protected readonly day = day;
  protected readonly money = moneyText;
  protected readonly qty = qtyText;
  protected readonly data = signal<Compared | null>(null);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.compare(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: d => this.data.set(d), error: () => this.failed.set(true) });
  }

  protected cell(o: Offer, n: NeedLine): Cell | undefined { return o.cells.find(c => c.needId === n.id); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.exportCompare(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => { saveSheet(blob, 'comparaison'); this.exporting.set(false); },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }

  protected async cancel(): Promise<void> {
    const n = this.data()!.request;
    if (!await this.asker.ask({ title: 'Annuler ce besoin ?', text: 'Ses devis et leurs prix restent dans la liste des devis.', yes: 'Oui, annuler le besoin', no: 'Garder', danger: true })) return;
    this.api.cancelNeed(n.id, n.version).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => this.data.set(d),
      error: e => this.msgs.add({ severity: 'error', summary: 'Annulation impossible', detail: serverMessage(e, 'Réessayez dans un instant.') }),
    });
  }
}
