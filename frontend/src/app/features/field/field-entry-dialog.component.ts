import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { InputNumberModule } from 'primeng/inputnumber';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { serverMessage } from '@app/core/services/bank.service';
import { SiteEntryService } from '@app/core/services/site-entry.service';
import { Choice, ENTRY_KINDS, EntryKind, SiteEntry, SiteEntryDetail } from '@app/core/models/site-entry.model';
import { compressImage } from '@app/shared/image-compress';

const MAX_FILES = 5;

/**
 * V1.8 (D148) — « Nouvelle saisie »: the office types what arrived by WhatsApp, or a person on site does it on the web.
 * A chantier, what happened and a photo are enough. `corrects` opens it filled, as a correction.
 */
@Component({
    selector: 'app-field-entry-dialog',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [FormsModule, DateInputComponent, ButtonModule, DialogModule, InputNumberModule, InputTextModule, SelectModule],
    template: `
    <p-dialog [header]="corrects() ? 'Corriger la saisie' : 'Nouvelle saisie de terrain'" [(visible)]="visible" [modal]="true"
              [style]="{ width: 'min(640px, 96vw)' }" [breakpoints]="{ '640px': '100vw' }">
      <div class="kinds" role="radiogroup" aria-label="Ce qui s'est passé">
        @for (k of kinds; track k.value) {
          <button type="button" role="radio" [attr.aria-checked]="kind() === k.value" [class.on]="kind() === k.value"
                  [disabled]="!!corrects()" (click)="kind.set(k.value)">
            <i class="pi" [class]="k.icon" aria-hidden="true"></i> <strong>{{ k.label }}</strong><small>{{ k.hint }}</small>
          </button>
        }
      </div>
      <div class="grid">
        <!-- Photo first (DESIGN-RULES §2): on site the camera opens before any field. -->
        <div class="f wide">
          <span class="lbl">Photos ou PDF ({{ files().length }}/{{ max }})</span>
          <div class="pick">
            <label class="camera"><input type="file" accept="image/*" capture="environment" (change)="pick($event)" hidden /><i class="pi pi-camera" aria-hidden="true"></i> Prendre une photo</label>
            <label><input type="file" accept="image/jpeg,image/png,image/webp,application/pdf" multiple (change)="pick($event)" hidden /><i class="pi pi-images" aria-hidden="true"></i> Choisir un fichier</label>
          </div>
          @if (preparing()) { <small>Préparation…</small> }
          <div class="thumbs">
            @for (x of files(); track x.url; let i = $index) {
              <div class="thumb">
                @if (x.file.type === 'application/pdf') { <span><i class="pi pi-file-pdf" aria-hidden="true"></i> PDF</span> }
                @else { <img [src]="x.url" alt="Photo jointe" /> }
                <button type="button" (click)="drop(i)" aria-label="Retirer ce fichier">×</button>
              </div>
            }
          </div>
        </div>
        <div class="f wide">
          <label for="fe-p">Chantier <span class="req">*</span></label>
          <p-select inputId="fe-p" [options]="projects()" optionLabel="label" optionValue="id" [ngModel]="project()" (ngModelChange)="project.set($event)"
                    [disabled]="!!corrects()" placeholder="Choisir un chantier" [filter]="projects().length > 8" appendTo="body" styleClass="w-100" />
        </div>
        @if (kind() !== 'WORK') {
          <div class="f"><label for="fe-t">{{ kind() === 'CASH' ? 'Payé à' : 'Fournisseur' }}</label>
            <input pInputText id="fe-t" maxlength="200" [ngModel]="party()" (ngModelChange)="party.set($event)" placeholder="Comme écrit sur le papier" /></div>
          <div class="f"><label for="fe-r">{{ kind() === 'CASH' ? 'N° du bon' : 'N° du bon de livraison' }}</label>
            <input pInputText id="fe-r" maxlength="100" [ngModel]="paper()" (ngModelChange)="paper.set($event)" /></div>
        }
        @if (kind() === 'CASH') {
          <div class="f"><label for="fe-a">Montant (TND)</label>
            <p-inputnumber locale="fr-FR" inputId="fe-a" [ngModel]="amount()" (ngModelChange)="amount.set($event)" mode="decimal" [minFractionDigits]="3"
                           [maxFractionDigits]="3" [min]="0" styleClass="w-100" [inputStyle]="{ width: '100%', minWidth: '0' }" /></div>
        }
        @if (kind() === 'WORK') {
          <div class="f"><label for="fe-q">Quantité</label>
            <p-inputnumber locale="fr-FR" inputId="fe-q" [ngModel]="quantity()" (ngModelChange)="quantity.set($event)" mode="decimal" [maxFractionDigits]="3"
                           [min]="0" styleClass="w-100" [inputStyle]="{ width: '100%', minWidth: '0' }" /></div>
          <div class="f"><label for="fe-u">Unité</label>
            <input pInputText id="fe-u" maxlength="20" [ngModel]="uom()" (ngModelChange)="uom.set($event)" placeholder="ML, M3, U…" /></div>
        }
        <div class="f"><label for="fe-d">Date et heure sur le chantier</label>
          <div class="when"><hydra-date-input inputId="fe-d" [value]="day()" (valueChange)="day.set($event)" />
            <input pInputText id="fe-h" type="text" inputmode="numeric" maxlength="5" placeholder="hh:mm" aria-label="Heure"
                   [ngModel]="hour()" (ngModelChange)="hour.set($event)" /></div></div>
        <div class="f"><label for="fe-w">Envoyé par <small>(si ce n'est pas vous)</small></label>
          <input pInputText id="fe-w" maxlength="120" [ngModel]="reporter()" (ngModelChange)="reporter.set($event)" placeholder="Nom de la personne sur place" /></div>
        <div class="f wide"><label for="fe-n">Note</label>
          <textarea pInputText id="fe-n" rows="2" maxlength="1000" [ngModel]="note()" (ngModelChange)="note.set($event)"></textarea></div>
      </div>
      @if (corrects()) { <small>Les photos de la première saisie y restent. Ajoutez ici seulement les nouvelles.</small> }
      <ng-template pTemplate="footer">
        @if (problem(); as p) { <span class="why"><i class="pi pi-info-circle" aria-hidden="true"></i> {{ p }}</span> }
        <button pButton type="button" label="Fermer" severity="secondary" [text]="true" (click)="visible.set(false)"></button>
        <button pButton type="button" label="Enregistrer la saisie" icon="pi pi-check" [loading]="saving()" [disabled]="!!problem() || preparing()"
                (click)="save()"></button>
      </ng-template>
    </p-dialog>
  `,
    styles: [`
    .kinds { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; margin-bottom: 14px; }
    .kinds button { display: flex; flex-direction: column; align-items: center; gap: 4px; min-height: 76px; padding: 10px 6px; background: #fff;
                    border: 2px solid #e2e8f0; border-radius: 10px; cursor: pointer; color: #334155; font: inherit; font-size: 14px; }
    .kinds button.on { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand-strong); }
    .kinds i { font-size: 20px; } .kinds small { color: #64748b; font-size: 12px; text-align: center; }
    .grid { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
    .f { display: flex; flex-direction: column; gap: 5px; min-width: 0; } .wide { grid-column: 1 / -1; }
    .when { display: grid; grid-template-columns: 1fr 88px; gap: var(--hy-2); }
    label, .lbl { font-size: 13px; font-weight: 600; color: #334155; } .req { color: #dc2626; } small { color: #64748b; font-weight: 400; }
    .pick { display: flex; gap: 8px; flex-wrap: wrap; }
    .pick label { flex: 1 1 160px; display: flex; justify-content: center; align-items: center; gap: 8px; min-height: 48px; cursor: pointer;
                  border: 2px dashed #cbd5e1; border-radius: 10px; background: #f8fafc; }
    .thumbs { display: flex; gap: 8px; flex-wrap: wrap; }
    .thumb { position: relative; width: 84px; height: 84px; border: 1px solid #e2e8f0; border-radius: 8px; overflow: hidden; display: grid; place-items: center; }
    .thumb img { width: 100%; height: 100%; object-fit: cover; }
    .thumb button { position: absolute; top: 2px; inset-inline-end: 2px; width: 26px; height: 26px; border: 0; border-radius: 50%; background: rgba(15,23,42,.75); color: #fff; cursor: pointer; }
    .why { margin-inline-end: auto; color: #b45309; font-size: 13px; align-self: center; }
    .pick .camera { background: var(--hy-brand); color: var(--hy-on-brand); border-color: var(--hy-brand); }
    @media (max-width: 560px) {
      .grid { grid-template-columns: 1fr; } .kinds small { display: none; }
      .pick .camera { flex-basis: 100%; min-height: 64px; font-size: var(--hy-text-l); }
    }
  `]
})
export class FieldEntryDialogComponent {
  private entries = inject(SiteEntryService);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  visible = model(false);
  projectId = input<string | null>(null);
  corrects = input<SiteEntry | null>(null);
  /** Type chosen before opening (shortcut « Travail » of the home page). */
  startWith = input<EntryKind | null>(null);
  saved = output<SiteEntryDetail>();

