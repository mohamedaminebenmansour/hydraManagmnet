import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { MessageService } from 'primeng/api';
import { seen } from '@app/core/edition';
import { AuthService } from '@app/core/auth.service';
import { formatDate, partyRoles } from '@app/core/models/cash.model';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { PurchaseTaxService, TaxInForce, taxValueText } from '@app/core/services/purchase-tax.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

/** Mirrors tn.hydra.cash.PartyTermsService.Terms. */
export interface PartyTerms {
  supplier: boolean; sub: boolean; main: string; sells: string | null; contactName: string | null; email: string | null; paymentDays: number | null; paymentEndOfMonth: boolean;
  usualTva: number | null; withholdingTaxId?: string | null; withholdingName?: string | null; withholdingNone?: string | null;
  blockedAt: string | null; blockedBy: string | null; blockedReason: string | null; edition?: string | null;
}

/** « 30 jours, fin de mois ». */
export function delayWords(t: Pick<PartyTerms, 'paymentDays' | 'paymentEndOfMonth'>): string {
  if (t.paymentDays == null) return '';
  return (t.paymentDays === 0 ? 'Comptant' : t.paymentDays + ' jours') + (t.paymentEndOfMonth ? ', fin de mois' : '');
}

const EMPTY = { supplier: true, sub: false, main: 'SUPPLIER', sells: '', contactName: '', email: '', days: '', endOfMonth: false, tva: '', withholding: '', exempt: '' };

