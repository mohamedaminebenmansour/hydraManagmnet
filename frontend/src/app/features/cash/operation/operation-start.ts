import { Params } from '@angular/router';
import { OperationKind } from './operation.api';
import { OperationStart } from './operation.state';

/** The values written in the address of the form (`?type=OUT&partyId=…`), for the page and for the panel. */
export function startOf(q: Params, editId: string | null = null): OperationStart {
  const kind = q['type'] as OperationKind;
  const amount = Number(q['amount']);
  return {
    editId, kind: ['OUT', 'IN', 'TRANSFER'].includes(kind) ? kind : 'OUT', amount: amount > 0 ? amount : null, label: q['label'] ?? null,
    fromPotId: q['fromPotId'] ?? null, toPotId: q['toPotId'] ?? null, projectId: q['projectId'] ?? null, partyId: q['partyId'] ?? null,
    moneyKind: q['moneyKind'] ?? null, forPartyId: q['forPartyId'] ?? null, redoId: q['redo'] ?? null,
  };
}
