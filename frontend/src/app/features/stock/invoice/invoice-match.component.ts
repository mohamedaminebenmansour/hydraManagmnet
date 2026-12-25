import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Facture } from '@app/core/models/stock.model';
import { ControlPoint } from '@app/core/services/control.service';
import { serverCode, serverMessage } from '@app/core/services/bank.service';
import { PurchaseService } from '@app/core/services/purchase.service';
import { ControlPointsComponent } from '@app/shared/control-points.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { Match, MatchApi, qtyText } from './match.api';

/**
 * T23 (D157): the lines of the invoice beside what was received and ordered, and the decision under them.
 * Nothing differs: one click. Something differs: the reason first, and the person who pays reads it.
 */
@Component({
  selector: 'app-invoice-match',
  imports: [DatePipe, ButtonComponent, ControlPointsComponent, ErrorComponent, FieldComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './invoice-match.component.html',
  styleUrl: './invoice-match.component.scss',
})
export class InvoiceMatchComponent {
  readonly invoice = input.required<Facture>();
  readonly mayValidate = input(false);
  /** Anything that changes the checks of this invoice: read them again. */
  readonly version = input<unknown>();
  /** T155: other checks answered by the same reason (the situation of a subcontractor). */
  readonly more = input<readonly ControlPoint[]>([]);
  readonly validated = output<Facture>();

  private readonly api = inject(MatchApi);
  private readonly purchase = inject(PurchaseService);
  protected readonly match = signal<Match | null>(null);
  protected readonly failed = signal(false);
  protected readonly reason = signal('');
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly refused = signal('');
  protected readonly money = moneyText;
  protected readonly qty = qtyText;

  private readonly id = computed(() => this.invoice().id);
  protected readonly draft = computed(() => this.invoice().status === 'DRAFT');
  /** Without any line of an order there is nothing to compare: two columns would only be empty. */
  protected readonly compares = computed(() => this.match()?.lines.some(l => l.line.linked) ?? false);
  protected readonly whole = computed(() => this.match()?.gaps ?? []);
  protected readonly hard = computed(() => [...this.whole(), ...(this.match()?.lines.flatMap(l => l.gaps) ?? [])].filter(g => !g.soft).length);
  protected readonly points = computed(() => [...this.more(), ...(this.match()?.points ?? [])]);
  protected readonly stopped = computed(() => this.points().some(p => p.mode === 'BLOCK'));
  /** One reason answers both: the gap, and the check of the company. */
  protected readonly pointAsks = computed(() => this.points().some(p => p.mode === 'REASON'));
  protected readonly short = computed(() => (this.match()?.needs === 'REASON' || this.pointAsks()) && this.reason().trim().length < 5);

  constructor() {
    effect(() => { this.id(); this.version(); untracked(() => this.load()); });
  }

  protected load(): void {
    const id = this.id();
    this.failed.set(false);
    this.api.of(id).subscribe({
      next: m => { if (this.id() === id) this.match.set(m); },
      error: () => { if (this.id() === id) { this.match.set(null); this.failed.set(true); } },
    });
  }

  protected validate(): void {
    if (this.busy()) return;
    this.tried.set(true);
    this.refused.set('');
    if (this.short()) return document.getElementById(this.pointAsks() ? 'cp-reason' : 'm-why')?.focus();
    this.busy.set(true);
    this.purchase.validateFacture(this.id(), this.reason().trim() || null, this.invoice().edition).subscribe({
      next: f => { this.busy.set(false); this.validated.emit(f); this.load(); },
      error: err => {
        this.busy.set(false);
        // The gaps are already listed above: the server's sentence would say them a second time.
        const code = serverCode(err);
        this.refused.set(code === 'MATCH_REASON_REQUIRED' ? 'Écrivez pourquoi la facture est validée malgré les écarts ci-dessus.'
          : code === 'MATCH_BLOCKED' ? 'Les écarts ci-dessus demandent l\'accord du gérant.'
          : serverMessage(err, "La facture n'a pas pu être validée. Réessayez."));
        this.load();   // a delivery or another invoice may have changed the comparison
      },
    });
  }
}
