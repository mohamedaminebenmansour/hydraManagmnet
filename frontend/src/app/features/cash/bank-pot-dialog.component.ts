import { Component, inject, model, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { ButtonModule } from 'primeng/button';
import { InputTextModule } from 'primeng/inputtext';
import { MessageService } from 'primeng/api';
import { CashService } from '@app/core/services/cash.service';
import { ribKeyMatches } from '@app/core/models/cash.model';

/**
 * V1.1 — « Ajouter un compte bancaire »: bank, short name, RIB of 20 digits (optional). A wrong RIB key is a
 * warning, not a block (the server checks the same rule). Needs CASH_POT_MANAGE.
 */
@Component({
  selector: 'app-bank-pot-dialog',
  standalone: true,
  imports: [FormsModule, DialogModule, ButtonModule, InputTextModule],
  template: `
    <p-dialog header="Ajouter un compte bancaire" [(visible)]="visible" [modal]="true" [style]="{ width: '460px' }">
      <div class="bpd-field">
        <label for="bpd-bank">Banque</label>
        <input id="bpd-bank" pInputText [(ngModel)]="bankName" maxlength="80" placeholder="Ex : Banque A" />
      </div>
      <div class="bpd-field">
        <label for="bpd-name">Nom court</label>
        <input id="bpd-name" pInputText [(ngModel)]="name" maxlength="60" placeholder="Ex : BQ-1 compte courant" />
      </div>
      <div class="bpd-field">
        <label for="bpd-rib">RIB (20 chiffres)</label>
        <input id="bpd-rib" pInputText [(ngModel)]="rib" maxlength="24" inputmode="numeric" />
        @if (ribDigits().length > 0 && ribDigits().length !== 20) {
          <small class="bpd-err">Le RIB doit avoir 20 chiffres ({{ ribDigits().length }} saisis).</small>
        } @else if (ribDigits().length === 20 && !keyOk()) {
          <small class="bpd-warn"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i>
            La clé du RIB ne correspond pas : vérifiez les chiffres. Vous pouvez enregistrer quand même.</small>
        }
      </div>
      <ng-template pTemplate="footer">
        <p-button label="Retour" [text]="true" (onClick)="visible.set(false)" />
        <p-button label="Ajouter" icon="pi pi-plus" severity="success" [loading]="saving()"
                  [disabled]="!bankName.trim() || !name.trim() || (ribDigits().length > 0 && ribDigits().length !== 20)"
                  (onClick)="save()" />
      </ng-template>
    </p-dialog>
  `,
  styles: [`
    .bpd-field { display: flex; flex-direction: column; gap: 4px; margin-bottom: 12px; }
    .bpd-err { color: #b91c1c; }
    .bpd-warn { color: #92400e; }
  `],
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

  ribDigits(): string { return this.rib.replace(/\s/g, ''); }
  keyOk(): boolean { return ribKeyMatches(this.ribDigits()); }

  save(): void {
    this.saving.set(true);
    const rib = this.ribDigits() || null;
    this.cash.createBankPot({ bankName: this.bankName.trim(), name: this.name.trim(), rib }).subscribe(res => {
      this.saving.set(false);
      if (!res) return;
      this.msgs.add({ severity: res.ribKeyWarning ? 'warn' : 'success', summary: 'Compte bancaire ajouté',
        detail: res.ribKeyWarning ? 'Attention : la clé du RIB ne correspond pas.' : undefined });
      this.bankName = ''; this.name = ''; this.rib = '';
      this.visible.set(false);
      this.created.emit(res.id);
    });
  }
}
