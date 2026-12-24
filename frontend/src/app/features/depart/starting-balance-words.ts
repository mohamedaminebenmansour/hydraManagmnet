export type StartKind = 'SUB' | 'MARKET' | 'BOX' | 'BANK';

/** paper: what to compare the balance with. */
export const FACT_KINDS: Record<StartKind, { label: string; path: string; paper: string }> = {
  SUB: { label: 'Sous-traitant', path: '/sous-traitants', paper: 'le dernier attachement signé et les bons de paiement' },
  MARKET: { label: 'Marché client', path: '/marches', paper: 'le dernier décompte signé et les avis de virement' },
  BOX: { label: 'Caisse', path: '/tresorerie/caisses', paper: 'la feuille du premier comptage' },
  BANK: { label: 'Banque', path: '/tresorerie/caisses', paper: 'le relevé papier de la banque' },
};
