import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { PaperSettingsService } from '@app/core/services/paper-settings.service';
import { RateKind, TaxRateService } from '@app/core/services/tax-rate.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Detail, MarketApi, MarketRequest, Option } from './market.api';
import { marketErrors, readNumber } from './market-words';

/**
 * « Nouveau marché » and « Modifier le marché » (spec §4, MK6): a chantier with an active bordereau, its client, its rates and its start advance.
 * Once a décompte is issued, the client, the rates and the advance are locked (the database refuses them too).
 */
@Component({
  selector: 'app-market-form',
  imports: [ButtonComponent, ChoiceComponent, DateInputComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="detail() ? 'Modifier le marché' : 'Nouveau marché'" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <hydra-field label="Chantier" for="mk-site" [error]="shown('projectId')"
                     [help]="detail() || projects().length ? 'Les prix sont ceux du bordereau actif du chantier.' : 'Aucun chantier avec un bordereau actif et sans marché : importez d\\'abord le bordereau (Chantiers, Bordereau).'">
          <select #s id="mk-site" class="hy-input" [disabled]="!!detail()" (change)="projectId.set(s.value); dirty.set(true)">
            <option value="">{{ detail()?.market?.projectName ?? 'Choisir' }}</option>
            @for (o of projects(); track o.id) { <option [value]="o.id" [selected]="o.id === projectId()">{{ o.label }}</option> }
          </select>
        </hydra-field>
        <hydra-field label="Client (maître d'ouvrage)" for="mk-client" [error]="shown('partyId')">
          <select #p id="mk-client" class="hy-input" [disabled]="locked()" (change)="partyId.set(p.value); dirty.set(true)">
            <option value="">Choisir</option>
            @for (o of parties(); track o.id) { <option [value]="o.id" [selected]="o.id === partyId()">{{ o.label }}</option> }
          </select>
        </hydra-field>
        <div class="two">
          <hydra-field label="Référence du marché" for="mk-ref" [error]="shown('reference')" help="Par exemple : n° du marché ou de l'appel d'offres.">
            <input #r id="mk-ref" class="hy-input" maxlength="60" [value]="reference()" (input)="reference.set(r.value); dirty.set(true)" />
          </hydra-field>
          <hydra-field label="Signé le" for="mk-signed" [optional]="true">
            <hydra-date-input inputId="mk-signed" [value]="signedOn()" (valueChange)="signedOn.set($event); dirty.set(true)" />
          </hydra-field>
        </div>

        <h3>Taux du marché</h3>
        @if (locked()) { <p class="note">Un décompte est émis : le client, les taux et l'avance ne changent plus. Une loi change un taux ? Réglages, Entreprise, Taux.</p> }
        <div class="three">
          @for (f of rates; track f.key) {
            <hydra-field [label]="f.label" [for]="'mk-' + f.key" [error]="shown(f.key)" [help]="f.help">
              <input #i [id]="'mk-' + f.key" class="hy-input num" inputmode="decimal" [disabled]="locked()" [value]="values()[f.key]"
                     (input)="set(f.key, i.value)" />
            </hydra-field>
          }
        </div>
        <hydra-choice label="Retenue de garantie calculée sur" [options]="bases" [value]="base()" (valueChange)="setBase($any($event))" />
        <p class="hint">Retenue à la source et retenue de TVA : taux à confirmer par votre comptable. Mettez 0 pour un client privé qui ne retient rien.</p>
        <hydra-field label="Note" for="mk-note" [optional]="true">
          <textarea #n id="mk-note" class="hy-input" rows="2" maxlength="1000" [value]="note()" (input)="note.set(n.value); dirty.set(true)"></textarea>
        </hydra-field>
      </div>
      <hydra-button foot kind="main" icon="ok" [label]="detail() ? 'Enregistrer' : 'Créer le marché'" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: start; }
    .three { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--hy-3); align-items: start; }
    h3 { margin: var(--hy-2) 0 0; font-size: var(--hy-text-l); }
    .note { margin: 0; padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); color: var(--hy-wait); background: var(--hy-wait-soft); font-weight: 600; }
    .hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .num { text-align: end; font-variant-numeric: tabular-nums; }
    @media (max-width: 600px) { .two, .three { grid-template-columns: 1fr; } }
  `,
})
export class MarketFormComponent {
  readonly saved = output<string>();
  private readonly api = inject(MarketApi);
  private readonly msgs = inject(MessageService);
  private readonly taxes = inject(TaxRateService);
  private readonly papers = inject(PaperSettingsService);

  protected readonly bases: ChoiceOption[] = [{ value: 'TTC', label: 'Retenue de garantie sur le TTC', icon: 'money' }, { value: 'HT', label: 'Retenue de garantie sur le HT', icon: 'taxes' }];
  protected readonly rates = [
    { key: 'vatRate', label: 'TVA (%)', help: '' },
    { key: 'retentionRate', label: 'Retenue de garantie (%)', help: '' },
    { key: 'rsRate', label: 'Retenue à la source (%)', help: '' },
    { key: 'vatWithholdingRate', label: 'Retenue de TVA (%)', help: 'De la TVA. Client public.' },
    { key: 'advanceAmount', label: 'Avance (TND)', help: 'De démarrage, reçue du client.' },
    { key: 'advanceRecoveryRate', label: 'Remboursement (%)', help: 'De l\'avance, sur les travaux HT de chaque décompte.' },
  ] as const;
  protected readonly open = signal(false);
  protected readonly detail = signal<Detail | null>(null);
  protected readonly projects = signal<Option[]>([]);
  protected readonly parties = signal<Option[]>([]);
  protected readonly projectId = signal('');
  protected readonly partyId = signal('');
  protected readonly reference = signal('');
  protected readonly signedOn = signal('');
  protected readonly base = signal<'HT' | 'TTC'>('TTC');
  protected readonly note = signal('');
  protected readonly values = signal<Record<string, string>>({});
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  private readonly tried = signal(false);

  protected readonly locked = computed(() => (this.detail()?.decomptes ?? []).some(d => d.status === 'ISSUED'));
  private readonly request = computed<MarketRequest>(() => {
    const v = this.values(), n = (k: string) => readNumber(v[k] ?? '');
    return {
      projectId: this.detail()?.market.projectId ?? (this.projectId() || null), partyId: this.partyId() || null, reference: this.reference(),
      signedOn: this.signedOn() || null, vatRate: n('vatRate'), retentionRate: n('retentionRate'), retentionBase: this.base(), rsRate: n('rsRate'),
      vatWithholdingRate: n('vatWithholdingRate'), advanceAmount: n('advanceAmount'), advanceRecoveryRate: n('advanceRecoveryRate'),
      note: this.note().trim() || null, version: this.detail()?.market.version ?? null,
    };
  });
  private readonly errors = computed(() => marketErrors(this.request()));

  /** A new market (null) or the change of one. */
  show(d: Detail | null): void {
    const m = d?.market, text = (x: number | undefined, fallback: string) => (x == null ? fallback : String(x)).replace('.', ',');
    this.detail.set(d);
    this.projectId.set(m?.projectId ?? '');
    this.partyId.set(m?.partyId ?? '');
    this.reference.set(m?.reference ?? '');
    this.signedOn.set(m?.signedOn ?? '');
    this.base.set(m?.retentionBase ?? 'TTC');
    this.note.set(m?.note ?? '');
    if (!d) { this.start(); this.propose(); }
    this.values.set({ vatRate: text(m?.vatRate, '19'), retentionRate: text(m?.retentionRate, '10'), rsRate: text(m?.rsRate, '1,5'),
      vatWithholdingRate: text(m?.vatWithholdingRate, '25'), advanceAmount: text(m?.advanceAmount, '0'), advanceRecoveryRate: text(m?.advanceRecoveryRate, '0') });
    this.tried.set(false);
    this.dirty.set(false);
    this.api.options().subscribe({
      next: o => { this.projects.set(o.projects); this.parties.set(o.parties); },
      error: () => this.msgs.add({ severity: 'error', summary: 'Listes indisponibles', detail: 'Réessayez dans un instant.' }),
    });
    this.open.set(true);
  }

  /** T456 (DE2): the retention this company usually has with its clients. */
  private propose(): void {
    this.papers.usual().subscribe({
      next: u => { if (this.dirty() || this.detail()) return; this.base.set(u.marketBase); this.values.update(v => ({ ...v, retentionRate: String(u.marketRetention).replace('.', ',') })); },
      error: () => undefined,
    });
  }

  /** T85 (TX4): a new market starts with the rates of the company today, unless the person already typed. */
  private start(): void {
    this.taxes.current().subscribe({
      next: now => {
        if (this.dirty() || this.detail()) return;
        const at = (k: RateKind) => String(now.find(n => n.kind === k)?.rate ?? '').replace('.', ',');
        this.values.update(v => ({ ...v, vatRate: at('VAT') || v['vatRate'], rsRate: at('CLIENT_RS') || v['rsRate'], vatWithholdingRate: at('CLIENT_VAT') || v['vatWithholdingRate'] }));
      },
      error: () => undefined,      // the usual rates stay in the fields
    });
  }

  protected shown(key: string): string | null { return this.tried() ? this.errors()[key] ?? null : null; }

  protected set(key: string, text: string): void { this.values.update(v => ({ ...v, [key]: text })); this.dirty.set(true); }

  protected setBase(b: 'HT' | 'TTC'): void { if (!this.locked()) { this.base.set(b); this.dirty.set(true); } }

  protected save(): void {
    this.tried.set(true);
    if (Object.keys(this.errors()).length) {
      this.msgs.add({ severity: 'warn', summary: 'Formulaire incomplet', detail: Object.values(this.errors())[0] });
      return;
    }
    this.busy.set(true);
    const d = this.detail();
    const done = (id: string) => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.saved.emit(id); };
    const fail = (e: unknown) => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Marché non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); };
    if (d) this.api.change(d.market.id, this.request()).subscribe({ next: () => done(d.market.id), error: fail });
    else this.api.create(this.request()).subscribe({ next: r => done(r.id), error: fail });
  }
}
