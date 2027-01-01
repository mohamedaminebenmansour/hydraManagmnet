import { formatDate } from '@angular/common';
import { PhoneState } from '@app/core/services/phones.service';

const WHAT = { ENTRY: 'une saisie', PHOTO: 'une photo', VOICE: 'une voix' };
const WHY = { NETWORK: 'pas de réponse du réseau', SERVER: 'HYDRA a répondu par une panne', REFUSED: 'refusé par HYDRA', GONE: 'le fichier n\'est plus sur le téléphone', OTHER: 'raison inconnue' };
const many = (n: number, one: string, more: string) => `${n} ${n > 1 ? more : one}`;
const hour = (at: string) => formatDate(at, 'dd/MM/yyyy à HH:mm', 'en');

/** T408: the whole state of a phone in one line, what matters first. What the phone does not know is not said. */
export function phoneState(s: PhoneState): string {
  const waits = [s.entries ? many(s.entries, 'saisie', 'saisies') : '', s.files ? many(s.files, 'photo ou voix', 'photos ou voix') : ''].filter(Boolean).join(' et ');
  const refused = [s.camera === false ? 'appareil photo' : '', s.place === false ? 'position' : '', s.microphone === false ? 'micro' : ''].filter(Boolean);
  const last = s.failures[0];
  return [
    waits ? `À envoyer : ${waits}${s.since ? ', depuis le ' + hour(s.since) : ''}` : 'Rien à envoyer',
    s.stopped ? `${many(s.stopped, 'refusée', 'refusées')} en 7 jours` : '',
    last ? `dernier échec le ${hour(last.at)} : ${WHAT[last.what]}, ${WHY[last.why]}` : '',
    refused.length ? `non autorisé : ${refused.join(', ')}` : '',
    s.freeMb === null ? '' : s.freeMb < 1024 ? `${s.freeMb} Mo libres` : `${(s.freeMb / 1024).toFixed(1).replace('.', ',')} Go libres`,
    s.system ?? '', s.version ? `version ${s.version}` : '',
    `dit le ${hour(s.at)}`,
  ].filter(Boolean).join(' · ');
}
