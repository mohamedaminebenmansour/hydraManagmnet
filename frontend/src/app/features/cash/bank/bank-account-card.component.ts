import { ChangeDetectionStrategy, Component, OnChanges, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { BankService } from '@app/core/services/bank.service';
import { BankAccountSummary } from '@app/core/models/bank.model';
import { formatAmount, formatDate } from '@app/core/models/cash.model';
import { BankImportDialogComponent } from './bank-import-dialog.component';
import { ButtonComponent } from '@app/shared/ui/button.component';

/**
 * V1.2 — on a bank account page: Solde banque (date of the last statement) · Solde HYDRA at that date · Écart ·
 * À expliquer by age, « Importer un relevé » and the link to the lines. Shown with BANK_RECONCILE only.
 */
@Component({
    selector: 'app-bank-account-card',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [ButtonComponent, RouterLink, BankImportDialogComponent],
    template: `
    @if (can) {
      <section class="bac" aria-label="Rapprochement bancaire">
        <div class="bac-head">
          <h2><i class="pi pi-building-columns" aria-hidden="true"></i> Rapprochement bancaire</h2>
          <hydra-button label="Importer un relevé" icon="upload" kind="main" (press)="importVisible.set(true)" />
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
    .bac { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); padding: var(--hy-3) 14px; margin: var(--hy-3) 0; background: var(--hy-surface); }
    .bac-head { display: flex; justify-content: space-between; align-items: center; gap: var(--hy-2); flex-wrap: wrap; }
    .bac-head h2 { font-size: var(--hy-text); margin: 0; display: flex; gap: var(--hy-2); align-items: center; }
    .bac-cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 10px; margin-top: 10px; }
    .bac-card { border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: 10px var(--hy-3); color: inherit; text-decoration: none; }
    .bac-card.good { border-color: var(--hy-ok); background: var(--hy-ok-soft); }
    .bac-card.bad { border-color: var(--hy-bad); background: var(--hy-bad-soft); color: var(--hy-bad); }
    .bac-card.link:hover { border-color: var(--hy-brand); }
    .bac-label { font-size: var(--hy-text-s); color: var(--hy-ink-2); display: flex; gap: var(--hy-1); align-items: center; }
    .bac-value { font-size: var(--hy-text-l); font-weight: 700; }
    .bac-card small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .bac-empty { color: var(--hy-ink-2); margin: var(--hy-2) 0 0; }
  `]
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
