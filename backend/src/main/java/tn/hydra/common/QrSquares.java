package tn.hydra.common;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A QR image as text: one line of 0 and 1 per row, drawn by the page. No image file, nothing asked from outside. */
public final class QrSquares {

    private QrSquares() {}

    public static List<String> of(String text) {
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 1, 1, Map.of(EncodeHintType.MARGIN, 2));
            List<String> rows = new ArrayList<>();
            for (int y = 0; y < m.getHeight(); y++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < m.getWidth(); x++) row.append(m.get(x, y) ? '1' : '0');
                rows.add(row.toString());
            }
            return rows;
        } catch (WriterException e) {
            throw new IllegalStateException(e);
        }
    }
}
