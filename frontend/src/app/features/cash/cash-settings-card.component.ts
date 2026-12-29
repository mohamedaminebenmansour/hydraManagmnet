import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { InputNumberModule } from 'primeng/inputnumber';
import { RadioButtonModule } from 'primeng/radiobutton';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { BankService, serverMessage } from '@app/core/services/bank.service';
import { BANK_CONTROL_OPTIONS, BankCreateControl } from '@app/core/models/bank.model';
import { ButtonComponent } from '@app/shared/ui/button.component';

/**
 * D141 — « Règles de la trésorerie », for the gérant (ORG_SETTINGS): the amount above which another person
 * validates, and how an operation created from a bank line is controlled. One setting per company, so a small
 * company and a big one both work normally. Every change is logged.
 */
@Component({
    selector: 'app-cash-settings-card',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [ButtonComponent, FormsModule, RouterLink, InputNumberModule, RadioButtonModule],
    template: `
    @if (can && loaded()) {
      <details class="csc">
        <summary><i class="pi pi-sliders-h" aria-hidden="true"></i> Règles de la trésorerie</summary>
        <div class="csc-field">
          <label for="csc-limit">Au-delà de ce montant, une autre personne valide (TND)</label>
          <p-inputNumber locale="fr-FR" inputId="csc-limit" [(ngModel)]="limit" mode="decimal" [min]="0"
                         [minFractionDigits]="0" [maxFractionDigits]="3" />
        </div>
        <div class="csc-field">
          <label for="csc-partner">Vers le compte d'un associé ou d'une société liée, au-delà de ce total en 30 jours, le gérant valide (TND)</label>
          <p-inputNumber locale="fr-FR" inputId="csc-partner" [(ngModel)]="partnerLimit" mode="decimal" [min]="0"
                         [minFractionDigits]="0" [maxFractionDigits]="3" />
        </div>
        <fieldset class="csc-field">
          <legend>Opération créée depuis une ligne de la banque, au-delà de ce montant</legend>
          @for (o of options; track o.value) {
            <div class="csc-opt">
              <p-radioButton [inputId]="'csc-' + o.value" name="csc-control" [value]="o.value" [(ngModel)]="control" />
              <label [for]="'csc-' + o.value"><strong>{{ o.label }}</strong><br /><small>{{ o.hint }}</small></label>
            </div>
          }
        </fieldset>
        <div class="csc-field">
          <label for="csc-gap">Écart de caisse accepté sans décision (TND)</label>
          <p-inputNumber locale="fr-FR" inputId="csc-gap" [(ngModel)]="tolerance" mode="decimal" [min]="0" [max]="1000"
                         [minFractionDigits]="0" [maxFractionDigits]="3" />
          <small class="csc-note">Jusqu'à ce montant, l'écart d'un comptage devient un coût tout de suite. Au-delà, le gérant décide.</small>
        </div>
        <div class="csc-field">
          <label for="csc-small">Total de ces petits manques en 30 jours, pour une caisse ou une personne (TND)</label>
          <p-inputNumber locale="fr-FR" inputId="csc-small" [(ngModel)]="smallTotal" mode="decimal" [min]="0"
                         [minFractionDigits]="0" [maxFractionDigits]="3" />
          <small class="csc-note">Au-delà, le manque suivant attend une décision, même petit.</small>
        </div>
        <div class="csc-opt">
          <input type="checkbox" id="csc-rib" [(ngModel)]="requireRib" />
          <label for="csc-rib"><strong>Virement seulement vers un RIB validé</strong><br />
            <small>Sans cette règle, HYDRA avertit mais laisse partir le virement.</small></label>
        </div>
        <div class="csc-opt">
          <input type="checkbox" id="csc-buyers" [(ngModel)]="buyersCreateParty" />
          <label for="csc-buyers"><strong>Les achats peuvent créer un fournisseur</strong><br />
            <small>Depuis une commande ou une facture. Ils ne changent pas une fiche et ne valident jamais un RIB.</small></label>
        </div>
        <p class="csc-note">Le gérant n'est jamais bloqué ; ce qu'il fait au-delà du seuil est journalisé.</p>
        <p><a [routerLink]="'/tresorerie/reglages-paiement'"><i class="pi pi-receipt" aria-hidden="true"></i> Modes de paiement et modèle du bon</a></p>
        <hydra-button label="Enregistrer" icon="save" kind="main" [busy]="saving()" (press)="save()" />
      </details>
    }
  `,
    styles: [`
    .csc { border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: 10px 14px; background: var(--hy-surface); margin: var(--hy-3) 0; }
    .csc summary { cursor: pointer; font-weight: 700; display: flex; gap: var(--hy-2); align-items: center; }
    .csc-field { display: flex; flex-direction: column; gap: 6px; margin: var(--hy-3) 0; border: 0; padding: 0; }
    .csc-field legend { font-weight: 600; margin-bottom: 6px; }
    .csc-opt { display: flex; gap: var(--hy-2); align-items: flex-start; margin-bottom: 6px; }
    .csc-opt small, .csc-note { color: var(--hy-ink-2); }
  `]
})
export class CashSettingsCardComponent implements OnInit {
  private bank = inject(BankService);
  private msgs = inject(MessageService);
  private auth = inject(AuthService);

  readonly options = BANK_CONTROL_OPTIONS;
  can = this.auth.can(PERM.ORG_SETTINGS);
  loaded = signal(false);
  saving = signal(false);
  limit: number | null = 1000;
  partnerLimit: number | null = 5000;
  control: BankCreateControl = 'REVIEW';
  tolerance: number | null = 1;
  smallTotal: number | null = 10;
  requireRib = false;
  buyersCreateParty = true;

  ngOnInit(): void {
    if (!this.can) return;
    this.bank.settings().subscribe({
      next: s => {
        this.limit = s.selfPostLimit;
        this.partnerLimit = s.partnerTransferLimit;
        this.control = s.bankCreateControl;
        this.tolerance = s.gapTolerance;
        this.smallTotal = s?.smallGapTotal ?? null;
        this.requireRib = s.requireRib;
        this.buyersCreateParty = s.buyersCreateParty;
        this.loaded.set(true);
      },
      error: () => this.loaded.set(false),
    });
  }

  save(): void {
    if (this.limit == null || this.partnerLimit == null) return;
    this.saving.set(true);
    this.bank.saveSettings({ selfPostLimit: this.limit, partnerTransferLimit: this.partnerLimit, bankCreateControl: this.control, gapTolerance: this.tolerance ?? 0, ...(this.smallTotal == null ? {} : { smallGapTotal: this.smallTotal }), requireRib: this.requireRib, buyersCreateParty: this.buyersCreateParty }).subscribe({
      next: s => {
        this.smallTotal = s?.smallGapTotal ?? null;
        this.saving.set(false);
        this.msgs.add({ severity: 'success', summary: 'Règles enregistrées' });
      },
      error: err => {
        this.saving.set(false);
        this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }
}
