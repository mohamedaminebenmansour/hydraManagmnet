import { remindPlace } from '@app/features/letter/letter-words';
import { PERM } from '@app/core/permissions';
import { actionTarget } from '@app/core/services/my-actions.service';
import { nearDay } from '@app/shared/day-words';
import { IconName } from '@app/shared/ui/icons';
import { HomeLine } from './home.api';

/**
 * T19 (D155): the words, the icon and the page of each line the server sends (`HomeQuery`).
 * Pure: rights, never role names. Tested in home.spec.ts against the routes.
 */
export interface LineView {
  code: string;
  icon: IconName;
  title: string;
  detail: string;
  late: string;
  count: number;
  link: string;
  params: Record<string, string>;
}

export type Can = (perm: string) => boolean;
type Target = [link: string, params?: Record<string, string>];
interface Kind {
  icon: IconName;
  one: string;
  many: string;
  /** Words before the oldest date; without them the line says since when it waits. */
  date?: string;
  /** The small text, when it is not a date. */
  detail?: (l: HomeLine) => string;
  /** What the red words say when the last day comes but has not passed; without them « En retard ». */
  soon?: string;
  /** Absent: a line of « Mes actions ». */
  opens?: (l: HomeLine, can: Can) => Target;
}

export const KINDS: Record<string, Kind> = {
  CASH_MOVEMENT: { icon: 'approve', one: 'Paiement à valider', many: 'Paiements à valider' },
  ROLE_TO_NAME: { icon: 'team', one: 'Personne qui valide, à confirmer', many: 'Personnes qui valident, à confirmer' },
  PURCHASE_ORDER: { icon: 'approve', one: 'Commande à valider', many: 'Commandes à valider' },
  BANK_APPROVAL: { icon: 'bank', one: 'Ligne de banque à valider', many: 'Lignes de banque à valider' },
  MONEY_CHECK: { icon: 'approve', one: 'Argent reçu ou envoyé, à valider', many: 'Opérations d\'argent à valider' },
  MONEY_REQUEST: { icon: 'money', one: 'Argent demandé par un chantier', many: 'Demandes d\'argent des chantiers' },
  PAY_ACCOUNT: { icon: 'bank', one: 'virement : compte à vérifier', many: 'virements : compte à vérifier' },
  PARTY_RIB: { icon: 'bank', one: 'RIB à valider', many: 'RIB à valider' },
  CASH_GAP: { icon: 'money', one: 'Écart de caisse à décider', many: 'Écarts de caisse à décider' },
  CASH_TRANSIT: { icon: 'receive', one: 'Envoi d\'argent à confirmer', many: 'Envois d\'argent à confirmer' },
  CASH_COUNT: { icon: 'count', one: 'Caisse à compter', many: 'Caisses à compter' },
  BOX_LEFT: { icon: 'count', one: 'Caisse sans responsable : la personne est partie', many: 'Caisses sans responsable : les personnes sont parties',
    opens: l => [l.target ? '/tresorerie/caisses/' + l.target : '/tresorerie/caisses'] },
  CASH_SIGN: { icon: 'sign', one: 'Comptage à signer', many: 'Comptages à signer' },
  CASH_TO_FIX: { icon: 'redo', one: 'Paiement refusé, à corriger', many: 'Paiements refusés, à corriger' },
  ORDER_TO_FIX: { icon: 'redo', one: 'Commande refusée, à corriger', many: 'Commandes refusées, à corriger' },
  BANK_LINE: { icon: 'bank', one: 'Vieille ligne de banque à expliquer', many: 'Vieilles lignes de banque à expliquer' },
  BANK_REVIEW: { icon: 'bank', one: 'Ligne de banque à vérifier', many: 'Lignes de banque à vérifier' },
  SITE_ENTRY: { icon: 'photo', one: 'Saisie de terrain à vérifier', many: 'Saisies de terrain à vérifier' },
  SITE_REQUEST: { icon: 'approve', one: 'Demande du chantier à décider', many: 'Demandes du chantier à décider' },
  SITE_NEED: { icon: 'stock', one: 'Demande du chantier à servir', many: 'Demandes du chantier à servir' },
  VOICE: { icon: 'voice', one: 'Message du chantier à écouter', many: 'Messages du chantier à écouter' },
  VOICE_REPLY: { icon: 'voice', one: 'Question du bureau sur votre message', many: 'Questions du bureau sur vos messages' },
  NEED_WHY: { icon: 'info', one: 'Demande urgente à expliquer', many: 'Demandes urgentes à expliquer' },
  PROBLEM: { icon: 'problem', one: 'Problème ou tâche qui vous attend', many: 'Problèmes et tâches qui vous attendent' },
  TICKET: { icon: 'problem', one: 'Signalement à valider', many: 'Signalements à valider' },
  BILL_ISSUE: { icon: 'market', one: 'Décompte du client à émettre', many: 'Décomptes des clients à émettre' },
  BILL_FILE: { icon: 'send', one: 'Décompte à déposer chez le client', many: 'Décomptes à déposer chez les clients' },
  INVOICE_LATE: { icon: 'pay', one: 'Facture en retard de paiement', many: 'Factures en retard de paiement',
    date: 'Échéance la plus ancienne :', opens: () => ['/tresorerie/a-payer', { due: 'LATE' }] },
  INVOICE_WEEK: { icon: 'pay', one: 'Facture à payer sous 7 jours', many: 'Factures à payer sous 7 jours',
    date: 'Première échéance :', opens: () => ['/tresorerie/a-payer', { due: 'WEEK' }] },
  BANK: { icon: 'bank', one: 'Ligne de banque à expliquer', many: 'Lignes de banque à expliquer',
    opens: () => ['/tresorerie/a-expliquer'] },
  DELIVERY: { icon: 'delivery', one: 'Livraison attendue', many: 'Livraisons attendues', date: 'Prévue le',
    opens: (l, can) => l.target ? ['/stock/receptions/new', { bcId: l.target }]
      : can(PERM.PURCHASE_READ) && can(PERM.STOCK_MOVE) ? ['/stock/receptions']     // T437: who may receive finds them there, one press from the form
      : can(PERM.PURCHASE_READ) ? ['/stock/commandes', { toReceive: 'true' }] : ['/stock/receptions/new'] },
  MACHINE_DOWN: { icon: 'problem', one: 'Engin en panne', many: 'Engins en panne', date: 'Le plus ancien depuis le', opens: l => l.target ? ['/engins/' + l.target] : ['/engins'] },
  DELIVERY_CONFIRM: { icon: 'delivery', one: 'Livraison à confirmer', many: 'Livraisons à confirmer', date: 'Livrée le',
    detail: () => 'Signée par le sous-traitant seul', opens: l => l.target ? ['/stock/receptions/' + l.target] : ['/stock/receptions', { todo: 'CONFIRM' }] },
  DELIVERY_GAP: { icon: 'delivery', one: 'Livraison incomplète, à réclamer', many: 'Livraisons incomplètes, à réclamer', date: 'Livrée le',
    opens: l => l.target ? ['/stock/receptions/' + l.target] : ['/stock/receptions', { todo: 'GAP' }] },
  FUEL_EXIT: { icon: 'stock', one: 'Gasoil sorti du dépôt, à confirmer', many: 'Gasoil sorti du dépôt, à confirmer', date: 'Le plus ancien du', opens: () => ['/stock/sorties'] },
  DELIVERY_SURPLUS: { icon: 'delivery', one: 'Livré en trop, à décider', many: 'Livraisons en trop, à décider', date: 'Livrée le',
    detail: () => 'Garder ou rendre au fournisseur', opens: l => l.target ? ['/stock/receptions/' + l.target] : ['/stock/receptions', { todo: 'SURPLUS' }] },
  DELIVERY_BACK: { icon: 'delivery', one: 'Matériel à rendre au fournisseur', many: 'Livraisons avec du matériel à rendre', date: 'Livrée le',
    opens: l => l.target ? ['/stock/receptions/' + l.target] : ['/stock/receptions', { todo: 'BACK' }] },
  FOLDER_RIGHTS: { icon: 'rights', one: 'Accès aux dossiers, à accepter', many: 'Accès aux dossiers, à accepter',
    detail: () => 'HYDRA propose les plans au chef de chantier', opens: () => ['/entreprise', { onglet: 'dossiers' }] },
  TICKET_FREE: { icon: 'problem', one: 'Problème signalé, sans responsable', many: 'Problèmes signalés, sans responsable',
    detail: () => 'À confier à une personne', opens: () => ['/tickets', { tab: 'free' }] },
  MY_TICKETS: { icon: 'problem', one: 'Signalement à traiter', many: 'Signalements à traiter',
    opens: () => ['/tickets', { tab: 'mine' }] },
  INVOICE_DRAFT: { icon: 'document', one: 'Facture saisie, à valider', many: 'Factures saisies, à valider',
    opens: l => l.target ? ['/stock/factures/' + l.target] : ['/stock/factures', { status: 'DRAFT' }] },
  TO_PRICE: { icon: 'delivery', one: 'Livraison sans prix, à valoriser', many: 'Livraisons sans prix, à valoriser',
    date: 'La plus ancienne :', opens: () => ['/stock/a-valoriser', { status: 'NO_PRICE' }] },
  SUB_START: { icon: 'team', one: 'Sous-traitant : il manque des choses pour commencer', many: 'Sous-traitants : il manque des choses pour commencer',
    detail: l => l.oldest ? `Début : ${nearDay(l.oldest)}` : '', opens: l => [l.target ? '/sous-traitants/' + l.target : '/sous-traitants'] },
  SUB_ATTACHMENT: { icon: 'team', one: 'Attachement de sous-traitant à valider', many: 'Attachements de sous-traitants à valider',
    date: 'Période jusqu\'au' },
  SUB_RETENTION: { icon: 'team', one: 'Retenue d\'un sous-traitant à rendre, à confirmer', many: 'Retenues de sous-traitants à rendre, à confirmer' },
  SUB_CONTESTED: { icon: 'team', one: 'Sous-traitant : ligne contestée à décider', many: 'Sous-traitants : lignes contestées à décider',
    date: 'La plus ancienne :', opens: l => l.target ? ['/sous-traitants/' + l.target] : ['/sous-traitants'] },
  SUB_DECIDE: { icon: 'team', one: 'Sous-traitant : déduction à décider', many: 'Sous-traitants : déductions à décider',
    date: 'La plus ancienne :', opens: l => l.target ? ['/sous-traitants/' + l.target, { onglet: 'deductions' }] : ['/sous-traitants', { state: 'TO_DECIDE' }] },
  SUB_DAYS: { icon: 'team', one: 'Sous-traitant : jours à ajouter à décider', many: 'Sous-traitants : jours à ajouter à décider',
    date: 'Depuis le', opens: l => l.target ? ['/sous-traitants/' + l.target, { onglet: 'contrat' }] : ['/sous-traitants'] },
  SUB_INVOICE: { icon: 'document', one: 'Sous-traitant : facture à rattacher', many: 'Sous-traitants : factures à rattacher',
    detail: () => 'Dire pour quelle situation elle est', opens: l => l.target ? ['/sous-traitants/' + l.target, { onglet: 'attachements' }] : ['/sous-traitants'] },
  START_CHECK: { icon: 'start', one: 'Solde de départ à vérifier', many: 'Soldes de départ à vérifier',
    detail: () => 'À comparer avec un papier', opens: () => ['/soldes-de-depart', { state: 'TODO' }] },
  MARKET_CHECK: { icon: 'market', one: 'Marché client : quantités à vérifier', many: 'Marchés clients : quantités à vérifier',
    opens: l => [l.target ? '/marches/' + l.target : '/marches'] },
  CONTRACT_DELAY: { icon: 'late', one: 'Délai de marché : la fin approche ou est dépassée', many: 'Délais de marché : la fin approche ou est dépassée',
    detail: () => 'Voir la date de fin et la pénalité', opens: l => l.target ? ['/marches/' + l.target, { onglet: 'delai' }] : ['/marches'] },
  ORDER_RESERVES: { icon: 'sign', one: 'Ordre de service à lire : réserves ou non', many: 'Ordres de service à lire : réserves ou non',
    date: 'Dernier jour pour les réserves :', soon: 'à faire vite', opens: l => l.target ? ['/marches/' + l.target, { onglet: 'delai' }] : ['/marches'] },
  STOP_TODO: { icon: 'send', one: 'Arrêt de chantier à faire suivre au client', many: 'Arrêts de chantier à faire suivre au client',
    date: 'Le plus ancien :', opens: (l, can) => can(PERM.STOP_DECLARE) ? ['/arrets', (l.target ? { arret: l.target } : { state: 'TO_REQUEST,WAITING' }) as Record<string, string>] : ['/marches'] },
  MONEY_TO_CLAIM: { icon: 'claim', one: 'Argent à réclamer à un client', many: 'Sommes à réclamer aux clients',
    detail: () => 'Avance, prix, intérêts, indemnité ou travaux en plus', opens: l => ['/a-reclamer', (l.target ? { reclamation: l.target } : { state: 'FOUND,TO_ASK,LATE' }) as Record<string, string>] },
  EXTRA_PRICE: { icon: 'price', one: 'Travail en plus sans prix', many: 'Travaux en plus sans prix',
    detail: () => 'Sans prix, il ne peut pas être demandé au client', opens: (l, can) => can(PERM.EXTRA_WRITE) ? ['/travaux-en-plus', (l.target ? { travail: l.target } : { state: 'TO_PRICE' }) as Record<string, string>] : ['/a-reclamer'] },
  TROUBLE: { icon: 'info', one: 'Souci dans HYDRA, à lire', many: 'Soucis dans HYDRA, à lire',
    date: 'Le plus ancien :', opens: () => ['/soucis', {}] },
  SOUND_STUCK: { icon: 'voice', one: 'Voix du chantier qui ne va pas dans le stockage', many: 'Voix du chantier qui ne vont pas dans le stockage',
    detail: () => 'Rien n\'est perdu : elles s\'écoutent', opens: () => ['/a-ecouter', { reglage: '1' }] },
  PHONE_STUCK: { icon: 'late', one: 'Téléphone de chantier où des saisies ne partent pas', many: 'Téléphones de chantier où des saisies ne partent pas',
    date: 'Depuis le', opens: () => ['/entreprise', { onglet: 'connexion' }] },
  PHONE_SILENT: { icon: 'late', one: 'Téléphone de chantier sans nouvelles', many: 'Téléphones de chantier sans nouvelles',
    date: 'Dernier contact le', opens: () => ['/entreprise', { onglet: 'connexion' }] },
  SITE_TEST_CHECK: { icon: 'test', one: 'Essai du chantier à vérifier', many: 'Essais du chantier à vérifier',
    date: 'Le plus ancien :', opens: l => ['/essais-chantier', (l.target ? { essai: l.target } : { state: 'TO_CHECK' }) as Record<string, string>] },
  SITE_TEST_BACK: { icon: 'redo', one: 'Essai à corriger', many: 'Essais à corriger',
    date: 'Le plus ancien :', opens: l => ['/essais-chantier', (l.target ? { essai: l.target } : { state: 'BACK' }) as Record<string, string>] },
  SITE_TEST_RESULT: { icon: 'late', one: 'Résultat d\'essai pas encore reçu', many: 'Résultats d\'essai pas encore reçus',
    detail: () => 'Le jour prévu est passé', opens: l => ['/essais-chantier', (l.target ? { essai: l.target } : { state: 'LATE' }) as Record<string, string>] },
  LETTER_ANSWER: { icon: 'send', one: 'Courrier reçu, à répondre', many: 'Courriers reçus, à répondre',
    date: 'Le plus ancien :', opens: l => ['/courriers', (l.target ? { courrier: l.target } : { state: 'TO_ANSWER' }) as Record<string, string>] },
  PAPER_ENDS: { icon: 'document', one: 'Papier à renouveler', many: 'Papiers à renouveler', date: 'Le premier finit le', opens: () => ['/papiers'] },
  REMIND: { icon: 'send', one: 'Relance à envoyer ou à refaire', many: 'Relances à envoyer ou à refaire',
    date: 'La plus ancienne :', opens: l => { const [kind, id, market] = (l.target ?? '').split(':'); return remindPlace(kind, id, market) ?? ['/courriers']; } },
  LETTER_CHASE: { icon: 'document', one: 'Courrier envoyé, sans cachet ou sans réponse', many: 'Courriers envoyés, sans cachet ou sans réponse',
    date: 'Le plus ancien :', opens: l => ['/courriers', (l.target ? { courrier: l.target } : { state: 'TO_PROVE,WAITING' }) as Record<string, string>] },
  CHECK_GAP: { icon: 'compare', one: 'Deux preuves : écart à régler', many: 'Deux preuves : écarts à régler', opens: () => ['/deux-preuves', { status: 'GAP' }] },
  TO_CLASS: { icon: 'sort', one: 'Dépense à classer par lot', many: 'Dépenses à classer par lot',
    detail: () => 'Sans lot, la marge du chantier est fausse', opens: () => ['/couts/depenses', { place: 'TODO' }] },
  STUCK: { icon: 'person', one: 'Élément bloqué dans la société', many: 'Éléments bloqués dans la société',
    detail: l => { const n = Number(l.target) || 0; return n ? `Dont ${n} que personne ne peut traiter` : 'Voir qui doit agir'; },
    opens: () => ['/qui-bloque', { state: 'STUCK' }] },
  MONTH: { icon: 'month', one: 'Mois à clôturer', many: 'Mois à clôturer', opens: l => ['/clotures' + (l.target ? '/' + l.target : '')] },
  VOUCHER: { icon: 'document', one: 'Bon de paiement à compléter', many: 'Bons de paiement à compléter',
    opens: () => ['/tresorerie/bons', { tab: 'TODO' }] },
};

