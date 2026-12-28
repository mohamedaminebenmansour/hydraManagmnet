import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Choice, ModelAsk, PieceKind, PieceSize, PlaceApi, Shape, Structure } from './place.api';
import { num, qty } from './place-words';

interface Row { id: string; label: string; kind: PieceKind; level: number; steelKg: string; formM2: string; concreteM3: string }
type Size = Exclude<keyof ModelAsk, 'shape'>;
const SIZES: { key: Size; label: string; round: string; help: string; optional?: boolean }[] = [
  { key: 'length', label: 'Longueur intérieure (m)', round: 'Diamètre intérieur (m)', help: '' }, { key: 'width', label: 'Largeur intérieure (m)', round: '', help: '' }, { key: 'height', label: 'Hauteur du voile (m)', round: 'Hauteur du voile (m)', help: '' },
  { key: 'wall', label: 'Épaisseur du voile (m)', round: 'Épaisseur du voile (m)', help: '' }, { key: 'slab', label: 'Épaisseur du radier (m)', round: 'Épaisseur du radier (m)', help: '' },
  { key: 'roof', label: 'Épaisseur de la couverture (m)', round: 'Épaisseur de la couverture (m)', help: 'Vide : pas de couverture.', optional: true }, { key: 'walls', label: 'Morceaux de voile', round: 'Morceaux de voile', help: 'Combien de coulages pour faire le tour.' },
  { key: 'lifts', label: 'Levées', round: 'Levées', help: 'Combien de fois on monte.' }, { key: 'steel', label: 'Acier (kg par m³)', round: 'Acier (kg par m³)', help: 'Si le plan le dit.', optional: true },
];
const KINDS: { code: PieceKind; label: string }[] = [{ code: 'BASE', label: 'Radier' }, { code: 'WALL', label: 'Voile' }, { code: 'ROOF', label: 'Couverture' }, { code: 'OTHER', label: 'Autre' }];

