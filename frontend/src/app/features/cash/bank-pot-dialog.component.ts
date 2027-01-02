import { Component, effect, inject, model, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { switchMap, of, map, catchError } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { BankService, serverMessage } from '@app/core/services/bank.service';
import { CompanyService } from '@app/core/services/company.service';
import { CashService } from '@app/core/services/cash.service';
import { ribKeyMatches } from '@app/core/models/cash.model';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

/**
 * V1.1 — « Ajouter un compte bancaire »: bank, short name, RIB of 20 digits (optional). A wrong RIB key is a
 * warning, not a block (the server checks the same rule). Needs CASH_POT_MANAGE.
 * T454 (ME-11): the balance the bank shows today may be written at once; the first statement replaces it. The RIB of the company's card is proposed.
 */
@Component({
    selector: 'app-bank-pot-dialog',
    imports: [FormsModule, ChoiceComponent, MoneyInputComponent, FieldComponent, ButtonComponent, IconComponent, PanelComponent],
    template: `
    <hydra-panel kind="window" title="Ajouter un compte bancaire" [(open)]="visible">
      <div class="form">
        <hydra-field label="Banque" for="bpd-bank"><input id="bpd-bank" class="hy-input" [(ngModel)]="bankName" maxlength="80" placeholder="Ex : Banque A" /></hydra-field>
        <hydra-field label="Nom court" for="bpd-name"><input id="bpd-name" class="hy-input" [(ngModel)]="name" maxlength="60" placeholder="Ex : BQ-1 compte courant" /></hydra-field>
        <hydra-field label="RIB (20 chiffres)" for="bpd-rib" [optional]="true" [error]="ribError()">
          <input id="bpd-rib" class="hy-input" [(ngModel)]="rib" maxlength="24" inputmode="numeric" /></hydra-field>
        @if (ribDigits().length === 20 && !keyOk()) {
          <p class="warn" role="status"><hydra-icon name="late" /> La clé du RIB ne correspond pas : vérifiez les chiffres. Vous pouvez enregistrer quand même.</p>
        }
        @if (mayBalance) {
          <hydra-field label="Solde aujourd'hui, selon la banque" for="bpd-balance" [optional]="true" [error]="badBalance() ? 'Écrivez un montant comme 12500,500.' : ''">
            <hydra-money-input inputId="bpd-balance" [value]="balance()" (valueChange)="balance.set($event)" (unreadable)="badBalance.set($event)" /></hydra-field>
          @if (balance()) { <hydra-choice label="Le compte est" [options]="sides" [(value)]="side" /> }
          <p>Votre premier relevé le remplacera tout seul : rien ne compte deux fois.</p>
        }
        @if (failed()) { <p class="bad" role="alert">Le compte n'a pas été ajouté. Réessayez.</p> }
      </div>
      <hydra-button foot kind="quiet" label="Annuler" (press)="visible.set(false)" />
      <hydra-button foot kind="main" icon="add" label="Ajouter" [busy]="saving()" [disabled]="!bankName.trim() || !name.trim() || !!ribError() || badBalance()" [why]="ribError() ? 'Corrigez le RIB.' : 'Écrivez la banque et le nom du compte.'" (press)="save()" />
    </hydra-panel>
  `,
    styles: [`
    .form { display: grid; gap: var(--hy-4); }
    p { margin: 0; }
    .warn { color: var(--hy-wait); }
    .bad { color: var(--hy-bad); }
  `]
})
export class BankPotDialogComponent {
  visible = model(false);
  created = output<string>();

  private cash = inject(CashService);
  private msgs = inject(MessageService);

  bankName = '';
  name = '';
  rib = '';
  protected readonly mayBalance = [PERM.BANK_RECONCILE, PERM.CASH_GAP_DECIDE].every(p => inject(AuthService).can(p));
  protected readonly balance = signal<number | null>(null);
  protected readonly badBalance = signal(false);
  protected readonly sides: ChoiceOption[] = [{ value: 'plus', label: 'Créditeur', icon: 'ok' }, { value: 'minus', label: 'À découvert', icon: 'late' }];
  protected readonly side = signal('plus');
  saving = signal(false);
  failed = signal(false);

  private readonly bank = inject(BankService);
  private readonly company = inject(CompanyService);

  constructor() {
    effect(() => {
      if (!this.visible()) return;
      untracked(() => {
        this.balance.set(null); this.badBalance.set(false); this.side.set('plus');
        // The first account only: a second one has another RIB.
        if (this.cash.pots().some(p => p.type === 'BANK')) return;
        this.company.getProfile().subscribe({ next: c => { this.rib ||= c.rib ?? ''; this.bankName ||= c.banque ?? ''; }, error: () => undefined });
      });
    });
  }

  ribDigits(): string { return this.rib.replace(/\s/g, ''); }
  ribError(): string {
    const n = this.ribDigits().length;
    return n && n !== 20 ? `Le RIB doit avoir 20 chiffres (${n} saisis).` : '';
  }
  keyOk(): boolean { return ribKeyMatches(this.ribDigits()); }

  save(): void {
    this.saving.set(true);
    this.failed.set(false);
    const rib = this.ribDigits() || null;
    this.cash.createBankPot({ bankName: this.bankName.trim(), name: this.name.trim(), rib }).pipe(switchMap(res => {
      const sum = (this.balance() ?? 0) * (this.side() === 'minus' ? -1 : 1);
      // The account exists already: a balance that is refused is said, and written later with the statement.
      return !res || !sum ? of({ res, why: '' }) : this.bank.typeBalance(res.id, sum).pipe(map(() => ({ res, why: '' })), catchError(e => of({ res, why: serverMessage(e, 'Réessayez depuis « Mise en route ».') })));
    })).subscribe(({ res, why }) => {
      this.saving.set(false);
      if (!res) { this.failed.set(true); return; }
      if (why) this.msgs.add({ severity: 'warn', summary: 'Le solde n\'a pas été écrit', detail: why });
      this.msgs.add({ severity: res.ribKeyWarning ? 'warn' : 'success', summary: 'Compte bancaire ajouté',
        detail: res.ribKeyWarning ? 'Attention : la clé du RIB ne correspond pas.' : undefined });
      this.bankName = ''; this.name = ''; this.rib = '';
      this.visible.set(false);
      this.created.emit(res.id);
    });
  }
}
