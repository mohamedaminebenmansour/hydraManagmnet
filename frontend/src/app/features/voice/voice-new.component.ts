import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { PictureComponent } from '@app/shared/ui/picture.component';
import { VoiceRecorderComponent } from '@app/shared/voice-recorder.component';
import { VoiceApi, VoiceKind, VoiceSender, VoiceSource, VoiceStart } from './voice.api';
import { VOICE_KINDS, dayHour, localInput, saidIn, soundFile } from './voice-words';

const TITLES: Record<VoiceSource, string> = { SAID: 'Dire quelque chose', WHATSAPP: 'Ajouter une voix WhatsApp', CALL: 'Noter un appel' };
const NOTHING: VoiceStart = { sites: [], senders: [], listens: false, named: true };

/**
 * T176: the three ways in. « Dire »: speak, send. « WhatsApp »: the file, who. « Appel »: who, one line. HYDRA proposes the chantier from the person;
 * everything else is optional, because the person who listens completes it.
 */
@Component({
  selector: 'app-voice-new',
  imports: [ButtonComponent, FieldComponent, IconComponent, PanelComponent, PhotosComponent, PickComponent, PictureComponent, VoiceRecorderComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="title()" [(open)]="open" [dirty]="dirty() || recording()">
      <div class="form" (input)="dirty.set(true)">
        @if (open() && source() === 'SAID') {
          <app-voice-recorder (recorded)="spoken($event)" (recording)="recording.set($event)" />
          <hydra-photos label="Photo" hint="si elle aide" [(files)]="photos" />
        }
        @if (source() === 'WHATSAPP') {
          @if (files().length) {
            <ul class="files">@for (f of files(); track f) { <li><hydra-icon [name]="f.type.startsWith('image/') ? 'photo' : 'voice'" /><span>{{ f.name }}</span>
              <button type="button" [attr.aria-label]="'Retirer ' + f.name" (click)="drop(f)"><hydra-icon name="close" /></button></li> }</ul>
          }
          <label class="add" (dragover)="$event.preventDefault()" (drop)="$event.preventDefault(); add($event.dataTransfer?.files)">
            <input id="voice-files" type="file" multiple accept="audio/*,.opus,.ogg,.m4a,.mp3,image/*" (change)="add($any($event.target).files); $any($event.target).value = ''" />
            <hydra-icon name="upload" /> <span>{{ files().length ? 'Ajouter un autre fichier' : 'Choisir les fichiers' }} <em>Voix ou photos de WhatsApp, plusieurs à la fois</em></span></label>
        }
        @if (source() !== 'SAID') {
          <hydra-field [label]="source() === 'CALL' ? 'Qui a appelé ?' : 'Qui a parlé ?'" for="voice-who">
            <hydra-pick inputId="voice-who" [options]="people()" [chosen]="who()?.label ?? ''" placeholder="Choisir ou écrire un nom" addWord="Autre personne" (picked)="pick($event)" (add)="name($event)" />
          </hydra-field>
        }
        @if (source() !== 'SAID' && who()?.kind === 'NAME' && teams().length) {
          <hydra-field label="Il travaille pour" for="voice-team" [optional]="true">
            <select id="voice-team" class="hy-input" (change)="forTeam($any($event.target).value)"><option value="">Nous, ou personne ici</option>
              @for (t of teams(); track t.id) { <option [value]="t.id" [selected]="t.id === who()?.partyId">{{ t.label }}</option> }</select></hydra-field>
        }
        @if (sites().length !== 1) {
          <hydra-field label="Chantier" for="voice-site">
            <select id="voice-site" class="hy-input" (change)="site.set($any($event.target).value)">
              @if (!site()) { <option value="">Choisir…</option> }
              @for (p of sites(); track p.id) { <option [value]="p.id" [selected]="p.id === site()">{{ p.label }}</option> }
            </select>
          </hydra-field>
        }
        @if (read() && !start().sites.length) { <p class="hint"><hydra-icon name="info" /> Vous n'êtes sur aucun chantier. Demandez au bureau de vous ajouter.</p> }
        <hydra-field [label]="source() === 'CALL' ? 'Ce que la personne demande' : 'Un mot'" for="voice-note" [optional]="source() !== 'CALL'">
          <textarea id="voice-note" class="hy-input" rows="2" maxlength="2000" [value]="note()" (input)="note.set($any($event.target).value)"></textarea>
        </hydra-field>
        <label class="urgent"><input type="checkbox" [checked]="urgent()" (change)="urgent.set($any($event.target).checked)" /> <strong>Urgent</strong> <span>le chantier est arrêté ou va s'arrêter</span></label>
        @if (source() !== 'SAID') {
          <hydra-field [label]="source() === 'CALL' ? 'Quand ?' : 'Quand la voix a été dite'" for="voice-at" [help]="atHelp()">
            <input id="voice-at" class="hy-input" type="datetime-local" [max]="now()" [value]="at()" (input)="at.set($any($event.target).value); how.set('PERSON'); guessed.set(false)" /></hydra-field>
        }
        <details>
          <summary>De quoi il s'agit <small>(si vous le savez)</small></summary>
          <div class="kinds" role="radiogroup" aria-label="De quoi il s'agit">
            @for (k of kinds; track k.value) { <button type="button" role="radio" [attr.aria-checked]="kind() === k.value" (click)="kind.set(kind() === k.value ? null : k.value); dirty.set(true)"><hydra-picture [name]="k.picture" />{{ k.label }}</button> }
          </div>
        </details>
        @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
      </div>
      <hydra-button foot kind="main" [icon]="source() === 'SAID' ? 'send' : 'ok'" [label]="source() === 'SAID' ? 'Envoyer' : source() === 'CALL' ? 'Enregistrer l\\'appel' : 'Ajouter'" [busy]="busy()" (press)="press()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .files { display: grid; gap: var(--hy-1); margin: 0; padding: 0; list-style: none; }
    .files li, .add { display: flex; align-items: center; gap: var(--hy-3); min-height: 56px; padding: 0 var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .files span, .add span { flex: 1; min-width: 0; overflow-wrap: anywhere; }
    .files button { display: grid; place-items: center; width: var(--hy-touch); height: var(--hy-touch); border: 0; background: none; color: var(--hy-ink-2); cursor: pointer; }
    .add { border-style: dashed; border-color: var(--hy-field-line); color: var(--hy-brand-strong); font-weight: 600; cursor: pointer; }
    .add input { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    .add:focus-within, .files button:focus-visible, .kinds button:focus-visible, summary:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    em { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-style: normal; font-weight: 400; }
    .kinds { display: grid; grid-template-columns: repeat(auto-fit, minmax(92px, 1fr)); gap: var(--hy-2); }
    .kinds button { display: grid; justify-items: center; gap: var(--hy-1); padding: var(--hy-2) var(--hy-1); border: 2px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface);
      color: var(--hy-ink); font: 600 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; }
    .kinds button[aria-checked=true] { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    .urgent { display: flex; flex-wrap: wrap; align-items: center; gap: 0 var(--hy-2); min-height: var(--hy-touch); cursor: pointer; }
    .urgent input { width: 22px; height: 22px; }
    .urgent span, .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    summary { min-height: var(--hy-touch); align-content: center; color: var(--hy-brand); font-weight: 600; cursor: pointer; }
    p { margin: 0; }
    .bad { color: var(--hy-bad); font-weight: 600; }
  `,
})
export class VoiceNewComponent {
  private readonly api = inject(VoiceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  /** The message to open now: a call is noted by who will treat it, a known sound shows the first one. Empty: only read the list again. */
  readonly sent = output<string>();

  protected readonly kinds = VOICE_KINDS;
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly recording = signal(false);
  protected readonly problem = signal('');
  protected readonly source = signal<VoiceSource>('SAID');
  protected readonly title = computed(() => TITLES[this.source()]);
  protected readonly start = signal<VoiceStart>(NOTHING);
  protected readonly read = signal(false);

  protected readonly voice = signal<string | null>(null);
  protected readonly photos = signal<File[]>([]);
  protected readonly files = signal<File[]>([]);
  protected readonly who = signal<VoiceSender | null>(null);
  protected readonly site = signal('');
  protected readonly note = signal('');
  protected readonly urgent = signal(false);
  protected readonly kind = signal<VoiceKind | null>(null);
  protected readonly at = signal('');
  protected readonly how = signal<'FILE' | 'PERSON'>('PERSON');
  /** The name of the file gives the day and not the hour. */
  protected readonly guessed = signal(false);
  protected readonly now = signal('');

  protected readonly people = computed<PickOption[]>(() => this.start().senders.map((s, i) => ({ id: String(i), label: s.label, icon: s.kind === 'PARTY' ? 'team' : 'person', detail: s.kind === 'PARTY' ? 'Sous-traitant' : s.kind === 'NAME' ? s.party ?? 'Déjà écrit' : undefined })));
  /** A subcontractor speaks for the chantiers where he has a contract. */
  protected readonly sites = computed(() => { const w = this.who(), all = this.start().sites; return w?.kind === 'PARTY' || w?.partyId ? all.filter(s => w.projects.includes(s.id)) : all; });
  protected readonly teams = computed(() => this.start().senders.filter(s => s.kind === 'PARTY'));
  protected readonly atHelp = computed(() => this.guessed() ? 'Le nom du fichier donne le jour, pas l\'heure : vérifiez-la.' : this.how() === 'FILE' ? 'Lu dans le nom du fichier.' : '');
  /** Same id until the server answers: a double press or a retry after a cut never makes two messages. */
  private id = '';
  private ending = false;
  private readonly recorder = viewChild(VoiceRecorderComponent);

  show(source: VoiceSource, start: VoiceStart, site = '', shared: { files: File[]; text: string } = { files: [], text: '' }): void {
    this.id = crypto.randomUUID();
    this.ending = false; this.recording.set(false);
    this.source.set(source);
    this.start.set(start); this.read.set(true);
    this.voice.set(null); this.photos.set([]); this.files.set([]); this.who.set(null); this.urgent.set(false); this.kind.set(null);
    this.note.set(shared.text);
    this.problem.set('');
    this.site.set(start.sites.some(s => s.id === site) ? site : start.sites.length === 1 ? start.sites[0].id : '');
    this.now.set(localInput(new Date()));
    this.at.set(this.now()); this.how.set('PERSON'); this.guessed.set(false);
    this.add(shared.files);
    this.dirty.set(shared.files.length > 0 || !!shared.text);
    this.open.set(true);
  }

  protected add(list: FileList | File[] | null | undefined): void {
    const news = Array.from(list ?? []);
    if (!news.length) return;
    this.files.update(all => [...all, ...news.filter(f => !all.some(x => x.name === f.name && x.size === f.size))]);
    this.dirty.set(true);
    // The first file that says its day: several voices sent together are one message, begun at that hour.
    const said = this.files().map(f => saidIn(f.name)).filter(x => x !== null).sort((a, b) => a.at.getTime() - b.at.getTime())[0];
    if (said && said.at.getTime() <= Date.now() + 12 * 3600_000) { this.at.set(localInput(said.at)); this.guessed.set(!said.hour); this.how.set(said.hour ? 'FILE' : 'PERSON'); }
  }
  protected drop(f: File): void { this.files.update(all => all.filter(x => x !== f)); }

  protected pick(o: PickOption | null): void { this.from(o ? this.start().senders[Number(o.id)] : null); }
  protected name(text: string): void { this.from(text.trim() ? { kind: 'NAME', id: null, label: text.trim(), projectId: null, projects: [], partyId: null, party: null } : null); }
  /** « Le chef » of ST-A: proposed with his team the next time. */
  protected forTeam(id: string): void { const w = this.who(), t = this.teams().find(x => x.id === id); if (w) this.from({ ...w, projectId: t?.projectId ?? null, projects: t?.projects ?? [], partyId: t?.id ?? null, party: t?.label ?? null }); }
  private from(s: VoiceSender | null): void {
    this.who.set(s);
    this.dirty.set(true);
    if (s?.projectId && this.start().sites.some(x => x.id === s.projectId)) this.site.set(s.projectId);
    else if (!this.sites().some(x => x.id === this.site())) this.site.set(this.sites().length === 1 ? this.sites()[0].id : '');
  }

  /** « Envoyer » while speaking ends the recording and sends it: one press less. */
  protected press(): void { if (this.recording()) { this.ending = true; this.recorder()?.stop(); } else this.send(); }
  protected spoken(voice: string | null): void { this.voice.set(voice); this.dirty.set(true); if (this.ending) { this.ending = false; this.send(); } }

  protected send(): void {
    if (this.busy()) return;
    this.problem.set(this.wrong());
    if (this.problem()) return;
    const source = this.source(), said = source === 'SAID', who = this.who(), voice = this.voice();
    const files = said ? [...(voice ? [soundFile(voice)] : []), ...this.photos()] : source === 'WHATSAPP' ? this.files() : [];
    this.busy.set(true);
    this.api.send({
      id: this.id, projectId: this.site(), source, senderId: said || who?.kind !== 'USER' ? null : who.id, partyId: said ? null : who?.kind === 'PARTY' ? who.id : who?.partyId ?? null, senderName: said || who?.kind !== 'NAME' ? null : who.label,
      saidAt: said ? new Date().toISOString() : this.at() ? new Date(this.at()).toISOString() : null, saidHow: said ? 'PHONE' : this.how(), kind: this.kind(), urgent: this.urgent(), note: this.note().trim() || null,
    }, files).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: r => {
        this.busy.set(false); this.dirty.set(false); this.open.set(false);
        if (r.already) this.msgs.add({ severity: 'info', summary: 'Déjà reçu', detail: 'Cette voix est déjà dans HYDRA sur ce chantier : rien n\'est ajouté deux fois.' });
        else this.msgs.add({ severity: 'success', summary: said ? 'Envoyé' : 'Ajouté', detail: said ? 'Cette page dit qui l\'a écouté et ce que c\'est devenu.' : `Reçu le ${dayHour(new Date().toISOString())}.` });
        this.sent.emit(r.id && (r.already || source === 'CALL' && this.start().listens) ? r.id : '');
      },
      error: e => { this.busy.set(false); this.problem.set('Pas envoyé. ' + serverMessage(e, 'Appuyez de nouveau : rien n\'est perdu.')); },
    });
  }

  /** What is missing, in one sentence. */
  private wrong(): string {
    const source = this.source(), note = this.note().trim();
    if (source === 'SAID' && !this.voice() && !this.photos().length && !note) return 'Parlez, prenez une photo ou écrivez un mot.';
    if (source === 'WHATSAPP' && !this.files().length && !note) return 'Choisissez le fichier de WhatsApp, ou collez le texte.';
    if (source !== 'SAID' && !this.who()) return source === 'CALL' ? 'Dites qui a appelé.' : 'Dites qui a parlé.';
    if (!this.site()) return 'Choisissez le chantier.';
    return source === 'CALL' && !note ? 'Écrivez en une ligne ce que la personne demande.' : '';
  }
}
