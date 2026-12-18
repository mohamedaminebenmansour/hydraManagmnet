import { ChangeDetectionStrategy, Component, OnChanges, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { BankService } from '@app/core/services/bank.service';
import { BankAccountSummary } from '@app/core/models/bank.model';
import { formatAmount, formatDate } from '@app/core/models/cash.model';
import { BankImportDialogComponent } from './bank-import-dialog.component';

/**
 * V1.2 — on a bank account page: Solde banque (date of the last statement) · Solde HYDRA at that date · Écart ·
 * À expliquer by age, « Importer un relevé » and the link to the lines. Shown with BANK_RECONCILE only.
 */
@Component({
  selector: 'app-bank-account-card',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, ButtonModule, BankImportDialogComponent],
  template: `
    @if (can) {
      <section class="bac" aria-label="Rapprochement bancaire">
        <div class="bac-head">
          <h2><i class="pi pi-building-columns" aria-hidden="true"></i> Rapprochement bancaire</h2>
          <button pButton label="Importer un relevé" icon="pi pi-upload" (click)="importVisible.set(true)"></button>
        </div>
        @if (s(); as s) {
          <div class="bac-cards">
            <div class="bac-card">
              <div class="bac-label">Solde banque @if (s.statementDate) { au {{ date(s.statementDate) }} }</div>
              <div class="bac-value">{{ s.bankBalance == null ? '—' : fmt(s.bankBalance) }}</div>
            </div>
            <div class="bac-card">
              <div class="bac-label">Solde HYDRA à la même date</div>
              <div class="bac-value">{{ s.hydraBalance == null ? '—' : fmt(s.hydraBalance) }}</div>
            </div>
            <div class="bac-card" [class.bad]="(s.gap ?? 0) !== 0" [class.good]="s.gap === 0">
              <div class="bac-label">
                <i class="pi" [class.pi-check-circle]="s.gap === 0" [class.pi-exclamation-triangle]="(s.gap ?? 0) !== 0" aria-hidden="true"></i>
                Écart
              </div>
              <div class="bac-value">{{ s.gap == null ? '—' : fmt(s.gap) }}</div>
            </div>
            <a class="bac-card link" [routerLink]="'/tresorerie/a-expliquer'" [queryParams]="{ potId: s.potId }">
              <div class="bac-label">À expliquer</div>
              <div class="bac-value">{{ s.unexplained }} · {{ fmt(s.unexplainedTotal) }}</div>
              <small>&lt; 30 j : {{ s.age0to30 }} · 31–90 j : {{ s.age31to90 }} · &gt; 90 j : {{ s.ageOver90 }}</small>
            </a>
          </div>
        } @else {
          <p class="bac-empty">Aucun relevé importé pour ce compte.</p>
        }
        <app-bank-import-dialog [potId]="potId()" [(visible)]="importVisible" (imported)="load()" />
      </section>
    }
  `,
  styles: [`
    .bac { border: 1px solid #e2e8f0; border-radius: 12px; padding: 12px 14px; margin: 12px 0; background: #fff; }
    .bac-head { display: flex; justify-content: space-between; align-items: center; gap: 8px; flex-wrap: wrap; }
    .bac-head h2 { font-size: 16px; margin: 0; display: flex; gap: 8px; align-items: center; }
    .bac-cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 10px; margin-top: 10px; }
    .bac-card { border: 1px solid #e2e8f0; border-radius: 10px; padding: 10px 12px; color: inherit; text-decoration: none; }
    .bac-card.good { border-color: #86efac; background: #f0fdf4; }
    .bac-card.bad { border-color: #fca5a5; background: #fef2f2; color: #991b1b; }
    .bac-card.link:hover { border-color: #2563eb; }
    .bac-label { font-size: 12px; color: #64748b; display: flex; gap: 4px; align-items: center; }
    .bac-value { font-size: 18px; font-weight: 700; }
    .bac-card small { color: #64748b; font-size: 11px; }
    .bac-empty { color: #64748b; margin: 8px 0 0; }
  `],
})
export class BankAccountCardComponent implements OnChanges {
  potId = input.required<string>();

  private bank = inject(BankService);
  private auth = inject(AuthService);

  can = this.auth.can(PERM.BANK_RECONCILE);
  s = signal<BankAccountSummary | null>(null);
  importVisible = signal(false);
  fmt = (a: number) => formatAmount(a);
  date = formatDate;

  ngOnChanges(): void {
    this.load();
  }

  load(): void {
    if (!this.can) return;
    this.bank.accounts().subscribe({
      next: list => {
        const mine = list.find(a => a.potId === this.potId()) ?? null;
        this.s.set(mine && mine.statementDate ? mine : null);
      },
      error: () => this.s.set(null),
    });
  }
}
