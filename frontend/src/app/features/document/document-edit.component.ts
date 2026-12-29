import { ChangeDetectionStrategy, Component, computed, inject, input, model, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { DOC_STATUS_LABELS, DOC_TYPE_OPTS, DocStatus, Document } from '@app/core/models/document.model';
import { serverMessage } from '@app/core/services/bank.service';
import { DocumentRights, DocumentService } from '@app/core/services/document.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

const STATES: DocStatus[] = ['DRAFT', 'IN_REVIEW', 'APPROVED', 'REJECTED', 'SUPERSEDED', 'ARCHIVED'];
const VISAS = ['APPROVED', 'REJECTED'];

/** T309: the name, the type and the state of a document. Only the states this person may give are offered. */
@Component({
  selector: 'app-document-edit',
  imports: [ButtonComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Modifier le document" [(open)]="open" [dirty]="changed()">
      <div class="all">
        <hydra-field label="Titre" for="edit-title" [error]="title().trim() ? '' : 'Écrivez un titre.'"><input class="hy-input" id="edit-title" [value]="title()" (input)="title.set($any($event.target).value)" /></hydra-field>
        <hydra-field label="Type" for="edit-type">
          <select class="hy-input" id="edit-type" (change)="type.set($any($event.target).value)">@for (o of types; track o.value) { <option [value]="o.value" [selected]="o.value === type()">{{ o.label }}</option> }</select></hydra-field>
        <hydra-field label="État" for="edit-state" [help]="states().length > 1 ? '' : onlyVisa">
          <select class="hy-input" id="edit-state" (change)="state.set($any($event.target).value)">@for (s of states(); track s) { <option [value]="s" [selected]="s === state()">{{ words[s] }}</option> }</select></hydra-field>
        <hydra-field label="Description" for="edit-text" [optional]="true"><textarea class="hy-input" id="edit-text" rows="3" [value]="text()" (input)="text.set($any($event.target).value)"></textarea></hydra-field>
      </div>
      <div foot><hydra-button label="Enregistrer" icon="save" kind="main" [busy]="busy()" [disabled]="!!why()" [why]="why()" (press)="save()" /></div>
    </hydra-panel>
  `,
  styles: `.all { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }`,
})
export class DocumentEditComponent {
  private readonly documents = inject(DocumentService);
  private readonly messages = inject(MessageService);
  readonly doc = input.required<Document>();
  readonly rights = input.required<DocumentRights>();
  readonly open = model(false);
  readonly saved = output<void>();

  protected readonly onlyVisa = 'Changer cet état demande le droit d\'approuver dans ce dossier.';
  protected readonly types = DOC_TYPE_OPTS;
  protected readonly words = DOC_STATUS_LABELS;
  protected readonly title = signal('');
  protected readonly type = signal('');
  protected readonly state = signal('');
  protected readonly text = signal('');
  protected readonly busy = signal(false);
  protected readonly states = computed(() => {
    const now = this.doc().status ?? 'DRAFT', r = this.rights();
    return STATES.filter(s => s === now || ((r.approve || !(VISAS.includes(s) || VISAS.includes(now))) && (r.archive || s !== 'ARCHIVED')));
  });
  protected readonly changed = computed(() => { const d = this.doc(); return this.title().trim() !== d.title || this.type() !== d.docType || this.state() !== d.status || this.text().trim() !== (d.description ?? ''); });
  protected readonly why = computed(() => !this.title().trim() ? 'Écrivez un titre.' : this.changed() ? '' : 'Changez une ligne.');

  show(): void {
    const d = this.doc();
    this.title.set(d.title); this.type.set(d.docType ?? 'AUTRE'); this.state.set(d.status ?? 'DRAFT'); this.text.set(d.description ?? '');
    this.open.set(true);
  }

  protected save(): void {
    if (this.busy() || this.why()) return;
    const d = this.doc();
    this.busy.set(true);
    this.documents.update(d.id, { title: this.title().trim(), docType: this.type(), description: this.text().trim(), ...(this.state() === d.status ? {} : { status: this.state(), seenRev: d.currentRev }) }).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.messages.add({ severity: 'success', summary: 'Document modifié' }); this.saved.emit(); },
      error: err => { this.busy.set(false); this.messages.add({ severity: 'error', summary: 'Rien n\'est changé', detail: serverMessage(err, 'Réessayez dans un instant.') }); },
    });
  }
}