  readonly kinds = ENTRY_KINDS;
  readonly max = MAX_FILES;
  projects = signal<Choice[]>([]);
  project = signal<string | null>(null);
  kind = signal<EntryKind>('RECEPTION');
  files = signal<{ file: File; url: string }[]>([]);
  party = signal('');
  paper = signal('');
  amount = signal<number | null>(null);
  quantity = signal<number | null>(null);
  uom = signal('');
  /** Day (ISO) and hour (hh:mm) typed apart, always shown jj/mm/aaaa and 24 h whatever the language of the browser. */
  day = signal('');
  hour = signal('');
  when = computed(() => /^([01]?\d|2[0-3]):[0-5]\d$/.test(this.hour().trim()) && this.day()
    ? `${this.day()}T${this.hour().trim().padStart(5, '0')}` : '');
  reporter = signal('');
  note = signal('');
  preparing = signal(false);
  saving = signal(false);
  /** Same id until the server answers: a double click or a retry after a cut never makes two entries. */
  private id = '';

  constructor() {
    effect(() => { if (this.visible()) untracked(() => this.reset()); });
    this.destroyRef.onDestroy(() => this.files().forEach(x => URL.revokeObjectURL(x.url)));
  }

  problem(): string | null {
    if (!this.project()) return 'Choisissez un chantier.';
    if (!this.when()) return 'Indiquez la date (jj/mm/aaaa) et l\'heure (hh:mm).';
    if (this.when() > localInput(new Date())) return 'La date ne peut pas être dans le futur.';
    if (!this.files().length && !this.note().trim() && !(this.kind() === 'WORK' && this.quantity()) && !(this.kind() === 'CASH' && this.amount())) {
      return 'Ajoutez une photo ou une note.';
    }
    return null;
  }

