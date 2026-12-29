import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { PlaceApi, PointsRead, WorkLine } from './place.api';
import { levelsSay, pointsText, qty } from './place-words';

/** T252: a line and its points, pasted from Excel. HYDRA says what it understood before anything is written. */
@Component({
  selector: 'app-line-form',
  imports: [ButtonComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="version() === null ? 'Ajouter une ligne' : 'Modifier la ligne'" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <hydra-field label="Nom" for="lf-name" help="Le nom du plan : T1, conduite de la route…"><input #n id="lf-name" class="hy-input" maxlength="80" autocomplete="off" [value]="name()" (input)="name.set(n.value); dirty.set(true)" /></hydra-field>
        <hydra-field label="Points" for="lf-text" help="Un point par ligne, copié d'Excel : nom et distance depuis le début. Avec la ligne des titres, HYDRA garde aussi latitude, longitude, TN, fil d'eau, profondeur et diamètre.">
          <textarea #t id="lf-text" class="hy-input" rows="10" spellcheck="false" placeholder="Point	Distance	TN	Fil d'eau&#10;P1	0	50,20	48,90&#10;P2	48,5	50,10	48,70" [value]="text()" (input)="text.set(t.value); read.set(null); dirty.set(true)"></textarea></hydra-field>
        @if (started()) { <p class="tip">Du travail est déjà noté : ajoutez des points à la fin ou des positions. Les distances déjà écrites ne bougent plus ; les niveaux peuvent être corrigés.</p> }
        @if (read(); as r) {
          @if (r.problems.length) { <div class="bad" role="alert"><b>À corriger :</b><ul>@for (p of r.problems; track $index) { <li>{{ p }}</li> }</ul></div> }
          @else { <p class="good" role="status">{{ r.points.length }} points, de {{ r.points[0].label }} à {{ last(r).label }} : {{ metres(last(r).pk - r.points[0].pk) }} m. {{ placed(r) }}{{ r.calculated ? ' Les distances sont calculées avec les positions GPS : comparez avec le plan.' : '' }}@if (levels(r.points); as l) { <br />{{ l }} }</p> }
          @if (r.notes.length) { <div class="note" role="status"><b>À savoir :</b><ul>@for (n of r.notes; track $index) { <li>{{ n }}</li> }</ul></div> }
        }
        @if (version() !== null) { <div><hydra-button kind="quiet" icon="remove" label="Retirer cette ligne" (press)="remove()" /></div> }
      </div>
      <hydra-button foot icon="read" label="Vérifier" [busy]="checking()" (press)="check()" />
      <hydra-button foot kind="main" icon="ok" [label]="version() === null ? 'Ajouter' : 'Enregistrer'" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    textarea { min-height: 220px; font-family: ui-monospace, Consolas, monospace; }
    p { margin: 0; }
    .tip, .good, .bad, .note { padding: var(--hy-3); border-radius: var(--hy-r); }
    .tip { background: var(--hy-info-soft); } .good { background: var(--hy-ok-soft); } .note { background: var(--hy-wait-soft); } .bad { background: var(--hy-bad-soft); }
    [foot] + [foot] { margin-left: var(--hy-2); }
    ul { margin: var(--hy-1) 0 0; padding-left: 1.2em; }
  `,
})
export class LineFormComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly gone = inject(DestroyRef);
  readonly projectId = input.required<string>();
  readonly saved = output<void>();
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly name = signal('');
  protected readonly text = signal('');
  protected readonly version = signal<number | null>(null);
  protected readonly started = signal(false);
  protected readonly read = signal<PointsRead | null>(null);
  protected readonly checking = signal(false);
  protected readonly busy = signal(false);
  protected readonly metres = qty;
  protected readonly levels = levelsSay;
  protected readonly last = (r: PointsRead) => r.points[r.points.length - 1];
  protected readonly placed = (r: PointsRead) => { const n = r.points.filter(p => p.lat !== null).length; return n === r.points.length ? 'Tous ont une position : la ligne se voit sur la carte.' : n ? `${n} ont une position.` : 'Sans position : la ligne se suit, mais ne se voit pas sur la carte.'; };
  private id = '';

  show(l: WorkLine | null): void {
    this.id = l?.id ?? crypto.randomUUID();
    this.name.set(l?.name ?? '');
    this.text.set(l ? pointsText(l.points) : '');
    this.version.set(l?.version ?? null);
    this.started.set(l?.started ?? false);
    this.read.set(null);
    this.dirty.set(false);
    this.open.set(true);
  }

  protected check(): void {
    if (this.checking()) return;
    this.checking.set(true);
    this.api.read(this.text()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: r => { this.checking.set(false); this.read.set(r); }, error: err => { this.checking.set(false); this.fail(err); } });
  }
  protected save(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.api.line({ id: this.id, projectId: this.projectId(), name: this.name(), text: this.text(), version: this.version() }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Ligne enregistrée' }); this.saved.emit(); },
      error: err => { this.busy.set(false); this.fail(err); if (err?.error?.code === 'LINE_POINTS') this.check(); },
    });
  }
  protected async remove(): Promise<void> {
    if (!await this.asker.ask({ title: 'Retirer cette ligne ?', text: 'Elle ne se voit plus ici. Les métrages déjà acceptés ne changent pas.', yes: 'Oui, retirer', danger: true })) return;
    this.api.removeLine(this.id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: () => { this.open.set(false); this.saved.emit(); }, error: err => this.fail(err) });
  }
  private fail(err: unknown): void { this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); }
}
