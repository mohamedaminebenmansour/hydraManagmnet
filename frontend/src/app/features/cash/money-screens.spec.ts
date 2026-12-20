import { balanceText, mapBalance, mapStatementLine, potDirection } from '@app/core/models/cash.model';
import { loginError } from '@app/features/login/login.component';
import { factureMissing } from '@app/features/stock/facture-form.component';
import { moneyCell } from '@app/shared/list/grid.component';

describe('money screens (hand test of V1.1–V1.6)', () => {
  it('a transfer is money in for the box that receives it, money out for the other', () => {
    const line = mapStatementLine({ id: '1', movementType: 'TRANSFER', amount: 2000, toPotId: 'box' });
    expect(potDirection(line, 'box')).toBe('IN');
    expect(potDirection(line, 'bank')).toBe('OUT');
    expect(potDirection({ movementType: 'OUT', toPotId: null }, 'box')).toBe('OUT');
  });

  it('a hidden balance says « count first », never zero (D154)', () => {
    expect(balanceText(null)).toBe("Comptez d'abord");
    expect(balanceText(undefined)).not.toContain('0');
    expect(balanceText(0)).toContain('0,000');
    expect(mapBalance({ balance: null, hidden: true }).hidden).toBeTrue();
    expect(mapBalance({ balance: 5 }).hidden).toBeFalse();
  });

  it('only a 401 says the password is wrong', () => {
    expect(loginError({ status: 401 })).toContain('mot de passe');
    expect(loginError({ status: 403 })).toContain('Connexion impossible');
    expect(loginError({ status: 429, error: { message: 'Trop de tentatives' } })).toBe('Trop de tentatives');
  });

  it('an invoice says what is missing before it is saved', () => {
    expect(factureMissing({ projectId: 'p', supplierId: 's', bcId: null, reference: ' ', ttc: 0 }))
      .toEqual(['le numéro de la facture', 'le montant']);
    expect(factureMissing({ projectId: 'p', supplierId: null, bcId: 'b', reference: 'FA-1', ttc: 10 })).toEqual([]);
  });

  it('an amount has 3 decimals, and no value is a dash, not zero', () => {
    expect(moneyCell(1200).replace(/\s/g, ' ')).toContain('200,000');
    expect(moneyCell(null)).toBe('—');
  });
});
