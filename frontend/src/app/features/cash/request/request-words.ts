import { MoneyRequest } from './request.api';

/** Where the money of an answered request is. */
export function answerLook(r: Pick<MoneyRequest, 'status' | 'movementStatus'>): { tone: 'ok' | 'wait' | 'bad'; label: string } {
  if (r.status === 'REFUSED') return { tone: 'bad', label: 'Refusée' };
  switch (r.movementStatus) {
    case 'POSTED': return { tone: 'ok', label: 'Argent reçu' };
    case 'IN_TRANSIT': return { tone: 'wait', label: 'En route' };
    case 'DRAFT': return { tone: 'wait', label: 'Envoi à valider' };
    default: return { tone: 'bad', label: 'Envoi annulé' };
  }
}
