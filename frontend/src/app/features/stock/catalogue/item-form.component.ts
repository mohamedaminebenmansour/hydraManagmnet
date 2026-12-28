import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, debounceTime, of, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { CatalogueApi, ItemDraft, ItemFormData, ItemPreview, ItemSheet, OtherItem, Trait, UNITS } from './catalogue.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** An article: its family, then only the characteristics of that family. HYDRA writes the name and the code, and says when it exists already (CA1, CA5). */
@Component({
  selector: 'app-item-form',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, FieldComponent, IconComponent, NumberInputComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (unread()) { <hydra-error text="Impossible de lire les familles d'articles." (retry)="read()" /> }
    @else if (data(); as d) {
      <hydra-field label="Famille" for="it-family" [error]="tried() && !family() ? 'Choisissez la famille.' : ''">
        <hydra-pick inputId="it-family" [options]="families()" [chosen]="family()?.name ?? ''" [invalid]="tried() && !family()" placeholder="Robinet-vanne, tube PEHD, coude…" emptyText="Aucune famille de ce nom."
                    (picked)="choose($event?.id ?? null)" />
      </hydra-field>
      @if (family(); as f) {
        <div class="traits">
          @for (t of traits(); track t.id) {
            <hydra-field [label]="t.label" [for]="'it-' + t.id" [optional]="!t.required">
              @if (t.kind === 'CHOICE') {
                <select #s class="hy-input" [id]="'it-' + t.id" (change)="set(t, s.value)">
                  <option value="" [selected]="!values()[t.id!]">À préciser</option>
                  @for (c of offered(t); track c.key) { <option [value]="c.key" [selected]="c.key === values()[t.id!]">{{ c.label }}</option> }
                </select>
              } @else if (t.kind === 'NUMBER') {
                <span class="with">@if (t.before && t.before !== t.label) { <em>{{ t.before }}</em> }
                  <hydra-number-input [inputId]="'it-' + t.id" [value]="number(t)" (valueChange)="set(t, $event == null ? '' : '' + $event)" />
                  @if (t.after.trim()) { <em>{{ t.after.trim() }}</em> }</span>
              } @else {
                <input #x class="hy-input" maxlength="120" autocomplete="off" [id]="'it-' + t.id" [value]="values()[t.id!] || ''" (input)="set(t, x.value)" />
              }
            </hydra-field>
          }
          <hydra-field label="Unité" for="it-unit" [help]="item()?.used ? 'Déjà utilisée dans des quantités : elle ne change plus.' : ''">
            <input #u id="it-unit" class="hy-input" maxlength="20" list="it-units" [disabled]="!!item()?.used" [value]="unit()" (input)="unit.set(u.value); touched.set(true)" />
            <datalist id="it-units">@for (x of units; track x) { <option [value]="x"></option> }</datalist>
          </hydra-field>
        </div>
        <label class="tick"><input #i type="checkbox" [checked]="imposed()" (change)="imposed.set(i.checked); touched.set(true)" /> Une marque est imposée</label>
        @if (imposed()) {
          <div class="traits">
            <hydra-field label="Marque" for="it-brand" [error]="tried() && !brand().trim() ? 'Écrivez la marque.' : ''">
              <input #b id="it-brand" class="hy-input" maxlength="60" autocomplete="off" [value]="brand()" (input)="brand.set(b.value); touched.set(true)" /></hydra-field>
            <hydra-field label="Pourquoi" for="it-why" [error]="tried() && !why() ? 'Dites pourquoi : sinon, une autre marque ferait l\\'affaire.' : ''">
              <select #w id="it-why" class="hy-input" (change)="why.set(w.value); touched.set(true)">
                <option value="" [selected]="!why()">Choisir la raison</option>
                @for (r of reasons(); track r.id) { <option [value]="r.id" [selected]="r.id === why()">{{ r.label }}</option> }
              </select></hydra-field>
          </div>
        }
        <div class="result" aria-live="polite">
          <span>Nom dans HYDRA</span>
          <strong>{{ preview()?.name || f.name }}</strong>
          <small>{{ item()?.code ? 'Code ' + item()!.code : 'Code ' + stem() + '-…, donné à l\\'enregistrement' }}</small>
          @if (preview()?.missing?.length) { <p class="wait"><hydra-icon name="late" /> <span>À compléter : {{ preview()!.missing.join(', ') }}. Demandez-le au fournisseur plutôt que de le deviner.</span></p> }
          @if (preview()?.same; as o) {
            <p class="wait"><hydra-icon name="late" /> <span>Cet article existe déjà : {{ o.name }}{{ o.code ? ' (' + o.code + ')' : '' }}.</span></p>
            <hydra-button icon="open" [label]="takes()" (press)="existing.emit(o)" />
          } @else if (preview()?.near?.length) {
            <p><hydra-icon name="info" /> <span>Est-ce l'un de ceux-ci ? Si oui, prenez-le.</span></p>
            @for (o of preview()!.near; track o.id) { <hydra-button icon="open" [label]="o.name + (o.code ? ' · ' + o.code : '')" (press)="existing.emit(o)" /> }
          }
        </div>
        @if (refused()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ refused() }}</p> }
        <div class="acts">
          <hydra-button kind="main" icon="approve" [label]="item() ? 'Enregistrer' : 'Créer l\\'article'" [busy]="busy()" [disabled]="!!preview()?.same" why="Cet article existe déjà : prenez-le." (press)="save()" />
          <hydra-button label="Annuler" (press)="cancelled.emit()" />
        </div>
      }
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-4); min-width: 0; }
    p { margin: 0; }
    .traits { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(200px, 100%), 1fr)); gap: var(--hy-3) var(--hy-4); align-items: start; }
    .hy-input { width: 100%; }
    .with { display: flex; align-items: center; gap: var(--hy-2); }
    em { flex: none; font-style: normal; color: var(--hy-ink-2); }
    .tick { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); font-weight: 600; }
    .result { display: grid; justify-items: start; gap: var(--hy-1); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-ground); }
    .result > span, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .result > strong { font-size: var(--hy-text-l); overflow-wrap: anywhere; }
    .result p { display: flex; gap: var(--hy-2); margin-top: var(--hy-2); }
    .wait { color: var(--hy-wait); font-weight: 600; }
    .bad { color: var(--hy-bad); font-weight: 600; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class ItemFormComponent {
  /** null: a new article. */
  readonly item = input<ItemSheet | null>(null);
  /** The button on an article that exists already: « L'ouvrir », or « Prendre celui-ci » from a quote. */
  readonly takes = input('L\'ouvrir');
  readonly saved = output<ItemSheet>();
  readonly existing = output<OtherItem>();
  readonly cancelled = output<void>();

  private readonly api = inject(CatalogueApi);
  protected readonly units = UNITS;
  protected readonly data = signal<ItemFormData | null>(null);
  protected readonly unread = signal(false);
  private readonly familyId = signal<string | null>(null);
  protected readonly values = signal<Record<string, string>>({});
  protected readonly unit = signal('');
  protected readonly imposed = signal(false);
  protected readonly brand = signal('');
  protected readonly why = signal('');
  readonly touched = signal(false);
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly refused = signal('');
  protected readonly preview = signal<ItemPreview | null>(null);

  protected readonly family = computed(() => this.data()?.families.find(f => f.id === this.familyId()) ?? null);
  protected readonly families = computed<PickOption[]>(() => (this.data()?.families ?? []).filter(f => !f.stopped || f.id === this.item()?.familyId).map(f => ({ id: f.id, label: f.name, detail: f.prefix })));
  protected readonly traits = computed(() => this.family()?.traits.filter(t => !t.stopped) ?? []);
  protected readonly reasons = computed(() => (this.data()?.brandReasons ?? []).filter(r => !r.stopped || r.id === this.item()?.brandReasonId));
  protected readonly stem = computed(() => {
    const f = this.family(), size = f?.traits.find(t => t.mainSize && !t.stopped), v = size && this.values()[size.id!];
    return f ? f.prefix + (v ? '-' + +v : '') : '';
  });
  private readonly draft = computed<ItemDraft | null>(() => {
    const f = this.family(), mine = new Set(this.traits().map(t => t.id));
    return f && { familyId: f.id, traits: Object.fromEntries(Object.entries(this.values()).filter(([k, v]) => mine.has(k) && v.trim() !== '')), unit: this.unit().trim() || null,
      brand: this.imposed() ? this.brand().trim() || null : null, brandReasonId: this.imposed() ? this.why() || null : null, version: this.item()?.version ?? null };
  });

  constructor() {
    this.read();
    effect(() => {
      const i = this.item();
      untracked(() => {
        this.familyId.set(i?.familyId ?? null);
        this.values.set(Object.fromEntries((i?.traits ?? []).filter(t => t.value != null).map(t => [t.traitId, t.value!])));
        this.unit.set(i?.unit ?? '');
        this.imposed.set(!!i?.brand);
        this.brand.set(i?.brand ?? '');
        this.why.set(i?.brandReasonId ?? '');
        this.touched.set(false);
      });
    });
    toObservable(this.draft).pipe(debounceTime(250), switchMap(d => d ? this.api.preview(this.item()?.id ?? null, d).pipe(catchError(() => of(null))) : of(null)), takeUntilDestroyed())
      .subscribe(p => this.preview.set(p));
  }

  protected read(): void {
    this.unread.set(false);
    this.api.form().subscribe({ next: d => this.data.set(d), error: () => this.unread.set(true) });
  }

  protected offered(t: Trait) { return t.choices.filter(c => !c.stopped || c.key === this.values()[t.id!]); }
  protected number(t: Trait): number | null { const v = this.values()[t.id!]; return v ? Number(v) : null; }
  protected set(t: Trait, value: string): void { this.touched.set(true); this.values.update(v => ({ ...v, [t.id!]: value })); }

  protected choose(id: string | null): void {
    this.touched.set(true);
    this.familyId.set(id);
    if (!this.item()) this.unit.set(this.family()?.unit ?? '');
  }

  protected save(): void {
    this.tried.set(true);
    const d = this.draft();
    if (!d || this.busy() || (this.imposed() && (!d.brand || !d.brandReasonId))) return;
    this.busy.set(true);
    this.refused.set('');
    this.api.save(this.item()?.id ?? null, d).subscribe({
      next: s => { this.busy.set(false); this.touched.set(false); this.saved.emit(s); },
      error: e => { this.busy.set(false); this.refused.set(serverMessage(e, 'Enregistrement impossible. Réessayez dans un instant.')); },
    });
  }
}
