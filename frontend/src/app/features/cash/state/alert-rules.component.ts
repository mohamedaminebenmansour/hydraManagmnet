import { ChangeDetectionStrategy, Component, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { forkJoin } from 'rxjs';
import { UserOptionDto } from '@app/core/models/user.model';
import { serverMessage } from '@app/core/services/bank.service';
import { UserService } from '@app/core/services/user.service';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ALERTS } from './alert-words';
import { AlertRule, AlertRules, StateApi } from './state.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** « Régler les alertes » (ORG_SETTINGS): minimum per account; for each alert: on or off, limit, who is warned. A small company changes nothing here. */
@Component({
  selector: 'app-alert-rules',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, MoneyInputComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Régler les alertes" [(open)]="open" [dirty]="dirty()">
      @if (failed()) { <hydra-error text="Impossible de lire les réglages." (retry)="load()" /> }
      @else if (form(); as f) {
        @if (f.minimums.length) {
          <h3>Minimum par compte, en TND</h3>
          <p>Vous êtes prévenu quand le solde descend dessous. Vide : pas d'alerte.</p>
          @for (m of f.minimums; track m.potId; let i = $index) {
            <div class="min"><label [for]="'m-' + i">{{ m.name }}</label><hydra-money-input placeholder="Aucun" [inputId]="'m-' + i" [value]="m.amount" (valueChange)="minimum(i, $event)" /></div>
          }
        }
        <h3>Alertes</h3>
        <p>Les valeurs proposées conviennent à la plupart des sociétés.</p>
        @for (r of f.rules; track r.code; let i = $index) {
          <section [class.off]="!r.active">
            <label class="on"><input type="checkbox" [checked]="r.active" (change)="set(i, { active: !r.active })" /><strong>{{ kinds[r.code].short }}</strong></label>
            <p [id]="'r-' + i">{{ kinds[r.code].rule }}</p>
            @if (r.active) {
              <div class="two">
                @if (kinds[r.code].unit; as unit) {
                  <label>{{ unit === 'jours' ? 'Jours' : 'Montant (TND)' }}
                    <input #n class="hy-input" type="number" inputmode="numeric" min="1" [value]="r.threshold ?? ''" [attr.aria-describedby]="'r-' + i"
                           [attr.aria-invalid]="wrong(r) || null" (input)="set(i, { threshold: n.value === '' ? null : +n.value })" /></label>
                }
                @if (r.code !== 'CASH_LIMIT') {
                  <label>Personne prévenue
                    <select #s class="hy-input" (change)="set(i, { userId: s.value || null })">
                      <option value="" [selected]="!r.userId">{{ auto(r) }}</option>
                      @for (u of people(); track u.id) { <option [value]="u.id" [selected]="u.id === r.userId">{{ u.fullName || u.email }}</option> }
                    </select></label>
                }
              </div>
              @if (wrong(r)) { <p class="bad" role="alert">{{ kinds[r.code].unit === 'jours' ? 'Entre 1 et 365 jours.' : 'Entre 1 et 1 000 000 TND.' }}</p> }
            }
          </section>
        }
      } @else { <hydra-loading shape="small" /> }
      <hydra-button foot kind="main" icon="ok" label="Enregistrer les réglages" [busy]="busy()" [disabled]="!form()" why="Les réglages arrivent." (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    h3 { margin: 0; font-size: var(--hy-text-l); }
    .min + h3 { margin-top: var(--hy-5); }
    p { margin: 2px 0 var(--hy-2); color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .min { display: grid; grid-template-columns: minmax(0, 1fr) 200px; align-items: center; gap: var(--hy-3); padding: var(--hy-1) 0; }
    section { padding: var(--hy-3) 0; border-top: 1px solid var(--hy-line); }
    .on { display: flex; align-items: center; gap: var(--hy-3); min-height: 32px; cursor: pointer; }
    .on input { width: 20px; height: 20px; margin: 0; accent-color: var(--hy-brand); }
    .off strong { color: var(--hy-ink-2); }
    .two { display: grid; grid-template-columns: 140px minmax(0, 1fr); gap: var(--hy-3); }
    .two label { display: grid; gap: var(--hy-1); min-width: 0; font-size: var(--hy-text-s); font-weight: 600; }
    .two label:only-child { grid-column: 1 / -1; }
    .bad { margin-top: var(--hy-1); color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 480px) { .min { grid-template-columns: minmax(0, 1fr) 150px; } .two { grid-template-columns: 90px minmax(0, 1fr); } }
  `,
})
export class AlertRulesComponent {
  readonly saved = output<void>();
  private readonly api = inject(StateApi);
  private readonly users = inject(UserService);
  private readonly msgs = inject(MessageService);
  protected readonly kinds = ALERTS;
  protected readonly open = signal(false);
  protected readonly form = signal<AlertRules | null>(null);
  protected readonly people = signal<UserOptionDto[]>([]);
  protected readonly dirty = signal(false);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);

  /** Read each time it opens: another person may have changed it. */
  show(): void {
    this.form.set(null);
    this.dirty.set(false);
    this.open.set(true);
    this.load();
  }

  protected load(): void {
    this.failed.set(false);
    forkJoin([this.api.rules(), this.users.options()]).subscribe({
      next: ([rules, people]) => { this.people.set(people); this.form.set(rules); },
      error: () => this.failed.set(true),
    });
  }

  protected auto(r: AlertRule): string {
    return r.code === 'NOT_COUNTED' || r.code === 'NO_PAPER' ? 'Automatique : responsable de la caisse' : 'Automatique : finance, sinon gérant';
  }

  protected wrong(r: AlertRule): boolean {
    const unit = ALERTS[r.code].unit, n = r.threshold;
    return r.active && !!unit && (n == null || n < 1 || n > (unit === 'jours' ? 365 : 1_000_000) || (unit === 'jours' && !Number.isInteger(n)));
  }

  protected set(i: number, change: Partial<AlertRule>): void {
    this.form.update(f => f && { ...f, rules: f.rules.map((r, x) => x === i ? { ...r, ...change } : r) });
    this.dirty.set(true);
  }

  protected minimum(i: number, amount: number | null): void {
    this.form.update(f => f && { ...f, minimums: f.minimums.map((m, x) => x === i ? { ...m, amount } : m) });
    this.dirty.set(true);
  }

  protected save(): void {
    const f = this.form();
    if (!f || f.rules.some(r => this.wrong(r))) return;
    this.busy.set(true);
    this.api.changeRules(f).subscribe({
      next: () => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.saved.emit(); this.msgs.add({ severity: 'success', summary: 'Réglages enregistrés' }); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }
}
