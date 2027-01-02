import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { FuelAlready, FuelAnswer, FuelExitApi, FuelStart, FuelWait } from './fuel-exit.api';

/** T444 (GD3 to GD6) « Gasoil sorti du dépôt »: the exit is ready, the storekeeper reads the litres and confirms. Nothing is shown when nothing waits. */
@Component({
  selector: 'app-fuel-to-confirm',
  imports: [ButtonComponent, FieldComponent, IconComponent, LoadingComponent, NumberInputComponent, PanelComponent, ReasonButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (waits().length) {
      <section aria-labelledby="fuel-title">
        <h2 id="fuel-title"><hydra-icon name="late" /> Gasoil sorti du dépôt, à confirmer</h2>
        @for (w of waits(); track w.dayId + w.partyId) {
          <div class="one">
            <p><strong>{{ n(w.litres) }} litres</strong> le {{ date(w.day) }}, {{ w.project }}<small>{{ w.party ? 'Engin de ' + w.party + ' : ' : '' }}{{ w.machines }}. Écrit par {{ w.author }}.</small></p>
            <hydra-button icon="ok" label="Vérifier" (press)="show(w)" />
          </div>
        }
      </section>
    } @else if (failed()) { <p class="bad" role="alert"><hydra-icon name="late" /> Impossible de lire le gasoil à confirmer.</p> }
    <hydra-panel title="Gasoil sorti du dépôt" [(open)]="open">
      @if (start(); as s) {
        <div class="form">
          <p><strong>{{ s.ask.project }}</strong>, {{ date(s.ask.day) }}. La fiche du jour dit <strong>{{ n(s.ask.litres) }} litres</strong> : {{ s.ask.machines }}.</p>
          @if (s.ask.party) { <p class="note"><hydra-icon name="info" /> Mis dans l'engin de {{ s.ask.party }} : ces litres vont sur son compte.</p> }
          @if (s.ask.lentTo) { <p class="note"><hydra-icon name="info" /> Une partie est pour un engin prêté à {{ s.ask.lentTo }}. Son compte a déjà ces litres : rien n'est compté deux fois.</p> }
          @for (a of another() ? [] : s.already; track a.moveId) {
            <div class="same">
              <p><hydra-icon name="problem" /> Ce jour, <strong>{{ n(a.litres) }} litres</strong> sont déjà sortis{{ a.location ? ' de ' + a.location : '' }}{{ a.receiver ? ', pris par ' + a.receiver : '' }}. Est-ce le même gasoil ?</p>
              <hydra-button kind="main" icon="ok" label="Oui, c'est le même" [busy]="busy()" (press)="same(a)" />
            </div>
          }
          @if (s.already.length && !another()) { <div><hydra-button icon="add" label="Non, une autre sortie" (press)="another.set(true)" /></div> }
          @else if (!s.stores.length) { <p class="note"><hydra-icon name="info" /> Aucun gasoil en stock dans vos dépôts. Écrivez d'abord sa réception, ou dites pourquoi rien n'est sorti.</p> }
          @else {
            <div class="two">
              <hydra-field label="Dépôt" for="fuel-store">
                <select id="fuel-store" class="hy-input" (change)="store.set($any($event.target).value)">
                  @for (x of s.stores; track x.locationId + x.itemId) { <option [value]="x.locationId + '|' + x.itemId" [selected]="store() === x.locationId + '|' + x.itemId">{{ x.location }} : {{ x.item }} ({{ n(x.inStock) }} L)</option> }
                </select>
              </hydra-field>
              <hydra-field label="Litres sortis" for="fuel-litres"><hydra-number-input inputId="fuel-litres" [value]="litres()" (valueChange)="litres.set($event)" /></hydra-field>
            </div>
          }
          @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
          <hydra-reason-button inputId="fuel-why" label="Rien n'est sorti du dépôt" ask="Pourquoi ? Par exemple : pris à une station." icon="refused" [busy]="busy()" (confirmed)="send({ reason: $event })" />
        </div>
      } @else { <hydra-loading shape="small" /> }
      @if (ready()) { <hydra-button foot kind="main" icon="ok" label="Confirmer la sortie" [busy]="busy()" (press)="confirm()" /> }
    </hydra-panel>
  `,
  styles: `
    section { display: grid; gap: var(--hy-2); margin-bottom: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2, p { margin: 0; }
    h2 { display: flex; align-items: center; gap: var(--hy-2); font-size: var(--hy-text-l); }
    .one { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-2); padding-top: var(--hy-2); border-top: 1px solid var(--hy-line); }
    .one p { flex: 1 1 220px; min-width: 0; overflow-wrap: anywhere; }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: minmax(0, 1fr) 140px; gap: var(--hy-3); }
    .note { color: var(--hy-ink-2); }
    .same { display: grid; gap: var(--hy-2); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); }
    .bad { color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 420px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class FuelToConfirmComponent {
  readonly done = output<void>();
  private readonly api = inject(FuelExitApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private id = '';

  protected readonly waits = signal<FuelWait[]>([]);
  protected readonly failed = signal(false);
  protected readonly open = signal(false);
  protected readonly start = signal<FuelStart | null>(null);
  protected readonly another = signal(false);
  protected readonly store = signal('');
  protected readonly litres = signal<number | null>(null);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly n = qty;
  protected readonly date = dateText;
  protected readonly ready = computed(() => { const s = this.start(); return !!s?.stores.length && (!s.already.length || this.another()); });

  constructor() { this.load(); }

  protected load(): void {
    this.api.waiting().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: w => { this.waits.set(w); this.failed.set(false); }, error: () => { this.waits.set([]); this.failed.set(true); } });
  }

  protected show(w: FuelWait): void {
    this.id = crypto.randomUUID();
    this.start.set(null);
    this.another.set(false);
    this.problem.set('');
    this.open.set(true);
    this.api.start(w).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: s => { this.start.set(s); this.litres.set(s.ask.litres); this.store.set(s.stores.length ? s.stores[0].locationId + '|' + s.stores[0].itemId : ''); },
      error: e => { this.open.set(false); this.load(); this.msgs.add({ severity: 'warn', summary: 'Gasoil', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 8000 }); },
    });
  }

  protected same(a: FuelAlready): void { this.send({ moveId: a.moveId }); }

  protected confirm(): void {
    const litres = this.litres(), [locationId, itemId] = this.store().split('|');
    if (!litres || litres < 0) { this.problem.set('Écrivez les litres sortis du dépôt.'); return; }
    this.send({ litres, locationId, itemId, ...(this.another() ? { another: true } : {}) });
  }

  protected send(more: Partial<FuelAnswer>): void {
    const ask = this.start()!.ask;
    this.busy.set(true);
    this.problem.set('');
    this.api.answer({ id: this.id, dayId: ask.dayId, partyId: ask.partyId, expected: ask.litres, ...more }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => {
        this.busy.set(false);
        this.open.set(false);
        this.load();
        this.done.emit();
        this.msgs.add({ severity: 'success', summary: 'Gasoil confirmé', detail: more.reason ? 'Rien n\'est sorti du dépôt.' : 'Le stock du dépôt est à jour.' });
      },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Ce n\'est pas enregistré. Réessayez.')); },
    });
  }
}
