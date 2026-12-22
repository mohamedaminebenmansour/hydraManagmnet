import { ChangeDetectionStrategy, Component, inject, model, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { DialogModule } from 'primeng/dialog';
import { CashService } from '@app/core/services/cash.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { ButtonComponent } from '@app/shared/ui/button.component';

/** T37 A12 (D180): the current account of a partner or of a sister company. Its balance is a debt, not money. */
@Component({
  selector: 'app-current-account-dialog',
  imports: [DialogModule, ChoiceComponent, ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <p-dialog header="Ajouter un compte courant" [(visible)]="visible" [modal]="true" [draggable]="false" [style]="{ width: '460px', maxWidth: '94vw' }">
      <p>Pour ce qu'un associé, ou une autre société, paie à notre place. HYDRA suit ce que la société lui doit.</p>
      <hydra-choice label="À qui est ce compte ?" [options]="kinds" [(value)]="of" />
      <label for="cad-name">{{ of() === 'ASSOCIATE' ? 'Nom de l\\'associé' : 'Nom de la société' }}</label>
      <input id="cad-name" class="hy-input" maxlength="60" autocomplete="off" [value]="name()" (input)="name.set($any($event.target).value)" (keyup.enter)="save()" />
      <div class="acts">
        <hydra-button kind="quiet" label="Annuler" (press)="visible.set(false)" />
        <hydra-button kind="main" icon="add" label="Ajouter" [busy]="busy()" [disabled]="!name().trim()" (press)="save()" />
      </div>
    </p-dialog>
  `,
  styles: [`
    p { margin: 0 0 var(--hy-3); color: var(--hy-ink-2); }
    label { display: block; margin: var(--hy-4) 0 var(--hy-1); font-weight: 600; }
    input { width: 100%; }
    .acts { display: flex; justify-content: flex-end; gap: var(--hy-2); margin-top: var(--hy-4); }
  `],
})
export class CurrentAccountDialogComponent {
  private readonly cash = inject(CashService);
  private readonly msgs = inject(MessageService);

  readonly visible = model(false);
  readonly created = output<string>();
  protected readonly kinds: ChoiceOption[] = [{ value: 'ASSOCIATE', label: 'Un associé', icon: 'person' }, { value: 'COMPANY', label: 'Une société liée', icon: 'site' }];
  protected readonly of = signal('ASSOCIATE');
  protected readonly name = signal('');
  protected readonly busy = signal(false);

  protected save(): void {
    const name = this.name().trim();
    if (!name || this.busy()) return;
    this.busy.set(true);
    this.cash.createCurrentAccount({ name, of: this.of() }).subscribe(id => {
      this.busy.set(false);
      if (!id) return;
      this.msgs.add({ severity: 'success', summary: 'Compte courant ajouté', detail: 'Il se choisit dans « Payer » comme un autre compte.' });
      this.name.set('');
      this.visible.set(false);
      this.created.emit(id);
    });
  }
}
