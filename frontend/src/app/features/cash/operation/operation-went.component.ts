import { ChangeDetectionStrategy, Component, computed, inject, input, output } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, of, switchMap } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ChainService } from '@app/core/services/chain.service';
import { stepLink, wentText } from '@app/shared/chain/chain-words';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ChainComponent } from '@app/shared/ui/chain.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { OperationResult, SENT } from './operation.api';

/** « Où c'est allé » (T71): what the operation just did, account by account, and who must act next. The money is written: nothing here can fail it. */
@Component({
  selector: 'app-operation-went',
  imports: [ButtonComponent, ChainComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="done" role="status">
      <h3><hydra-icon name="ok" /> {{ title() }}</h3>
      @if (went().length) {
        <b>Où c'est allé</b>
        <ul>@for (w of went(); track w) { <li>{{ w }}</li> }</ul>
      }
    </section>
    @for (w of result().warnings; track w) { <p class="warn"><hydra-icon name="late" /> <span>{{ w }}</span></p> }
    @if (steps().length > 1) { <h3>D'où ça vient, où ça va</h3> <hydra-chain [steps]="steps()" [column]="true" /> }
    <div class="acts">
      <hydra-button kind="main" label="Terminé" (press)="closed.emit()" />
      @if (mayOpen) { <hydra-button label="Voir l'opération" [link]="'/tresorerie/operations/' + result().id" /> }
      @if (again()) { <hydra-button icon="add" label="Une autre" (press)="another.emit()" /> }
    </div>
  `,
  styles: `
    :host { display: grid; gap: var(--hy-4); }
    h3 { display: flex; gap: var(--hy-2); margin: 0 0 var(--hy-2); font-size: var(--hy-text-l); }
    .done { padding: var(--hy-4); border-radius: var(--hy-r-l); background: var(--hy-ok-soft); }
    .done hydra-icon { color: var(--hy-ok); }
    ul { display: grid; gap: var(--hy-1); margin: var(--hy-1) 0 0; padding-inline-start: var(--hy-4); }
    li { overflow-wrap: anywhere; }
    .warn { display: flex; gap: var(--hy-2); margin: 0; padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-wait); font-weight: 600; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .acts hydra-button { flex: 1 1 auto; }
  `,
})
export class OperationWentComponent {
  readonly result = input.required<OperationResult>();
  /** Offers to write another operation. */
  readonly again = input(false);
  readonly closed = output<void>();
  readonly another = output<void>();
  private readonly api = inject(ChainService);
  protected readonly mayOpen = inject(AuthService).can(PERM.CASH_READ);
  protected readonly title = computed(() => SENT[this.result().state]);
  private readonly chain = toSignal(toObservable(this.result).pipe(switchMap(r => this.api.read('payments', r.id).pipe(catchError(() => of(null))))));
  protected readonly went = computed(() => (this.chain()?.went ?? []).map((e, _, all) => wentText(e, all)));
  protected readonly steps = computed(() => (this.chain()?.steps ?? []).map(s => stepLink(s, this.result().id)));
}
