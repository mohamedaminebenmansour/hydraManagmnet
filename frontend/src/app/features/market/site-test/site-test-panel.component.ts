import { ChangeDetectionStrategy, Component, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { SiteTest, SiteTestApi } from './site-test.api';
import { STATES, isOpen, resultText, testNext } from './site-test-words';

type Step = '' | 'file' | 'back' | 'cancel';

/** T123: one test of the site: its photos beside its measures, and the one next step. */
@Component({
  selector: 'app-site-test-panel',
  imports: [ButtonComponent, FieldComponent, FileInputComponent, HistoryComponent, IconComponent, PanelComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="test()?.test ?? 'Essai'" [(open)]="open" [dirty]="typing()">
      @if (test(); as t) {
        <div class="body">
          <div class="top"><hydra-status [tone]="states[t.state].tone" [label]="states[t.state].label" />
            <strong [class.bad]="t.conform === false">{{ t.conform === null ? 'Pas encore de résultat' : result(t.conform) }}</strong>
            <span>{{ t.projectName }} · {{ day(t.day) }}</span></div>
          <p class="next" [class.late]="t.late || t.state === 'BACK'"><hydra-icon [name]="t.late ? 'late' : 'info'" /> {{ next(t) }}</p>
          @if (t.files.length) { <div class="photos">@for (f of t.files; track f; let i = $index) {
            <a [href]="api.file(t.id, f)" target="_blank" rel="noopener"><img [src]="api.file(t.id, f)" [alt]="'Fichier ' + (i + 1)" loading="lazy" (error)="$any($event.target).hidden = true" /><span>Fichier {{ i + 1 }}</span></a> }</div>
          } @else { <p class="hint">Aucune photo.</p> }
          <dl>
            @for (v of t.values; track v.measureId) { <div><dt>{{ v.label }}</dt><dd><strong [class.bad]="v.outside">{{ num(v.value) }} {{ v.unit }}</strong>@if (v.outside) { <small class="bad">Hors limite : {{ v.outside }}</small> }</dd></div> }
            @if (t.labOn) { <div><dt>Essayé au laboratoire</dt><dd>{{ day(t.labOn) }}, <strong [class.bad]="t.young">à {{ t.age }} jour{{ t.age! > 1 ? 's' : '' }}</strong>@if (t.young) { <small class="bad">Trop tôt : {{ t.young }}</small> }</dd></div> }
            @else if (t.conform !== null && t.resultDays > 0) { <div><dt>Essayé au laboratoire</dt><dd>Jour pas dit : l'âge de l'échantillon n'est pas connu</dd></div> }
            <div><dt>Article</dt><dd>{{ t.article ?? 'Article retiré du bordereau' }}</dd></div>
            <div><dt>Quantité couverte</dt><dd>{{ t.quantity === null ? 'Tout l\\'article' : num(t.quantity) + ' ' + (t.unit ?? '') }}</dd></div>
            @if (t.place) { <div><dt>Lieu</dt><dd>{{ t.place }}</dd></div> }
            @if (t.witness) { <div><dt>Présent</dt><dd>{{ t.witness }}</dd></div> }
            @if (t.reference) { <div><dt>N° du PV</dt><dd>{{ t.reference }}</dd></div> }
            @if (t.note) { <div><dt>Note</dt><dd>{{ t.note }}</dd></div> }
            <div><dt>Noté par</dt><dd>{{ t.author }}</dd></div>
          </dl>
          @switch (step()) {
            @case ('file') { <section class="step"><hydra-file-input inputId="sp-file" [(file)]="file" /></section> }
            @case ('back') { <section class="step"><hydra-field label="Que faut-il corriger ?" for="sp-why" help="L'auteur lira cette phrase sur son téléphone."><input #w id="sp-why" class="hy-input" maxlength="300" [value]="text()" (input)="put(w.value)" /></hydra-field></section> }
            @case ('cancel') { <section class="step"><hydra-field label="Pourquoi l'annuler ?" for="sp-no" help="Pour un essai noté par erreur. Il reste dans la liste, sans compter."><input #c id="sp-no" class="hy-input" maxlength="300" [value]="text()" (input)="put(c.value)" /></hydra-field></section> }
          }
          <hydra-history kind="SITE_TEST" [id]="t.id" [mark]="t" />
        </div>
      }
      @if (acts(); as t) {
        <div foot class="acts">
          @switch (step()) {
            @case ('file') { <hydra-button kind="main" icon="ok" label="Ajouter" [disabled]="!file()" why="Choisissez un fichier." [busy]="busy()" (press)="run(api.addFile(t.id, file()!), 'Fichier ajouté')" /><hydra-button label="Retour" (press)="go('')" /> }
            @case ('back') { <hydra-button kind="main" icon="redo" label="Renvoyer à l'auteur" [disabled]="short()" why="Écrivez le motif." [busy]="busy()" (press)="run(api.giveBack(t.id, text().trim(), t.version), 'Essai renvoyé')" /><hydra-button label="Retour" (press)="go('')" /> }
            @case ('cancel') { <hydra-button kind="danger" icon="remove" label="Annuler cet essai" [disabled]="short()" why="Écrivez le motif." [busy]="busy()" (press)="run(api.cancel(t.id, text().trim(), t.version), 'Essai annulé')" /><hydra-button label="Garder" (press)="go('')" /> }
            @default {
              @if (t.canCheck && t.state === 'TO_CHECK') {
                <hydra-button kind="main" icon="approve" label="Accepter" [busy]="busy()" (press)="run(api.accept(t.id, t.version), 'PV enregistré')" />
                <hydra-button icon="redo" label="À corriger" (press)="go('back')" />
              }
              @if (canChange(t)) { <hydra-button [kind]="t.state === 'TO_CHECK' ? 'plain' : 'main'" icon="sign" [label]="t.state === 'WAITING_RESULT' ? 'Écrire le résultat' : 'Corriger'" (press)="edit.emit(t)" /> }
              <hydra-button icon="photo" label="Ajouter un fichier" (press)="go('file')" />
              @if (canChange(t)) { <hydra-button kind="quiet" icon="remove" label="Annuler" (press)="go('cancel')" /> }
            }
          }
        </div>
      }
    </hydra-panel>
  `,
  styles: `
    .body { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .top { display: grid; justify-items: start; gap: var(--hy-1); }
    .top strong { font-size: var(--hy-text-l); }
    p, dl, dd { margin: 0; }
    .next { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); color: var(--hy-info); background: var(--hy-info-soft); font-weight: 600; }
    .next.late { color: var(--hy-wait); background: var(--hy-wait-soft); }
    dl { display: grid; gap: var(--hy-2); }
    dt, small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dd { overflow-wrap: anywhere; }
    small { display: block; }
    .bad { color: var(--hy-bad); }
    .photos { display: grid; grid-template-columns: repeat(auto-fill, minmax(130px, 1fr)); gap: var(--hy-2); }
    .photos a { display: grid; gap: var(--hy-1); font-size: var(--hy-text-s); }
    img { width: 100%; aspect-ratio: 4 / 3; object-fit: cover; border-radius: var(--hy-r); }
    img[hidden] { display: none; }
    .step { display: grid; gap: var(--hy-3); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class SiteTestPanelComponent {
  readonly changed = output<void>();
  readonly edit = output<SiteTest>();
  protected readonly api = inject(SiteTestApi);
  private readonly msgs = inject(MessageService);
  protected readonly states = STATES;
  protected readonly next = testNext;
  protected readonly result = resultText;
  protected readonly canChange = isOpen;
  protected readonly day = dateText;
  protected readonly num = qty;
  protected readonly open = signal(false);
  protected readonly test = signal<SiteTest | null>(null);
  protected readonly step = signal<Step>('');
  protected readonly text = signal('');
  protected readonly file = signal<File | null>(null);
  protected readonly typing = signal(false);
  protected readonly busy = signal(false);

  show(t: SiteTest): void { this.test.set(t); this.busy.set(false); this.go(''); this.open.set(true); }
  close(): void { this.typing.set(false); this.open.set(false); }

  protected acts(): SiteTest | null { const t = this.test(); return t && (t.mine || t.canCheck) && t.state !== 'CANCELLED' ? t : null; }
  protected short(): boolean { return this.text().trim().length < 3; }
  protected put(v: string): void { this.text.set(v); this.typing.set(true); }

  protected go(step: Step): void {
    this.text.set('');
    this.file.set(null);
    this.typing.set(false);
    this.step.set(step);
  }

  protected run(call: Observable<SiteTest>, done: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: t => { this.busy.set(false); this.test.set(t); this.go(''); this.msgs.add({ severity: 'success', summary: done }); this.changed.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(err, 'Réessayez dans un instant.'), life: 9000 }); },
    });
  }
}
