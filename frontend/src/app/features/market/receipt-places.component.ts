import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { dateText } from '@app/shared/forms/date-text';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { billName } from './bill-words';
import { ComingApi } from './coming.api';
import { Bill, Detail, MarketApi, Receipt } from './market.api';
import { readNumber } from './market-words';

const key = (id: string | null) => id ?? 'advance';

/** T88 (CB5): which bills a receipt pays. HYDRA fills it, the oldest first; the person writes what the client said on his transfer. */
@Component({
  selector: 'app-receipt-places',
  imports: [ButtonComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Ce que paie cet encaissement" [(open)]="open" [dirty]="dirty()">
      @if (receipt(); as r) {
        <div class="form">
          <p class="hint">{{ r.label }} du {{ day(r.date) }} : <strong>{{ money(r.amount) }}</strong>. HYDRA paie d'abord le plus ancien. Changez-le si le client a nommé un autre décompte.</p>
          <ol class="lines">
            @for (b of bills(); track b.id) {
              <li>
                <span class="what">{{ name(b.number) }} <small>{{ b.day ? day(b.day) + ' · ' : '' }}{{ money(b.amount) }}</small></span>
                <label class="qty">
                  <span class="sr">Montant pour {{ name(b.number) }}</span>
                  <input class="hy-input num" inputmode="decimal" placeholder="0" [value]="typed()[id(b)] ?? ''" (input)="type(b, $any($event.target).value)" />
                </label>
              </li>
            }
          </ol>
          <div class="result" role="status" aria-label="Total placé">
            <div><span>Placé</span><b>{{ money(total()) }}</b></div>
            <div class="main"><span>{{ rest() < 0 ? 'De trop' : 'Reste, pour le plus ancien' }}</span><b>{{ money(rest() < 0 ? -rest() : rest()) }}</b></div>
          </div>
          @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
        </div>
      }
      <hydra-button foot kind="main" icon="ok" label="Enregistrer ce choix" [busy]="busy()" [disabled]="!!problem() || !total()" [why]="problem() ? 'Corrigez la ligne en rouge.' : 'Écrivez un montant sur un décompte.'" (press)="save(false)" />
      @if (canMark()) { <hydra-button foot icon="approve" label="C'est la retenue de garantie" [busy]="busy()" (press)="mark(true)" /> }
      @if (chosen()) { <hydra-button foot kind="quiet" icon="redo" label="Revenir au calcul automatique" [busy]="busy()" (press)="save(true)" /> }
    </hydra-panel>
  `,
  styleUrl: '../../shared/forms/opening-form.scss',
})
export class ReceiptPlacesComponent {
  readonly saved = output<void>();
  private readonly api = inject(MarketApi);
  private readonly msgs = inject(MessageService);

  private readonly coming = inject(ComingApi);
  private readonly asker = inject(AskService);
  protected readonly canMark = signal(false);

  private market = '';
  protected readonly open = signal(false);
  protected readonly receipt = signal<Receipt | null>(null);
  protected readonly bills = signal<Bill[]>([]);
  protected readonly typed = signal<Partial<Record<string, string>>>({});
  protected readonly chosen = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly name = billName;
  protected readonly day = dateText;
  protected readonly money = (v: number) => moneyText(v) + ' TND';
  protected readonly id = (b: Bill) => key(b.id);
  private readonly read = (b: Bill) => readNumber(this.typed()[key(b.id)] ?? '') ?? 0;
  /** In millimes: 0,1 + 0,2 must be 0,3. */
  protected readonly total = computed(() => this.bills().reduce((n, b) => n + Math.round((this.read(b) || 0) * 1000), 0) / 1000);
  protected readonly rest = computed(() => Math.round(((this.receipt()?.amount ?? 0) - this.total()) * 1000) / 1000);
  protected readonly problem = computed(() => {
    for (const b of this.bills()) {
      const v = this.read(b);
      if (Number.isNaN(v) || v < 0) return `${billName(b.number)} : écrivez un montant comme 1 500,500.`;
      if (v > b.amount) return `${billName(b.number)} ne peut pas recevoir plus que ${this.money(b.amount)}.`;
    }
    return this.rest() < 0 ? 'Le total placé dépasse l\'encaissement.' : '';
  });

  /** T65 (AA9): a receipt that is the retention pays no bill; touched again, it can go back to the bills. */
  protected mark(yes: boolean): void {
    this.busy.set(true);
    this.coming.mark(this.market, this.receipt()!.id, yes).subscribe({
      next: () => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: yes ? 'Retenue de garantie rendue' : 'Cet encaissement paie les décomptes' }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 8000 }); },
    });
  }

  show(d: Detail, r: Receipt): void {
    if (r.state === 'RETENTION') {
      this.market = d.market.id;
      this.receipt.set(r);
      void this.asker.ask({ title: 'Retenue de garantie rendue', text: 'Cet encaissement est la retenue de garantie. Voulez-vous plutôt qu\'il paie les décomptes ?', yes: 'Oui, il paie les décomptes', no: 'Non, garder' })
        .then(yes => { if (yes) this.mark(false); });
      return;
    }
    this.canMark.set((d.account?.retentionKept ?? 0) > 0 && r.state !== 'OPENING');
    const now = d.life!.receipts.find(x => x.id === r.id);
    this.market = d.market.id;
    this.receipt.set(r);
    this.bills.set(d.life!.bills.filter(b => b.amount > 0));
    this.typed.set(Object.fromEntries((now?.places ?? []).map(p => [key(p.billId), String(p.amount).replace('.', ',')])));
    this.chosen.set(!!now?.chosen);
    this.dirty.set(false);
    this.open.set(true);
  }

  protected type(b: Bill, v: string): void { this.typed.update(t => ({ ...t, [key(b.id)]: v })); this.dirty.set(true); }

  protected save(automatic: boolean): void {
    const places = automatic ? [] : this.bills().map(b => ({ billId: b.id, amount: this.read(b) })).filter(p => p.amount > 0);
    this.busy.set(true);
    this.api.place(this.market, this.receipt()!.id!, places).subscribe({
      next: () => {
        this.busy.set(false);
        this.dirty.set(false);
        this.open.set(false);
        this.msgs.add({ severity: 'success', summary: automatic ? 'Calcul automatique rétabli' : 'Choix enregistré' });
        this.saved.emit();
      },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 8000 }); },
    });
  }
}