/** A kind this version does not know (a circuit added by the company): still shown. */
const OTHER: Kind = { icon: 'todo', one: 'Demande à traiter', many: 'Demandes à traiter',
  opens: l => [l.count === 1 && l.instanceId ? '/processes/' + l.instanceId : '/mes-actions'] };

const dayOf = (iso: string) => new Date(iso + 'T00:00:00');

export function waitText(iso: string, today = new Date()): string {
  const midnight = new Date(today.getFullYear(), today.getMonth(), today.getDate());
  const days = Math.round((midnight.getTime() - dayOf(iso).getTime()) / 86_400_000);
  return days <= 0 ? 'Arrivé aujourd\'hui' : days === 1 ? 'Attend depuis hier' : `Attend depuis ${days} jours`;
}

/** T189: the page where the work is done, with the same rows as « À faire »: one page less for the office and the storekeeper. */
const MANY: Record<string, string> = { SITE_NEED: '/besoins', VOICE: '/a-ecouter' };

/** One action: the action itself. Several: the page of the work, or « À faire » with only this kind, so the number is the number of rows. */
function action(l: HomeLine, can: Can): Target {
  if (l.count > 1) return MANY[l.code] ? [MANY[l.code], { view: 'todo' }] : ['/mes-actions', { type: l.code }];
  const a = { subjectType: l.code, stepInstanceId: l.stepInstanceId ?? '', instanceId: l.instanceId ?? '', subjectId: l.target ?? '' };
  const [link, params] = actionTarget(a, can);
  return [link.join('/'), params];
}

function detailOf(l: HomeLine, k: Kind, today: Date): string {
  if (l.code === 'MONTH' && l.target) {
    return dayOf(l.target + '-01').toLocaleDateString('fr-FR', { month: 'long', year: 'numeric' });
  }
  if (k.detail) return k.detail(l);
  if (!l.oldest) return '';
  if (k.date) return `${k.date} ${dayOf(l.oldest).toLocaleDateString('fr-FR')}`;
  return (l.count > 1 ? 'Le plus ancien : ' : '') + waitText(l.oldest, today).replace(/^A/, x => (l.count > 1 ? x.toLowerCase() : x));
}

export function lineView(l: HomeLine, can: Can, today = new Date()): LineView {
  const k = KINDS[l.code] ?? OTHER;
  const word = k.soon ?? 'en retard';
  const [link, params = {}] = k.opens ? k.opens(l, can) : action(l, can);
  return {
    code: l.code, icon: k.icon, title: l.count > 1 ? k.many : k.one, detail: detailOf(l, k, today), count: l.count, link, params,
    late: l.late <= 0 ? '' : l.late === l.count ? word[0].toUpperCase() + word.slice(1) : `${l.late} ${word}`,
  };
}
