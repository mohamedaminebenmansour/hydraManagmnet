import { Component, input } from '@angular/core';
import { moneyCell } from '@app/shared/list/grid.component';
import { formatMf, formatRib, normalizeMf, normalizeRib, validateMf } from '@app/shared/tunisian-ids';

/** « Entreprise »: what the papers will show, while the person types. It reads the form, not what is saved, so it is checked again at each letter. */
@Component({
  selector: 'app-company-preview',
  template: `
    <div class="preview-card">
      <div class="preview-left">
        @if (logo()) {
          <img [src]="logo()" alt="Logo" class="preview-logo" />
        } @else {
          <div class="logo-placeholder">Votre logo</div>
        }
      </div>
      <div class="preview-center">
        <div class="preview-raison" [class.missing]="!edit().raisonSociale"
             [attr.title]="!edit().raisonSociale ? 'Champ obligatoire sur les documents' : null">
          {{ edit().raisonSociale || '—' }}
        </div>
        @if (edit().formeJuridique || edit().capital) {
          <div class="preview-forme">
            {{ edit().formeJuridique || '' }}
            @if (edit().capital) {
              <span class="capital-line">au capital de {{ formatCapital(edit().capital) }} TND</span>
            }
          </div>
        }
        <div class="preview-adresse" [class.missing]="!edit().adresse"
             [attr.title]="!edit().adresse ? 'Champ obligatoire sur les documents' : null">
          {{ edit().adresse || '—' }}
        </div>
        <div class="preview-ville" [class.missing]="!edit().ville"
             [attr.title]="!edit().ville ? 'Champ obligatoire sur les documents' : null">
          {{ edit().codePostal }} {{ edit().ville || '—' }}
        </div>
      </div>
      <div class="preview-right">
        @if (mf()) {
          <div class="preview-mf">MF : {{ mf() }}</div>
        } @else {
          <div class="preview-mf missing" [attr.title]="!edit().matriculeFiscal ? 'Champ obligatoire sur les documents' : null">
            MF : {{ edit().matriculeFiscal ? edit().matriculeFiscal : '—' }}
          </div>
        }
        @if (edit().rne) { <div class="preview-rne">RNE : {{ edit().rne }}</div> }
        <div class="preview-tel" [class.missing]="!edit().telephone"
             [attr.title]="!edit().telephone ? 'Champ obligatoire sur les documents' : null">
          {{ edit().telephone || '—' }}
        </div>
        @if (edit().email) { <div class="preview-email">{{ edit().email }}</div> }
      </div>
      <div class="preview-rib" [class.missing]="!edit().rib"
           [attr.title]="!edit().rib ? 'Champ obligatoire sur les documents' : null">
        @if (rib()) {
          RIB : {{ rib() }} @if (edit().banque) { — {{ edit().banque }} }
        } @else {
          RIB : {{ edit().rib || '—' }}
        }
      </div>
    </div>
  `,
  styles: `
    .preview-card { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); padding: 20px; display: grid; grid-template-columns: auto 1fr auto; gap: var(--hy-4); max-width: 820px; }
    .preview-left { display: flex; align-items: flex-start; }
    .preview-logo { max-height: 64px; border-radius: 4px; }
    .logo-placeholder { width: 120px; height: 64px; border: 2px dashed var(--hy-line); border-radius: var(--hy-r-s); display: flex; align-items: center; justify-content: center; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .preview-center { display: flex; flex-direction: column; gap: var(--hy-1); }
    .preview-raison { font-size: var(--hy-text-l); font-weight: 700; color: var(--hy-ink); }
    .preview-forme { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .preview-forme .capital-line { font-style: normal; }
    .preview-adresse, .preview-ville { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .preview-right { text-align: right; font-size: var(--hy-text-s); color: var(--hy-ink-2); display: flex; flex-direction: column; gap: 2px; }
    .preview-rib { grid-column: 1 / -1; font-size: var(--hy-text-s); color: var(--hy-ink-2); border-top: 1px solid var(--hy-line); padding-top: 8px; }
    .missing { color: var(--hy-wait); }
    @media (max-width: 640px) {
      .preview-card { grid-template-columns: minmax(0, 1fr); }
      .preview-right { text-align: left; }
      .preview-right, .preview-rib { overflow-wrap: anywhere; }
    }
  `,
})
export class CompanyPreviewComponent {
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  readonly edit = input.required<any>();
  readonly logo = input<string | null>(null);

  protected mf(): string | null {
    const e = this.edit();
    return !e.matriculeFiscal || e.pays !== 'TN' || validateMf(e.matriculeFiscal) ? null : formatMf(normalizeMf(e.matriculeFiscal));
  }

  protected rib(): string | null {
    const v = normalizeRib(this.edit().rib ?? '');
    return v.length === 20 ? formatRib(v) : null;
  }

  protected formatCapital(capital: string): string {
    const n = Number(String(capital).replace(',', '.'));
    return isNaN(n) ? String(capital) : moneyCell(n);
  }
}
