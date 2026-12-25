import { PERM } from '@app/core/permissions';

export type SheetRole = 'chef-equipe' | 'chef-chantier' | 'magasinier' | 'bureau' | 'chef-projet' | 'finance' | 'gerant';
/** ar: a draft until a person who reads Arabic has read it (TR12). */
export interface Said { fr: string; ar?: string }
export interface Sheet { role: SheetRole; title: Said; act: Said; steps: Said[]; know: Said[]; phone: boolean }

/** T189 (docs/modules/trial/spec.md TR10): one page for each role, the act done most. The picture of step n is `public/fiches/<role>-<n>.webp`, taken by `e2e/stories/28-role-sheets.mjs`. */
export const SHEETS: Sheet[] = [
  {
    role: 'chef-equipe', phone: true, title: { fr: "Chef d'équipe", ar: 'رئيس الفريق' }, act: { fr: 'Dire ce qui manque', ar: 'قل ما ينقصك' },
    steps: [
      { fr: 'Ouvrez HYDRA. Touchez « Dire ».', ar: 'افتح HYDRA. المس الميكروفون « Dire ».' },
      { fr: 'Touchez « Dire avec la voix » et parlez : quoi, combien, pour quand.', ar: 'المس « Dire avec la voix » وتكلم: ماذا، كم، ومتى.' },
      { fr: 'Touchez « Envoyer ». C\'est fini.', ar: 'المس « Envoyer ». انتهى.' },
      { fr: 'Votre message est ici. La réponse arrive au même endroit.', ar: 'رسالتك هنا، والجواب يصل في نفس المكان.' },
    ],
    know: [{ fr: 'Vous pouvez parler arabe : une personne du bureau vous écoute.', ar: 'يمكنك التكلم بالعربية: شخص من المكتب يسمعك.' }, { fr: 'Un danger ? Appelez d\'abord.', ar: 'خطر؟ اتصل بالهاتف أولا.' }],
  },
  {
    role: 'chef-chantier', phone: true, title: { fr: 'Chef de chantier', ar: 'رئيس الحظيرة' }, act: { fr: 'Écrire la fiche du jour', ar: 'كتابة ورقة اليوم' },
    steps: [
      { fr: 'Ouvrez HYDRA. Touchez « Fiche du jour ».', ar: 'افتح HYDRA. المس « Fiche du jour ».' },
      { fr: 'Touchez « Ajouter un métier ».', ar: 'المس « Ajouter un métier ».' },
      { fr: 'Le métier, combien de personnes, combien d\'heures.', ar: 'المهنة، كم شخصا وكم ساعة.' },
      { fr: 'Touchez « Enregistrer la fiche ». C\'est fini.', ar: 'المس « Enregistrer la fiche ». انتهى.' },
    ],
    know: [{ fr: 'Demain, HYDRA propose les mêmes personnes : changez seulement ce qui est différent.', ar: 'غدا يقترح HYDRA نفس الأشخاص: غيّر فقط ما تغيّر.' }],
  },
  {
    role: 'magasinier', phone: true, title: { fr: 'Magasinier', ar: 'أمين المخزن' }, act: { fr: 'Donner ce qui est demandé', ar: 'إعطاء ما هو مطلوب' },
    steps: [
      { fr: 'Ouvrez HYDRA. Touchez « Demandes du chantier à servir ».', ar: 'افتح HYDRA. المس الطلب الذي ينتظر.' },
      { fr: 'Touchez la demande. La plus urgente passe d\'abord.', ar: 'المس الطلب. الأكثر استعجالا أولا.' },
      { fr: 'Vérifiez le dépôt et la quantité, puis touchez « Donner ».', ar: 'تحقق من المخزن والكمية ثم المس « Donner ».' },
      { fr: 'Le stock est à jour, le chantier est prévenu.', ar: 'تم تحديث المخزون وإعلام الحظيرة.' },
    ],
    know: [{ fr: 'Il en manque ? Donnez ce que vous avez : le reste attend.', ar: 'لا يكفي؟ أعط ما عندك: الباقي ينتظر.' }],
  },
  {
    role: 'bureau', phone: false, title: { fr: 'Bureau' }, act: { fr: 'Écouter un message et en faire une demande' },
    steps: [{ fr: 'À l\'accueil, touchez « Messages du chantier à écouter ».' }, { fr: 'Touchez un message.' },
      { fr: 'Écoutez, puis touchez « Créer une demande ».' }, { fr: 'Écrivez le matériel et la quantité, puis « Créer la demande ».' }],
    know: [{ fr: 'Vous n\'avez pas compris ? « Je n\'ai pas compris » pose la question à la personne.' }, { fr: 'Beaucoup de messages ? « Suivant » passe au prochain.' }],
  },
  {
    role: 'chef-projet', phone: false, title: { fr: 'Chef de projet' }, act: { fr: 'Décider une demande' },
    steps: [{ fr: 'À l\'accueil, touchez la demande à décider.' }, { fr: 'Lisez quoi, combien, pour qui. Écoutez la voix.' },
      { fr: 'Touchez « Accepter », ou « Refuser » avec une raison.' }, { fr: 'La demande part au magasin ou à l\'achat.' }],
    know: [{ fr: 'La cloche, en haut, compte ce qui vous attend.' }],
  },
  {
    role: 'finance', phone: false, title: { fr: 'Finance' }, act: { fr: 'Payer une facture' },
    steps: [{ fr: 'Ouvrez Argent, puis « À payer ». Touchez la ligne.' }, { fr: 'Le montant est déjà là. Choisissez « Payé depuis ».' },
      { fr: 'Lisez « Ce qui va se passer », puis touchez « Envoyer ».' }, { fr: 'Le paiement attend sa validation.' }],
    know: [{ fr: 'HYDRA ne sort jamais l\'argent seul : une personne décide toujours.' }],
  },
  {
    role: 'gerant', phone: false, title: { fr: 'Gérant' }, act: { fr: 'Décider un paiement' },
    steps: [{ fr: 'À l\'accueil, touchez « Décider ».' }, { fr: 'Touchez « Voir » sur le paiement.' },
      { fr: 'Lisez le montant, le tiers et la facture.' }, { fr: 'Regardez qui a déjà dit oui, puis « Approuver » ou « Rejeter ».' }],
    know: [{ fr: '« Fiche mouvement complète » montre d\'où vient le paiement, jusqu\'à la voix du chantier.' }, { fr: 'Chaque vendredi : ouvrez « L\'essai » et « Les soucis ».' }],
  },
];

/** Rights, never the name of a role: the sheet of the act this person may do most. Null: read the list. */
export function sheetOf(can: (perm: string) => boolean, owner: boolean): SheetRole | null {
  if (owner) return 'gerant';
  if (can(PERM.SUBCONTRACT_VALIDATE)) return 'chef-projet';
  if (can(PERM.CASH_SUBMIT)) return 'finance';
  if (can(PERM.STOCK_ADMIN)) return 'magasinier';
  if (can(PERM.STOP_DECLARE)) return 'chef-chantier';
  if (can(PERM.VOICE_LISTEN)) return 'bureau';
  return can(PERM.FIELD_CREATE) ? 'chef-equipe' : null;
}
