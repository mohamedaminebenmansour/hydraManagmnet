package tn.hydra.common;

/** A text typed by a person, inside the JSON of the event log. New code uses this one, not its own copy. */
public final class JsonText {

    private JsonText() {}

    public static String escape(String typed) {
        return typed == null ? "" : typed.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
