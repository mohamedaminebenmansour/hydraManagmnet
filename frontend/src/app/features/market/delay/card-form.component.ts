import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Card, DelayApi } from './delay.api';
import { shown, typed } from './delay-words';

type Num = 'delayValue' | 'penaltyRate' | 'penaltyCap' | 'penaltyAmount' | 'requestDays' | 'answerDays' | 'reserveDays' | 'rainMm' | 'windKmh' | 'guaranteePercent' | 'guaranteeDays' | 'advancePercent';
interface NumField { key: Num; label: string; max: number; decimals?: number; needed?: boolean; help?: string }

/** T94 (DA1): « Fiche contrat », filled once from the CCAP. Only the delay is needed to start; the usual values of the company fill the rest. */
@Component({
  selector: 'app-card-form',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Fiche contrat" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <p class="hint">Recopiez le cahier des charges (CCAP). Le délai suffit pour commencer.</p>
        <div class="two">
          @let d = field.delayValue;
          <hydra-field label="Délai du marché" for="cc-delayValue" [error]="tried() ? error(d) : ''">
            <span class="with"><input #dv id="cc-delayValue" class="hy-input num" inputmode="numeric" [value]="text().delayValue" (input)="put('delayValue', dv.value)" />
              <select #du class="hy-input" aria-label="Unité du délai" (change)="unit.set($any(du.value)); dirty.set(true)">
                <option value="DAY" [selected]="unit() === 'DAY'">jours</option><option value="MONTH" [selected]="unit() === 'MONTH'">mois</option></select></span>
          </hydra-field>
          <hydra-field label="Le délai commence" for="cc-rule">
            <select #r id="cc-rule" class="hy-input" (change)="rule.set($any(r.value)); dirty.set(true)">
              <option value="DAY_AFTER" [selected]="rule() === 'DAY_AFTER'">Le lendemain de l'ordre</option><option value="SAME_DAY" [selected]="rule() === 'SAME_DAY'">Le jour de l'ordre</option></select>
          </hydra-field>
        </div>

        <h3>Pénalités de retard</h3>
        <div class="two">
          @for (f of penalties; track f.key) {
            <hydra-field [label]="f.label" [for]="'cc-' + f.key" [help]="f.help ?? ''" [optional]="!f.needed" [error]="tried() ? error(f) : ''">
              <input #i [id]="'cc-' + f.key" class="hy-input num" inputmode="decimal" [value]="text()[f.key]" (input)="put(f.key, i.value)" /></hydra-field>
          }
        </div>

        <h3>Demandes et réponses</h3>
        <div class="two">
          @for (f of waits; track f.key) {
            <hydra-field [label]="f.label" [for]="'cc-' + f.key" [help]="f.help ?? ''" [optional]="!f.needed" [error]="tried() ? error(f) : ''">
              <input #i [id]="'cc-' + f.key" class="hy-input num" inputmode="decimal" [value]="text()[f.key]" (input)="put(f.key, i.value)" /></hydra-field>
          }
        </div>
        <label class="tick"><input type="checkbox" [checked]="journal()" (change)="journal.set(!journal()); dirty.set(true)" /> Le journal de chantier est la preuve demandée</label>
        <label class="tick"><input type="checkbox" [checked]="sub()" (change)="sub.set(!sub()); dirty.set(true)" />
          <span>Le client doit accepter chaque sous-traitant<small>C'est la règle des marchés publics (décret 2014-1039, art. 88).</small></span></label>

        <h3>Argent à demander au client</h3>
        <div class="two">
          <hydra-field label="Offre remise le" for="cc-offer" [optional]="true" help="Si l'ordre de commencer vient trop tard, HYDRA propose l'actualisation des prix.">
            <hydra-date-input inputId="cc-offer" [value]="offer()" (valueChange)="offer.set($event); dirty.set(true)" /></hydra-field>
          <hydra-field [label]="advance.label" for="cc-advancePercent" [optional]="true" [help]="advance.help!" [error]="tried() ? error(advance) : ''">
            <input #ad id="cc-advancePercent" class="hy-input num" inputmode="decimal" [value]="text().advancePercent" (input)="put('advancePercent', ad.value)" /></hydra-field>
        </div>

        <h3>Dates et papiers</h3>
        <div class="two">
          <hydra-field label="Marché notifié le" for="cc-notified" [optional]="true"><hydra-date-input inputId="cc-notified" [value]="notified()" (valueChange)="notified.set($event); dirty.set(true)" /></hydra-field>
          <hydra-field label="Réception provisoire le" for="cc-finished" [optional]="true" help="Elle arrête le compteur et la pénalité. C'est la même date que dans « Fin de chantier ».">
            <hydra-date-input inputId="cc-finished" [value]="finished()" (valueChange)="finished.set($event); dirty.set(true)" /></hydra-field>
        </div>
        <hydra-field label="Pièces à joindre à chaque décompte" for="cc-papers" [optional]="true">
          <textarea #p id="cc-papers" class="hy-input" rows="2" maxlength="1000" placeholder="Attachement signé, attestation fiscale, attestation CNSS…" [value]="papers()" (input)="papers.set(p.value); dirty.set(true)"></textarea></hydra-field>
        <hydra-field label="Note" for="cc-note" [optional]="true"><textarea #n id="cc-note" class="hy-input" rows="2" maxlength="1000" [value]="note()" (input)="note.set(n.value); dirty.set(true)"></textarea></hydra-field>
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer la fiche" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    h3 { margin: var(--hy-2) 0 0; font-size: var(--hy-text); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4) var(--hy-3); align-items: start; }
    .with { display: grid; grid-template-columns: 1fr 6.5rem; gap: var(--hy-2); }
    .num { text-align: end; }
    .tick { display: flex; gap: var(--hy-2); align-items: flex-start; min-height: var(--hy-touch); }
    .tick input { width: 20px; height: 20px; margin: 2px 0 0; }
    small, .hint { display: block; margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class CardFormComponent {
  readonly saved = output<void>();
  private readonly api = inject(DelayApi);
  private readonly msgs = inject(MessageService);
  private market = '';
  private version = 0;

  protected readonly field = { delayValue: { key: 'delayValue', label: 'Délai', max: 5000, needed: true } as NumField };
  protected readonly penalties: NumField[] = [
    { key: 'penaltyRate', label: 'Pénalité par jour (‰)', max: 100, decimals: 3, needed: true, help: 'Pour mille du marché, chaque jour de retard.' },
    { key: 'penaltyCap', label: 'Plafond (%)', max: 100, decimals: 2, needed: true, help: 'La pénalité ne monte plus après.' },
    { key: 'penaltyAmount', label: 'Montant de base (TND)', max: 1e12, decimals: 3, help: 'Vide : le montant HT du marché.' },
  ];
  protected readonly waits: NumField[] = [
    { key: 'requestDays', label: 'Jours pour demander un arrêt', max: 365, needed: true, help: 'Après le premier jour d\'arrêt.' },
    { key: 'answerDays', label: 'Jours pour la réponse du client', max: 365, needed: true },
    { key: 'reserveDays', label: 'Jours pour des réserves sur un ordre', max: 365, needed: true },
    { key: 'rainMm', label: 'Seuil de pluie (mm par jour)', max: 1000, decimals: 1 }, { key: 'windKmh', label: 'Seuil de vent (km/h)', max: 1000, decimals: 1 },
    { key: 'guaranteePercent', label: 'Cautionnement définitif (%)', max: 100, decimals: 2 }, { key: 'guaranteeDays', label: 'Jours pour le remettre', max: 365 },
  ];
  protected readonly advance: NumField = { key: 'advancePercent', label: 'Avance prévue (%)', max: 100, decimals: 2, help: 'Vide : le marché n\'en prévoit pas.' };
  protected readonly offer = signal('');
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly text = signal<Record<Num, string>>({} as Record<Num, string>);
  protected readonly unit = signal<Card['delayUnit']>('DAY');
  protected readonly rule = signal<Card['startRule']>('DAY_AFTER');
  protected readonly journal = signal(false);
  protected readonly sub = signal(true);
  protected readonly notified = signal('');
  protected readonly finished = signal('');
  protected readonly papers = signal('');
  protected readonly note = signal('');
  private readonly all = [this.field.delayValue, ...this.penalties, ...this.waits, this.advance];
  private readonly bad = computed(() => this.all.some(f => this.error(f)));

  show(market: string, c: Card): void {
    this.market = market;
    this.version = c.version;
    this.text.set(Object.fromEntries(this.all.map(f => [f.key, shown(c[f.key])])) as Record<Num, string>);
    this.unit.set(c.delayUnit);
    this.rule.set(c.startRule);
    this.journal.set(c.journalRequired);
    this.sub.set(c.subApproval);
    this.notified.set(c.notifiedOn ?? '');
    this.offer.set(c.offerOn ?? '');
    this.finished.set(c.finishedOn ?? '');
    this.papers.set(c.billPapers ?? '');
    this.note.set(c.note ?? '');
    this.tried.set(false);
    this.dirty.set(false);
    this.busy.set(false);
    this.open.set(true);
  }

  protected put(k: Num, v: string): void { this.text.update(t => ({ ...t, [k]: v })); this.dirty.set(true); }

  protected error(f: NumField): string {
    const v = typed(this.text()[f.key] ?? '', f.key === 'delayValue' && this.unit() === 'MONTH' ? 120 : f.max, f.decimals);
    if (v === null) return f.needed ? 'Écrivez un nombre.' : '';
    if (Number.isNaN(v)) return f.max > 5000 ? 'Écrivez un montant comme 1 500,500.' : `Un nombre jusqu'à ${f.key === 'delayValue' && this.unit() === 'MONTH' ? 120 : f.max}.`;
    return v === 0 && ['delayValue', 'penaltyAmount', 'rainMm', 'windKmh', 'guaranteePercent', 'advancePercent'].includes(f.key) ? 'Plus que zéro, ou laissez vide.' : '';
  }

  protected save(): void {
    this.tried.set(true);
    if (this.bad() || this.busy()) return;
    const n = (k: Num) => { const f = this.all.find(x => x.key === k)!; return typed(this.text()[k], f.max, f.decimals); };
    this.busy.set(true);
    this.api.saveCard(this.market, {
      saved: true, delayValue: n('delayValue'), delayUnit: this.unit(), startRule: this.rule(), penaltyRate: n('penaltyRate')!, penaltyCap: n('penaltyCap')!, penaltyAmount: n('penaltyAmount'),
      requestDays: n('requestDays')!, answerDays: n('answerDays')!, reserveDays: n('reserveDays')!, rainMm: n('rainMm'), windKmh: n('windKmh'), journalRequired: this.journal(), subApproval: this.sub(),
      guaranteePercent: n('guaranteePercent'), guaranteeDays: n('guaranteeDays'), notifiedOn: this.notified() || null, finishedOn: this.finished() || null, billPapers: this.papers().trim() || null,
      note: this.note().trim() || null, version: this.version, offerOn: this.offer() || null, advancePercent: n('advancePercent'),
    }).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Fiche contrat enregistrée' }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Fiche non enregistrée', detail: serverMessage(e, 'Réessayez dans un instant.') }); },
    });
  }
}
