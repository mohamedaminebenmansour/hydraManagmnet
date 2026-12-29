import { ChangeDetectionStrategy, Component, computed, inject, input, model, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MultiSelectModule } from 'primeng/multiselect';
import { MessageService } from 'primeng/api';
import { DOC_TYPE_OPTS, DocType } from '@app/core/models/document.model';
import { Folder, folderTreeOptions } from '@app/core/models/folder.model';
import { serverMessage } from '@app/core/services/bank.service';
import { DocumentService } from '@app/core/services/document.service';
import { TicketService } from '@app/core/services/ticket.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { guessTitle, guessType } from './document-guess';

interface Line { file: File; title: string; type: DocType; typed: boolean; problem: string }

/** T307: the files first, one or many. HYDRA writes the title and the type; the rest waits under « Plus de détails ». A file that was refused stays, with the reason. */
@Component({
  selector: 'app-document-add',
  imports: [ButtonComponent, FieldComponent, FileInputComponent, FormsModule, IconComponent, MultiSelectModule, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Ajouter des documents" [(open)]="open" [dirty]="lines().length > 0">
      <div class="all">
        <hydra-file-input inputId="doc-files" kind="any" [many]="true" (chosen)="take($event)" />
        @for (l of lines(); track l.file; let i = $index) {
          <section class="line" [class.bad]="l.problem">
            <p class="name"><hydra-icon name="document" /><span>{{ l.file.name }}</span>
              <hydra-button label="Retirer" icon="close" kind="quiet" [busy]="busy()" (press)="drop(l)" /></p>
            <hydra-field label="Titre" [for]="'doc-title-' + i" [error]="l.title.trim() ? '' : 'Écrivez un titre.'">
              <input class="hy-input" [id]="'doc-title-' + i" [value]="l.title" (input)="change(l, { title: $any($event.target).value })" /></hydra-field>
            <hydra-field label="Type" [for]="'doc-type-' + i">
              <select class="hy-input" [id]="'doc-type-' + i" (change)="change(l, { type: $any($event.target).value, typed: true })">
                @for (o of types; track o.value) { <option [value]="o.value" [selected]="o.value === l.type">{{ o.label }}</option> }</select></hydra-field>
            @if (l.problem) { <p class="problem" role="alert"><hydra-icon name="late" /> {{ l.problem }}</p> }
            @if (sending() === l) { <progress max="100" [value]="percent()" [attr.aria-label]="'Envoi de ' + l.file.name"></progress> }
          </section>
        }
        <details (toggle)="more()">
          <summary>Plus de détails</summary>
          <div class="all">
            <hydra-field label="Dossier" for="doc-folder">
              <select class="hy-input" id="doc-folder" (change)="into($any($event.target).value)">
                @for (o of folderOptions(); track o.id) { <option [value]="o.id" [selected]="o.id === target()">{{ o.depth ? '↳ ' : '' }}{{ o.label }}</option> }</select></hydra-field>
            <hydra-field label="Révision" for="doc-rev" [optional]="true" help="Vide : HYDRA écrit Rev.0."><input class="hy-input" id="doc-rev" [(ngModel)]="revision" /></hydra-field>
            <hydra-field label="Signalement" for="doc-ticket" [optional]="true">
              <select class="hy-input" id="doc-ticket" [(ngModel)]="ticketId"><option [ngValue]="null">Aucun</option>@for (t of tickets(); track t.id) { <option [ngValue]="t.id">{{ t.title }}</option> }</select></hydra-field>
            <hydra-field label="Mots clés" for="doc-tags" [optional]="true">
              <p-multiselect inputId="doc-tags" [options]="tags()" [(ngModel)]="tagNames" placeholder="Choisir" appendTo="self" emptyMessage="Aucun mot clé" /></hydra-field>
            <hydra-field label="Description" for="doc-text" [optional]="true"><textarea class="hy-input" id="doc-text" rows="2" [(ngModel)]="description"></textarea></hydra-field>
          </div>
        </details>
      </div>
      <div foot>
        <hydra-button [label]="lines().length > 1 ? 'Ajouter les ' + lines().length + ' documents' : 'Ajouter'" icon="add" kind="main" [busy]="busy()" [disabled]="!!why()" [why]="why()" (press)="send()" />
      </div>
    </hydra-panel>
  `,
  styles: `
    .all { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .line { display: grid; grid-template-columns: minmax(0, 2fr) minmax(0, 1fr); gap: var(--hy-2) var(--hy-3); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .line.bad { border-color: var(--hy-bad); }
    .name, .problem, progress { grid-column: 1 / -1; margin: 0; }
    .name { display: flex; align-items: center; gap: var(--hy-2); color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .name span { flex: 1; min-width: 0; overflow-wrap: anywhere; }
    .problem { color: var(--hy-bad); font-weight: 600; }
    progress { width: 100%; accent-color: var(--hy-brand); }
    summary { min-height: var(--hy-touch); display: flex; align-items: center; cursor: pointer; color: var(--hy-brand-strong); font-weight: 600; }
    @media (max-width: 480px) { .line { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class DocumentAddComponent {
  private readonly documents = inject(DocumentService);
  private readonly ticketService = inject(TicketService);
  private readonly messages = inject(MessageService);

  readonly open = model(false);
  readonly projectId = input.required<string>();
  readonly folderId = input.required<string>();
  readonly folders = input<Folder[]>([]);
  readonly added = output<void>();

  protected readonly types = DOC_TYPE_OPTS;
  protected readonly lines = signal<Line[]>([]);
  private readonly chosenFolder = signal<string | null>(null);
  protected readonly target = computed(() => this.chosenFolder() ?? this.folderId());
  protected readonly folderOptions = computed(() => folderTreeOptions(this.folders()));
  protected readonly sending = signal<Line | null>(null);
  protected readonly percent = signal(0);
  protected readonly busy = signal(false);
  protected readonly why = computed(() => !this.lines().length ? 'Choisissez un fichier.' : this.lines().some(l => !l.title.trim()) ? 'Écrivez le titre de chaque document.' : '');
  protected readonly tags = signal<string[]>([]);
  protected readonly tickets = signal<{ id: string; title: string }[]>([]);
  private asked = false;
  protected revision = '';
  protected ticketId: string | null = null;
  protected tagNames: string[] = [];
  protected description = '';

  show(): void {
    this.lines.set([]);
    this.chosenFolder.set(null);
    this.revision = this.description = '';
    this.ticketId = null;
    this.tagNames = [];
    this.open.set(true);
  }

  protected take(files: File[]): void {
    this.lines.update(all => [...all, ...files.map(file => ({ file, title: guessTitle(file), type: guessType(file.name, this.code()), typed: false, problem: '' }))]);
  }

  protected drop(l: Line): void { this.lines.update(all => all.filter(x => x !== l)); }

  protected change(l: Line, part: Partial<Line>): void { this.lines.update(all => all.map(x => x.file === l.file ? { ...x, ...part, problem: '' } : x)); }

  protected into(folder: string): void {
    this.chosenFolder.set(folder);
    this.lines.update(all => all.map(l => l.typed ? l : { ...l, type: guessType(l.file.name, this.code()) }));
  }

  /** Read once, when somebody opens « Plus de détails ». */
  protected more(): void {
    if (this.asked) return;
    this.asked = true;
    this.documents.tags().subscribe({ next: t => this.tags.set((t ?? []).map(x => x.name)), error: () => this.asked = false });
    this.ticketService.list({ projectId: this.projectId() }).subscribe({ next: t => this.tickets.set(t ?? []), error: () => this.asked = false });
  }

  /** One after the other. What is accepted leaves the list, what is refused stays with its reason. */
  protected send(): void {
    if (this.busy() || this.why()) return;
    this.busy.set(true);
    this.next([...this.lines()], 0);
  }

  private next(rest: Line[], done: number): void {
    const l = rest.shift();
    if (!l) return this.finished(done);
    this.sending.set(l);
    this.percent.set(0);
    const go = (ok: boolean) => { this.sending.set(null); this.next(rest, done + (ok ? 1 : 0)); };
    this.documents.upload(this.projectId(), this.target(), this.form(l)).subscribe({
      next: ev => {
        if (ev.type === 'progress') { this.percent.set(ev.percent); return; }
        this.lines.update(all => all.filter(x => x.file !== l.file));
        go(true);
      },
      error: err => {
        const problem = err?.status === 413 ? 'Ce fichier dépasse 50 Mo.' : serverMessage(err, 'Le fichier n\'est pas parti. Il est gardé ici : appuyez encore sur « Ajouter ».');
        this.lines.update(all => all.map(x => x.file === l.file ? { ...x, problem } : x));
        go(false);
      },
    });
  }

  private finished(done: number): void {
    this.busy.set(false);
    if (done) {
      this.messages.add({ severity: 'success', summary: done > 1 ? `${done} documents ajoutés` : 'Document ajouté', detail: this.folders().find(f => f.id === this.target())?.name });
      this.added.emit();
    }
    if (!this.lines().length) this.open.set(false);
  }

  private code(): string | null { return this.folders().find(f => f.id === this.target())?.code ?? null; }

  private form(l: Line): FormData {
    const form = new FormData();
    form.append('file', l.file, l.file.name);
    form.append('title', l.title.trim());
    form.append('docType', l.type);
    if (this.revision.trim()) form.append('revision', this.revision.trim());
    if (this.ticketId) form.append('ticketId', this.ticketId);
    if (this.description.trim()) form.append('description', this.description.trim());
    this.tagNames.forEach(t => form.append('tagNames', t));
    return form;
  }
}
