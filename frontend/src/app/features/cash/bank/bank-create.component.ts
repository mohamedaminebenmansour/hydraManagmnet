import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, catchError, debounceTime, of, switchMap } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { BankLine } from '@app/core/models/bank.model';
import { PERM } from '@app/core/permissions';
import { BankCreateBody, BankService } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { OperationApi } from '../operation/operation.api';

/** « Créer l'opération » from a bank line: its words, who was paid and, for a supplier, the delivery note (T37 A4, BL9). Said, never blocked. */
@Component({
  selector: 'app-bank-create',
  imports: [ButtonComponent, FieldComponent, IconComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-field label="Libellé" for="bk-label">
      <input #l id="bk-label" class="hy-input" maxlength="200" [value]="label()" (input)="label.set(l.value)" />
    </hydra-field>
    @if (canPick) {
      <hydra-field [label]="out() ? 'Payé à' : 'Reçu de'" for="bk-who" [optional]="true">
        <hydra-pick inputId="bk-who" [remote]="true" [options]="found()" [busy]="searching()" [chosen]="party()?.label ?? ''" placeholder="Nom du tiers"
                    emptyText="Personne à ce nom. Ajoutez-le d'abord dans « Tiers »." (search)="search($event)" (picked)="choose($event)" />
      </hydra-field>
    }
    @if (out() && party()) {
      <hydra-field label="N° du bon de livraison" for="bk-bl" [optional]="true" help="Pour voir si la même livraison est déjà payée. Plusieurs numéros : une virgule entre eux.">
        <input #d id="bk-bl" class="hy-input" autocomplete="off" [value]="refs()" (input)="refs.set(d.value); typed$.next(d.value.trim())" />
      </hydra-field>
    }
    @for (w of warnings(); track w) { <p class="warn" role="status"><hydra-icon name="late" /> <span>{{ w }}</span></p> }
    @if (doubled()) { <p class="warn"><hydra-icon name="late" /> <span>HYDRA a déjà cet argent. Créez seulement si c'est un autre mouvement.</span></p> }
    <hydra-button [kind]="doubled() ? 'plain' : 'main'" icon="add" [label]="doubled() ? 'Ce n\\'est pas la même chose, créer' : 'Créer l\\'opération'" [busy]="busy()" (press)="send()" />
  `,
  styles: `
    :host { display: grid; gap: var(--hy-4); justify-items: start; }
    hydra-field { width: 100%; }
    .warn { display: flex; gap: var(--hy-2); margin: 0; color: var(--hy-wait); font-weight: 600; }
  `,
})
export class BankCreateComponent {
  readonly line = input.required<BankLine>();
  /** Operations already entered make this amount: the person says it is other money. */
  readonly doubled = input(false);
  readonly busy = input(false);
  readonly create = output<BankCreateBody>();
  private readonly bank = inject(BankService);
  private readonly api = inject(OperationApi);
  private readonly auth = inject(AuthService);

  protected readonly canPick = this.auth.can(PERM.CASH_DRAFT) || this.auth.can(PERM.CASH_SUBMIT);
  protected readonly label = signal('');
  protected readonly party = signal<PickOption | null>(null);
  protected readonly refs = signal('');
  protected readonly found = signal<PickOption[]>([]);
  protected readonly searching = signal(false);
  protected readonly warnings = signal<string[]>([]);
  protected readonly out = computed(() => this.line().amount < 0);
  protected readonly typed$ = new Subject<string>();
  private readonly name$ = new Subject<string>();

  constructor() {
    const end = inject(DestroyRef);
    // Another line of the statement: nothing of the last one stays.
    effect(() => { const l = this.line(); untracked(() => { this.label.set(l.label); this.choose(null); }); });
    this.name$.pipe(debounceTime(250), switchMap(q => this.api.who(q).pipe(catchError(() => of([])))), takeUntilDestroyed(end)).subscribe(list => {
      this.searching.set(false);
      this.found.set(list.filter(w => !w.factureId).map(w => ({ id: w.partyId, label: w.name })));
    });
    this.typed$.pipe(debounceTime(300), switchMap(v => v && this.party() ? this.bank.deliveries(this.party()!.id, v).pipe(catchError(() => of([]))) : of([])),
      takeUntilDestroyed(end)).subscribe(w => this.warnings.set(w));
  }

  protected search(q: string): void { this.searching.set(true); this.name$.next(q); }

  protected choose(p: PickOption | null): void {
    this.party.set(p);
    this.warnings.set([]);
    if (!p) this.refs.set('');
    this.typed$.next(this.refs().trim());
  }

  protected send(): void {
    this.create.emit({ label: this.label().trim() || null, partyId: this.party()?.id ?? null, deliveryRefs: this.out() && this.party() ? this.refs().trim() || null : null,
      notEntered: this.doubled() });
  }
}