/** T255: the pieces of a structure, from its dimensions or by hand. Every quantity stays editable: the plan is right, not the calculation. */
@Component({
  selector: 'app-piece-form',
  imports: [ButtonComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="version() === null ? 'Découper un ouvrage' : 'Modifier les morceaux'" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        @if (version() === null) {
          <hydra-field label="Ouvrage" for="pf-o"><select #o id="pf-o" class="hy-input" (change)="ouvrage.set(o.value)">@for (x of free(); track x.id) { <option [value]="x.id" [selected]="x.id === ouvrage()">{{ x.name }}</option> }</select></hydra-field>
          <div role="radiogroup" aria-label="Forme" class="shapes">@for (s of shapes; track s.code) { <button type="button" role="radio" [attr.aria-checked]="shape() === s.code" [class.on]="shape() === s.code" (click)="shape.set(s.code); dirty.set(true)">{{ s.label }}</button> }</div>
          @if (shape() !== 'FREE') {
            <div class="two">@for (z of sizes(); track z.key) {
              <hydra-field [label]="shape() === 'ROUND' ? z.round : z.label" [for]="'pf-' + z.key" [optional]="!!z.optional" [help]="z.help"><input #i [id]="'pf-' + z.key" class="hy-input num" inputmode="decimal" autocomplete="off" [value]="typed()[z.key] ?? ''" (input)="size(z.key, i.value)" /></hydra-field> }</div>
            <div><hydra-button icon="count" label="Calculer les morceaux" [busy]="cutting()" (press)="cut()" /></div>
          }
        }
        @if (rows().length) {
          <p class="tip">{{ total() }}. Calculé avec les dimensions : comparez avec le plan et corrigez, le plan a raison.</p>
          <div class="scroll"><table><thead><tr><th>Morceau</th><th>Partie</th><th>Niveau</th><th>Acier kg</th><th>Coffrage m²</th><th>Béton m³</th><th><span class="hidden">Retirer</span></th></tr></thead>
            <tbody>@for (r of rows(); track r.id) { <tr>
              <td><input #a class="hy-input" [value]="r.label" maxlength="60" [attr.aria-label]="'Nom du morceau ' + r.label" (input)="set(r, { label: a.value })" /></td>
              <td><select #k class="hy-input" [attr.aria-label]="'Partie, ' + r.label" (change)="kind(r, k.value)">@for (x of kinds; track x.code) { <option [value]="x.code" [selected]="x.code === r.kind">{{ x.label }}</option> }</select></td>
              <td><input #l class="hy-input num small" inputmode="numeric" [value]="r.level" [attr.aria-label]="'Niveau, ' + r.label" (input)="set(r, { level: +l.value || 0 })" /></td>
              <td><input #s class="hy-input num" inputmode="decimal" [value]="r.steelKg" [attr.aria-label]="'Acier en kg, ' + r.label" (input)="set(r, { steelKg: s.value })" /></td>
              <td><input #f class="hy-input num" inputmode="decimal" [value]="r.formM2" [attr.aria-label]="'Coffrage en m², ' + r.label" (input)="set(r, { formM2: f.value })" /></td>
              <td><input #c class="hy-input num" inputmode="decimal" [value]="r.concreteM3" [attr.aria-label]="'Béton en m³, ' + r.label" (input)="set(r, { concreteM3: c.value })" /></td>
              <td><hydra-button kind="quiet" icon="remove" label="Retirer" (press)="drop(r)" /></td></tr> }</tbody></table></div>
          <p class="muted">Niveau : 0 pour ce qui se coule en premier. Un morceau attend ceux du niveau d'en dessous.</p>
        }
        @if (rows().length || shape() === 'FREE') { <div><hydra-button icon="add" label="Ajouter un morceau" (press)="add()" /></div> }
        @if (problem()) { <p class="bad" role="alert">{{ problem() }}</p> }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!rows().length" why="Ajoutez au moins un morceau." (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); grid-template-columns: minmax(0, 1fr); }
    .shapes, .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(140px, 1fr)); gap: var(--hy-3); align-items: start; }
    .shapes button { min-height: var(--hy-touch); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; }
    .shapes .on { border-color: var(--hy-brand); background: var(--hy-brand); color: var(--hy-on-brand); }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .num { text-align: end; }
    .scroll { overflow-x: auto; }
    table { border-collapse: collapse; } th { padding: var(--hy-1); font-size: var(--hy-text-s); text-align: left; } td { padding: 2px; } td .hy-input { width: 70px; padding-inline: var(--hy-1); } td:first-child .hy-input { width: 122px; } td select.hy-input { width: 88px; } td .small { width: 42px; }
    p { margin: 0; } .muted { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .tip { padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); }
    .bad { color: var(--hy-bad); font-weight: 600; }
    .hidden { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
  `,
})
export class PieceFormComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly free = input.required<Choice[]>();
  readonly saved = output<void>();
  protected readonly shapes: { code: Shape; label: string }[] = [{ code: 'ROUND', label: 'Rond' }, { code: 'SQUARE', label: 'Rectangulaire' }, { code: 'FREE', label: 'À la main' }];
  protected readonly kinds = KINDS;
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly ouvrage = signal('');
  protected readonly shape = signal<Shape>('ROUND');
  protected readonly typed = signal<Partial<Record<Size, string>>>({});
  protected readonly sizes = computed(() => SIZES.filter(s => this.shape() !== 'ROUND' || s.round));
  protected readonly rows = signal<Row[]>([]);
  protected readonly version = signal<number | null>(null);
  protected readonly cutting = signal(false);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly total = computed(() => {
    const sum = (k: 'steelKg' | 'concreteM3') => this.rows().reduce((n, r) => n + (num(r[k]) || 0), 0);
    return `${this.rows().length} morceaux : ${qty(Math.round(sum('concreteM3') * 10) / 10)} m³ de béton, ${qty(Math.round(sum('steelKg')))} kg d'acier`;
  });
  private id = '';

  show(s: Structure | null): void {
    this.id = s?.id ?? crypto.randomUUID();
    this.ouvrage.set(s?.ouvrageId ?? this.free()[0]?.id ?? '');
    this.shape.set(s?.shape ?? 'ROUND');
    this.version.set(s?.version ?? null);
    this.typed.set({ walls: '6', lifts: '1' });
    this.rows.set((s?.pieces ?? []).map(p => row(p, p.id)));
    this.problem.set('');
    this.dirty.set(false);
    this.open.set(true);
  }
  protected size(key: Size, value: string): void { this.typed.update(t => ({ ...t, [key]: value })); this.dirty.set(true); }
  protected set(r: Row, change: Partial<Row>): void { this.rows.update(all => all.map(x => x.id === r.id ? { ...x, ...change } : x)); this.dirty.set(true); }
  protected kind(r: Row, code: string): void { this.set(r, { kind: code as PieceKind }); }
  protected drop(r: Row): void { this.rows.update(all => all.filter(x => x.id !== r.id)); this.dirty.set(true); }
  protected add(): void { this.rows.update(all => [...all, { id: crypto.randomUUID(), label: `Morceau ${all.length + 1}`, kind: 'OTHER', level: all.at(-1)?.level ?? 0, steelKg: '', formM2: '', concreteM3: '' }]); this.dirty.set(true); }

  protected cut(): void {
    const t = this.typed(), n = (k: Size) => num(t[k] ?? '');
    if (SIZES.some(s => Number.isNaN(n(s.key)))) { this.problem.set('Écrivez des nombres : 10 ou 0,30.'); return; }
    this.problem.set('');
    this.cutting.set(true);
    this.api.model({ shape: this.shape(), length: n('length'), width: n('width'), height: n('height'), wall: n('wall'), slab: n('slab'), roof: n('roof'), walls: n('walls'), lifts: n('lifts'), steel: n('steel') }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.cutting.set(false); this.rows.set(p.map(x => row(x, crypto.randomUUID()))); this.dirty.set(true); },
      error: err => { this.cutting.set(false); this.problem.set(serverMessage(err, 'Impossible de calculer. Réessayez.')); },
    });
  }
  protected save(): void {
    const pieces = this.rows().map(r => ({ id: r.id, label: r.label, kind: r.kind, level: r.level, steelKg: num(r.steelKg), formM2: num(r.formM2), concreteM3: num(r.concreteM3) }));
    if (pieces.some(p => [p.steelKg, p.formM2, p.concreteM3].some(Number.isNaN))) { this.problem.set('Écrivez des nombres dans les quantités.'); return; }
    if (this.busy()) return;
    this.busy.set(true);
    this.api.structure({ id: this.id, ouvrageId: this.ouvrage(), shape: this.shape(), version: this.version(), pieces }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Morceaux enregistrés' }); this.saved.emit(); },
      error: err => { this.busy.set(false); this.problem.set(serverMessage(err, 'Rien n\'est enregistré. Réessayez.')); },
    });
  }
}

const text = (n: number | null) => n === null ? '' : String(n).replace('.', ',');
function row(p: PieceSize, id: string): Row { return { id, label: p.label, kind: p.kind, level: p.level, steelKg: text(p.steelKg), formM2: text(p.formM2), concreteM3: text(p.concreteM3) }; }
