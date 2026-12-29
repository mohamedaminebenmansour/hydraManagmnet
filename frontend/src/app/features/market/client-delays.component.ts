import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Detail, MarketApi } from './market.api';

/** T88 (CB9): how long this client may take before HYDRA says « en retard ». It changes no amount. */
@Component({
  selector: 'app-client-delays',
  imports: [ButtonComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Délais prévus au contrat" kind="window" [(open)]="open">
      <div class="form">
        <hydra-field label="Réponse du client, en jours après le dépôt" for="cd-accept" [error]="wrong(accept(), 365) ? 'Un nombre entre 0 et 365.' : ''" help="Marché public : 8 jours (décret 2014-1039, art. 101).">
          <input #a id="cd-accept" class="hy-input" inputmode="numeric" maxlength="3" [value]="accept()" (input)="accept.set(a.value)" />
        </hydra-field>
        <hydra-field label="Paiement, en jours après l'acceptation" for="cd-pay" [error]="wrong(pay(), 730) ? 'Un nombre entre 0 et 730.' : ''" help="Marché public : 45 jours (art. 103 : 30 pour l'ordre, 15 pour le comptable).">
          <input #p id="cd-pay" class="hy-input" inputmode="numeric" maxlength="3" [value]="pay()" (input)="pay.set(p.value)" />
        </hydra-field>
      </div>
      <hydra-button foot label="Annuler" (press)="open.set(false)" />
      <hydra-button foot kind="main" icon="ok" label="Enregistrer les délais" [busy]="busy()" [disabled]="bad()" why="Écrivez un nombre de jours dans chaque case." (press)="save()" />
    </hydra-panel>
  `,
  styles: `.form { display: grid; gap: var(--hy-4); }`,
})
export class ClientDelaysComponent {
  readonly saved = output<void>();
  private readonly api = inject(MarketApi);
  private readonly msgs = inject(MessageService);
  private market = '';
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly accept = signal('');
  protected readonly pay = signal('');
  protected readonly wrong = (v: string, max: number) => !/^\d+$/.test(v.trim()) || Number(v) > max;
  protected readonly bad = computed(() => this.wrong(this.accept(), 365) || this.wrong(this.pay(), 730));

  show(d: Detail): void {
    this.market = d.market.id;
    this.accept.set(String(d.life!.acceptDays));
    this.pay.set(String(d.life!.payDays));
    this.open.set(true);
  }

  protected save(): void {
    this.busy.set(true);
    this.api.delays(this.market, Number(this.accept()), Number(this.pay())).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Délais enregistrés' }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 8000 }); },
    });
  }
}
