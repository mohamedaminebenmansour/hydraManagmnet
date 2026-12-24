import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, Injector, afterNextRender, computed, effect, inject, input, model, output, signal, untracked, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { serverMessage } from '@app/core/services/bank.service';
import { SiteEntryService } from '@app/core/services/site-entry.service';
import { Choice, EntryKind, SiteEntry, SiteEntryDetail } from '@app/core/models/site-entry.model';
import { num, qty } from './site-day-words';

const MAX_FILES = 5;
const KINDS: ChoiceOption[] = [
  { value: 'RECEPTION', label: 'Livraison', icon: 'delivery' }, { value: 'WORK', label: 'Travail fait', icon: 'work' }, { value: 'CASH', label: 'Bon de caisse', icon: 'ticket' },
];
const TITLE: Record<EntryKind, string> = { RECEPTION: 'Photo d\'une livraison', WORK: 'Travail réalisé', CASH: 'Bon de caisse', PAPER: 'Papier photographié' };

/**
 * V1.8 (D148) — « Nouvelle saisie »: the office types what arrived by WhatsApp, or a person on site does it on the web.
 * A chantier, what happened and a photo are enough. `corrects` opens it filled, as a correction. T127: the same panel as the other forms of the site.
 */
@Component({
  selector: 'app-field-entry-dialog',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ButtonComponent, ChoiceComponent, DateInputComponent, FieldComponent, IconComponent, MoneyInputComponent, PanelComponent, PhotosComponent],
  template: `
    <hydra-panel [title]="corrects() ? 'Corriger la saisie' : title()" [(open)]="visible" [dirty]="dirty()">
      <div class="form" (input)="dirty.set(true)" (change)="dirty.set(true)">
        @if (!corrects()) { <hydra-choice label="Ce qui s'est passé" [options]="kinds" [value]="kind()" (valueChange)="kind.set($any($event))" /> }
        <!-- Photo first (DESIGN-RULES §2): on site the camera opens before any field. -->
        <hydra-photos [label]="kind() === 'WORK' ? 'Photos du travail' : 'Photo du papier'" [hint]="corrects() ? 'seulement les nouvelles, les premières y restent' : max + ' au plus'" [max]="max" [pdf]="true" [(files)]="files" />
        <hydra-field label="Chantier" for="fe-p">
          <select id="fe-p" class="hy-input" [disabled]="!!corrects()" (change)="project.set($any($event.target).value || null)">
            @if (!project()) { <option value="">Choisir…</option> }
            @for (p of projects(); track p.id) { <option [value]="p.id" [selected]="p.id === project()">{{ p.label }}</option> }
          </select>
        </hydra-field>
        @if (kind() === 'CASH') {
          <hydra-field label="Montant" for="fe-a" [optional]="true" help="Le bureau le lit sur la photo si vous ne l'écrivez pas.">
            <hydra-money-input inputId="fe-a" [big]="true" [(value)]="amount" (unreadable)="badAmount.set($event)" [invalid]="badAmount()" />
          </hydra-field>
        }
        @if (kind() !== 'WORK') {
          <div class="two">
            <hydra-field [label]="kind() === 'CASH' ? 'Payé à' : 'Fournisseur'" for="fe-t" [optional]="true">
              <input #t id="fe-t" class="hy-input" maxlength="200" placeholder="Comme sur le papier" [value]="party()" (input)="party.set(t.value)" /></hydra-field>
            <hydra-field [label]="kind() === 'CASH' ? 'N° du bon' : 'N° du bon de livraison'" for="fe-r" [optional]="true">
              <input #r id="fe-r" class="hy-input" maxlength="100" [value]="paper()" (input)="paper.set(r.value)" /></hydra-field>
          </div>
        } @else {
          <div class="two">
            <hydra-field label="Quantité" for="fe-q" [optional]="true"><input #q id="fe-q" class="hy-input num" inputmode="decimal" placeholder="0" [value]="quantity()" (input)="quantity.set(q.value)" /></hydra-field>
            <hydra-field label="Unité" for="fe-u" [optional]="true"><input #u id="fe-u" class="hy-input" maxlength="20" placeholder="ML, M3, U…" [value]="uom()" (input)="uom.set(u.value)" /></hydra-field>
          </div>
        }
        <hydra-field label="Note" for="fe-n" [optional]="true"><textarea #n id="fe-n" class="hy-input" rows="2" maxlength="1000" [value]="note()" (input)="note.set(n.value)"></textarea></hydra-field>
        <div class="when">
          <hydra-field label="Jour" for="fe-d"><hydra-date-input inputId="fe-d" [value]="day()" (valueChange)="day.set($event)" /></hydra-field>
          <hydra-field label="Heure" for="fe-h"><input #h id="fe-h" class="hy-input" type="text" inputmode="numeric" maxlength="5" placeholder="hh:mm" [value]="hour()" (input)="hour.set(h.value)" /></hydra-field>
        </div>
        <hydra-field label="Envoyé par" for="fe-w" [optional]="true" help="Seulement si ce n'est pas vous : le nom de la personne sur place."><input #w id="fe-w" class="hy-input" maxlength="120" [value]="reporter()" (input)="reporter.set(w.value)" /></hydra-field>
        @if (said()) { <p #alert class="bad" role="alert"><hydra-icon name="refused" /> {{ said() }}</p> }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer la saisie" [busy]="saving()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two, .when { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: start; }
    .when { grid-template-columns: minmax(0, 1fr) 100px; }
    .num { text-align: end; }
    select { min-width: 0; text-overflow: ellipsis; }
    p { display: flex; gap: var(--hy-2); margin: 0; }
    .bad { color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 420px) { .two { grid-template-columns: 1fr; } }
  `,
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

  private readonly injector = inject(Injector);
  private readonly alert = viewChild<ElementRef<HTMLElement>>('alert');

  readonly kinds = KINDS;
  readonly max = MAX_FILES;
  projects = signal<Choice[]>([]);
  project = signal<string | null>(null);
  kind = signal<EntryKind>('RECEPTION');
  files = signal<File[]>([]);
  party = signal('');
  paper = signal('');
  amount = signal<number | null>(null);
  quantity = signal('');
  uom = signal('');
  /** Day (ISO) and hour (hh:mm) typed apart, always shown jj/mm/aaaa and 24 h whatever the language of the browser. */
  day = signal('');
  hour = signal('');
  when = computed(() => /^([01]?\d|2[0-3]):[0-5]\d$/.test(this.hour().trim()) && this.day()
    ? `${this.day()}T${this.hour().trim().padStart(5, '0')}` : '');
  reporter = signal('');
  note = signal('');
  dirty = signal(false);
  badAmount = signal(false);
  said = signal('');
  title = computed(() => TITLE[this.kind()]);
  saving = signal(false);
  /** Same id until the server answers: a double click or a retry after a cut never makes two entries. */
  private id = '';

  constructor() {
    effect(() => { if (this.visible()) untracked(() => this.reset()); });
  }

  problem(): string | null {
    if (!this.project()) return 'Choisissez un chantier.';
    if (!this.when()) return 'Indiquez la date (jj/mm/aaaa) et l\'heure (hh:mm).';
    if (this.when() > localInput(new Date())) return 'La date ne peut pas être dans le futur.';
    if (this.kind() === 'WORK' && Number.isNaN(num(this.quantity()) ?? 0)) return 'La quantité n\'est pas un nombre.';
    if (this.kind() === 'CASH' && this.badAmount()) return 'Le montant n\'est pas un nombre. Exemple : 45,500.';
    if (!this.files().length && !this.note().trim() && !(this.kind() === 'WORK' && num(this.quantity())) && !(this.kind() === 'CASH' && this.amount())) {
      return 'Ajoutez une photo ou une note.';
    }
    return null;
  }

  /** On a phone the sentence is under the fold: it is brought into view. */
  private say(text: string): void {
    this.said.set(text);
    if (text) afterNextRender(() => this.alert()?.nativeElement.scrollIntoView({ block: 'nearest' }), { injector: this.injector });
  }

  save(): void {
    if (this.saving()) return;
    const problem = this.problem();
    this.say(problem ?? '');
    if (problem) return;
    this.saving.set(true);
    const k = this.kind();
    this.entries.create({
      id: this.id, projectId: this.project()!, kind: k, capturedAt: new Date(this.when()).toISOString(),
      reportedBy: this.reporter().trim() || null, note: this.note().trim() || null,
      partyName: k === 'WORK' ? null : this.party().trim() || null, paperRef: k === 'WORK' ? null : this.paper().trim() || null,
      quantity: k === 'WORK' ? num(this.quantity()) || null : null, uom: k === 'WORK' ? this.uom().trim() || null : null,
      amount: k === 'CASH' ? this.amount() || null : null, correctsId: this.corrects()?.id ?? null,
    }, this.files()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => {
        this.saving.set(false);
        this.visible.set(false);
        this.msgs.add({ severity: 'success', summary: 'Saisie enregistrée', detail: 'Elle attend la vérification du bureau.' });
        this.saved.emit(d);
      },
      error: err => {
        this.saving.set(false);
        this.say('Pas enregistré. ' + serverMessage(err, 'Appuyez de nouveau : ce que vous avez écrit est gardé.'));
      },
    });
  }

  private reset(): void {
    const c = this.corrects();
    this.dirty.set(false);
    this.badAmount.set(false);
    this.said.set('');
    this.id = crypto.randomUUID();
    this.files.set([]);
    this.kind.set(c?.kind ?? this.startWith() ?? 'RECEPTION');
    this.party.set(c?.partyName ?? '');
    this.paper.set(c?.paperRef ?? '');
    this.amount.set(c?.amount ?? null);
    this.quantity.set(c?.quantity == null ? '' : qty(c.quantity));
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
