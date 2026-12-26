import { Component, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { formatIban, formatMf, formatRib, ibanFromRib, normalizeMf, normalizeRib, validateMf, validateRib } from '@app/shared/tunisian-ids';
import { ButtonComponent } from '@app/shared/ui/button.component';

/** « Entreprise »: the three pages of fields, Identité, Adresse et contact, Banque. They write in the same form; the page above saves it. */
@Component({
  selector: 'app-company-form',
  imports: [ButtonComponent, FormsModule, InputTextModule, SelectModule],
  template: `
    @if (tab() === 'identite') {
        <div class="fields">
          <div class="field">
            <label>Pays</label>
            <p-select [options]="paysOptions" [(ngModel)]="edit().pays" optionLabel="label" optionValue="value" styleClass="w100" />
          </div>
          <div class="field">
            <label>Raison sociale *</label>
            <input pInputText [(ngModel)]="edit().raisonSociale" (ngModelChange)="cleared.emit('raisonSociale')" />
            @if (errors()['raisonSociale']) { <small class="field-error">{{ errors()['raisonSociale'] }}</small> }
          </div>
          <div class="field">
            <label>Nom commercial</label>
            <input pInputText [(ngModel)]="edit().nomCommercial" />
          </div>
          <div class="field">
            <label>Forme juridique</label>
            <p-select [options]="formeOptions" [(ngModel)]="edit().formeJuridique" optionLabel="label" optionValue="value"
                      styleClass="w100" [showClear]="true" />
          </div>
          <div class="field">
            <label>Matricule fiscal</label>
            <input pInputText [(ngModel)]="edit().matriculeFiscal"
                   (ngModelChange)="onMfChange($event)"
                   (blur)="onMfBlur()" placeholder="1234567/A/B/M/000" />
            @if (mfError()) { <small class="field-error">{{ mfError() }}</small> }
            @else if (errors()['matriculeFiscal']) { <small class="field-error">{{ errors()['matriculeFiscal'] }}</small> }
            @if (edit().pays === 'TN') { <span class="hint">Format : 1234567/A/B/M/000</span> }
          </div>
          <div class="field">
            <label>RNE</label>
            <input pInputText [(ngModel)]="edit().rne" />
          </div>
          <div class="field">
            <label>Capital (TND)</label>
            <input pInputText type="text" inputmode="decimal" [(ngModel)]="edit().capital" />
          </div>
          <div class="field">
            <label>Assujetti à la TVA</label>
            <label class="toggle"><input type="checkbox" [(ngModel)]="edit().assujettiTva" /> Assujetti</label>
          </div>
        </div>
    }

    @if (tab() === 'adresse') {
        <div class="fields">
          <div class="field">
            <label>Adresse *</label>
            <input pInputText [(ngModel)]="edit().adresse" (ngModelChange)="cleared.emit('adresse')" />
            @if (errors()['adresse']) { <small class="field-error">{{ errors()['adresse'] }}</small> }
          </div>
          <div class="field"><label>Code postal</label><input pInputText [(ngModel)]="edit().codePostal" /></div>
          <div class="field">
            <label>Ville *</label>
            <input pInputText [(ngModel)]="edit().ville" (ngModelChange)="cleared.emit('ville')" />
            @if (errors()['ville']) { <small class="field-error">{{ errors()['ville'] }}</small> }
          </div>
          <div class="field">
            <label>Gouvernorat</label>
            @if (edit().pays === 'TN') {
              <p-select [options]="gouvernoratOptions" [(ngModel)]="edit().gouvernorat" styleClass="w100" [showClear]="true" />
            } @else {
              <input pInputText [(ngModel)]="edit().gouvernorat" />
            }
          </div>
          <div class="field">
            <label>Téléphone *</label>
            <input pInputText type="tel" [(ngModel)]="edit().telephone" (ngModelChange)="cleared.emit('telephone')" />
            @if (errors()['telephone']) { <small class="field-error">{{ errors()['telephone'] }}</small> }
          </div>
          <div class="field">
            <label>E-mail</label>
            <input pInputText type="email" [(ngModel)]="edit().email" (ngModelChange)="cleared.emit('email')" />
            @if (errors()['email']) { <small class="field-error">{{ errors()['email'] }}</small> }
          </div>
          <div class="field"><label>Site web</label><input pInputText [(ngModel)]="edit().siteWeb" /></div>
        </div>
    }
    @if (tab() === 'banque') {
        <div class="fields">
          <div class="field"><label>Banque</label><input pInputText [(ngModel)]="edit().banque" /></div>
          <div class="field">
            <label>RIB *</label>
            <input pInputText [(ngModel)]="edit().rib" (ngModelChange)="onRibChange($event)" (blur)="onRibBlur()" />
            @if (ribFormatted()) { <span class="rib-formated">{{ ribFormatted() }}</span> }
            @if (ribError()) { <small class="field-error">{{ ribError() }}</small> }
            @else if (ribValid() === true) {
              <span class="rib-ok"><i class="pi pi-check-circle"></i> Clé RIB correcte</span>
              @if (ibanDisplay()) {
                <span class="iban">IBAN : {{ ibanDisplay() }}</span>
                <hydra-button label="Copier l'IBAN" icon="copy" kind="quiet" (press)="copyIban()" />
              }
            }
          </div>
        </div>
    }
    <hydra-button label="Enregistrer" icon="approve" kind="main" [busy]="saving()" (press)="save.emit()" />
  `,
  styles: `
    :host { display: block; }
    .fields { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4); margin-bottom: var(--hy-4); }
    .field { display: flex; flex-direction: column; gap: var(--hy-1); }
    .field label { font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-ink-2); }
    .field input { font-size: var(--hy-text); }
    :host ::ng-deep .w100 { width: 100%; }
    .hint { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .toggle { display: flex; align-items: center; gap: var(--hy-2); font-size: var(--hy-text); }
    .field-error { color: var(--hy-bad); font-size: var(--hy-text-s); margin-top: 2px; display: block; }
    .rib-formated { display: block; font-family: monospace; font-size: var(--hy-text-s); color: var(--hy-ink-2); margin-top: var(--hy-1); }
    .rib-ok { display: inline-flex; align-items: center; gap: var(--hy-1); color: var(--hy-ok); font-size: var(--hy-text-s); margin-top: var(--hy-1); }
    .iban { display: block; color: var(--hy-brand); font-size: var(--hy-text-s); margin-top: var(--hy-1); }
    @media (max-width: 640px) { .fields { grid-template-columns: 1fr; } }
  `,
})
export class CompanyFormComponent {
  private readonly msgs = inject(MessageService);
  readonly tab = input.required<string>();
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  readonly edit = input.required<any>();
  readonly errors = input<Record<string, string>>({});
  readonly saving = input(false);
  readonly cleared = output<string>();
  readonly save = output<void>();

  // MF live validation
  mfError = signal<string | null>(null);

  // RIB live validation
  ribValid = signal<boolean | null>(null);
  ribError = signal<string | null>(null);
  ribFormatted = signal<string | null>(null);
  ibanDisplay = signal<string | null>(null);

  paysOptions = [
    { label: 'Tunisie', value: 'TN' },
    { label: 'Algérie', value: 'DZ' },
    { label: 'Maroc', value: 'MA' },
    { label: 'Libye', value: 'LY' },
    { label: 'Sénégal', value: 'SN' },
    { label: "Côte d'Ivoire", value: 'CI' },
    { label: 'Mauritanie', value: 'MR' },
    { label: 'Autre', value: 'XX' },
  ];

  formeOptions = [
    { label: 'SARL', value: 'SARL' },
    { label: 'SUARL', value: 'SUARL' },
    { label: 'SA', value: 'SA' },
    { label: 'SNC', value: 'SNC' },
    { label: 'SCS', value: 'SCS' },
    { label: 'Entreprise individuelle', value: 'EI' },
    { label: 'Autre', value: 'AUTRE' },
  ];

  gouvernoratOptions = [
    'Ariana', 'Béja', 'Ben Arous', 'Bizerte', 'Gabès', 'Gafsa', 'Jendouba',
    'Kairouan', 'Kasserine', 'Kébili', 'Le Kef', 'Mahdia', 'La Manouba',
    'Médenine', 'Monastir', 'Nabeul', 'Sfax', 'Sidi Bouzid', 'Siliana',
    'Sousse', 'Tataouine', 'Tozeur', 'Tunis', 'Zaghouan',
  ].map(g => ({ label: g, value: g }));

  constructor() {
    // A RIB already saved shows its state as soon as the profile is read.
    effect(() => { const rib = this.edit().rib ?? ''; untracked(() => this.onRibChange(rib)); });
  }

  // ── MF ────────────────────────────────────────────────────────────────

  onMfChange(value: string): void {
    if (this.edit().pays !== 'TN') { this.mfError.set(null); return; }
    if (!value || !value.trim()) { this.mfError.set(null); return; }
    this.mfError.set(validateMf(value));
  }

  onMfBlur(): void {
    if (this.edit().pays !== 'TN') return;
    const err = validateMf(this.edit().matriculeFiscal);
    if (err) return;
    // Reformat with slashes when valid
    const normalized = normalizeMf(this.edit().matriculeFiscal);
    if (normalized) {
      const formatted = formatMf(normalized);
      if (formatted) this.edit().matriculeFiscal = formatted;
    }
  }

  // ── RIB ───────────────────────────────────────────────────────────────

  onRibChange(value: string): void {
    const v = normalizeRib(value);
    if (v.length === 20) {
      const err = validateRib(v);
      if (err) {
        this.ribValid.set(false);
        this.ribError.set(err);
        this.ribFormatted.set(null);
        this.ibanDisplay.set(null);
      } else {
        this.ribValid.set(true);
        this.ribError.set(null);
        this.ribFormatted.set(formatRib(v));
        const iban = ibanFromRib(v);
        this.ibanDisplay.set(formatIban(iban));
      }
    } else if (v.length > 0) {
      this.ribValid.set(false);
      this.ribError.set(null); // don't show "incorrect" while typing; only when 20 digits
      this.ribFormatted.set(null);
      this.ibanDisplay.set(null);
    } else {
      this.ribValid.set(null);
      this.ribError.set(null);
      this.ribFormatted.set(null);
      this.ibanDisplay.set(null);
    }
  }

  onRibBlur(): void {
    // Re-check on blur; show the error if invalid
    const v = normalizeRib(this.edit().rib);
    if (v.length === 20) {
      const err = validateRib(v);
      if (err) {
        this.ribValid.set(false);
        this.ribError.set(err);
      }
    }
  }

  copyIban(): void {
    const v = normalizeRib(this.edit().rib);
    if (v.length !== 20) return;
    if (validateRib(v)) return;
    const iban = ibanFromRib(v); // "TN59..."
    navigator.clipboard.writeText(iban).then(() => {
      this.msgs.add({ severity: 'success', summary: 'IBAN copié' });
    }).catch(() => {
      this.msgs.add({ severity: 'error', summary: 'Erreur', detail: 'Copie impossible.' });
    });
  }
}
