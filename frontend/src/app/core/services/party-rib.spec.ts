import { formatRib, ribProblem } from '@app/core/models/party-rib.model';
import { actionLink } from './my-actions.service';

describe('RIB of a third party (V1.5)', () => {
  it('accepts spaces and says how many digits are missing', () => {
    expect(ribProblem('00 000 0000000000001 01')).toBeNull();
    expect(ribProblem('123')).toContain('3 tapés');
    expect(ribProblem('')).toBe('Tapez le RIB.');
  });

  it('groups the digits and leaves a masked number alone', () => {
    expect(formatRib('00000000000000000101')).toBe('00 000 0000000000001 01');
    expect(formatRib('•••• 0101')).toBe('•••• 0101');
    expect(formatRib(null)).toBe('');
  });

  it('opens the third party from « Mes actions »', () => {
    expect(actionLink({ stepInstanceId: 's', instanceId: 'i', subjectType: 'PARTY_RIB', subjectId: 'p' }))
      .toEqual(['/tresorerie/parties', 'p']);
  });
});