/** T92 (docs/modules/cash/fournisseur-rapide.md): what this third party does for us, its usual terms, and « Bloquer ». */
@Component({
  selector: 'app-party-terms-card',
  imports: [ButtonComponent, ChoiceComponent, FieldComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (data(); as d) {
      <section class="card" aria-label="Rôles et conditions">
        @if (d.blockedReason) {
          <p class="blocked"><hydra-icon name="refused" /> <span><strong>Bloqué : {{ d.blockedReason }}</strong>
            <small>{{ d.blockedBy }}, le {{ date(d.blockedAt) }}. Aucune nouvelle commande. Ses factures restent à payer.</small></span></p>
        }
        <div class="head">
          <h2>Rôles et conditions</h2>
          @if (canEdit && !readOnly()) {
            <hydra-button label="Modifier" (press)="edit(d)" />
            @if (d.blockedReason) { <hydra-button label="Débloquer" icon="ok" [busy]="busy()" (press)="unblock()" /> }
            @else { <hydra-button label="Bloquer" icon="refused" (press)="reason.set(''); error.set(''); blocking.set(true)" /> }
          }
        </div>
        <dl>
          @for (f of fields(d); track f.label) { <div><dt>{{ f.label }}</dt><dd [class.none]="!f.value">{{ f.value || 'Non renseigné' }}</dd></div> }
        </dl>
      </section>
    }

    <hydra-panel title="Rôles et conditions" [(open)]="editing" [dirty]="touched()">
      <div class="form" (input)="touched.set(true)">
        <fieldset>
          <legend>Il est pour nous…</legend>
          <label><input type="checkbox" [checked]="form().supplier" (change)="set({ supplier: !form().supplier })" /> Fournisseur</label>
          <label><input type="checkbox" [checked]="form().sub" (change)="set({ sub: !form().sub })" /> Sous-traitant</label>
          <small>Aucun des deux : client, administration ou autre.</small>
        </fieldset>
        @if (form().supplier && form().sub) {
          <div class="group"><strong>Surtout…</strong>
            <hydra-choice label="Rôle principal" [options]="mains" [value]="form().main" (valueChange)="set({ main: $event }); touched.set(true)" />
            <small>S'il est surtout fournisseur, un paiement sans facture est signalé.</small></div>
        }
        <hydra-field label="Ce qu'il vend ou fait" for="pt-sells" [optional]="true"><input #sells id="pt-sells" class="hy-input" maxlength="200" placeholder="Tubes, vannes" [value]="form().sells" (input)="set({ sells: sells.value })" /></hydra-field>
        <div class="two">
          <hydra-field label="Délai de paiement (jours)" for="pt-days" [optional]="true" help="L'échéance se remplit sur la facture.">
            <input #days id="pt-days" class="hy-input" inputmode="numeric" maxlength="3" placeholder="30" [value]="form().days" (input)="set({ days: days.value })" />
          </hydra-field>
          <hydra-field label="TVA habituelle (%)" for="pt-tva" [optional]="true" help="Proposée en premier sur la facture.">
            <input #tva id="pt-tva" class="hy-input" inputmode="decimal" maxlength="6" placeholder="19" [value]="form().tva" (input)="set({ tva: tva.value })" />
          </hydra-field>
        </div>
        @if (form().days.trim()) { <label class="check"><input type="checkbox" [checked]="form().endOfMonth" (change)="set({ endOfMonth: !form().endOfMonth })" /> Compté jusqu'à la fin du mois</label> }
        <hydra-field label="Retenue à la source" for="pt-tax" [optional]="true" help="Gardée sur ses paiements et versée à l'État. En cas de doute, demandez à votre comptable.">
          <select #tax id="pt-tax" class="hy-input" (change)="set({ withholding: tax.value })">
            <option value="" [selected]="!form().withholding">Je ne sais pas encore</option>
            @for (r of rules(); track r.id) { <option [value]="r.id" [selected]="r.id === form().withholding">{{ r.name }}, {{ percent(r.value) }}</option> }
            <option value="NONE" [selected]="form().withholding === 'NONE'">Sans retenue</option>
          </select>
        </hydra-field>
        @if (form().withholding === 'NONE') {
          <hydra-field label="Pourquoi sans retenue ?" for="pt-exempt"><input #ex id="pt-exempt" class="hy-input" maxlength="200" placeholder="Attestation d'exonération, électricité, eau…" [value]="form().exempt" (input)="set({ exempt: ex.value })" /></hydra-field>
        }
        <div class="two">
          <hydra-field label="Contact" for="pt-who" [optional]="true"><input #who id="pt-who" class="hy-input" maxlength="120" [value]="form().contactName" (input)="set({ contactName: who.value })" /></hydra-field>
          <hydra-field label="E-mail" for="pt-mail" [optional]="true"><input #mail id="pt-mail" class="hy-input" type="email" maxlength="120" [value]="form().email" (input)="set({ email: mail.value })" /></hydra-field>
        </div>
        @if (error()) { <p class="bad" role="alert"><hydra-icon name="late" /> {{ error() }}</p> }
      </div>
      <div foot><hydra-button label="Enregistrer" icon="ok" kind="main" [busy]="busy()" (press)="save()" /></div>
    </hydra-panel>

    <hydra-panel title="Bloquer ce tiers" kind="window" [(open)]="blocking">
      <div class="form">
        <p>On ne pourra plus lui faire de commande. Ce qu'on lui doit reste à payer, avec un avertissement.</p>
        <hydra-field label="Pourquoi ?" for="pt-why" [error]="error()" help="La personne qui commande verra cette raison."><input #why id="pt-why" class="hy-input" maxlength="250" [value]="reason()" (input)="reason.set(why.value)" /></hydra-field>
      </div>
      <div foot>
        <hydra-button label="Annuler" (press)="blocking.set(false)" />
        <hydra-button label="Bloquer" icon="refused" kind="danger" [busy]="busy()" [disabled]="!reason().trim()" why="Écrivez le motif." (press)="block()" />
      </div>
    </hydra-panel>
  `,
  styles: `
    .card { margin: var(--hy-3) 0; padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .head { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    h2 { flex: 1; margin: 0; font-size: var(--hy-text); }
    dl { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: var(--hy-3); margin: var(--hy-3) 0 var(--hy-2); }
    dt, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dd { margin: 2px 0 0; font-weight: 600; overflow-wrap: anywhere; }
    .none { color: var(--hy-ink-2); font-weight: 400; }
    .blocked { display: flex; gap: var(--hy-2); margin: 0 0 var(--hy-3); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-bad-soft); color: var(--hy-bad); }
    .blocked span, .group, .form { display: grid; gap: var(--hy-1); }
    .form { gap: var(--hy-5); }
    .form p { margin: 0; }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--hy-4); }
    fieldset { display: flex; flex-wrap: wrap; gap: var(--hy-1) var(--hy-5); margin: 0; padding: 0; border: 0; }
    legend { font-weight: 600; }
    fieldset small { flex-basis: 100%; }
    label { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); cursor: pointer; }
    .bad { color: var(--hy-bad); }
  `,
})
export class PartyTermsCardComponent {
  private readonly http = inject(HttpClient);
  private readonly taxes = inject(PurchaseTaxService);
  private readonly msgs = inject(MessageService);
  protected readonly canEdit = inject(AuthService).can(PERM.PARTY_MANAGE);

  readonly partyId = input.required<string>();
  /** A merged record is an alias: it is read, not changed. */
  readonly readOnly = input(false);
  readonly changed = output<void>();

  protected readonly mains: ChoiceOption[] = [{ value: 'SUPPLIER', label: 'Fournisseur', icon: 'buy' }, { value: 'SUB', label: 'Sous-traitant', icon: 'work' }];
  protected readonly date = formatDate;
  protected readonly rules = signal<TaxInForce[]>([]);
  protected readonly percent = (v: number) => taxValueText('PERCENT', v);
  protected readonly data = signal<PartyTerms | null>(null);
  protected readonly editing = signal(false);
  protected readonly blocking = signal(false);
  protected readonly touched = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly reason = signal('');
  protected readonly form = signal(EMPTY);
  private readonly url = computed(() => `/api/parties/${this.partyId()}`);

  constructor() {
    effect(() => {
      const url = this.url();
      untracked(() => this.http.get<PartyTerms>(url + '/terms').subscribe({ next: d => this.data.set(d), error: () => this.data.set(null) }));
    });
  }

  protected fields(d: PartyTerms) {
    return [{ label: 'Rôle', value: partyRoles({ type: d.main, supplier: d.supplier, sub: d.sub }) }, { label: "Ce qu'il vend ou fait", value: d.sells }, { label: 'Délai de paiement', value: delayWords(d) },
      { label: 'TVA habituelle', value: d.usualTva == null ? '' : String(d.usualTva).replace('.', ',') + ' %' },
      { label: 'Retenue à la source', value: d.withholdingNone ? 'Sans : ' + d.withholdingNone : d.withholdingName }, { label: 'Contact', value: [d.contactName, d.email].filter(Boolean).join(' · ') }];
  }

  protected set(part: Partial<typeof EMPTY>): void { this.form.update(f => ({ ...f, ...part })); }

  protected edit(d: PartyTerms): void {
    this.form.set({ supplier: d.supplier, sub: d.sub, main: d.main === 'SUB' ? 'SUB' : 'SUPPLIER', sells: d.sells ?? '', contactName: d.contactName ?? '', email: d.email ?? '',
      days: d.paymentDays == null ? '' : String(d.paymentDays), endOfMonth: d.paymentEndOfMonth, tva: d.usualTva == null ? '' : String(d.usualTva).replace('.', ','),
      withholding: d.withholdingNone ? 'NONE' : d.withholdingTaxId ?? '', exempt: d.withholdingNone ?? '' });
    this.taxes.withholdings().subscribe({ next: r => this.rules.set(r), error: () => this.rules.set([]) });
    this.error.set('');
    this.touched.set(false);
    this.editing.set(true);
  }

  protected save(): void {
    const { days, tva, endOfMonth, withholding, exempt, ...f } = this.form();
    const paymentDays = days.trim() ? Number(days.trim()) : null, usualTva = tva.trim() ? Number(tva.trim().replace(',', '.')) : null;
    if (paymentDays != null && !Number.isInteger(paymentDays)) { this.error.set('Le délai est un nombre de jours, par exemple 30.'); return; }
    if (usualTva != null && Number.isNaN(usualTva)) { this.error.set('La TVA est un pourcentage, par exemple 19.'); return; }
    if (withholding === 'NONE' && exempt.trim().length < 3) { this.error.set('Écrivez pourquoi ce tiers est payé sans retenue.'); return; }
    const kept = { withholdingTaxId: withholding && withholding !== 'NONE' ? withholding : null, withholdingNone: withholding === 'NONE' ? exempt.trim() : null };
    this.send(this.http.put<PartyTerms>(this.url() + '/terms', { ...f, paymentDays, paymentEndOfMonth: endOfMonth, usualTva, ...kept }, seen(this.data()?.edition)), 'Conditions enregistrées');
  }

  protected block(): void { this.send(this.http.post<PartyTerms>(this.url() + '/block', { reason: this.reason().trim() }), 'Tiers bloqué'); }

  protected unblock(): void { this.send(this.http.delete<PartyTerms>(this.url() + '/block'), 'Tiers débloqué'); }

  private send(call: ReturnType<typeof this.http.put<PartyTerms>>, done: string): void {
    this.busy.set(true);
    this.error.set('');
    call.subscribe({
      next: () => {
        this.http.get<PartyTerms>(this.url() + '/terms').subscribe(d => this.data.set(d));             // with its new edition
        this.busy.set(false);
        this.editing.set(false);
        this.blocking.set(false);
        this.msgs.add({ severity: 'success', summary: done });
        this.changed.emit();
      },
      error: err => {
        this.busy.set(false);
        const text = serverMessage(err, 'Réessayez.');
        this.error.set(text);
        if (!this.editing() && !this.blocking()) this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: text });
      },
    });
  }
}
