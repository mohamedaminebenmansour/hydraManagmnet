import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { CashService } from '@app/core/services/cash.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { IconName } from '@app/shared/ui/icons';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { FlowApi, FlowLine, FlowPath, Step } from './flow.api';
import { PaymentSourceComponent } from '../source/payment-source.component';
import { day, stepWords, todoText } from './flow-rows';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const ICONS: Record<Step['kind'], IconName> = { ORDER: 'buy', INVOICE: 'document', VOUCHER: 'sign', PARTY: 'person', BANK: 'bank', BOX: 'money', REVERSAL: 'redo' };

/** « Suivre ce paiement » (T28, MT9): the papers and the accounts it went through. Only links that exist; nothing is guessed. */
@Component({
  selector: 'app-flow-path',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, IconComponent, MoneyComponent, PanelComponent, PaymentSourceComponent, RouterLink, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Suivre ce paiement" [(open)]="open">
      @if (line(); as l) {
        <h3>{{ l.label || 'Opération' }}</h3>
        <p class="amount"><hydra-money [value]="path()?.amount ?? l.amount" [unit]="true" /></p>
        <p class="soft">{{ facts() }}</p>
        @if (l.shared) { <p class="note"><hydra-icon name="info" /><span>Ce paiement est partagé. La ligne que vous avez ouverte compte pour <hydra-money [value]="l.amount" [unit]="true" />.</span></p> }
        @if (l.todo.length) { <p class="note wait"><hydra-icon name="late" /><span>{{ missing() }}</span></p> }
        @if (l.branch === 'OUT' && open()) { <app-payment-source [movementId]="l.movementId" (saved)="saved.emit()" /> }
        @if (failed()) { <hydra-error text="Impossible de charger le chemin." (retry)="load()" /> }
        @if (path(); as p) {
          <ol>
            @for (s of steps(); track $index) {
              <li [class.sure]="s.state?.tone === 'ok'">
                <span class="dot"><hydra-icon [name]="s.icon" /></span>
                <div class="body">
                  <small>{{ s.what }}</small>
                  @if (s.link) { <a [routerLink]="s.link" (click)="open.set(false)">{{ s.title }}</a> } @else { <strong>{{ s.title }}</strong> }
                  @if (s.state; as st) { <hydra-status [tone]="st.tone" [label]="st.label" /> } @else if (s.day) { <em>{{ s.day }}</em> }
                </div>
                @if (s.amount != null) { <hydra-money [value]="s.amount" [signed]="s.account" /> }
              </li>
            }
          </ol>
          @if (p.mixed) { <p class="note"><hydra-icon name="info" /><span>Dans une caisse, l'argent se mélange : on ne peut pas dire de quel versement vient ce paiement.</span></p> }
        } @else if (!failed()) { <hydra-loading shape="small" /> }
      }
      <div foot>@if (line(); as l) { <hydra-button label="Ouvrir l'opération" icon="open" [link]="'/tresorerie/operations/' + l.movementId" (press)="open.set(false)" /> }</div>
    </hydra-panel>
  `,
  styles: `
    h3 { margin: 0; font-size: var(--hy-text-l); overflow-wrap: anywhere; }
    p { margin: 0; } .amount { margin-top: var(--hy-1); font-size: var(--hy-title); font-weight: 700; line-height: 1.2; } .soft { color: var(--hy-ink-2); }
    .note { display: flex; gap: var(--hy-2); margin-top: var(--hy-3); padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-ground); }
    .note hydra-icon { margin-top: 3px; color: var(--hy-ink-2); } .wait { background: var(--hy-wait-soft); } .wait hydra-icon { color: var(--hy-wait); }
    ol { margin: var(--hy-5) 0 0; padding: 0; list-style: none; }
    li { position: relative; display: flex; align-items: flex-start; gap: var(--hy-3); padding-bottom: var(--hy-5); font-weight: 600; }
    li:last-child { padding-bottom: 0; }
    li:not(:last-child)::before { content: ''; position: absolute; top: 40px; bottom: 0; left: 19px; width: 2px; background: var(--hy-line); }
    .dot { display: grid; flex: none; place-items: center; width: 40px; height: 40px; border-radius: 50%; background: var(--hy-ground); color: var(--hy-ink-2); }
    .sure .dot { background: var(--hy-ok-soft); color: var(--hy-ok); }
    .body { display: grid; flex: 1; justify-items: start; gap: 2px; min-width: 0; overflow-wrap: anywhere; }
    small, em { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-style: normal; font-weight: 400; }
    a { color: var(--hy-brand-strong); } a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    li > hydra-money { margin-top: 18px; }
  `,
})
export class FlowPathComponent {
  readonly line = input<FlowLine | null>(null);
  readonly open = model(false);
  /** T57: a document or a reason was added: the list behind may change. */
  readonly saved = output<void>();

  private readonly api = inject(FlowApi);
  private readonly auth = inject(AuthService);
  private readonly cash = inject(CashService);
  protected readonly path = signal<FlowPath | null>(null);
  protected readonly failed = signal(false);
  private pending: Subscription | null = null;

  protected readonly facts = computed(() => {
    const l = this.line();
    return l ? [day(l.date), l.number, l.projectName, l.nature].filter(Boolean).join(' · ') : '';
  });
  protected readonly missing = computed(() => todoText(this.line()?.todo ?? []));
  protected readonly steps = computed(() => (this.path()?.steps ?? []).map(s => ({
    ...stepWords(s, this.path()!.branch), icon: ICONS[s.kind], title: s.title, amount: s.amount, day: day(s.date), link: this.linkOf(s), account: s.kind === 'BANK' || s.kind === 'BOX',
  })));

  constructor() {
    effect(() => { if (this.open() && this.line()) untracked(() => this.load()); });
  }

  protected load(): void {
    this.pending?.unsubscribe();
    this.path.set(null);
    this.failed.set(false);
    this.pending = this.api.path(this.line()!.movementId).subscribe({ next: p => this.path.set(p), error: () => this.failed.set(true) });
  }

  /** A link only to a page this person may open. */
  private linkOf(s: Step): string | null {
    switch (s.kind) {
      case 'ORDER': return this.auth.can(PERM.PURCHASE_READ) ? `/stock/commandes/${s.id}` : null;
      case 'INVOICE': return this.auth.can(PERM.INVOICE_READ) ? `/stock/factures/${s.id}` : null;
      case 'BANK': case 'BOX': return this.cash.visiblePots().some(p => p.id === s.id) ? `/tresorerie/caisses/${s.id}` : null;
      case 'PARTY': return `/tresorerie/parties/${s.id}`;
      case 'REVERSAL': return `/tresorerie/operations/${s.id}`;
      default: return null;
    }
  }
}
