import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { PERM } from '@app/core/permissions';
import { AuthService } from '@app/core/auth.service';
import { serverMessage } from '@app/core/services/bank.service';
import { dateText } from '@app/shared/forms/date-text';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { CardFormComponent } from './card-form.component';
import { Delay, DelayApi, OrderKind, OrderRow, Stop, StopOptions } from './delay.api';
import { CLOCK_TONE, ORDERS, STOP_STATES, clockText, clockWhy, days, orderEffect, orderText, shown, stopNext, stopPeriod, tunisToday } from './delay-words';
import { OrderFormComponent } from './order-form.component';
import { StopFormComponent } from './stop-form.component';
import { StopPanelComponent } from './stop-panel.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T94, tab « Délai » of a market: the end of the contract first, then the papers that made it, then the stops. */
@Component({
  selector: 'app-delay-tab',
  imports: [LoadingComponent, ButtonComponent, CardFormComponent, DateInputComponent, ErrorComponent, FieldComponent, IconComponent, OrderFormComponent, PanelComponent, StatusComponent, StopFormComponent, StopPanelComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './delay-tab.component.html',
  styleUrl: './delay-tab.component.scss',
})
export class DelayTabComponent {
  readonly market = input.required<string>();
  readonly project = input('');
  readonly changed = output<void>();
  protected readonly api = inject(DelayApi);
  private readonly msgs = inject(MessageService);
  protected readonly letters = inject(AuthService).can(PERM.LETTER_WRITE);
  protected readonly card = viewChild.required(CardFormComponent);
  protected readonly order = viewChild.required(OrderFormComponent);
  protected readonly stopForm = viewChild.required(StopFormComponent);
  protected readonly panel = viewChild.required(StopPanelComponent);

  protected readonly data = signal<Delay | null>(null);
  protected readonly options = signal<StopOptions | null>(null);
  protected readonly failed = signal(false);
  protected readonly tones = CLOCK_TONE;
  protected readonly orders = ORDERS;
  protected readonly states = STOP_STATES;
  protected readonly day = dateText;
  protected readonly clock = clockText;
  protected readonly why = clockWhy;
  protected readonly paper = orderText;
  protected readonly effect = orderEffect;
  protected readonly period = stopPeriod;
  protected readonly next = stopNext;
  protected readonly count = days;
  protected readonly money = (v: number | null) => moneyText(v ?? 0) + ' TND';
  /** An order cancelled, or its reserves: a small window. */
  protected readonly asking = signal<{ order: OrderRow; what: 'cancel' | 'reserves' } | null>(null);
  protected readonly window = signal(false);
  protected readonly text = signal('');
  protected readonly on = signal('');
  protected readonly busy = signal(false);

  protected readonly today = tunisToday();
  /** What a new paper most often says now. */
  protected readonly likely = computed<OrderKind>(() => { const s = this.data()?.clock.state; return s === 'NOT_STARTED' || s === 'NO_DELAY' ? 'START' : s === 'STOPPED' ? 'RESTART' : 'EXTENSION'; });
  protected readonly canDeclare = computed(() => !!this.options()?.projects.some(p => p.id === this.project()));
  protected readonly facts = computed<[string, string][]>(() => {
    const d = this.data(), c = d?.card;
    if (!d || !c?.saved) return [];
    const out: [string, string][] = [
      ['Délai', c.delayValue ? `${c.delayValue} ${c.delayUnit === 'MONTH' ? 'mois' : 'jours'}, dès ${c.startRule === 'SAME_DAY' ? 'le jour de l\'ordre' : 'le lendemain de l\'ordre'}` : 'à saisir'],
      ['Pénalité', `${shown(c.penaltyRate)} ‰ par jour, au plus ${shown(c.penaltyCap)} %` + (d.amount ? `, sur ${this.money(d.amount)}` : '')],
      ['Demander un arrêt', `dans les ${days(c.requestDays)}, réponse en ${days(c.answerDays)}`],
      ['Sous-traitants', c.subApproval ? 'à faire accepter par le client' : 'sans accord du client'],
    ];
    if (c.journalRequired) out.push(['Preuve demandée', 'journal de chantier']);
    if (c.rainMm || c.windKmh) out.push(['Seuils météo', [c.rainMm ? `pluie ${shown(c.rainMm)} mm` : '', c.windKmh ? `vent ${shown(c.windKmh)} km/h` : ''].filter(Boolean).join(', ')]);
    if (c.guaranteePercent) out.push(['Cautionnement', `${shown(c.guaranteePercent)} %` + (c.guaranteeDays ? `, dans les ${days(c.guaranteeDays)}` + (c.notifiedOn ? ` après le ${dateText(c.notifiedOn)}` : '') : '')]);
    if (c.offerOn) out.push(['Offre remise le', dateText(c.offerOn)]);
    if (c.advancePercent) out.push(['Avance prévue', `${shown(c.advancePercent)} %`]);
    if (c.finishedOn) out.push(['Réception provisoire', dateText(c.finishedOn)]);
    if (c.billPapers) out.push(['Pièces du décompte', c.billPapers]);
    if (c.note) out.push(['Note', c.note]);
    return out;
  });

  constructor() {
    effect(() => { this.market(); untracked(() => this.load()); });
    this.api.options().subscribe({ next: o => this.options.set(o), error: () => this.options.set(null) });
  }

  protected load(): void {
    this.failed.set(false);
    this.api.read(this.market()).subscribe({ next: d => this.data.set(d), error: () => { this.data.set(null); this.failed.set(true); } });
  }

  protected saved(): void { this.load(); this.changed.emit(); }

  protected accept(s: Stop): void { this.order().show(this.market(), 'EXTENSION', this.data()!.stops, s.id); }

  protected ask(order: OrderRow, what: 'cancel' | 'reserves'): void { this.asking.set({ order, what }); this.text.set(''); this.on.set(order.reservedOn ?? this.today); this.window.set(true); }

  protected answer(clear = false): void {
    const a = this.asking();
    if (!a || this.busy()) return;
    this.busy.set(true);
    (a.what === 'cancel' ? this.api.cancelOrder(this.market(), a.order.id, this.text().trim()) : this.api.reserves(this.market(), a.order.id, clear ? null : this.on())).subscribe({
      next: () => { this.busy.set(false); this.window.set(false); this.msgs.add({ severity: 'success', summary: a.what === 'cancel' ? 'Ordre annulé' : clear ? 'Noté : pas de réserves' : 'Réserves enregistrées' }); this.saved(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 9000 }); },
    });
  }
}
