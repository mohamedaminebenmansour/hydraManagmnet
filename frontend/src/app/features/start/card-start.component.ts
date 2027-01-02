import { ChangeDetectionStrategy, Component, DestroyRef, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CompanyProfile, CompanyService, UpdateProfile } from '@app/core/services/company.service';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';

type Key = 'raisonSociale' | 'matriculeFiscal' | 'adresse' | 'ville' | 'telephone' | 'rib';
const FIELDS: { key: Key; label: string; hint: string; type?: string }[] = [
  { key: 'raisonSociale', label: 'Raison sociale', hint: 'Le nom sur vos papiers' }, { key: 'matriculeFiscal', label: 'Matricule fiscal', hint: '1234567/A/B/M/000' },
  { key: 'adresse', label: 'Adresse', hint: 'Rue et numéro' }, { key: 'ville', label: 'Ville', hint: 'Ville' }, { key: 'telephone', label: 'Téléphone', hint: '+216', type: 'tel' },
  { key: 'rib', label: 'RIB', hint: '20 chiffres' },
];

/** T454 (ME-13): the six facts of the card on one page, one press. The first is enough to begin; the rest of the card stays in « Entreprise ». */
@Component({
  selector: 'app-card-start',
  imports: [ButtonComponent, FieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (card()) {
      <form (submit)="$event.preventDefault(); save()">
        <p>Seule la raison sociale est nécessaire pour commencer. Écrivez ce que vous avez sous la main.</p>
        <div class="fields">
          @for (f of fields; track f.key) {
            <hydra-field [label]="f.label" [for]="'cs-' + f.key" [optional]="$index > 0" [error]="errors()[f.key] ?? ''">
              <input class="hy-input" [id]="'cs-' + f.key" [type]="f.type ?? 'text'" [value]="values()[f.key]" [placeholder]="f.hint" autocomplete="off" [attr.aria-invalid]="!!errors()[f.key] || null" (input)="set(f.key, $any($event.target).value)" />
            </hydra-field>
          }
        </div>
        @if (refused()) { <p class="bad" role="alert">{{ refused() }}</p> }
        <div><hydra-button kind="main" icon="ok" label="Enregistrer la fiche" [busy]="busy()" [disabled]="!values().raisonSociale.trim()" why="Écrivez la raison sociale." (press)="save()" /></div>
      </form>
    }
  `,
  styles: `
    form { display: grid; gap: var(--hy-3); padding: var(--hy-4); }
    .fields { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(240px, 100%), 1fr)); gap: var(--hy-3); }
    p { margin: 0; color: var(--hy-ink-2); }
    .bad { color: var(--hy-bad); }
  `,
})
export class CardStartComponent {
  private readonly company = inject(CompanyService);
  private readonly gone = inject(DestroyRef);
  readonly saved = output<void>();
  protected readonly fields = FIELDS;
  protected readonly card = signal<CompanyProfile | null>(null);
  protected readonly values = signal<Record<Key, string>>({ raisonSociale: '', matriculeFiscal: '', adresse: '', ville: '', telephone: '', rib: '' });
  protected readonly errors = signal<Partial<Record<Key, string>>>({});
  protected readonly refused = signal('');
  protected readonly busy = signal(false);

  constructor() {
    this.company.getProfile().pipe(takeUntilDestroyed()).subscribe({ next: c => {
      this.card.set(c);
      this.values.set({ raisonSociale: c.raisonSociale ?? '', matriculeFiscal: c.matriculeFiscal ?? '', adresse: c.adresse ?? '', ville: c.ville ?? '', telephone: c.telephone ?? '', rib: c.rib ?? '' });
    }, error: () => undefined });
  }

  protected set(key: Key, value: string): void { this.values.update(v => ({ ...v, [key]: value })); this.errors.update(e => ({ ...e, [key]: undefined })); }

  /** The other facts of the card go back as they are: the server writes the whole card. */
  protected save(): void {
    const c = this.card();
    if (!c || this.busy() || !this.values().raisonSociale.trim()) return;
    const text = (s: string | null) => s?.trim() || undefined, v = this.values();
    const body: UpdateProfile = { pays: c.pays, raisonSociale: v.raisonSociale.trim(), nomCommercial: text(c.nomCommercial), formeJuridique: text(c.formeJuridique), matriculeFiscal: text(v.matriculeFiscal), rne: text(c.rne),
      capital: c.capital ?? undefined, assujettiTva: c.assujettiTva, adresse: text(v.adresse), codePostal: text(c.codePostal), ville: text(v.ville), gouvernorat: text(c.gouvernorat), telephone: text(v.telephone),
      email: text(c.email), siteWeb: text(c.siteWeb), banque: text(c.banque), rib: text(v.rib), version: c.version };
    this.busy.set(true); this.refused.set('');
    this.company.updateProfile(body).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.saved.emit(); },
      error: e => {
        this.busy.set(false);
        const bad = (e?.error?.fields ?? {}) as Partial<Record<Key, string>>;
        this.errors.set(bad);
        if (!Object.keys(bad).length) this.refused.set(serverMessage(e, 'Pas enregistré. Réessayez dans un instant.'));
      },
    });
  }
}
