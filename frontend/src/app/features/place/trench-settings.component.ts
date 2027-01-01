import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { PlaceApi, TrenchBook, TrenchSizes } from './place.api';
import { num } from './place-words';

const SIZES = [{ key: 'widthMin', label: 'Largeur la plus petite (m)' }, { key: 'sideSpace', label: 'Espace de chaque côté du tuyau (m)' }, { key: 'bed', label: 'Lit sous le tuyau (m)' }, { key: 'cover', label: 'Sable au-dessus du tuyau (m)' }, { key: 'slope', label: 'Ouverture des côtés, par mètre de profondeur (0 = droits)' }, { key: 'swelling', label: 'La terre gonfle en camion : multiplier par' }] as const;
const UNITS = [{ key: 'digUnit', label: 'Fouille payée' }, { key: 'rockUnit', label: 'Rocher payé' }, { key: 'sandUnit', label: 'Sable payé' }, { key: 'fillUnit', label: 'Remblai payé' }] as const;
type Key = (typeof SIZES)[number]['key'];

/** T378 (TQ2): the sizes of the company, then the copy of each contract. A change never touches another contract, nor a quantity already accepted. */
@Component({
  selector: 'app-trench-settings',
  imports: [ButtonComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Dimensions des tranchées" [(open)]="open">
      @if (sizes(); as s) {
        <div class="form">
          <hydra-field label="Pour" for="ts-book" [help]="current()?.marketId || current()?.contractId ? 'Ce contrat garde ses dimensions, même si celles de l\\'entreprise changent.' : 'Un nouveau contrat copie ces dimensions. Les contrats qui existent ne changent pas.'"><select #b id="ts-book" class="hy-input" (change)="pick(b.value)">@for (x of books(); track id(x)) { <option [value]="id(x)" [selected]="id(x) === book()">{{ x.name }}</option> }</select></hydra-field>
          @for (d of fields; track d.key) { <hydra-field [label]="d.label" [for]="'ts-' + d.key"><input #x [id]="'ts-' + d.key" class="hy-input num" inputmode="decimal" autocomplete="off" [value]="texts()[d.key]" (input)="write(d.key, x.value)" /></hydra-field> }
          <hydra-field label="Où va le lit" for="ts-bed"><select #w id="ts-bed" class="hy-input" (change)="set({ bedWhere: w.value })"><option value="ALL" [selected]="s.bedWhere === 'ALL'">Partout</option><option value="ROCK" [selected]="s.bedWhere === 'ROCK'">Seulement dans le rocher</option></select></hydra-field>
          <hydra-field label="Où va le sable" for="ts-sand"><select #w id="ts-sand" class="hy-input" (change)="set({ sandWhere: w.value })"><option value="ROCK" [selected]="s.sandWhere === 'ROCK'">Dans le rocher, et où le chantier l'a dit</option><option value="SAID" [selected]="s.sandWhere === 'SAID'">Seulement où le chantier l'a dit</option><option value="ALL" [selected]="s.sandWhere === 'ALL'">Partout</option></select></hydra-field>
          @for (u of units; track u.key) { <hydra-field [label]="u.label" [for]="'ts-' + u.key"><select #w [id]="'ts-' + u.key" class="hy-input" (change)="unit(u.key, w.value)"><option value="" [selected]="!s[u.key]">Comme l'article du bordereau</option><option value="M" [selected]="s[u.key] === 'M'">Au mètre</option><option value="M3" [selected]="s[u.key] === 'M3'">Au m³</option></select></hydra-field> }
        </div>
      }
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!!wrong()" [why]="wrong()" (press)="save()" />
    </hydra-panel>
  `,
  styleUrl: './place-form.scss',
})
export class TrenchSettingsComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly projectId = input.required<string>();
  readonly saved = output<TrenchBook[]>();
  protected readonly fields = SIZES;
  protected readonly units = UNITS;
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly books = signal<TrenchBook[]>([]);
  protected readonly book = signal('');
  protected readonly sizes = signal<TrenchSizes | null>(null);
  protected readonly texts = signal<Record<Key, string>>({ widthMin: '', sideSpace: '', bed: '', cover: '', slope: '', swelling: '' });
  protected readonly current = computed(() => this.books().find(b => this.id(b) === this.book()));
  protected readonly wrong = computed(() => { const f = SIZES.find(d => num(this.texts()[d.key]) === null || Number.isNaN(num(this.texts()[d.key]))); return f ? `Écrivez un nombre : ${f.label.toLowerCase()}.` : ''; });

  /** Opens on the contract seen on the page, when this person may change it. */
  show(all: TrenchBook[], book: string): void {
    const mine = all.filter(b => b.canChange);
    this.books.set(mine);
    this.pick(this.id(mine.find(b => this.id(b) === book) ?? mine[0]));
    this.open.set(true);
  }
  protected id(b: TrenchBook): string { return b.marketId ?? b.contractId ?? ''; }
  protected pick(id: string): void {
    this.book.set(id);
    const s = this.current()!.sizes;
    this.sizes.set({ ...s });
    this.texts.set(Object.fromEntries(SIZES.map(d => [d.key, String(s[d.key]).replace('.', ',')])) as Record<Key, string>);
  }
  protected write(key: Key, text: string): void { this.texts.update(t => ({ ...t, [key]: text })); }
  protected set(change: Partial<TrenchSizes>): void { this.sizes.update(s => s && ({ ...s, ...change })); }
  protected unit(key: (typeof UNITS)[number]['key'], value: string): void { this.set({ [key]: value || null }); }
  protected save(): void {
    if (this.busy() || this.wrong()) return;
    this.busy.set(true);
    const sizes = { ...this.sizes()!, ...Object.fromEntries(SIZES.map(d => [d.key, num(this.texts()[d.key])])) } as TrenchSizes;
    this.api.trenchBook({ projectId: this.projectId(), book: this.book() || null, sizes }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: all => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Dimensions enregistrées' }); this.saved.emit(all); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}
