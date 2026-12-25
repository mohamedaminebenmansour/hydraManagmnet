import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { AdvanceWayComponent } from './advance-way.component';
import { AdvancePage, AdvanceStep, AdvanceWay, SubcontractApi } from './subcontract.api';
import { advanceError, advanceText, readNumber } from './subcontract-words';

/**
 * T167 (docs/modules/subcontract/avance-reprise.md): « Avance » on the account of a subcontractor. HYDRA proposes what each situation repays; a person with the right
 * changes the rule or one amount, with a reason. The amounts are the server's.
 */
@Component({
  selector: 'app-sub-advance',
  imports: [AdvanceWayComponent, ButtonComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (page(); as p) {
      <section class="box" aria-label="Avance">
        <div class="head">
          <h2>Avance</h2>
          @if (p.canChange) { <hydra-button kind="quiet" icon="sign" label="Changer la reprise" (press)="openWay()" /> }
        </div>
        <p>{{ sentence() }}</p>
        @if (p.reason) { <p class="hint">Motif : {{ p.reason }}</p> }
        @if (p.steps.length && p.given > 0) {
          <ul>
            @for (s of p.steps; track s.attachmentId) {
              <li>
                <span class="what">Situation n°{{ s.number }}
                  @if (s.said !== null) { <small>Changé : {{ s.reason }}. HYDRA proposait {{ money(s.proposed) }}.</small> }
                  @else if (!s.taken) { <small>Rien à reprendre.</small> }</span>
                <span class="amount">{{ money(s.taken) }}<small>encore ouverte : {{ money(s.open) }}</small></span>
                @if (p.canChange && s.taken + s.open > 0) { <hydra-button kind="quiet" icon="sign" [label]="'Changer n°' + s.number" (press)="openStep(s)" /> }
              </li>
            }
            @if (p.atEnd) { <li><span class="what">Fin des travaux<small>Le travail qui reste ne couvre pas plus.</small></span><span class="amount">{{ money(p.atEnd) }}</span></li> }
          </ul>
        }
      </section>
    }
    <hydra-panel title="Reprise de l'avance" [(open)]="wayOpen">
      <div class="form">
        <app-advance-way [(way)]="way" [(value)]="value" [tried]="tried()" />
        @if (page()?.askReason) {
          <p class="hint">Le contrat est déjà signé ou commencé : le reste à payer change tout de suite, sur toutes les pages.</p>
          <hydra-field label="Motif" for="ad-why" [error]="tried() && reason().trim().length < 3 ? 'Écrivez le motif.' : null" help="Par exemple : écrit dans le contrat, article 6.">
            <input #m id="ad-why" class="hy-input" maxlength="300" [value]="reason()" (input)="reason.set(m.value)" />
          </hydra-field>
        }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="saveWay()" />
    </hydra-panel>
    <hydra-panel [title]="'Reprise de la situation n°' + (step()?.number ?? '')" [(open)]="stepOpen">
      @if (step(); as s) {
        <div class="form">
          <p>HYDRA propose {{ money(s.proposed) }}. Au plus : {{ money(s.taken + s.open) }}.</p>
          <hydra-field label="Montant repris (TND)" for="ad-amount" [error]="tried() && amountWrong() ? 'Écrivez un montant entre 0 et ' + money(s.taken + s.open) + '.' : null">
            <input #a id="ad-amount" class="hy-input num" inputmode="decimal" [value]="value()" (input)="value.set(a.value)" />
          </hydra-field>
          <hydra-field label="Motif" for="ad-step-why" [error]="tried() && reason().trim().length < 3 ? 'Écrivez le motif.' : null">
            <input #n id="ad-step-why" class="hy-input" maxlength="300" [value]="reason()" (input)="reason.set(n.value)" />
          </hydra-field>
        </div>
      }
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="saveStep()" />
      @if (step()?.said !== null) { <hydra-button foot kind="quiet" icon="redo" label="Revenir à la proposition" [busy]="busy()" (press)="back()" /> }
    </hydra-panel>
  `,
  styles: `
    .box { margin-top: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-2); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: var(--hy-1) 0; }
    .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    small { display: block; }
    ul { margin: var(--hy-2) 0 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-4); padding: var(--hy-2) 0; border-top: 1px solid var(--hy-line); }
    .what { flex: 1 1 12rem; }
    .amount { margin-left: auto; text-align: right; font-variant-numeric: tabular-nums; }
    .form { display: grid; gap: var(--hy-4); }
  `,
})
export class SubAdvanceComponent {
  private readonly api = inject(SubcontractApi);
  private readonly msgs = inject(MessageService);
  readonly contract = input.required<string>();
  /** The version of the contract: another one reads the page again. */
  readonly version = input.required<unknown>();
  readonly saved = output<void>();

  protected readonly money = (v: number) => moneyText(v) + ' TND';
  protected readonly page = signal<AdvancePage | null>(null);
  protected readonly wayOpen = signal(false);
  protected readonly stepOpen = signal(false);
  protected readonly step = signal<AdvanceStep | null>(null);
  protected readonly way = signal<AdvanceWay>('ONCE');
  protected readonly value = signal('');
  protected readonly reason = signal('');
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly sentence = computed(() => {
    const p = this.page()!, how = advanceText(p.way);
    if (p.way.way === 'ONCE') return 'Reprise en une fois : tout ce qu\'il a reçu se déduit dès le premier travail.';
    if (!p.given) return `Aucune avance donnée. Le contrat dit : ${how}.`;
    return `Donnée ${this.money(p.given)}, déjà reprise ${this.money(p.repaid)}, encore ouverte ${this.money(p.open)} (${how}).`;
  });
  protected readonly amountWrong = computed(() => { const v = readNumber(this.value()), s = this.step(); return v == null || v < 0 || !s || v > s.taken + s.open; });

  constructor() {
    effect(() => { this.version(); this.api.advance(this.contract()).subscribe({ next: p => this.page.set(p), error: () => this.page.set(null) }); });
  }

  protected openWay(): void {
    const w = this.page()!.way;
    this.way.set(w.way);
    this.value.set(String(w.share ?? w.fixed ?? '').replace('.', ','));
    this.start();
    this.wayOpen.set(true);
  }

  protected openStep(s: AdvanceStep): void {
    this.step.set(s);
    this.value.set(String(s.taken).replace('.', ','));
    this.start();
    this.stepOpen.set(true);
  }

  private start(): void { this.reason.set(''); this.tried.set(false); }

  protected saveWay(): void {
    this.tried.set(true);
    const p = this.page()!, way = this.way(), v = readNumber(this.value()), why = this.reason().trim();
    if (advanceError(way, v) || (p.askReason && why.length < 3)) return;
    this.send(this.api.changeAdvance(this.contract(), { way, share: way === 'SHARE' ? v : null, fixed: way === 'FIXED' ? v : null, reason: why || null, version: p.version }));
  }

  protected saveStep(): void {
    this.tried.set(true);
    if (this.amountWrong() || this.reason().trim().length < 3) return;
    this.send(this.api.sayAdvance(this.step()!.attachmentId, { amount: readNumber(this.value()), reason: this.reason().trim() }));
  }

  protected back(): void { this.send(this.api.sayAdvance(this.step()!.attachmentId, { amount: null, reason: null })); }

  private send(call: ReturnType<SubcontractApi['sayAdvance']>): void {
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); this.wayOpen.set(false); this.stepOpen.set(false); this.msgs.add({ severity: 'success', summary: 'Reprise enregistrée' }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Reprise non enregistrée', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}
