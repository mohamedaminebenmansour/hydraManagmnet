import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable, catchError, map, of, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { PickComponent } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { readNumber } from './market-words';
import { ProofsApi, TestPage } from './proofs.api';

const RESULTS: ChoiceOption[] = [{ value: 'yes', label: 'Conforme', icon: 'ok' }, { value: 'no', label: 'Non conforme', icon: 'refused' }];

/** A test report (PV) in one form: article, test, day, result, quantity covered, file (PF1). */
@Component({
  selector: 'app-test-form',
  imports: [ButtonComponent, ChoiceComponent, DateInputComponent, FieldComponent, FileInputComponent, PanelComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Ajouter un PV d'essai" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <hydra-field label="Article" for="qt-article">
          <hydra-pick inputId="qt-article" [options]="articles()" [chosen]="articleName()" (picked)="pickArticle($event?.id ?? '')" />
        </hydra-field>
        <hydra-field label="Essai" for="qt-test">
          <select #t id="qt-test" class="hy-input" (change)="test.set(t.value); dirty.set(true)">
            <option value="">Choisir</option>
            @for (x of tests(); track x.id) { <option [value]="x.id" [selected]="x.id === test()">{{ x.label }}{{ x.asked ? ' (demandé)' : '' }}</option> }
          </select>
        </hydra-field>
        <hydra-choice label="Résultat" [options]="results" [value]="result()" (valueChange)="result.set($event); dirty.set(true)" />
        <hydra-field label="Jour de l'essai" for="qt-day"><hydra-date-input inputId="qt-day" [value]="day()" (valueChange)="day.set($event); dirty.set(true)" /></hydra-field>
        <hydra-field [label]="'Quantité couverte' + (unit() ? ' (' + unit() + ')' : '')" for="qt-qty" [optional]="true" help="Le PV couvre 200 m sur 500 ? Écrivez 200. Vide : il couvre tout l'article.">
          <input #q id="qt-qty" class="hy-input" inputmode="decimal" [value]="quantity()" (input)="quantity.set(q.value); dirty.set(true)" />
        </hydra-field>
        <hydra-field label="N° du PV" for="qt-ref" [optional]="true"><input #r id="qt-ref" class="hy-input" maxlength="80" [value]="reference()" (input)="reference.set(r.value); dirty.set(true)" /></hydra-field>
        <hydra-field label="Note" for="qt-note" [optional]="true"><textarea #n id="qt-note" class="hy-input" rows="2" maxlength="500" [value]="note()" (input)="note.set(n.value); dirty.set(true)"></textarea></hydra-field>
        <hydra-field label="PV signé" for="qt-file" [optional]="true" help="Photo ou PDF. Vous pouvez l'ajouter plus tard."><hydra-file-input inputId="qt-file" [(file)]="file" /></hydra-field>
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer le PV" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `.form { display: grid; gap: var(--hy-4); }`,
})
export class TestFormComponent {
  readonly saved = output<void>();
  private readonly api = inject(ProofsApi);
  private readonly msgs = inject(MessageService);
  protected readonly results = RESULTS;
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  private readonly page = signal<TestPage | null>(null);
  private project = '';
  protected readonly article = signal('');
  protected readonly test = signal('');
  protected readonly result = signal('');
  protected readonly day = signal('');
  protected readonly quantity = signal('');
  protected readonly reference = signal('');
  protected readonly note = signal('');
  protected readonly file = signal<File | null>(null);
  private readonly chosen = computed(() => this.page()?.articles.find(a => a.id === this.article()));
  protected readonly articles = computed(() => (this.page()?.articles ?? []).map(a => ({ id: a.id, label: `${a.articleNo ?? ''} ${a.designation}`.trim(), detail: a.unit })));
  protected readonly articleName = computed(() => this.articles().find(a => a.id === this.article())?.label ?? '');
  protected readonly unit = computed(() => this.chosen()?.unit ?? '');
  /** The tests asked for this article come first. */
  protected readonly tests = computed(() => {
    const asked = new Set(this.chosen()?.needs.filter(n => n.state === 'NEEDED').map(n => n.testId));
    return (this.page()?.tests ?? []).filter(t => !t.stopped).map(t => ({ ...t, asked: asked.has(t.id) })).sort((a, b) => Number(b.asked) - Number(a.asked));
  });

  show(project: string, page: TestPage, today: string, article = '', test = ''): void {
    this.project = project;
    this.page.set(page);
    this.article.set(article); this.test.set(test); this.result.set(''); this.day.set(today); this.quantity.set(''); this.reference.set(''); this.note.set(''); this.file.set(null);
    this.dirty.set(false);
    this.open.set(true);
  }

  protected pickArticle(id: string): void {
    this.article.set(id);
    this.dirty.set(true);
    const asked = this.tests().filter(t => t.asked);
    if (asked.length === 1) this.test.set(asked[0].id);
  }

  protected save(): void {
    const quantity = readNumber(this.quantity());
    const missing = !this.article() ? 'Choisissez l\'article.' : !this.test() ? 'Choisissez l\'essai.' : !this.result() ? 'Dites si l\'essai est conforme ou non.'
      : !this.day() ? 'Indiquez le jour de l\'essai.' : Number.isNaN(quantity) ? 'La quantité est un nombre.' : '';
    if (missing) { this.msgs.add({ severity: 'warn', summary: 'PV incomplet', detail: missing }); return; }
    this.busy.set(true);
    const file = this.file();
    this.api.addTest({ projectId: this.project, articleId: this.article(), testId: this.test(), testedOn: this.day(), conform: this.result() === 'yes', quantity,
      reference: this.reference().trim() || null, note: this.note().trim() || null }).pipe(
      switchMap(r => sendFile(file, f => this.api.testFile(r.id, f)))).subscribe({
      next: fileKept => {
        this.busy.set(false); this.dirty.set(false); this.open.set(false);
        this.msgs.add(fileKept ? { severity: 'success', summary: 'PV enregistré' } : FILE_LOST);
        this.saved.emit();
      },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'PV non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}

export const FILE_LOST = { severity: 'warn', summary: 'Enregistré, sans le fichier', detail: 'Le fichier n\'est pas parti. Ajoutez-le depuis la liste.', life: 10000 };

/** The record is saved first; a file that fails does not lose it, and does not make a second one. false: the file did not go. */
export function sendFile(file: File | null, send: (f: File) => Observable<void>): Observable<boolean> {
  return file ? send(file).pipe(map(() => true), catchError(() => of(false))) : of(true);
}
