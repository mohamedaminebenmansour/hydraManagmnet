import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { todayInTunis } from '@app/features/field/site-day-words';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { PickComponent } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Breakdown, MachineApi, Site } from './machine.api';

type Mode = '' | 'down' | 'missing' | 'done';

/** T171 (EN2, EN4, EN5): « En panne », « Il manque… » and « Réparé », the three acts on a machine, one question at a time. */
@Component({
  selector: 'app-breakdown-panel',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, PanelComponent, PhotosComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="title()" [open]="mode() !== ''" (openChange)="$event || mode.set('')" [dirty]="!!words() || !!files().length">
      <div class="form">
        @if (mode() === 'down') {
          <hydra-field label="Engin" for="bk-machine"><hydra-pick inputId="bk-machine" [options]="machineOptions()" [chosen]="nameOf(machine())" placeholder="Chercher un engin"
            emptyText="Pas dans la liste. Écrivez-le d'abord sur une fiche du jour." (picked)="machine.set($event?.id ?? '')" /></hydra-field>
          <hydra-field label="Où est-il ?" for="bk-site"><select #s id="bk-site" class="hy-input" (change)="site.set(s.value)">
            <option value="" [selected]="!site()">Choisir le chantier</option>
            @for (x of sites(); track x.id) { <option [value]="x.id" [selected]="x.id === site()">{{ x.name }}</option> }</select></hydra-field>
          <hydra-field label="Qu'est-ce qui ne va pas ?" for="bk-words"><textarea #w id="bk-words" class="hy-input" rows="2" maxlength="300" placeholder="Fuite d'huile, ne démarre pas…" [value]="words()"
            (input)="words.set(w.value)"></textarea></hydra-field>
          <hydra-photos label="Photo" hint="si possible" [max]="1" [(files)]="files" />
          <hydra-field label="En panne depuis le" for="bk-day"><hydra-date-input inputId="bk-day" [value]="day()" (valueChange)="day.set($event)" /></hydra-field>
        } @else if (mode() === 'missing') {
          <hydra-field label="Ce qui manque pour réparer" for="bk-words" help="Laissez vide si rien ne manque."><textarea #m id="bk-words" class="hy-input" rows="2" maxlength="300" placeholder="Flexible hydraulique 1/2…"
            [value]="words()" (input)="words.set(m.value)"></textarea></hydra-field>
        } @else {
          <hydra-field label="Ce qui a été fait" for="bk-words"><textarea #r id="bk-words" class="hy-input" rows="2" maxlength="300" placeholder="Flexible changé…" [value]="words()" (input)="words.set(r.value)"></textarea></hydra-field>
          <hydra-field label="Réparé le" for="bk-day"><hydra-date-input inputId="bk-day" [value]="day()" (valueChange)="day.set($event)" /></hydra-field>
        }
        @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
      </div>
      <hydra-button foot kind="main" icon="ok" [label]="mode() === 'down' ? 'Dire en panne' : mode() === 'done' ? 'Il est réparé' : 'Enregistrer'" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    textarea { width: 100%; resize: vertical; }
    p { margin: 0; }
    .bad { display: flex; gap: var(--hy-2); color: var(--hy-bad); font-weight: 600; }
  `,
})
export class BreakdownPanelComponent {
  readonly machines = input<readonly { id: string; name: string; down: unknown }[]>([]);
  readonly sites = input<readonly Site[]>([]);
  readonly changed = output<void>();
  private readonly api = inject(MachineApi);
  private readonly msgs = inject(MessageService);
  private id = '';
  protected readonly mode = signal<Mode>('');
  protected readonly machine = signal('');
  protected readonly site = signal('');
  protected readonly day = signal('');
  protected readonly words = signal('');
  protected readonly files = signal<File[]>([]);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  private readonly about = signal('');
  protected readonly machineOptions = computed(() => this.machines().filter(m => !m.down).map(m => ({ id: m.id, label: m.name })));
  protected readonly title = computed(() => this.mode() === 'down' ? 'Engin en panne' : this.mode() === 'done' ? `${this.about()} est réparé` : `Que manque-t-il pour ${this.about()} ?`);

  down(machine = '', site = '', day = ''): void {
    this.id = crypto.randomUUID();
    this.machine.set(machine);
    this.site.set(site || (this.sites().length === 1 ? this.sites()[0].id : ''));
    this.start('down', '', day);
  }
  missing(b: Breakdown, name: string): void { this.id = b.id; this.about.set(name); this.start('missing', b.missing ?? ''); }
  done(b: Breakdown, name: string): void { this.id = b.id; this.about.set(name); this.start('done', ''); }

  private start(mode: Mode, words: string, day = ''): void { this.words.set(words); this.day.set(day || todayInTunis()); this.files.set([]); this.problem.set(''); this.mode.set(mode); }

  protected nameOf(id: string): string { return this.machines().find(m => m.id === id)?.name ?? ''; }

  protected save(): void {
    const mode = this.mode(), words = this.words().trim();
    const wrong = mode === 'down' && !this.machine() ? 'Choisissez l\'engin.' : mode === 'down' && !this.site() ? 'Dites sur quel chantier il est.'
      : mode !== 'missing' && words.length < 3 ? (mode === 'down' ? 'Dites ce qui ne va pas.' : 'Dites ce qui a été fait.') : '';
    this.problem.set(wrong);
    if (wrong || this.busy()) return;
    const call: Observable<void> = mode === 'down' ? this.api.report({ id: this.id, machineId: this.machine(), projectId: this.site(), day: this.day(), what: words }, this.files()[0])
      : mode === 'done' ? this.api.repaired(this.id, this.day(), words) : this.api.missing(this.id, words);
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); this.mode.set(''); this.msgs.add({ severity: 'success', summary: mode === 'down' ? 'Panne signalée' : mode === 'done' ? 'Engin réparé' : 'Enregistré' }); this.changed.emit(); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Pas enregistré. Réessayez : ce ne sera pas compté deux fois.')); },
    });
  }
}
