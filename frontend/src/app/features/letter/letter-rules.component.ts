import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { LetterApi, LetterRules, Model } from './letter.api';
import { PLACES, tunisToday, typedDays } from './letter-words';

interface Typed { prefix: string; inPrefix: string; numberStyle: LetterRules['numberStyle']; stampDays: string; answerDays: string; signatory: string; next: string; remindDays: string; silentDays: string; remindLang: LetterRules['remindLang'] }
interface ModelTyped { label: string; subject: string; body: string; answerDays: string; active: boolean; subjectAr: string; bodyAr: string }
const NO_MODEL: ModelTyped = { label: '', subject: '', body: '', answerDays: '', active: true, subjectAr: '', bodyAr: '' };

/** T95 (LR6, LR9): how the numbers are written, the delays, the signatory and the model texts. All of it belongs to the company. */
@Component({
  selector: 'app-letter-rules',
  imports: [ButtonComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Règles des courriers" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        @if (rules(); as r) {
          <div class="two">
            <hydra-field label="Écriture du numéro" for="lr-style"><select #s id="lr-style" class="hy-input" (change)="set({ numberStyle: $any(s.value) })">
              <option value="PREFIX_YEAR" [selected]="r.numberStyle === 'PREFIX_YEAR'">{{ r.prefix }}-{{ year }}-0021</option><option value="NUMBER_YEAR" [selected]="r.numberStyle === 'NUMBER_YEAR'">021/{{ year }}</option></select></hydra-field>
            <hydra-field label="Prochain numéro cette année" for="lr-next" help="Vous avez déjà un registre papier ? Écrivez le numéro suivant."><input #n id="lr-next" class="hy-input num" inputmode="numeric" [value]="r.next" (input)="set({ next: n.value })" /></hydra-field>
            <hydra-field label="Préfixe des envois" for="lr-prefix"><input #p id="lr-prefix" class="hy-input" maxlength="8" [value]="r.prefix" (input)="set({ prefix: p.value.toUpperCase() })" /></hydra-field>
            <hydra-field label="Préfixe des arrivées" for="lr-in"><input #i id="lr-in" class="hy-input" maxlength="8" [value]="r.inPrefix" (input)="set({ inPrefix: i.value.toUpperCase() })" /></hydra-field>
            <hydra-field label="Jours pour rapporter le cachet" for="lr-stamp"><input #t id="lr-stamp" class="hy-input num" inputmode="numeric" [value]="r.stampDays" (input)="set({ stampDays: t.value })" /></hydra-field>
            <hydra-field label="Jours habituels pour une réponse" for="lr-answer"><input #a id="lr-answer" class="hy-input num" inputmode="numeric" [value]="r.answerDays" (input)="set({ answerDays: a.value })" /></hydra-field>
            <hydra-field label="Signataire" for="lr-sign"><input #g id="lr-sign" class="hy-input" maxlength="120" [value]="r.signatory" (input)="set({ signatory: g.value })" /></hydra-field>
            <hydra-field label="Jours entre deux relances" for="lr-remind" help="Après « envoyée », HYDRA propose la suivante ce nombre de jours plus tard."><input #rd id="lr-remind" class="hy-input num" inputmode="numeric" [value]="r.remindDays" (input)="set({ remindDays: rd.value })" /></hydra-field>
            <hydra-field label="Jours sans travail d'un sous-traitant" for="lr-silent" help="Après ce délai, HYDRA propose de le relancer."><input #sd id="lr-silent" class="hy-input num" inputmode="numeric" [value]="r.silentDays" (input)="set({ silentDays: sd.value })" /></hydra-field>
            <hydra-field label="Langue proposée d'abord" for="lr-lang" help="Pour « Relancer ». Elle change pour chaque lettre."><select #rl id="lr-lang" class="hy-input" (change)="set({ remindLang: $any(rl.value) })"><option value="FR" [selected]="r.remindLang === 'FR'">Français</option><option value="AR" [selected]="r.remindLang === 'AR'">Arabe</option></select></hydra-field>
          </div>
          @if (wrong()) { <p class="bad" role="alert">{{ wrong() }}</p> }
          <hydra-button kind="main" icon="ok" label="Enregistrer les règles" [disabled]="!!wrong()" why="Corrigez la ligne en rouge." [busy]="busy()" (press)="save()" />
        }
        <details [open]="!!editing()"><summary>Modèles de courrier ({{ models().length }})</summary>
        <ul>
          @for (m of models(); track m.id) { <li [class.off]="!m.active"><span><strong>{{ m.label }}</strong><small>{{ m.active ? m.subject : 'Plus proposé' }}</small></span><hydra-button icon="sign" label="Modifier" (press)="pick(m)" /></li> }
        </ul>
        <section class="model">
          <hydra-field [label]="editing() ? 'Nom du modèle' : 'Nouveau modèle'" for="lr-label"><input #l id="lr-label" class="hy-input" maxlength="80" [value]="model().label" (input)="put({ label: l.value })" /></hydra-field>
          <hydra-field label="Objet" for="lr-subject"><input #o id="lr-subject" class="hy-input" maxlength="300" [value]="model().subject" (input)="put({ subject: o.value })" /></hydra-field>
          <hydra-field label="Texte" for="lr-body" [help]="'Mots que HYDRA remplace : ' + places"><textarea #b id="lr-body" class="hy-input" rows="10" maxlength="8000" [value]="model().body" (input)="put({ body: b.value })"></textarea></hydra-field>
          @if (model().bodyAr) {
            <hydra-field label="Objet en arabe" for="lr-subject-ar"><input #oa id="lr-subject-ar" class="hy-input" dir="rtl" lang="ar" maxlength="300" [value]="model().subjectAr" (input)="put({ subjectAr: oa.value })" /></hydra-field>
            <hydra-field label="Texte en arabe" for="lr-body-ar" help="Les mots entre { } sont les mêmes qu'en français."><textarea #ba id="lr-body-ar" class="hy-input" dir="rtl" lang="ar" rows="10" maxlength="8000" [value]="model().bodyAr" (input)="put({ bodyAr: ba.value })"></textarea></hydra-field>
          }
          <hydra-field label="Jours pour la réponse" for="lr-days" [optional]="true"><input #d id="lr-days" class="hy-input num" inputmode="numeric" [value]="model().answerDays" (input)="put({ answerDays: d.value })" /></hydra-field>
          @if (editing()) { <label class="tick"><input type="checkbox" [checked]="model().active" (change)="put({ active: !model().active })" /> Proposé dans la liste</label> }
          <div class="acts"><hydra-button icon="ok" [label]="editing() ? 'Enregistrer le modèle' : 'Ajouter le modèle'" [disabled]="!modelOk()" why="Écrivez le nom, la phrase « Objet » et le texte." [busy]="busy()" (press)="saveModel()" />
            @if (editing()) { <hydra-button label="Retour" (press)="pick(null)" /> }</div>
        </section>
        </details>
      </div>
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .form > hydra-button { justify-self: start; }
    p, ul { margin: 0; }
    details { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); }
    summary { display: flex; align-items: center; min-height: var(--hy-touch); padding: 0 var(--hy-3); font-weight: 600; cursor: pointer; }
    summary::before { content: '+'; width: 1.4em; color: var(--hy-brand); font-size: var(--hy-text-l); }
    details[open] > summary::before { content: '−'; }
    summary:focus-visible { outline: 3px solid var(--hy-focus); }
    details ul { padding: 0 var(--hy-3); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4) var(--hy-3); align-items: start; }
    .num { text-align: end; }
    .bad { color: var(--hy-bad); }
    ul { display: grid; padding: 0; list-style: none; }
    li { display: flex; justify-content: space-between; align-items: center; gap: var(--hy-3); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    li.off { opacity: .6; }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .model { display: grid; gap: var(--hy-3); padding: var(--hy-3); }
    .tick { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); }
    .tick input { width: 20px; height: 20px; margin: 0; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class LetterRulesComponent {
  readonly saved = output<void>();
  private readonly api = inject(LetterApi);
  private readonly msgs = inject(MessageService);
  private version = 0;
  protected readonly places = PLACES.join(' ');
  protected readonly year = tunisToday().slice(0, 4);
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly rules = signal<Typed | null>(null);
  protected readonly models = signal<Model[]>([]);
  protected readonly editing = signal<string | null>(null);
  protected readonly model = signal<ModelTyped>(NO_MODEL);

  private readonly number = (t: string) => { const n = typedDays(t); return n === null || Number.isNaN(n) ? null : n; };
  protected readonly wrong = computed(() => {
    const r = this.rules();
    if (!r) return '';
    if (![r.prefix, r.inPrefix].every(p => /^[A-Z0-9]{1,8}$/.test(p))) return 'Un préfixe a de 1 à 8 lettres ou chiffres.';
    if (this.number(r.stampDays) === null || this.number(r.answerDays) === null || !this.number(r.remindDays) || !this.number(r.silentDays)) return 'Un délai est un nombre de jours entre 0 et 365, au moins 1 pour les relances.';
    if (!/^[1-9]\d{0,4}$/.test(r.next.trim())) return 'Le prochain numéro est un nombre.';
    return r.signatory.trim().length < 2 ? 'Indiquez qui signe.' : '';
  });
  protected readonly modelOk = computed(() => { const m = this.model(); return m.label.trim().length > 1 && m.subject.trim().length > 1 && m.body.trim().length > 1 && !Number.isNaN(typedDays(m.answerDays)); });

  show(): void { this.pick(null); this.load(true); }

  private load(all: boolean): void {
    this.api.options().subscribe({
      next: o => {
        this.models.set(o.models);
        if (!all) return;
        const s = o.settings;
        this.version = s.version;
        this.rules.set({ prefix: s.prefix, inPrefix: s.inPrefix, numberStyle: s.numberStyle, stampDays: String(s.stampDays), answerDays: String(s.answerDays), signatory: s.signatory, next: String(s.next),
          remindDays: String(s.remindDays), silentDays: String(s.silentDays), remindLang: s.remindLang });
        this.dirty.set(false);
        this.open.set(true);
      },
      error: () => this.msgs.add({ severity: 'error', summary: 'Lecture impossible', detail: 'Réessayez dans un instant.' }),
    });
  }

  protected set(p: Partial<Typed>): void { this.rules.update(r => (r ? { ...r, ...p } : r)); this.dirty.set(true); }
  protected put(p: Partial<ModelTyped>): void { this.model.update(m => ({ ...m, ...p })); this.dirty.set(true); }
  protected pick(m: Model | null): void {
    this.editing.set(m?.id ?? null);
    this.model.set(m ? { label: m.label, subject: m.subject, body: m.body, answerDays: m.answerDays == null ? '' : String(m.answerDays), active: m.active, subjectAr: m.subjectAr ?? '', bodyAr: m.bodyAr ?? '' } : NO_MODEL);
  }

  protected save(): void {
    const r = this.rules();
    if (!r || this.wrong() || this.busy()) return;
    this.busy.set(true);
    this.api.saveRules({ prefix: r.prefix, inPrefix: r.inPrefix, numberStyle: r.numberStyle, stampDays: this.number(r.stampDays)!, answerDays: this.number(r.answerDays)!, signatory: r.signatory.trim(),
      next: Number(r.next), example: '', version: this.version, remindDays: this.number(r.remindDays)!, silentDays: this.number(r.silentDays)!, remindLang: r.remindLang }).subscribe({
      next: () => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Règles enregistrées' }); this.saved.emit(); },
      error: e => this.fail(e),
    });
  }

  protected saveModel(): void {
    const m = this.model();
    this.busy.set(true);
    this.api.saveModel(this.editing(), { label: m.label.trim(), subject: m.subject.trim(), body: m.body.trim(), answerDays: typedDays(m.answerDays), active: m.active, subjectAr: m.subjectAr.trim() || null, bodyAr: m.bodyAr.trim() || null }).subscribe({
      next: () => { this.busy.set(false); this.dirty.set(false); this.pick(null); this.msgs.add({ severity: 'success', summary: 'Modèle enregistré' }); this.load(false); this.saved.emit(); },
      error: e => this.fail(e),
    });
  }

  private fail(e: unknown): void {
    this.busy.set(false);
    this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 9000 });
  }
}