  async pick(event: Event): Promise<void> {
    const box = event.target as HTMLInputElement;
    const chosen = Array.from(box.files ?? []).slice(0, MAX_FILES - this.files().length);
    box.value = '';
    this.preparing.set(true);
    for (const f of chosen) {
      try {
        const file = f.type === 'application/pdf' ? f : await compressImage(f);
        this.files.update(all => [...all, { file, url: URL.createObjectURL(file) }]);
      } catch {
        this.msgs.add({ severity: 'warn', summary: 'Photo illisible', detail: f.name });
      }
    }
    this.preparing.set(false);
  }

  drop(i: number): void {
    URL.revokeObjectURL(this.files()[i].url);
    this.files.update(all => all.filter((_, x) => x !== i));
  }

  save(): void {
    if (this.problem() || this.saving()) return;
    this.saving.set(true);
    const k = this.kind();
    this.entries.create({
      id: this.id, projectId: this.project()!, kind: k, capturedAt: new Date(this.when()).toISOString(),
      reportedBy: this.reporter().trim() || null, note: this.note().trim() || null,
      partyName: k === 'WORK' ? null : this.party().trim() || null, paperRef: k === 'WORK' ? null : this.paper().trim() || null,
      quantity: k === 'WORK' ? this.quantity() || null : null, uom: k === 'WORK' ? this.uom().trim() || null : null,
      amount: k === 'CASH' ? this.amount() || null : null, correctsId: this.corrects()?.id ?? null,
    }, this.files().map(x => x.file)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => {
        this.saving.set(false);
        this.visible.set(false);
        this.msgs.add({ severity: 'success', summary: 'Saisie enregistrée', detail: 'Elle attend la vérification du bureau.' });
        this.saved.emit(d);
      },
      error: err => {
        this.saving.set(false);
        this.msgs.add({ severity: 'error', summary: 'Saisie non enregistrée', detail: serverMessage(err, 'Réessayez : rien n\'est perdu.') });
      },
    });
  }

  private reset(): void {
    const c = this.corrects();
    this.files().forEach(x => URL.revokeObjectURL(x.url));
    this.id = crypto.randomUUID();
    this.files.set([]);
    this.kind.set(c?.kind ?? this.startWith() ?? 'RECEPTION');
    this.party.set(c?.partyName ?? '');
    this.paper.set(c?.paperRef ?? '');
    this.amount.set(c?.amount ?? null);
    this.quantity.set(c?.quantity ?? null);
    this.uom.set(c?.uom ?? '');
    const at = c ? localInput(new Date(c.capturedAt)) : localInput(new Date());
    this.day.set(at.slice(0, 10));
    this.hour.set(at.slice(11, 16));
    this.reporter.set(c?.reportedBy ?? '');
    this.note.set(c?.note ?? '');
    this.project.set(c?.projectId ?? null);
    this.entries.projects().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: list => {
        this.projects.set(list);
        const wanted = this.project() ?? this.projectId();
        this.project.set(list.some(p => p.id === wanted) ? wanted : list.length === 1 ? list[0].id : null);
      },
      error: () => this.projects.set([]),
    });
  }
}

/** A date as `aaaa-mm-jjThh:mm`, in the time of the computer. */
export function localInput(d: Date): string {
  return new Date(d.getTime() - d.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
}
