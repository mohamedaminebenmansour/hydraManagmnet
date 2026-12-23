package tn.hydra.mail;

/** One file joined to an e-mail (T61). */
public record MailFile(String name, String type, byte[] bytes) {}
