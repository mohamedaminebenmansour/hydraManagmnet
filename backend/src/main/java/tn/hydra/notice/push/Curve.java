package tn.hydra.notice.push;

import java.math.BigInteger;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.spec.ECFieldFp;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;

/** The curve P-256. Java does not give the public key of a secret one: this small multiplication does, once, when the server starts. */
final class Curve {

    static final ECParameterSpec P256 = load();
    private static final BigInteger P = ((ECFieldFp) P256.getCurve().getField()).getP(), A = P256.getCurve().getA(), B = P256.getCurve().getB();

    private Curve() {}

    private static ECParameterSpec load() {
        try {
            AlgorithmParameters p = AlgorithmParameters.getInstance("EC");
            p.init(new ECGenParameterSpec("secp256r1"));
            return p.getParameterSpec(ECParameterSpec.class);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("P-256 is missing", e);
        }
    }

    static boolean holds(ECPoint p) {
        BigInteger x = p.getAffineX(), y = p.getAffineY();
        return x.compareTo(P) < 0 && y.compareTo(P) < 0 && y.multiply(y).mod(P).equals(x.pow(3).add(A.multiply(x)).add(B).mod(P));
    }

    static ECPoint times(BigInteger d) {
        ECPoint sum = null, step = P256.getGenerator();
        for (int i = 0; i < d.bitLength(); i++) {
            if (d.testBit(i)) sum = sum == null ? step : add(sum, step);
            step = add(step, step);
        }
        return sum;
    }

    private static ECPoint add(ECPoint a, ECPoint b) {
        BigInteger ax = a.getAffineX(), ay = a.getAffineY(), bx = b.getAffineX(), by = b.getAffineY();
        BigInteger slope = a.equals(b) ? ax.pow(2).multiply(BigInteger.valueOf(3)).add(A).multiply(ay.shiftLeft(1).modInverse(P)) : by.subtract(ay).multiply(bx.subtract(ax).modInverse(P));
        BigInteger x = slope.pow(2).subtract(ax).subtract(bx).mod(P);
        return new ECPoint(x, slope.multiply(ax.subtract(x)).subtract(ay).mod(P));
    }
}
