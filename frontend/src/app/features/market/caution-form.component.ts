import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { CAUTIONS, Caution, CautionKind, ComingApi } from './coming.api';
import { readNumber } from './market-words';

const text = (v: number | null | undefined) => (v == null ? '' : String(v).replace('.', ','));

/** T65 (AA10): one caution of the market. « Argent bloqué » is the only amount that comes back in the forecast. */
@Component({
  selector: 'app-caution-form',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="caution() ? 'Modifier la caution' : 'Nouvelle caution'" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <hydra-field label="Type" for="ca-kind">
          <select #k id="ca-kind" class="hy-input" [value]="kind()" (change)="kind.set($any(k.value)); dirty.set(true)">
            @for (o of kinds; track o[0]) { <option [value]="o[0]" [selected]="o[0] === kind()">{{ o[1] }}</option> }
          </select>
        </hydra-field>
        <div class="two">
          <hydra-field label="Montant (TND)" for="ca-amount" [error]="tried() ? amountError() : ''">
            <input #a id="ca-amount" class="hy-input num" inputmode="decimal" [value]="amount()" (input)="amount.set(a.value); dirty.set(true)" />
          </hydra-field>
          <hydra-field label="Argent bloqué (TND)" for="ca-blocked" [error]="tried() ? blockedError() : ''" help="0 si la banque ne garde pas d'argent.">
            <input #b id="ca-blocked" class="hy-input num" inputmode="decimal" [value]="blocked()" (input)="blocked.set(b.value); dirty.set(true)" />
          </hydra-field>
          <hydra-field label="Banque" for="ca-bank"><input #n id="ca-bank" class="hy-input" maxlength="120" [value]="bank()" (input)="bank.set(n.value); dirty.set(true)" /></hydra-field>
          <hydra-field label="Numéro" for="ca-ref"><input #r id="ca-ref" class="hy-input" maxlength="60" [value]="reference()" (input)="reference.set(r.value); dirty.set(true)" /></hydra-field>
          <hydra-field label="Émise le" for="ca-issued"><hydra-date-input inputId="ca-issued" [value]="issued()" (valueChange)="issued.set($event); dirty.set(true)" /></hydra-field>
          <hydra-field label="À récupérer le" for="ca-expected"><hydra-date-input inputId="ca-expected" [value]="expected()" (valueChange)="expected.set($event); dirty.set(true)" /></hydra-field>
        </div>
        @if (caution()) {
          <hydra-field label="Récupérée le (mainlevée)" for="ca-released" help="Remplissez-la quand la banque a rendu la caution : elle quitte la prévision.">
            <hydra-date-input inputId="ca-released" [value]="released()" (valueChange)="released.set($event); dirty.set(true)" />
          </hydra-field>
        }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer la caution" [busy]="busy()" (press)="save()" />
      @if (caution()) { <hydra-button foot kind="danger" icon="remove" label="Retirer" [busy]="busy()" (press)="remove()" /> }
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4) var(--hy-3); align-items: start; }
    .num { text-align: end; }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class CautionFormComponent {
  readonly saved = output<void>();
  private readonly api = inject(ComingApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private market = '';
  protected readonly kinds = Object.entries(CAUTIONS);
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly caution = signal<Caution | null>(null);
  protected readonly kind = signal<CautionKind>('FINAL');
  protected readonly amount = signal('');
  protected readonly blocked = signal('');
  protected readonly bank = signal('');
  protected readonly reference = signal('');
  protected readonly issued = signal('');
  protected readonly expected = signal('');
  protected readonly released = signal('');
  protected readonly amountError = computed(() => { const v = readNumber(this.amount()); return v && v > 0 ? '' : 'Écrivez un montant comme 1 500,500.'; });
  protected readonly blockedError = computed(() => {
    const v = this.blocked().trim() ? readNumber(this.blocked()) : 0;
    return v == null || Number.isNaN(v) || v < 0 || v > (readNumber(this.amount()) || 0) ? 'Entre 0 et le montant de la caution.' : '';
  });

  show(market: string, c: Caution | null): void {
    this.market = market;
    this.caution.set(c);
    this.kind.set(c?.kind ?? 'FINAL');
    this.amount.set(text(c?.amount));
    this.blocked.set(text(c?.blocked));
    this.bank.set(c?.bank ?? '');
    this.reference.set(c?.reference ?? '');
    this.issued.set(c?.issuedOn ?? '');
    this.expected.set(c?.expectedOn ?? '');
    this.released.set(c?.releasedOn ?? '');
    this.dirty.set(false);
    this.tried.set(false);
    this.open.set(true);
  }

  protected save(): void {
    this.tried.set(true);
    if (this.amountError() || this.blockedError()) return;
    const c = this.caution();
    const r = { kind: this.kind(), bank: this.bank().trim() || null, reference: this.reference().trim() || null, amount: readNumber(this.amount())!, blocked: readNumber(this.blocked()) || 0,
      issuedOn: this.issued() || null, expectedOn: this.expected() || null, releasedOn: this.released() || null, note: c?.note ?? null, version: c?.version ?? 0 };
    this.send(c ? this.api.changeCaution(c.id, r) : this.api.addCaution(this.market, r), 'Caution enregistrée');
  }

  protected async remove(): Promise<void> {
    const c = this.caution()!;
    const text = 'Retirez une caution saisie par erreur. Si la banque l\'a rendue, remplissez plutôt « Récupérée le ».';
    if (await this.asker.ask({ title: 'Retirer cette caution', text, yes: 'Oui, la retirer', no: 'Non, la garder' })) this.send(this.api.removeCaution(c.id, c.version), 'Caution retirée');
  }

  private send(call: ReturnType<ComingApi['addCaution']>, done: string): void {
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: done }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 8000 }); },
    });
  }
}
