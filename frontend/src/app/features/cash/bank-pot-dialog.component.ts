import { Component, inject, model, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { CashService } from '@app/core/services/cash.service';
import { ribKeyMatches } from '@app/core/models/cash.model';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

/**
 * V1.1 — « Ajouter un compte bancaire »: bank, short name, RIB of 20 digits (optional). A wrong RIB key is a
 * warning, not a block (the server checks the same rule). Needs CASH_POT_MANAGE.
 */
@Component({
    selector: 'app-bank-pot-dialog',
    imports: [FormsModule, FieldComponent, ButtonComponent, IconComponent, PanelComponent],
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
        @if (failed()) { <p class="bad" role="alert">Le compte n'a pas été ajouté. Réessayez.</p> }
      </div>
      <hydra-button foot kind="quiet" label="Annuler" (press)="visible.set(false)" />
      <hydra-button foot kind="main" icon="add" label="Ajouter" [busy]="saving()" [disabled]="!bankName.trim() || !name.trim() || !!ribError()" [why]="ribError() ? 'Corrigez le RIB.' : 'Écrivez la banque et le nom du compte.'" (press)="save()" />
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
  saving = signal(false);
  failed = signal(false);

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
    this.cash.createBankPot({ bankName: this.bankName.trim(), name: this.name.trim(), rib }).subscribe(res => {
      this.saving.set(false);
      if (!res) { this.failed.set(true); return; }
      this.msgs.add({ severity: res.ribKeyWarning ? 'warn' : 'success', summary: 'Compte bancaire ajouté',
        detail: res.ribKeyWarning ? 'Attention : la clé du RIB ne correspond pas.' : undefined });
      this.bankName = ''; this.name = ''; this.rib = '';
      this.visible.set(false);
      this.created.emit(res.id);
    });
  }
}
