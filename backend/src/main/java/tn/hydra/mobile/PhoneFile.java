package tn.hydra.mobile;

import org.springframework.web.multipart.MultipartFile;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.exception.BadRequestException;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** One photo (JPEG) or voice (M4A; from WhatsApp OGG) as it arrives from the phone. Its first bytes say what it is, not its name. */
record PhoneFile(boolean voice, byte[] content) implements MultipartFile {

    static final int MAX_BYTES = 5 * 1024 * 1024;

    /** sha256: the print made by the phone; another one means that the file was damaged on the way. */
    static PhoneFile of(String kind, String sha256, byte[] content) {
        boolean voice = "VOICE".equals(kind);
        if (!voice && !"PHOTO".equals(kind)) throw new BadRequestException("MEDIA_KIND", "Type de fichier inconnu.");
        if (content.length > MAX_BYTES) throw new BadRequestException("MEDIA_TOO_LARGE", "Fichier trop lourd (5 Mo au maximum).");
        if (!print(content).equalsIgnoreCase(sha256)) throw new BadRequestException("MEDIA_DAMAGED", "Le fichier est arrivé abîmé. Il repartira seul.");
        if (voice ? AnswerVoice.soundType(content) == null : !jpeg(content)) throw new BadRequestException("MEDIA_TYPE", "Ce fichier n'est ni une photo JPEG ni un message vocal.");
        return new PhoneFile(voice, content);
    }

    private static boolean jpeg(byte[] b) { return b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF; }

    /** The other pages play what the app records; only « À écouter » plays the sounds of WhatsApp. */
    void requireM4a() {
        if (voice && !"audio/mp4".equals(AnswerVoice.soundType(content))) throw new BadRequestException("MEDIA_TYPE", "Ce fichier n'est ni une photo JPEG ni un message vocal M4A.");
    }

    static String print(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override public String getName() { return "file"; }
    @Override public String getOriginalFilename() { return voice ? "voix.m4a" : "photo.jpg"; }
    @Override public String getContentType() { return voice ? AnswerVoice.soundType(content) : "image/jpeg"; }
    @Override public boolean isEmpty() { return content.length == 0; }
    @Override public long getSize() { return content.length; }
    @Override public byte[] getBytes() { return content; }
    @Override public InputStream getInputStream() { return new ByteArrayInputStream(content); }
    @Override public void transferTo(File to) throws IOException { Files.write(to.toPath(), content); }
}
