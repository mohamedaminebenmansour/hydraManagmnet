import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Ask, Channel, Direction, Draft, Letter, LetterApi, LetterOptions } from './letter.api';
import { CHANNELS, holes, tunisToday, typedDays } from './letter-words';

/** T95 (LR2, LR6): a letter to write from a model, or a letter received to record. The number is never typed. */
@Component({
  selector: 'app-letter-form',
  imports: [ButtonComponent, ChoiceComponent, DateInputComponent, FieldComponent, FileInputComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="title()" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        @if (!letter() && !replyTo() && !linked()) { <hydra-choice label="Sens du courrier" [options]="ways" [value]="direction()" (valueChange)="turn($event)" /> }
        @if (replyTo(); as r) { <p class="hint">Répond à {{ r.number }}, « {{ r.subject }} ».</p> }
        @if (warning(); as w) { <p class="warn"><hydra-icon name="photo" /> {{ w }}. Le client peut refuser une demande sans preuve.</p> }
        <hydra-field label="Chantier" for="lf-project" [error]="tried() && !project() ? 'Choisissez le chantier.' : ''">
          <select #p id="lf-project" class="hy-input" [disabled]="linked() || !!replyTo()" (change)="project.set(p.value); touched(); fill()"><option value="">Choisir</option>
            @for (o of options()?.projects ?? []; track o.id) { <option [value]="o.id" [selected]="o.id === project()">{{ o.label }}</option> }</select></hydra-field>
        @if (out() && !letter()) {
          <hydra-field label="Modèle" for="lf-model" help="HYDRA remplit le texte avec le marché. Relisez-le toujours.">
            <select #m id="lf-model" class="hy-input" (change)="model.set(m.value); touched(); fill()"><option value="">Texte libre</option>
              @for (o of models(); track o.id) { <option [value]="o.id" [selected]="o.id === model()">{{ o.label }}</option> }</select></hydra-field>
        }
        @if (!out()) {
          <hydra-field label="Le courrier reçu" for="lf-file" [optional]="true" help="Photo ou PDF."><hydra-file-input inputId="lf-file" [file]="file()" (fileChange)="file.set($event); touched()" /></hydra-field>
        }
        <div class="two">
          <hydra-field [label]="out() ? 'Destinataire' : 'Expéditeur'" for="lf-party" [error]="tried() && party().trim().length < 2 ? 'Indiquez le nom.' : ''">
            <input #n id="lf-party" class="hy-input" maxlength="200" [value]="party()" (input)="party.set(n.value); partyId.set(null); touched()" /></hydra-field>
          <hydra-field label="Daté du" for="lf-dated" [error]="tried() ? datedError() : ''"><hydra-date-input inputId="lf-dated" [value]="dated()" (valueChange)="dated.set($event); touched()" /></hydra-field>
          @if (out()) { <hydra-field label="Adresse" for="lf-address" [optional]="true"><input #a id="lf-address" class="hy-input" maxlength="300" [value]="address()" (input)="address.set(a.value); touched()" /></hydra-field> }
          @else { <hydra-field label="Reçu le" for="lf-received" [error]="tried() ? receivedError() : ''"><hydra-date-input inputId="lf-received" [value]="received()" (valueChange)="received.set($event); touched()" /></hydra-field> }
          <hydra-field label="Moyen" for="lf-channel"><select #c id="lf-channel" class="hy-input" (change)="channel.set($any(c.value)); touched()">
            @for (o of channels; track o[0]) { <option [value]="o[0]" [selected]="o[0] === channel()">{{ o[1] }}</option> }</select></hydra-field>
        </div>
        <hydra-field label="Objet" for="lf-subject" [error]="tried() && subject().trim().length < 2 ? 'Indiquez l\\'objet.' : ''"><input #s id="lf-subject" class="hy-input" maxlength="300" [value]="subject()" (input)="subject.set(s.value); touched()" /></hydra-field>
        @if (out()) {
          <hydra-field label="Texte" for="lf-body" [error]="gaps() ? gapText() : ''"><textarea #b id="lf-body" class="hy-input" rows="14" maxlength="8000" [value]="body()" (input)="body.set(b.value); touched()"></textarea></hydra-field>
        }
        <div class="two">
          <hydra-field label="Leur référence" for="lf-ref" [optional]="true"><input #r id="lf-ref" class="hy-input" maxlength="80" [value]="ref()" (input)="ref.set(r.value); touched()" /></hydra-field>
          <hydra-field [label]="out() ? 'Jours pour leur réponse' : 'Jours pour répondre'" for="lf-days" [optional]="true" [help]="out() ? 'Comptés depuis la date du cachet. Vide : aucune réponse attendue.' : 'Comptés depuis la réception. Vide : aucune réponse demandée.'"
                       [error]="tried() && daysBad() ? 'Un nombre entre 0 et 365.' : ''"><input #d id="lf-days" class="hy-input num" inputmode="numeric" [value]="days()" (input)="days.set(d.value); touched()" /></hydra-field>
        </div>
      </div>
      <hydra-button foot kind="main" icon="ok" [label]="letter() ? 'Enregistrer' : out() ? 'Enregistrer le brouillon' : 'Enregistrer au registre'" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4) var(--hy-3); align-items: start; }
    .warn { margin: 0; padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); color: var(--hy-wait); background: var(--hy-wait-soft); font-weight: 600; }
    .hint { margin: 0; color: var(--hy-ink-2); }
    .num { text-align: end; }
    textarea { line-height: 1.5; }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class LetterFormComponent {
  readonly saved = output<Letter>();
  private readonly api = inject(LetterApi);
  private readonly msgs = inject(MessageService);
  protected readonly ways: ChoiceOption[] = [{ value: 'OUT', label: 'Nous l\'envoyons', icon: 'send' }, { value: 'IN', label: 'Nous l\'avons reçu', icon: 'todo' }];
  protected readonly channels = Object.entries(CHANNELS);
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly options = signal<LetterOptions | null>(null);
  protected readonly letter = signal<Letter | null>(null);
  protected readonly replyTo = signal<Letter | null>(null);
  protected readonly direction = signal<string>('OUT');
  protected readonly project = signal('');
  protected readonly model = signal('');
  protected readonly party = signal('');
  protected readonly partyId = signal<string | null>(null);
  protected readonly address = signal('');
  protected readonly dated = signal('');
  protected readonly received = signal('');
  protected readonly channel = signal<Channel>('HAND');
  protected readonly subject = signal('');
  protected readonly body = signal('');
  protected readonly ref = signal('');
  protected readonly days = signal('');
  protected readonly warning = signal<string | null>(null);
  protected readonly file = signal<File | null>(null);
  private readonly about = signal<Pick<Ask, 'stopId' | 'orderId' | 'claimId'>>({});
  /** The same until the server answers: a retry never makes two letters (BE-08). */
  private id = '';
  /** What the model wrote: a text changed by hand is never replaced without asking. */
  private written = '';

  protected readonly out = computed(() => this.direction() === 'OUT');
  protected readonly linked = computed(() => !!(this.about().stopId || this.about().orderId || this.about().claimId));
  protected readonly models = computed(() => (this.options()?.models ?? []).filter(m => m.active));
  protected readonly title = computed(() => (this.letter() ? 'Modifier le courrier' : this.replyTo() ? 'Répondre' : this.out() ? 'Écrire un courrier' : 'Enregistrer un courrier reçu'));
  protected readonly gaps = computed(() => holes(this.subject() + this.body()));
  protected readonly gapText = computed(() => `${this.gaps()} ${this.gaps() > 1 ? 'endroits' : 'endroit'} à compléter dans le texte, entre [ ].`);
  protected readonly daysBad = computed(() => Number.isNaN(typedDays(this.days())));
  protected readonly datedError = computed(() => (!this.dated() ? 'Indiquez la date.' : this.dated() > tunisToday() ? 'Cette date est dans le futur.' : ''));
  protected readonly receivedError = computed(() => (this.out() ? '' : !this.received() ? 'Indiquez la date.' : this.received() > tunisToday() ? 'Cette date est dans le futur.' : this.received() < this.dated() ? 'Il arrive après sa date.' : ''));

  /** letter: change it. replyTo: answer it. ask: a model asked by another page (a stop, a service order). */
  show(options: LetterOptions, letter: Letter | null, replyTo: Letter | null = null, ask: Ask | null = null, direction: Direction = 'OUT'): void {
    this.options.set(options);
    this.letter.set(letter);
    this.replyTo.set(replyTo);
    this.id = letter?.id ?? crypto.randomUUID();
    this.direction.set(letter?.direction ?? (replyTo ? (replyTo.direction === 'IN' ? 'OUT' : 'IN') : direction));
    this.project.set(letter?.projectId ?? replyTo?.projectId ?? ask?.projectId ?? (options.projects.length === 1 ? options.projects[0].id : ''));
    this.model.set(ask?.code ? options.models.find(m => m.code === ask.code)?.id ?? '' : '');
    this.about.set({ stopId: letter?.stopId ?? ask?.stopId ?? undefined, orderId: letter?.orderId ?? ask?.orderId ?? undefined, claimId: letter?.claimId ?? ask?.claimId ?? undefined });
    this.party.set(letter?.partyName ?? replyTo?.partyName ?? '');
    this.partyId.set(letter?.partyId ?? replyTo?.partyId ?? null);
    this.address.set(letter?.partyAddress ?? replyTo?.partyAddress ?? '');
    this.dated.set(letter?.datedOn ?? tunisToday());
    this.received.set(letter?.receivedOn ?? tunisToday());
    this.channel.set(letter?.channel ?? 'HAND');
    this.subject.set(letter?.subject ?? (replyTo ? 'Réponse : ' + replyTo.subject : ''));
    this.body.set(letter?.body ?? '');
    this.ref.set(letter?.theirRef ?? (replyTo?.direction === 'IN' ? replyTo.theirRef ?? '' : ''));
    this.days.set(letter?.answerDays != null ? String(letter.answerDays) : '');
    this.file.set(null);
    this.warning.set(null);
    this.written = '';
    this.tried.set(false);
    this.dirty.set(false);
    this.busy.set(false);
    this.open.set(true);
    if (!letter && ask) this.fill();
  }

  protected touched(): void { this.dirty.set(true); }
  protected turn(d: string): void { this.direction.set(d); this.touched(); }

  /** The model, filled by the server. A text a person has changed stays: only an untouched one is replaced. */
  protected fill(): void {
    const linked = this.about();
    if (this.letter() || !this.out() || !this.model() || (!this.project() && !this.linked())) return;
    if (this.body() && this.body() !== this.written) { this.msgs.add({ severity: 'info', summary: 'Votre texte est gardé', detail: 'Videz le texte pour prendre celui du modèle.' }); return; }
    this.api.prepare({ modelId: this.model(), projectId: this.project() || undefined, replyToId: this.replyTo()?.id, ...linked }).subscribe({ next: d => this.take(d), error: e => this.fail(e, 'Modèle non rempli') });
  }

  private take(d: Draft): void {
    this.project.set(d.projectId);
    this.party.set(d.partyName ?? this.party());
    this.partyId.set(d.partyId);
    this.address.set(d.partyAddress ?? '');
    this.subject.set(d.subject);
    this.body.set(d.body);
    this.written = d.body;
    this.warning.set(d.warning);
    this.days.set(d.answerDays == null ? '' : String(d.answerDays));
  }

  protected save(): void {
    this.tried.set(true);
    if (this.busy() || !this.project() || this.party().trim().length < 2 || this.subject().trim().length < 2 || this.datedError() || this.receivedError() || this.daysBad()) return;
    const old = this.letter(), out = this.out(), text = (s: string) => s.trim() || null;
    this.busy.set(true);
    const r = {
      id: this.id, projectId: this.project(), direction: this.direction() as Direction, datedOn: this.dated(), partyId: this.partyId(), partyName: this.party().trim(), partyAddress: text(this.address()),
      subject: this.subject().trim(), body: out ? text(this.body()) : old?.body ?? null, theirRef: text(this.ref()), channel: this.channel(), receivedOn: out ? null : this.received(), answerDays: typedDays(this.days()),
      replyToId: old?.replyToId ?? this.replyTo()?.id ?? null, modelId: this.model() || null, stopId: this.about().stopId ?? null, orderId: this.about().orderId ?? null, claimId: this.about().claimId ?? null, version: old?.version ?? 0,
    };
    (old ? this.api.change(r) : this.api.create(r, this.file() ? [this.file()!] : [])).subscribe({
      next: l => {
        this.busy.set(false);
        this.open.set(false);
        this.msgs.add({ severity: 'success', summary: l.number && !old ? `Enregistré sous le n° ${l.number}` : 'Courrier enregistré' });
        this.saved.emit(l);
      },
      error: e => { this.busy.set(false); this.fail(e, 'Courrier non enregistré'); },
    });
  }

  private fail(e: unknown, summary: string): void { this.msgs.add({ severity: 'error', summary, detail: serverMessage(e, 'Réessayez : rien n\'est perdu.'), life: 9000 }); }
}
