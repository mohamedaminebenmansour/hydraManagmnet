import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { InputNumberModule } from 'primeng/inputnumber';
import { InputTextModule } from 'primeng/inputtext';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { MyBox, MyBoxApi, MyBoxTodo } from './my-box.api';

/** T95 (D224) — what waits for the holder on his box: money on its way, a count to sign, a gap to explain. Nothing to do = nothing shown. */
@Component({
  selector: 'app-my-box-todo',
  imports: [DatePipe, FormsModule, InputNumberModule, InputTextModule, ButtonComponent, ErrorComponent, MoneyComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (error()) { <hydra-error text="Impossible de charger ce qui vous attend sur cette caisse." (retry)="load()" /> }
    @if (todo(); as t) {
      @if (box().countFirst && t.arrivals.length) {
        <p class="soft">De l'argent a été envoyé vers cette caisse. Comptez d'abord, sans cet argent, puis confirmez-le ici.</p>
      }
      @if (some()) {
        <h3>À faire</h3>
        <ul>
          @for (a of arrivals(); track a.id) {
            <li>
              <p><b><hydra-money [value]="a.amount" [unit]="true" /></b> envoyés le {{ a.sentOn | date: 'dd/MM/yyyy' }}</p>
              @if (open() === a.id) {
                <label [for]="'mb-r-' + a.id">Montant reçu (TND)</label>
                <p-inputnumber [inputId]="'mb-r-' + a.id" [ngModel]="amount()" (ngModelChange)="amount.set($event)" mode="decimal" locale="fr-FR"
                               [min]="0" [max]="a.amount ?? 0" [minFractionDigits]="3" [maxFractionDigits]="3" styleClass="w-100" />
                <label [for]="'mb-n-' + a.id">Ce qui s'est passé (facultatif)</label>
                <input pInputText [id]="'mb-n-' + a.id" [ngModel]="words()" (ngModelChange)="words.set($event)" maxlength="300" />
                <div class="act">
                  <hydra-button kind="main" icon="approve" label="Confirmer ce montant" [busy]="busy()" [disabled]="amount() === null"
                                (press)="receive(a.id, amount())" />
                  <hydra-button kind="quiet" label="Annuler" (press)="toggle(null)" />
                </div>
              } @else {
                <div class="act">
                  <hydra-button kind="main" icon="receive" label="J'ai tout reçu" [busy]="busy()" (press)="receive(a.id, null)" />
                  <hydra-button label="Il en manque" (press)="toggle(a.id)" />
                </div>
              }
            </li>
          }
          @for (c of t.toSign; track c.id) {
            <li>
              <p><b>{{ c.handover ? 'Remise de caisse' : 'Comptage de votre caisse' }} {{ c.number }}</b>, le {{ c.countedOn | date: 'dd/MM/yyyy' }} par {{ c.countedBy }}</p>
              <p>Compté : <hydra-money [value]="c.counted" [unit]="true" />, attendu : <hydra-money [value]="c.expected" [unit]="true" /></p>
              @if (open() === c.id) {
                <label [for]="'mb-s-' + c.id">Pourquoi vous n'êtes pas d'accord</label>
                <input pInputText [id]="'mb-s-' + c.id" [ngModel]="words()" (ngModelChange)="words.set($event)" maxlength="300" />
                <div class="act">
                  <hydra-button kind="main" icon="send" label="Envoyer mon désaccord" [busy]="busy()" [disabled]="!words().trim()" (press)="sign(c.id, false)" />
                  <hydra-button kind="quiet" label="Annuler" (press)="toggle(null)" />
                </div>
              } @else {
                <div class="act">
                  <hydra-button kind="main" icon="sign" label="D'accord, je signe" [busy]="busy()" (press)="sign(c.id, true)" />
                  @if (c.handover) { <span class="soft">Pas d'accord ? Comptez la caisse, votre comptage fera foi.</span> }
                  @else { <hydra-button label="Pas d'accord" (press)="toggle(c.id)" /> }
                </div>
              }
            </li>
          }
          @for (g of t.gaps; track g.id) {
            <li>
              <p><b>Écart de <hydra-money [value]="g.amount" [unit]="true" /></b> {{ g.transit ? 'sur un envoi d\\'argent' : 'au comptage' }}, le {{ g.openedOn | date: 'dd/MM/yyyy' }}</p>
              @if (g.explanation && open() !== g.id) {
                <p class="soft">Votre explication : {{ g.explanation }}. Le gérant décidera.</p>
                <div class="act"><hydra-button label="Modifier mon explication" (press)="toggle(g.id, g.explanation)" /></div>
              } @else if (open() === g.id) {
                <label [for]="'mb-g-' + g.id">Votre explication</label>
                <input pInputText [id]="'mb-g-' + g.id" [ngModel]="words()" (ngModelChange)="words.set($event)" maxlength="300" />
                <div class="act">
                  <hydra-button kind="main" icon="send" label="Envoyer au gérant" [busy]="busy()" [disabled]="!words().trim()" (press)="explain(g.id)" />
                  <hydra-button kind="quiet" label="Annuler" (press)="toggle(null)" />
                </div>
              } @else {
                <div class="act"><hydra-button kind="main" icon="sign" label="Expliquer l'écart" (press)="toggle(g.id)" /></div>
              }
            </li>
          }
        </ul>
      }
    }
  `,
  styles: `
    h3 { margin: 0; padding: var(--hy-4) var(--hy-4) var(--hy-2); border-top: 1px solid var(--hy-line); font-size: var(--hy-text-l); }
    p { margin: 0; }
    p.soft { padding: 0 var(--hy-4) var(--hy-4); }
    li p.soft { padding: 0; }
    .soft { color: var(--hy-ink-2); }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: grid; gap: var(--hy-2); padding: var(--hy-3) var(--hy-4); border-top: 1px solid var(--hy-line); }
    label { font-weight: 600; }
    input { width: 100%; }
    .act { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    @media (max-width: 860px) { .act hydra-button { flex: 1; min-height: var(--hy-touch-site); } }
  `,
})
export class MyBoxTodoComponent {
  readonly box = input.required<MyBox>();
  /** Something was done: the amounts of the box are read again. */
  readonly changed = output<void>();
  private readonly api = inject(MyBoxApi);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly todo = signal<MyBoxTodo | null>(null);
  protected readonly error = signal(false);
  protected readonly busy = signal(false);
  /** The line whose small form is open. */
  protected readonly open = signal<string | null>(null);
  protected readonly words = signal('');
  protected readonly amount = signal<number | null>(null);
  protected readonly arrivals = computed(() => this.box().countFirst ? [] : this.todo()?.arrivals ?? []);
  protected readonly some = computed(() => this.arrivals().length + (this.todo()?.toSign.length ?? 0) + (this.todo()?.gaps.length ?? 0) > 0);

  constructor() {
    effect(() => { this.box(); untracked(() => this.load()); });
  }

  protected load(): void {
    this.error.set(false);
    this.api.todo(this.box().id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: t => this.todo.set(t), error: () => this.error.set(true) });
  }

  protected toggle(id: string | null, words = ''): void {
    this.open.set(id);
    this.words.set(words);
    this.amount.set(null);
  }

  protected receive(id: string, amount: number | null): void {
    this.send(this.api.receive(this.box().id, id, amount, this.text()), 'Argent reçu, votre caisse est à jour');
  }

  protected sign(id: string, agreed: boolean): void {
    this.send(this.api.sign(this.box().id, id, agreed, agreed ? null : this.text()), agreed ? 'Comptage signé' : 'Désaccord envoyé');
  }

  protected explain(id: string): void {
    this.send(this.api.explain(this.box().id, id, this.words().trim()), 'Explication envoyée au gérant');
  }

  private text(): string | null { return this.words().trim() || null; }

  private send(call: Observable<void>, done: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.busy.set(false);
        this.toggle(null);
        this.msgs.add({ severity: 'success', summary: done });
        this.changed.emit();
      },
      error: err => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }
}
