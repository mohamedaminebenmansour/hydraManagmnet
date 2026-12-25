package tn.hydra.support;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * T188: every address of the server, read from the server itself, and a call for each: the ids in the address, the questions after « ? » and a body with every field
 * of the record the server expects. What a part between { } means is in `wrong-person/ids.txt`.
 */
public final class Addresses {

    /** What the wrong person writes: never the word of the record he must not see. */
    public static final String SENT = "ETRANGER";

    private static final Pattern PART = Pattern.compile("\\{([^}]+)}");

    /** json: the body, or the JSON part of a form named `part`; null when none is expected. file: the name of the part for a file. */
    public record Call(String method, String pattern, String path, String json, String part, String file, boolean form, List<String> tables) {
        public String name() { return method + " " + pattern; }
    }

    private final Map<String, String> ids = lines("ids.txt");
    private final List<Map.Entry<String, HandlerMethod>> all = new ArrayList<>();
    private final Map<String, Boolean> forms = new TreeMap<>();

    public Addresses(RequestMappingHandlerMapping routes) {
        routes.getHandlerMethods().forEach((info, method) -> {
            for (String pattern : info.getPatternValues()) {
                if (!pattern.startsWith("/api/")) continue;
                for (RequestMethod m : info.getMethodsCondition().getMethods()) {
                    all.add(Map.entry(m + " " + pattern, method));
                    forms.put(m + " " + pattern, info.getConsumesCondition().getConsumableMediaTypes().contains(MediaType.MULTIPART_FORM_DATA));
                }
            }
        });
        all.sort(Comparator.comparing(Map.Entry::getKey));
    }

    /** The parts between { } nobody explained in ids.txt. */
    public List<String> unknown() {
        List<String> out = new ArrayList<>();
        for (var e : all) for (String part : parts(pattern(e.getKey()))) if (meaning(part) == null) out.add(part);
        return out.stream().distinct().toList();
    }

    /** ids: the record of each table. A table that is not in it gives an id that does not exist. */
    public List<Call> calls(Map<String, UUID> records) { return calls(records, records); }

    /** inAddress: the records of the address itself. sent: the records named in the questions and in the body. */
    public List<Call> calls(Map<String, UUID> inAddress, Map<String, UUID> sent) { return all.stream().map(e -> call(e.getKey(), e.getValue(), inAddress, sent)).toList(); }

    private Call call(String name, HandlerMethod handler, Map<String, UUID> inAddress, Map<String, UUID> records) {
        String pattern = pattern(name), path = pattern;
        List<String> tables = new ArrayList<>();
        for (String upTo : parts(pattern)) {
            String means = meaning(upTo), value = means == null ? UUID.randomUUID().toString() : means.startsWith("'") ? means.substring(1, means.length() - 1) : id(means, inAddress).toString();
            if (means != null && !means.startsWith("'")) tables.add(means);
            path = path.replaceFirst(Pattern.quote(upTo.substring(upTo.lastIndexOf('{'))), value);
        }
        StringBuilder ask = new StringBuilder();
        String json = null, part = null, file = null;
        for (Parameter p : handler.getMethod().getParameters()) {
            RequestParam q = p.getAnnotation(RequestParam.class);
            RequestPart f = p.getAnnotation(RequestPart.class);
            String said = q != null && !q.value().isEmpty() ? q.value() : q != null && !q.name().isEmpty() ? q.name() : f != null && !f.value().isEmpty() ? f.value() : f != null && !f.name().isEmpty() ? f.name() : p.getName();
            boolean files = p.getParameterizedType().getTypeName().contains("MultipartFile");
            if ((q != null || f != null) && files) file = said;
            else if (f != null) { part = said; json = body(p.getParameterizedType(), said, records, 0); }
            else if (q != null && (q.required() && q.defaultValue().startsWith("\n") || p.getType() == UUID.class || p.getType() == List.class)) ask.append(ask.isEmpty() ? "?" : "&").append(said).append('=').append(ids.containsKey(pattern + "?" + said) ? id(ids.get(pattern + "?" + said), records) : plain(p.getParameterizedType(), said, records));
            else if (p.isAnnotationPresent(RequestBody.class)) json = body(p.getParameterizedType(), said, records, 0);
        }
        return new Call(name.substring(0, name.indexOf(' ')), pattern, path + ask, json, part, file, file != null || part != null || forms.get(name), tables);
    }

