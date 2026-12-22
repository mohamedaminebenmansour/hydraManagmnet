import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { switchMap, of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { CashPot, balanceText } from '@app/core/models/cash.model';
import { PERM } from '@app/core/permissions';
import { CashService } from '@app/core/services/cash.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';

/** The cash box of the chantier and its two actions. The money form is the one form of HYDRA (T71): it opens above this page. */
@Component({
  selector: 'app-site-cash',
  imports: [ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (pot(); as p) {
      <div class="box">
        <hydra-icon name="money" />
        <p><span>Caisse du chantier</span><strong>{{ text() }}</strong></p>
        <hydra-button label="Payer" icon="pay" kind="main" link="/tresorerie/operations/new" [params]="{ fromPotId: p.id, projectId: siteId(), type: 'OUT' }" />
        <hydra-button label="Encaisser" icon="receive" link="/tresorerie/operations/new" [params]="{ toPotId: p.id, projectId: siteId(), type: 'IN' }" />
        <hydra-button label="Voir la caisse" icon="open" kind="quiet" [link]="'/tresorerie/caisses/' + p.id" />
      </div>
    }
  `,
  styles: `
    .box { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l);
      background: var(--hy-surface); }
    p { display: grid; flex: 1 1 200px; margin: 0; }
    p span { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    strong { font-size: var(--hy-text-l); font-variant-numeric: tabular-nums; }
  `,
})
export class SiteCashComponent implements OnInit {
  private readonly cash = inject(CashService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly auth = inject(AuthService);
  readonly siteId = input.required<string>();
  protected readonly pot = signal<CashPot | null>(null);
  protected readonly text = signal('Lecture…');

  ngOnInit(): void {
    // The server opens the box of a chantier only for who may prepare an operation.
    if (!this.auth.can(PERM.CASH_READ) || !this.auth.can(PERM.CASH_DRAFT)) return;
    this.cash.ensureProjectPot(this.siteId()).pipe(
      switchMap(pot => { this.pot.set(pot); return pot ? this.cash.getBalance(pot.id) : of(undefined); }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(b => this.text.set(balanceText(b)));
  }
}
