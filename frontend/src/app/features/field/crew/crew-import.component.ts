import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { CrewApi, CrewImport } from './crew.api';
import { Pasted, guessColumns, peopleOf, readCells } from './crew-paste';

/** T226 (PT-18): the people of the company, copied from its Excel. Two columns are chosen here; the others never leave this page. First what would happen, then one press writes. */
@Component({
  selector: 'app-crew-import',
  imports: [ButtonComponent, FieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (!open()) { <hydra-button icon="copy" label="Coller une liste d'Excel" (press)="open.set(true)" /> }
    @else {
      <div class="box">
        <hydra-field label="Votre liste" for="ci-text" help="Dans Excel, sélectionnez les colonnes nom et métier, copiez, puis collez ici."><textarea #t id="ci-text" class="hy-input" rows="5" [value]="text()" (input)="paste(t.value)"></textarea></hydra-field>
        @if (cells().width > 1) {
          <div class="two">
            <hydra-field label="Nom" for="ci-name"><select #n id="ci-name" class="hy-input" (change)="pick({ name: +n.value })">@for (c of cells().columns; track $index; let i = $index) { <option [value]="i" [selected]="i === cols().name">{{ c }}</option> }</select></hydra-field>
            <hydra-field label="Métier" for="ci-trade"><select #m id="ci-trade" class="hy-input" (change)="pick({ trade: +m.value })">@for (c of cells().columns; track $index; let i = $index) { <option [value]="i" [selected]="i === cols().trade">{{ c }}</option> }</select></hydra-field>
          </div>
          @if (cells().width > 2) { <p class="hint">Seules ces deux colonnes sont envoyées. Les autres (téléphone, salaire, carte d'identité) restent sur votre ordinateur.</p> }
        } @else if (text().trim()) { <p class="bad" role="alert">Il faut deux colonnes : le nom et le métier.</p> }
        @if (result(); as r) {
          <p role="status"><strong>{{ r.added }} à ajouter</strong>{{ r.known ? ', ' + r.known + ' déjà dans la liste' : '' }}{{ r.wrong.length ? ', ' + r.wrong.length + ' à corriger' : '' }}.</p>
          @if (r.wrong.length) { <ul>@for (w of r.wrong.slice(0, 8); track w.line) { <li>Ligne {{ w.line }}, « {{ w.name || 'vide' }} » : {{ w.why }}</li> }</ul> }
        }
        @if (error()) { <p class="bad" role="alert">{{ error() }}</p> }
        <div class="acts">
          @if (result()?.added) { <hydra-button kind="main" icon="ok" [label]="'Ajouter ' + result()!.added + (result()!.added > 1 ? ' personnes' : ' personne')" [busy]="busy()" (press)="send(true)" /> }
          @else { <hydra-button kind="main" icon="read" label="Vérifier la liste" [disabled]="!people().length" why="Choisissez un fichier ou collez la liste." [busy]="busy()" (press)="send(false)" /> }
          <hydra-button label="Annuler" (press)="close()" />
        </div>
      </div>
    }
  `,
  styles: `
    .box { display: grid; gap: var(--hy-3); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-ground); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); }
    textarea, select { width: 100%; min-width: 0; }
    p, ul { margin: 0; }
    .hint, ul { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .bad { color: var(--hy-bad); font-weight: 600; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class CrewImportComponent {
  readonly done = output<void>();
  private readonly api = inject(CrewApi);
  private readonly gone = inject(DestroyRef);
  protected readonly open = signal(false);
  protected readonly text = signal('');
  protected readonly cols = signal({ name: 0, trade: 1 });
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly result = signal<CrewImport | null>(null);
  protected readonly cells = computed<Pasted>(() => readCells(this.text()));
  protected readonly people = computed(() => this.cells().width > 1 ? peopleOf(this.cells(), this.cols()) : []);

  protected paste(text: string): void { this.text.set(text); this.cols.set(guessColumns(this.cells())); this.result.set(null); this.error.set(''); }
  protected pick(part: Partial<{ name: number; trade: number }>): void { this.cols.update(c => ({ ...c, ...part })); this.result.set(null); }
  protected close(): void { this.open.set(false); this.paste(''); }

  protected send(save: boolean): void {
    this.busy.set(true);
    this.error.set('');
    this.api.many(this.people(), save).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: r => { this.busy.set(false); if (save) { this.close(); this.done.emit(); } else this.result.set(r); },
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'Rien n\'est enregistré. Réessayez.')); },
    });
  }
}