    private static String plain(Type type, String name, Map<String, UUID> records) { return body(type, name, records, 0).replaceAll("[\"\\[\\]]", ""); }

    private static UUID id(String table, Map<String, UUID> records) { return records.getOrDefault(table, UUID.randomUUID()); }

    /** A value for each field, so that the call goes as far as it can before it is refused. */
    private static String body(Type type, String name, Map<String, UUID> records, int depth) {
        if (type instanceof ParameterizedType p && java.util.Collection.class.isAssignableFrom((Class<?>) p.getRawType())) return depth > 6 ? "[]" : "[" + body(p.getActualTypeArguments()[0], name, records, depth + 1) + "]";
        Class<?> c = type instanceof ParameterizedType p ? (Class<?>) p.getRawType() : type instanceof Class<?> k ? k : Object.class;
        if (c == UUID.class) return "\"" + id(table(name, records), records) + "\"";
        if (c == String.class) return "\"" + (name.toLowerCase().contains("key") ? UUID.randomUUID().toString() : SENT) + "\"";
        if (c == boolean.class || c == Boolean.class) return "true";
        if (c == byte[].class) return "\"\"";
        if (c.isArray()) return "[]";
        if (c == LocalTime.class) return "\"08:00\"";
        if (c == LocalDate.class) return "\"" + LocalDate.now() + "\"";
        if (c == Instant.class) return "\"" + Instant.now() + "\"";
        if (c.isPrimitive() || Number.class.isAssignableFrom(c) || c == BigDecimal.class) return name.equals("version") ? "0" : "1";
        if (c.isEnum()) return "\"" + c.getEnumConstants()[0] + "\"";
        if (c.isRecord() && depth < 7) {
            StringBuilder b = new StringBuilder("{");
            for (RecordComponent r : c.getRecordComponents()) b.append(b.length() > 1 ? "," : "").append('"').append(r.getName()).append("\":").append(body(r.getGenericType(), r.getName(), records, depth + 1));
            return b.append('}').toString();
        }
        return "{}";
    }

    /** « fromPotId » is a cash_pot: the table whose name ends with the words of the field, the shortest one. */
    private static String table(String field, Map<String, UUID> records) {
        String word = field.replaceAll("Ids?$", "").replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(), last = word.substring(word.lastIndexOf('_') + 1);
        String known = Map.ofEntries(Map.entry("contract", "sub_contract"), Map.entry("item", "stock_item"), Map.entry("article", "project_article"), Map.entry("user", "app_user"), Map.entry("holder", "app_user"), Map.entry("bc", "purchase_order"),
                Map.entry("order", "purchase_order"), Map.entry("bl", "bon_livraison"), Map.entry("supplier", "party"), Map.entry("sub", "party"), Map.entry("movement", "cash_movement"), Map.entry("market", "mkt_market"), Map.entry("person", "app_user"),
                Map.entry("machine", "site_resource"), Map.entry("location", "stock_location"), Map.entry("template", "process_template"), Map.entry("file", "document"), Map.entry("listener", "app_user"), Map.entry("bank", "cash_pot")).get(last);
        if (known != null) return known;
        return records.keySet().stream().filter(t -> t.equals(word) || t.equals(last) || t.endsWith("_" + last)).min(Comparator.comparingInt(String::length)).orElse("");
    }

    /** « /api/a/{x}/b/{y} » gives « /api/a/{x} » and « /api/a/{x}/b/{y} ». */
    private static List<String> parts(String pattern) {
        List<String> out = new ArrayList<>();
        Matcher m = PART.matcher(pattern);
        while (m.find()) out.add(pattern.substring(0, m.end()));
        return out;
    }

    private String meaning(String upTo) {
        String whole = ids.get(upTo);
        return whole != null ? whole : ids.get(upTo.substring(upTo.lastIndexOf('{')));
    }

    private static String pattern(String name) { return name.substring(name.indexOf(' ') + 1); }

    /** « left = right » by line; what follows « # » at the start of a line is a word for people. */
    public static Map<String, String> lines(String file) {
        Map<String, String> out = new TreeMap<>();
        try {
            for (String l : Files.readString(Path.of("src/test/resources/wrong-person", file), StandardCharsets.UTF_8).lines().toList()) {
                int at = l.lastIndexOf(" = ");
                if (!l.startsWith("#") && at > 0) out.put(l.substring(0, at).trim(), l.substring(at + 3).trim());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }
}
