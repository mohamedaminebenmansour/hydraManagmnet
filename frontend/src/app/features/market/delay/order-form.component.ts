import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { DelayApi, OrderKind, Stop } from './delay.api';
import { ORDERS, days, stopPeriod, tunisToday, typed } from './delay-words';

/** T94 (DA2, DA3): a service order or an avenant, copied from the paper. It is the only thing that moves the end of the contract. */
@Component({
  selector: 'app-order-form',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, FileInputComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Ordre de service ou avenant" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <div class="two">
          <hydra-field label="Que dit le papier ?" for="so-kind">
            <select #k id="so-kind" class="hy-input" (change)="setKind($any(k.value))">
              @for (o of kinds; track o[0]) { <option [value]="o[0]" [selected]="o[0] === kind()">{{ o[1].label }}</option> }
            </select></hydra-field>
          <hydra-field label="Papier" for="so-paper">
            <select #p id="so-paper" class="hy-input" (change)="paper.set($any(p.value)); dirty.set(true)">
              <option value="OS" [selected]="paper() === 'OS'">Ordre de service (OS)</option><option value="AVENANT" [selected]="paper() === 'AVENANT'">Avenant</option></select></hydra-field>
          <hydra-field label="Numéro" for="so-number" [optional]="true"><input #n id="so-number" class="hy-input" maxlength="60" [value]="number()" (input)="number.set(n.value); dirty.set(true)" /></hydra-field>
          <hydra-field label="Daté du" for="so-dated" [error]="tried() && !dated() ? 'Indiquez la date écrite sur le papier.' : ''"><hydra-date-input inputId="so-dated" [value]="dated()" (valueChange)="setDated($event)" /></hydra-field>
          <hydra-field label="Reçu le" for="so-received" help="Le jour de votre signature." [error]="tried() ? receivedError() : ''">
            <hydra-date-input inputId="so-received" [value]="received()" (valueChange)="received.set($event); dirty.set(true)" /></hydra-field>
          @if (words().day) {
            <hydra-field [label]="words().day" for="so-effective" [error]="tried() && !effective() ? 'Indiquez ce jour.' : ''"><hydra-date-input inputId="so-effective" [value]="effective()" (valueChange)="effective.set($event); dirty.set(true)" /></hydra-field>
          }
          @if (kind() === 'EXTENSION') {
            <hydra-field label="Jours ajoutés" for="so-days" [error]="tried() ? daysError() : ''"><input #d id="so-days" class="hy-input num" inputmode="numeric" [value]="count()" (input)="count.set(d.value); dirty.set(true)" /></hydra-field>
          }
        </div>
        @if ((kind() === 'STOP' || kind() === 'EXTENSION') && stops().length) {
          <hydra-field label="Il accepte quel arrêt ?" for="so-stop" [optional]="true" help="L'arrêt passe à « Accepté ».">
            <select #s id="so-stop" class="hy-input" (change)="setStop(s.value)"><option value="">Aucun</option>
              @for (x of stops(); track x.id) { <option [value]="x.id" [selected]="x.id === stop()">{{ x.cause }} · {{ period(x) }}</option> }
            </select></hydra-field>
        }
        <hydra-field label="Objet" for="so-subject" [optional]="true"><input #o id="so-subject" class="hy-input" maxlength="300" [value]="subject()" (input)="subject.set(o.value); dirty.set(true)" /></hydra-field>
        <hydra-field label="Le papier signé" for="so-file" [optional]="true"><hydra-file-input inputId="so-file" [file]="file()" (fileChange)="file.set($event); dirty.set(true)" /></hydra-field>
        @if (kind() === 'EXTENSION' && paper() === 'OS') { <p class="hint">Dans un marché public, le délai change par avenant (décret 2014-1039, art. 83). Un ordre de service seul peut être discuté.</p> }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer l'ordre" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4) var(--hy-3); align-items: start; }
    .num { text-align: end; }
    .hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class OrderFormComponent {
  readonly saved = output<void>();
  private readonly api = inject(DelayApi);
  private readonly msgs = inject(MessageService);
  private market = '';
  protected readonly kinds = Object.entries(ORDERS);
  protected readonly period = stopPeriod;
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly kind = signal<OrderKind>('START');
  protected readonly paper = signal<'OS' | 'AVENANT'>('OS');
  protected readonly number = signal('');
  protected readonly dated = signal('');
  protected readonly received = signal('');
  protected readonly effective = signal('');
  protected readonly count = signal('');
  protected readonly stop = signal('');
  protected readonly subject = signal('');
  protected readonly file = signal<File | null>(null);
  /** The stops the client can still accept. */
  protected readonly stops = signal<Stop[]>([]);
  protected readonly words = computed(() => ORDERS[this.kind()]);
  protected readonly receivedError = computed(() => (!this.received() ? 'Indiquez le jour de réception.' : this.received() < this.dated() ? 'La réception vient après la date du papier.' : this.received() > tunisToday() ? 'Ce jour est dans le futur.' : ''));
  protected readonly daysError = computed(() => (typed(this.count(), 5000) ? '' : 'Un nombre de jours, plus que zéro.'));

  show(market: string, kind: OrderKind, stops: Stop[], stop = ''): void {
    this.market = market;
    for (const s of [this.number, this.dated, this.received, this.effective, this.count, this.subject]) s.set('');
    this.stops.set(stops.filter(s => s.state !== 'ACCEPTED' && s.state !== 'OURS'));
    this.stop.set('');
    this.paper.set('OS');
    this.kind.set(kind);
    if (stop) this.setStop(stop);
    this.file.set(null);
    this.tried.set(false);
    this.dirty.set(false);
    this.busy.set(false);
    this.open.set(true);
  }

  protected setKind(k: OrderKind): void { this.kind.set(k); if (k !== 'STOP' && k !== 'EXTENSION') this.stop.set(''); this.dirty.set(true); }

  protected setDated(day: string): void { if (!this.received() || this.received() === this.dated()) this.received.set(day); this.dated.set(day); this.dirty.set(true); }

  /** The days of the stop are proposed, never imposed. */
  protected setStop(id: string): void {
    this.stop.set(id);
    this.dirty.set(true);
    const s = this.stops().find(x => x.id === id);
    if (!s) return;
    if (!this.count()) this.count.set(String(s.days));
    if (!this.effective()) this.effective.set(s.startedOn);
  }

  protected save(): void {
    this.tried.set(true);
    const move = !!this.words().day, more = this.kind() === 'EXTENSION';
    if (this.busy() || !this.dated() || this.receivedError() || (move && !this.effective()) || (more && this.daysError())) return;
    this.busy.set(true);
    this.api.addOrder(this.market, {
      kind: this.kind(), paper: this.paper(), number: this.number().trim() || null, datedOn: this.dated(), receivedOn: this.received(), effectiveOn: move ? this.effective() : null,
      days: more ? typed(this.count(), 5000) : null, stopId: this.stop() || null, subject: this.subject().trim() || null,
    }, this.file()).subscribe({
      next: () => {
        this.busy.set(false);
        this.open.set(false);
        this.msgs.add({ severity: 'success', summary: 'Ordre enregistré', detail: more ? `Le délai a ${days(typed(this.count(), 5000)!)} de plus.` : 'Le délai est recalculé.' });
        this.saved.emit();
      },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Ordre non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 9000 }); },
    });
  }
}
