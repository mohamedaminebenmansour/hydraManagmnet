import { HttpClient } from '@angular/common/http';
import { inject, signal } from '@angular/core';
import { Evidence } from '@app/features/subcontract/subcontract.api';
import { proofDoor } from '@app/features/subcontract/line-proof.component';
import { Door } from '@app/shared/list/grid.component';

/** invoices: also credit notes. operations: money that moved. bills: a décompte of the client, proved by the attachement that he signed. */
export type ProofKind = 'invoices' | 'operations' | 'bills';

const PART = 100;

/**
 * T452 (docs/modules/cash/voir-la-preuve.md): « Voir la preuve » beside each line of money. `proofs = moneyProofs()` in a page, `proofs.ask(kind, ids)` when its lines are read,
 * `proofs.door(id)` in the column, and `<app-line-proof #proof />` with `proof.show(title, proofs.of(id))`. While HYDRA does not know, nothing is written.
 */
export function moneyProofs() {
  const http = inject(HttpClient), known = signal<Record<string, Evidence>>({}), asked = new Set<string>();
  return {
    ask(kind: ProofKind, ids: string[], again = false): void {
      const some = [...new Set(ids)].filter(id => again || !asked.has(id));
      some.forEach(id => asked.add(id));
      for (let i = 0; i < some.length; i += PART) {
        const part = some.slice(i, i + PART);
        http.get<Evidence[]>(`/api/evidence/${kind}`, { params: { ids: part.join(',') } }).subscribe({
          next: list => known.update(k => ({ ...k, ...Object.fromEntries(list.map(e => [e.key, e])) })),
          error: () => part.forEach(id => asked.delete(id)),
        });
      }
    },
    of: (id: string): Evidence | undefined => known()[id],
    door: (id: string): Door | null => proofDoor(known()[id]),
  };
}
