import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { DelayApi, Stop, StopOptions } from './delay.api';
import { shown, tunisToday, typed } from './delay-words';

const MAX_FILES = 10;

/** T94 (DA7): « Déclarer un arrêt », on a phone, on site: the chantier, the cause, the day and a photo. The same form changes it. */
@Component({
  selector: 'app-stop-form',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, FileInputComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="stop() ? 'Modifier l\\'arrêt' : 'Déclarer un arrêt'" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        @if (!stop()) {
          <hydra-field label="Photos ou journal de chantier" for="sf-file" [help]="'Datées et claires. ' + files().length + ' sur ' + max + '.'">
            @if (files().length < max) { <hydra-file-input inputId="sf-file" [file]="null" (fileChange)="take($event)" /> }
            @if (files().length) {
              <ul class="files">@for (f of files(); track $index) { <li><hydra-icon name="photo" /> <span>{{ f.name }}</span> <button type="button" (click)="drop($index)" [attr.aria-label]="'Retirer ' + f.name"><hydra-icon name="close" /></button></li> }</ul>
            }
          </hydra-field>
          <hydra-field label="Chantier" for="sf-project" [error]="tried() && !project() ? 'Choisissez le chantier.' : ''">
            <select #p id="sf-project" class="hy-input" (change)="project.set(p.value); dirty.set(true)"><option value="">Choisir</option>
              @for (o of options()?.projects ?? []; track o.id) { <option [value]="o.id" [selected]="o.id === project()">{{ o.label }}</option> }
            </select></hydra-field>
        }
        <hydra-field label="Cause" for="sf-cause" [error]="tried() && !cause() ? 'Choisissez la cause.' : ''" [help]="picked() && !picked()!.claimable ? 'À notre charge : pas de jours à demander au client.' : ''">
          <select #c id="sf-cause" class="hy-input" (change)="cause.set(c.value); dirty.set(true)"><option value="">Choisir</option>
            @for (o of causes(); track o.id) { <option [value]="o.id" [selected]="o.id === cause()">{{ o.label }}</option> }
          </select></hydra-field>
        <div class="two">
          <hydra-field label="Premier jour d'arrêt" for="sf-first" [error]="tried() ? firstError() : ''"><hydra-date-input inputId="sf-first" [value]="first()" (valueChange)="first.set($event); dirty.set(true)" /></hydra-field>
          <hydra-field label="Dernier jour d'arrêt" for="sf-last" [optional]="true" help="Vide : le chantier est encore arrêté." [error]="tried() ? lastError() : ''">
            <hydra-date-input inputId="sf-last" [value]="last()" (valueChange)="last.set($event); dirty.set(true)" /></hydra-field>
          @if (picked()?.weather) {
            <hydra-field label="Pluie (mm)" for="sf-rain" help="Le chiffre du pluviomètre ou de la météo." [error]="tried() && bad(rain()) ? 'Un nombre comme 18,5.' : ''">
              <input #r id="sf-rain" class="hy-input num" inputmode="decimal" [value]="rain()" (input)="rain.set(r.value); dirty.set(true)" /></hydra-field>
            <hydra-field label="Vent (km/h)" for="sf-wind" [error]="tried() && bad(wind()) ? 'Un nombre comme 70.' : ''">
              <input #w id="sf-wind" class="hy-input num" inputmode="decimal" [value]="wind()" (input)="wind.set(w.value); dirty.set(true)" /></hydra-field>
          }
        </div>
        <hydra-field label="Lieu" for="sf-place" [optional]="true"><input #l id="sf-place" class="hy-input" maxlength="200" placeholder="PK 1+200, réservoir…" [value]="place()" (input)="place.set(l.value); dirty.set(true)" /></hydra-field>
        <hydra-field label="Ce qui s'est passé" for="sf-note" [optional]="true"><textarea #n id="sf-note" class="hy-input" rows="2" maxlength="1000" [value]="note()" (input)="note.set(n.value); dirty.set(true)"></textarea></hydra-field>
      </div>
      <hydra-button foot kind="main" icon="ok" [label]="stop() ? 'Enregistrer' : 'Déclarer l\\'arrêt'" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4) var(--hy-3); align-items: start; }
    .num { text-align: end; }
    .files { display: grid; gap: var(--hy-1); margin: var(--hy-2) 0 0; padding: 0; list-style: none; }
    .files li { display: grid; grid-template-columns: auto minmax(0, 1fr) auto; gap: var(--hy-2); align-items: center; }
    .files span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .files button { min-width: var(--hy-touch); min-height: var(--hy-touch); border: 0; background: none; color: var(--hy-ink-2); cursor: pointer; }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class StopFormComponent {
  readonly saved = output<Stop>();
  private readonly api = inject(DelayApi);
  private readonly msgs = inject(MessageService);
  protected readonly max = MAX_FILES;
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly options = signal<StopOptions | null>(null);
  protected readonly stop = signal<Stop | null>(null);
  protected readonly files = signal<File[]>([]);
  protected readonly project = signal('');
  protected readonly cause = signal('');
  protected readonly first = signal('');
  protected readonly last = signal('');
  protected readonly rain = signal('');
  protected readonly wind = signal('');
  protected readonly place = signal('');
  protected readonly note = signal('');
  /** The same until the server answers: a retry after a cut never makes two stops (BE-08). */
  private id = '';

  protected readonly causes = computed(() => (this.options()?.causes ?? []).filter(c => c.active || c.id === this.stop()?.causeId));
  protected readonly picked = computed(() => this.causes().find(c => c.id === this.cause()));
  protected readonly firstError = computed(() => (!this.first() ? 'Indiquez le premier jour.' : this.first() > tunisToday() ? 'Ce jour est dans le futur.' : ''));
  protected readonly lastError = computed(() => (!this.last() ? '' : this.last() > tunisToday() ? 'Ce jour est dans le futur.' : this.last() < this.first() ? 'Il vient après le premier jour.' : ''));
  protected readonly bad = (t: string) => Number.isNaN(typed(t, 1000, 1));

  show(options: StopOptions, stop: Stop | null, project = ''): void {
    this.options.set(options);
    this.stop.set(stop);
    this.id = stop?.id ?? crypto.randomUUID();
    this.files.set([]);
    this.project.set(stop?.projectId ?? (project || (options.projects.length === 1 ? options.projects[0].id : '')));
    this.cause.set(stop?.causeId ?? '');
    this.first.set(stop?.startedOn ?? tunisToday());
    this.last.set(stop?.endedOn ?? '');
    this.rain.set(shown(stop?.rainMm));
    this.wind.set(shown(stop?.windKmh));
    this.place.set(stop?.place ?? '');
    this.note.set(stop?.note ?? '');
    this.tried.set(false);
    this.dirty.set(false);
    this.busy.set(false);
    this.open.set(true);
  }

  protected take(f: File | null): void { if (f) { this.files.update(all => [...all, f]); this.dirty.set(true); } }
  protected drop(i: number): void { this.files.update(all => all.filter((_, x) => x !== i)); }

  protected save(): void {
    this.tried.set(true);
    if (this.busy() || !this.project() || !this.cause() || this.firstError() || this.lastError() || this.bad(this.rain()) || this.bad(this.wind())) return;
    const old = this.stop(), weather = !!this.picked()?.weather;
    const r = {
      id: this.id, projectId: this.project(), causeId: this.cause(), startedOn: this.first(), endedOn: this.last() || null, place: this.place().trim() || null, note: this.note().trim() || null,
      rainMm: weather ? typed(this.rain(), 1000, 1) : null, windKmh: weather ? typed(this.wind(), 1000, 1) : null, version: old?.version ?? 0,
    };
    this.busy.set(true);
    (old ? this.api.change(r) : this.api.declare(r, this.files())).subscribe({
      next: s => {
        this.busy.set(false);
        this.open.set(false);
        this.msgs.add({ severity: 'success', summary: old ? 'Arrêt enregistré' : 'Arrêt déclaré', detail: old ? '' : s.state === 'OURS' ? 'Il reste dans l\'histoire du chantier.' : 'Le responsable du marché le voit : il fait la demande au client.' });
        if (s.overlap) this.msgs.add({ severity: 'warn', summary: 'Un autre arrêt couvre les mêmes jours', detail: s.overlap + '. Vérifiez que ce n\'est pas un doublon.', life: 9000 });
        this.saved.emit(s);
      },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Arrêt non enregistré', detail: serverMessage(e, 'Réessayez : rien n\'est perdu.') }); },
    });
  }
}
