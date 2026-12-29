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
import { CheckApi, CheckRule } from './check.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** « Régler les contrôles » (ORG_SETTINGS): each control on or off, its limit, who follows it. The defaults suit a small company. */
@Component({
  selector: 'app-check-rules',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, MoneyInputComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Régler les contrôles" [(open)]="open" [dirty]="dirty()">
      @if (failed()) { <hydra-error text="Impossible de lire les réglages." (retry)="load()" /> }
      @else if (rules(); as all) {
        <p>Les valeurs proposées conviennent à la plupart des sociétés.</p>
        @for (r of all; track r.code; let i = $index) {
          <section [class.off]="!r.active">
            <label class="on"><input type="checkbox" [checked]="r.active" (change)="set(i, { active: !r.active })" /><strong>{{ r.question }}</strong></label>
            @if (r.active) {
              @if (r.limitWords) {
                <label [for]="'cr-' + r.code">{{ r.limitWords }} (TND)</label>
                <hydra-money-input [inputId]="'cr-' + r.code" [value]="r.limit" [invalid]="wrong(r)" (valueChange)="set(i, { limit: $event })" />
                @if (wrong(r)) { <p class="bad" role="alert">Écrivez un montant entre 0,001 et 1 000 000 TND.</p> }
              }
              <label [for]="'cp-' + r.code">Personne qui suit ce contrôle</label>
              <select #s class="hy-input" [id]="'cp-' + r.code" (change)="set(i, { userId: s.value || null })">
                <option value="" [selected]="!r.userId">Automatique : qui valide les paiements</option>
                @for (u of people(); track u.id) { <option [value]="u.id" [selected]="u.id === r.userId">{{ u.fullName || u.email }}</option> }
              </select>
              <label class="on"><input type="checkbox" [checked]="r.blocksMonth" (change)="set(i, { blocksMonth: !r.blocksMonth })" />Un écart ouvert empêche de clôturer le mois</label>
            }
          </section>
        }
      } @else { <hydra-loading shape="small" /> }
      <hydra-button foot kind="main" icon="ok" label="Enregistrer les réglages" [busy]="busy()" [disabled]="!rules()" why="Les réglages arrivent." (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    p { margin: 0 0 var(--hy-2); color: var(--hy-ink-2); }
    section { display: grid; gap: var(--hy-1); padding: var(--hy-4) 0; border-top: 1px solid var(--hy-line); }
    section > label:not(.on) { margin-top: var(--hy-2); font-size: var(--hy-text-s); font-weight: 600; }
    .on { display: flex; align-items: center; gap: var(--hy-3); min-height: 32px; cursor: pointer; }
    .on input { flex: none; width: 20px; height: 20px; margin: 0; accent-color: var(--hy-brand); }
    .off strong { color: var(--hy-ink-2); }
    .bad { margin: 0; color: var(--hy-bad); font-weight: 600; }
  `,
})
export class CheckRulesComponent {
  readonly saved = output<void>();
  private readonly api = inject(CheckApi);
  private readonly users = inject(UserService);
  private readonly msgs = inject(MessageService);
  protected readonly open = signal(false);
  protected readonly rules = signal<CheckRule[] | null>(null);
  protected readonly people = signal<UserOptionDto[]>([]);
  protected readonly dirty = signal(false);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);

  /** Read each time it opens: another person may have changed it. */
  show(): void {
    this.rules.set(null);
    this.dirty.set(false);
    this.open.set(true);
    this.load();
  }

  protected load(): void {
    this.failed.set(false);
    forkJoin([this.api.rules(), this.users.options()]).subscribe({
      next: ([rules, people]) => { this.people.set(people); this.rules.set(rules); },
      error: () => this.failed.set(true),
    });
  }

  protected wrong(r: CheckRule): boolean {
    return r.active && !!r.limitWords && (r.limit == null || r.limit <= 0 || r.limit > 1_000_000);
  }

  protected set(i: number, change: Partial<CheckRule>): void {
    this.rules.update(all => all && all.map((r, x) => x === i ? { ...r, ...change } : r));
    this.dirty.set(true);
  }

  protected save(): void {
    const all = this.rules();
    if (!all || this.busy() || all.some(r => this.wrong(r))) return;
    this.busy.set(true);
    this.api.changeRules(all).subscribe({
      next: () => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.saved.emit(); this.msgs.add({ severity: 'success', summary: 'Réglages enregistrés' }); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }
}
