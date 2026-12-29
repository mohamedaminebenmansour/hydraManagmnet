import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { PlaceApi, PlacePage, Special } from './place.api';
import { Stretch, WhereComponent } from './where.component';

/** T271 (docs/modules/place/suite.md): a road, a wadi, rock… said before the trench arrives, with what must be ready. The list of the company proposes, the person corrects. */
@Component({
  selector: 'app-special-form',
  imports: [ArabicComponent, ButtonComponent, FieldComponent, PanelComponent, WhereComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Endroit difficile" [(open)]="open" [dirty]="touched()">
      <div class="form">
        <div role="radiogroup" aria-label="Sorte" class="kinds">@for (k of page().words.specials; track k.label) { <button type="button" role="radio" [attr.aria-checked]="k.label === kind()" [class.on]="k.label === kind()" (click)="choose(k)">{{ k.label }}<hydra-ar [of]="k.label" /></button> }</div>
        @if (piece(); as p) { <p class="where"><strong>{{ p.name }}</strong></p> } @else { <app-where [lines]="lines()" [start]="start()" (said)="where.set($event)" /> }
        <div role="group" aria-label="À préparer avant"><h3>À préparer avant d'y arriver</h3>
          <ul>@for (n of needs(); track $index) { <li class="need"><input #x class="hy-input" maxlength="120" [attr.aria-label]="'À préparer ' + ($index + 1)" [value]="n" (input)="write($index, x.value)" /><hydra-button kind="quiet" icon="remove" label="Retirer" (press)="drop($index)" /></li> }</ul>
          <hydra-button icon="add" label="Ajouter une chose" (press)="needs.set([...needs(), '']); touched.set(true)" /></div>
        <hydra-field label="Note" for="sf-note" [optional]="true"><input #o id="sf-note" class="hy-input" maxlength="300" placeholder="Ex. : passer un vendredi, moins de voitures" [value]="note()" (input)="note.set(o.value); touched.set(true)" /></hydra-field>
      </div>
      <div foot class="acts"><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!kind() || !where() && !piece() || !filled()" [why]="!kind() ? 'Choisissez la sorte.' : !where() && !piece() ? 'Choisissez un endroit.' : 'Écrivez au moins une chose à préparer.'" (press)="save()" />
        @if (of()) { <hydra-button kind="quiet" icon="remove" label="Retirer cet endroit" [busy]="busy()" (press)="remove()" /> }</div>
    </hydra-panel>
  `,
  styleUrl: './place-form.scss',
})
export class SpecialFormComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly gone = inject(DestroyRef);
  readonly page = input.required<PlacePage>();
  readonly saved = output<void>();
  protected readonly open = signal(false);
  protected readonly touched = signal(false);
  protected readonly of = signal<Special | null>(null);
  protected readonly piece = signal<{ id: string; name: string } | null>(null);
  protected readonly lines = signal<PlacePage['lines']>([]);
  protected readonly start = signal<Stretch | null>(null);
  protected readonly where = signal<Stretch | null | undefined>(null);
  protected readonly kind = signal('');
  protected readonly needs = signal<string[]>([]);
  protected readonly note = signal('');
  protected readonly busy = signal(false);
  protected readonly filled = () => this.needs().some(n => n.trim().length > 1);
  private id = '';

  show(at: Stretch | null, s: Special | null = null, piece: { id: string; name: string } | null = null): void {
    this.piece.set(piece);
    this.id = s?.id ?? crypto.randomUUID();
    this.of.set(s);
    this.lines.set(at ? [at.line] : []);
    this.start.set(at); this.where.set(at);
    this.kind.set(s?.kind ?? ''); this.needs.set(s?.needs.map(n => n.label) ?? []); this.note.set(s?.note ?? ''); this.touched.set(false);
    this.open.set(true);
  }

  /** The needs already written by a person stay: only an untouched proposal is replaced. */
  protected choose(k: PlacePage['words']['specials'][number]): void {
    const offered = (label: string) => (this.page().words.specials.find(x => x.label === label)?.words ?? '').split(',').map(w => w.trim()).filter(Boolean).map(w => w[0].toUpperCase() + w.slice(1));
    if (!this.filled() || this.needs().join() === offered(this.kind()).join()) this.needs.set(offered(k.label).length ? offered(k.label) : ['']);
    this.kind.set(k.label);
    this.touched.set(true);
  }
  protected write(i: number, text: string): void { this.needs.update(all => all.map((n, j) => i === j ? text : n)); this.touched.set(true); }
  protected drop(i: number): void { this.needs.update(all => all.filter((_, j) => i !== j)); this.touched.set(true); }

  protected save(): void {
    const at = this.where(), piece = this.piece(), body = { id: this.id, kind: this.kind(), fromPk: at?.from ?? null, toPk: at?.to ?? null, note: this.note().trim() || null, needs: this.needs().map(n => n.trim()).filter(n => n.length > 1) };
    if (!piece && !at) return;
    this.run(piece ? this.api.pieceSpecial(piece.id, body) : this.api.special(at!.line.id, body), 'Noté. HYDRA préviendra avant que le travail arrive.');
  }
  protected async remove(): Promise<void> {
    if (await this.asker.ask({ title: 'Retirer cet endroit ?', text: 'HYDRA ne préviendra plus. Il reste dans l\'historique.', yes: 'Oui, retirer', danger: true })) this.run(this.api.removeSpecial(this.id), 'Endroit retiré');
  }
  private run(act: Observable<void>, said: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    act.pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.touched.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: said }); this.saved.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}
