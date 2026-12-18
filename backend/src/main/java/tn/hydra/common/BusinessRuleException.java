package tn.hydra.common;

public class BusinessRuleException extends RuntimeException {
    private final String code;
    /** The record that makes the request impossible (e.g. the invoice already entered), so the screen can open it. */
    private final java.util.UUID existingId;

    public BusinessRuleException(String code, String message) {
        this(code, message, null);
    }

    public BusinessRuleException(String code, String message, java.util.UUID existingId) {
        super(message);
        this.code = code;
        this.existingId = existingId;
    }

    public String getCode() { return code; }

    public java.util.UUID getExistingId() { return existingId; }
}
