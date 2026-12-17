import { actionState, tabFrom } from './my-actions.component';
import { actionLink } from '@app/core/services/my-actions.service';

describe('Mes actions (F7)', () => {
  it('reads the tab from the URL, « À faire » by default', () => {
    expect(tabFrom(null)).toBe('TODO');
    expect(tabFrom('LATE')).toBe('LATE');
    expect(tabFrom('DONE')).toBe('DONE');
    expect(tabFrom('nimporte')).toBe('TODO');
  });

  it('shows the state of a line', () => {
    expect(actionState({ stepStatus: 'PENDING', late: false })).toBe('TODO');
    expect(actionState({ stepStatus: 'PENDING', late: true })).toBe('LATE');
    expect(actionState({ stepStatus: 'DONE', late: false })).toBe('DONE');
    expect(actionState({ stepStatus: 'REJECTED', late: false })).toBe('REJECTED');
  });

  it('opens a payment on the approval desk and a BC on its visa page', () => {
    expect(actionLink({ subjectType: 'CASH_MOVEMENT', stepInstanceId: 's1', instanceId: 'i1' }))
      .toEqual(['/processus/etapes', 's1', 'validation']);
    expect(actionLink({ subjectType: 'PURCHASE_ORDER', stepInstanceId: 's2', instanceId: 'i2' }))
      .toEqual(['/processes', 'i2']);
  });
});
