import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { PhoneSetting, PhonesService, SitePhone, SitePhones } from '@app/core/services/phones.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { PhoneCodeComponent } from '@app/shared/phone-code.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { phoneState } from './phone-state';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const DAYS = [7, 14, 30, 60, 90], VOICE = [30, 60, 120, 180], HOURS = [16, 17, 18, 19, 20], SILENCE = [1, 2, 3, 5];
/** The choices, with the value of the company when it is another one. */
const withOwn = (list: number[], own: number | null | undefined) => own == null || list.includes(own) ? list : [...list, own].sort((a, b) => a - b);
const STATES: Record<SitePhone['state'], [Tone, string]> = {
  ON: ['ok', 'Connecté'], STOPPED: ['off', 'Arrêté'], SILENT: ['wait', 'À reconnecter'],
};

/** T128: « Téléphones de chantier », in the tab « Connexion » of the page Entreprise: stop a lost phone in two presses. */
@Component({
  selector: 'app-phones',
  imports: [LoadingComponent, ButtonComponent, DatePipe, ErrorComponent, FieldComponent, PhoneCodeComponent, PickComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section>
      <h2>Téléphones de chantier</h2>
      <p>Une personne se connecte une fois et le reste. Si un téléphone est perdu, arrêtez-le ici.</p>
      @if (failed()) { <hydra-error text="Impossible de lire la liste des téléphones." (retry)="load()" /> }
      @else if (saved(); as s) {
        @if (people().length) {
          <hydra-field label="Connecter le téléphone de" for="ph-who" help="La personne n'a besoin ni d'e-mail ni de mot de passe. Pour le vôtre, passez par « Mon compte ».">
            <hydra-pick inputId="ph-who" placeholder="Choisir la personne" [options]="people()" [chosen]="who()?.label ?? ''" (picked)="who.set($event)" />
          </hydra-field>
          <hydra-phone-code [person]="who()?.id ?? null" [disabled]="!who()" (done)="connected()" />
        }
        <hydra-field label="Un téléphone reste connecté" for="ph-days" help="Compté depuis son dernier contact avec HYDRA. Ce qui n'est pas encore envoyé reste sur le téléphone.">
          <select #d id="ph-days" class="hy-input" [disabled]="busy()" (change)="change({ signedInDays: +d.value })">
            @for (x of days(); track x) { <option [value]="x" [selected]="x === s.setting.signedInDays">{{ x }} jours</option> }
          </select>
        </hydra-field>
        <hydra-field label="Durée d'un message vocal" for="ph-voice">
          <select #v id="ph-voice" class="hy-input" [disabled]="busy()" (change)="change({ voiceSeconds: +v.value })">
            @for (x of voice(); track x) { <option [value]="x" [selected]="x === s.setting.voiceSeconds">{{ x }} secondes au plus</option> }
          </select>
        </hydra-field>
        <hydra-field label="Envoyer les photos" for="ph-wifi" help="Les saisies partent toujours tout de suite. Une photo pèse environ 0,5 Mo.">
          <select #w id="ph-wifi" class="hy-input" [disabled]="busy()" (change)="change({ photosOnWifi: w.value === 'wifi' })">
            <option value="now" [selected]="!s.setting.photosOnWifi">Dès qu'il y a du réseau</option>
            <option value="wifi" [selected]="s.setting.photosOnWifi">Seulement avec le Wi-Fi</option>
          </select>
        </hydra-field>
        <hydra-field label="Rappeler les saisies qui ne sont pas parties" for="ph-hour">
          <select #h id="ph-hour" class="hy-input" [disabled]="busy()" (change)="change({ reminderHour: h.value ? +h.value : null })">
            <option value="" [selected]="s.setting.reminderHour === null">Jamais</option>
            @for (x of hours(); track x) { <option [value]="x" [selected]="x === s.setting.reminderHour">À {{ x }} h</option> }
          </select>
        </hydra-field>
        <hydra-field label="Prévenir le bureau si un téléphone ne donne plus de nouvelles" for="ph-silent" help="Sur la page d'accueil de la personne qui gère les comptes. Le dimanche ne compte pas.">
          <select #q id="ph-silent" class="hy-input" [disabled]="busy()" (change)="tellAfter(q.value ? +q.value : null)">
            <option value="" [selected]="s.silentDays === null">Jamais</option>
            @for (x of silence(); track x) { <option [value]="x" [selected]="x === s.silentDays">Après {{ x }} {{ x > 1 ? 'jours' : 'jour' }} de travail</option> }
          </select>
        </hydra-field>
        @if (quiet()) { <p>« Sans nouvelles » : appelez la personne. Ce qu'elle a saisi est peut-être encore sur son téléphone, et partira dès qu'il aura du réseau.</p> }
        @if (stuck()) { <p>« Saisies bloquées » : quelque chose ne part pas de ce téléphone. Appelez la personne : elle ouvre « Mes envois » et appuie sur « Envoyer ».</p> }
        <ul>
          @for (p of s.items; track p.id) {
            <li>
              <span class="name"><strong>{{ p.personName }}</strong><small>{{ p.name }}, vu le {{ p.lastSeen | date: 'dd/MM/yyyy à HH:mm' }}</small></span>
              @if (p.quiet) { <hydra-status tone="bad" label="Sans nouvelles" /> }
              @else if (p.state === 'ON' && p.told?.stuck) { <hydra-status tone="bad" label="Saisies bloquées" /> }
              @else { <hydra-status [tone]="states[p.state][0]" [label]="states[p.state][1]" /> }
              @if (p.state !== 'STOPPED') { <hydra-button label="Arrêter" kind="quiet" [busy]="stopping() === p.id" (press)="stop(p)" /> }
              @if (p.state !== 'STOPPED' && p.told; as t) { <small class="told" [class.bad]="t.stuck">{{ phoneState(t) }}</small> }
            </li>
          } @empty { <li>Aucun téléphone connecté pour le moment.</li> }
        </ul>
      } @else { <hydra-loading shape="small" /> }
    </section>
  `,
  styles: `
    section { display: grid; gap: var(--hy-3); min-width: 0; }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); }
    select, hydra-pick { max-width: 320px; }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    .name { display: grid; flex: 1; min-width: 140px; }
    small { font-size: var(--hy-text-s); color: var(--hy-ink-2); overflow-wrap: anywhere; }
    .told { flex-basis: 100%; }
    small.bad { color: var(--hy-bad); }
  `,
})
export class PhonesComponent {
  private readonly api = inject(PhonesService);
  private readonly asker = inject(AskService);
  private readonly msgs = inject(MessageService);
  protected readonly states = STATES;
  protected readonly saved = signal<SitePhones | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly stopping = signal<string | null>(null);
  protected readonly who = signal<PickOption | null>(null);
  protected readonly people = computed<PickOption[]>(() => (this.saved()?.people ?? []).map(p => ({ id: p.id, label: p.name })));
  protected readonly days = computed(() => withOwn(DAYS, this.saved()?.setting.signedInDays));
  protected readonly voice = computed(() => withOwn(VOICE, this.saved()?.setting.voiceSeconds));
  protected readonly hours = computed(() => withOwn(HOURS, this.saved()?.setting.reminderHour));

  protected readonly silence = computed(() => withOwn(SILENCE, this.saved()?.silentDays));
  protected readonly quiet = computed(() => this.saved()?.items.some(p => p.quiet) ?? false);

  protected readonly stuck = computed(() => this.saved()?.items.some(p => p.state === 'ON' && p.told?.stuck) ?? false);
  protected readonly phoneState = phoneState;

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.list().subscribe({ next: r => this.saved.set(r), error: () => this.failed.set(true) });
  }

  protected connected(): void {
    this.who.set(null);
    this.load();
  }

  protected change(part: Partial<PhoneSetting>): void {
    const now = this.saved()?.setting;
    if (now) this.keep(this.api.change({ ...now, ...part }));
  }

  protected tellAfter(days: number | null): void { this.keep(this.api.tellAfter(days)); }

  private keep(saving: Observable<SitePhones>): void {
    this.busy.set(true);
    saving.subscribe({
      next: r => { this.busy.set(false); this.saved.set(r); this.msgs.add({ severity: 'success', summary: 'Réglage enregistré' }); },
      error: err => { this.busy.set(false); this.load(); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  protected async stop(p: SitePhone): Promise<void> {
    if (!await this.asker.ask({ title: `Arrêter le téléphone de ${p.personName} ?`, yes: 'Oui, arrêter', danger: true,
      text: "L'application ne pourra plus rien envoyer ni recevoir. La personne pourra se reconnecter avec un nouveau code. Si elle pense qu'il a été volé, changez aussi le mot de passe." })) return;
    this.stopping.set(p.id);
    this.api.stop(p.id).subscribe({
      next: () => { this.stopping.set(null); this.load(); this.msgs.add({ severity: 'success', summary: 'Téléphone arrêté' }); },
      error: err => { this.stopping.set(null); this.msgs.add({ severity: 'error', summary: 'Arrêt impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }
}
