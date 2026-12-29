import { DocType } from '@app/core/models/document.model';

/** T307: what the name of a file and its folder already say, so that nobody types it again. A person reads it and corrects it. */
const BY_FOLDER: Record<string, DocType> = {
  '01_ADMIN.MARCHE': 'MARCHE', '02_TECH.PLANS': 'PLAN', '02_TECH.CALCULS': 'ETUDE', '02_TECH.FICHES': 'ETUDE', '03_EXEC.PHOTOS': 'PHOTO', '03_EXEC.JOURNAL': 'RAPPORT', '03_EXEC.REUNIONS': 'RAPPORT',
  '04_QUAL.RECEPTION': 'PV_RECEPTION', '05_ACHAT.BL': 'BON_LIVRAISON', '06_FIN.FACTURES': 'FACTURE', '06_FIN.DECOMPTES': 'SITUATION', '06_FIN.SITUATIONS': 'SITUATION', '06_FIN.PAIEMENTS': 'BON_PAIEMENT', '07_HSE': 'HSE',
};
const BY_NAME: [RegExp, DocType][] = [
  [/\bpv\b.*\breception\b/, 'PV_RECEPTION'], [/\b(facture|fact)\b/, 'FACTURE'], [/\b(bon de livraison|bl)\b/, 'BON_LIVRAISON'], [/\bbon (pour|de) paiement\b/, 'BON_PAIEMENT'],
  [/\b(situation|decompte)\b/, 'SITUATION'], [/\bapd\b/, 'APD'], [/\bplans?\b/, 'PLAN'], [/\b(note de calcul|etude)\b/, 'ETUDE'], [/\b(marche|avenant)\b/, 'MARCHE'], [/\brapport\b/, 'RAPPORT'], [/\bhse\b/, 'HSE'],
];
const PICTURE = /\.(png|jpe?g|gif|webp|heic|heif)$/i;
const DRAWING = /\.(dwg|dxf|ifc)$/i;
/** The names a phone gives: they say nothing to a person. */
const PHONE = /^(img|dsc|dscn|dscf|pxl|photo|image|whatsapp image|screenshot|capture)?[\s\d.()wa-]*(at[\s\d.()]*)?$/i;

const words = (name: string) => name.replace(/\.[^.]+$/, '').replace(/[_]+/g, ' ').replace(/\s+/g, ' ').trim();

export function guessTitle(file: { name: string; lastModified?: number }): string {
  const said = words(file.name);
  if (PICTURE.test(file.name) && PHONE.test(said)) return 'Photo du ' + new Date(file.lastModified ?? Date.now()).toLocaleDateString('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric' });
  return said ? (said[0].toUpperCase() + said.slice(1)).slice(0, 200) : '';
}

/** The words of the name first, then the folder, then the kind of file. « Autre » when nothing says it. */
export function guessType(name: string, folderCode?: string | null): DocType {
  const said = words(name).normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/-/g, ' ').toLowerCase();
  return BY_NAME.find(([word]) => word.test(said))?.[1] ?? BY_FOLDER[folderCode ?? ''] ?? (DRAWING.test(name) ? 'PLAN' : PICTURE.test(name) ? 'PHOTO' : 'AUTRE');
}
