/** F3: one change of a record, ready to display (built by the backend, ChangeHistoryService). */
export interface HistoryChange {
  field: string;
  before: string | null;
  after: string | null;
}

export interface HistoryEntry {
  at: string;          // « 17/12/2026 14:02 »
  userName: string;
  origin: string;      // « Écran », « Import », « Système », « SQL direct »
  action: string;      // « Création », « Modification », « Suppression »
  target: string;      // « Bon de commande », « Ligne : Ciment »
  changes: HistoryChange[];
  reason: string | null;
}
