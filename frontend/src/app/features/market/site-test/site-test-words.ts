import { qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import type { StatusLook } from '@app/shared/list/grid.component';
import type { Tone } from '@app/shared/ui/status.component';
import { SiteTest, SiteTestState, TestMeasure } from './site-test.api';

const look = (label: string, icon: string, c: 'ok' | 'wait' | 'bad' | 'info'): StatusLook & { tone: Tone } => ({ label, icon, color: `var(--hy-${c})`, soft: `var(--hy-${c}-soft)`, tone: c });

/** T123: the words of a test of the site, the same as SiteTestLogic of the server. Pure, tested in site-test.spec.ts. */
export const STATES: Record<SiteTestState, StatusLook & { tone: Tone }> = {
  WAITING_RESULT: look('Résultat attendu', 'pi-clock', 'info'), TO_CHECK: look('À vérifier', 'pi-eye', 'wait'), BACK: look('À corriger', 'pi-replay', 'bad'), REPORT: look('PV enregistré', 'pi-check-circle', 'ok'),
  CANCELLED: { label: 'Annulé', icon: 'pi-times', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', tone: 'off' },
};
export const testLook = (s: string): StatusLook => STATES[s as SiteTestState] ?? { label: s, icon: 'pi-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };
export const isOpen = (t: SiteTest) => t.state === 'WAITING_RESULT' || t.state === 'TO_CHECK' || t.state === 'BACK';
export const resultText = (conform: boolean | null) => conform === null ? 'Attendu' : conform ? 'Conforme' : 'Non conforme';

/** The next step, in one sentence, for who reads it. */
export function testNext(t: SiteTest): string {
  switch (t.state) {
    case 'WAITING_RESULT': return t.late ? `Le laboratoire devait répondre le ${dateText(t.due!)}. Appelez-le, puis écrivez le résultat.` : `Résultat attendu le ${dateText(t.due!)}. D'ici là, cet essai ne prouve rien.`;
    case 'TO_CHECK': return t.canCheck ? 'Comparez la photo et les mesures, puis acceptez-le : il devient un PV.' : 'Une autre personne doit le vérifier. D\'ici là, il ne compte pas.';
    case 'BACK': return `À corriger : ${t.reason}`;
    case 'REPORT': return t.conform ? 'Il compte comme PV : la quantité couverte peut être facturée.' : 'PV non conforme : la quantité n\'est pas couverte. Refaites l\'essai après réparation.';
    case 'CANCELLED': return `Annulé : ${t.reason}`;
  }
}

/** « entre 5 et 10 bar », what the company wrote, or ''. */
export function limitText(m: TestMeasure): string {
  const unit = m.unit ? ' ' + m.unit : '';
  if (m.min !== null && m.max !== null) return `Entre ${qty(m.min)} et ${qty(m.max)}${unit}`;
  return m.min !== null ? `Minimum ${qty(m.min)}${unit}` : m.max !== null ? `Maximum ${qty(m.max)}${unit}` : '';
}
export const isOutside = (m: TestMeasure, v: number | null) => v !== null && !Number.isNaN(v) && ((m.min !== null && v < m.min) || (m.max !== null && v > m.max));
