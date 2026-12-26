import { Plan } from '@app/core/auth.service';

const day = (iso: string) => iso.split('-').reverse().join('/');

/** T205 (AB2, AB4): one sentence on every page. The gérant reads the days and who to call; the others only that nothing is saved any more. */
export function planWords(plan: Plan | null | undefined): string | null {
  if (!plan) return null;
  const call = plan.contact ? ` Pour continuer : ${plan.contact}.` : ' Pour continuer, appelez la personne qui vous a ouvert HYDRA.';
  const what = plan.trial ? 'Votre essai' : 'Votre abonnement';
  switch (plan.state) {
    case 'ENDING': return plan.last ? `${what} se termine le ${day(plan.last)}. Après, tout se lit et s'exporte, et rien n'est effacé.${call}` : null;
    case 'GRACE': return plan.last && plan.readOnlyFrom ? `${what} s'est terminé le ${day(plan.last)}. HYDRA passe en lecture seule le ${day(plan.readOnlyFrom)}.${call}` : null;
    case 'READ_ONLY': return plan.trial == null ? 'HYDRA est en lecture seule : tout se lit, rien ne s\'enregistre. Votre gérant sait pourquoi.'
      : `HYDRA est en lecture seule : rien ne s'enregistre, rien n'est effacé, et « Mes données » reste ouvert.${call}`;
  }
}
