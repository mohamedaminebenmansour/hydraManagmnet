package tn.hydra.common;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * One heavy reading asked several times by the same page (« Accueil », « Deux preuves ») is done once (docs/modules/platform/vitesse.md).
 * It lives as long as one read-only transaction, so as one request: never between two requests, never when something is being written.
 * The key names the person: two persons never share an answer.
 */
public final class OncePerRead {

    private OncePerRead() {}

    private static final class Known implements TransactionSynchronization {
        private final Map<List<Object>, List<?>> answers = new HashMap<>();
    }

    @SuppressWarnings("unchecked")
    public static <T> List<T> list(List<Object> key, Supplier<List<T>> read) {
        if (!TransactionSynchronizationManager.isSynchronizationActive() || !TransactionSynchronizationManager.isCurrentTransactionReadOnly()) return read.get();
        Known known = TransactionSynchronizationManager.getSynchronizations().stream().filter(Known.class::isInstance).map(Known.class::cast).findFirst().orElse(null);
        if (known == null) TransactionSynchronizationManager.registerSynchronization(known = new Known());
        List<T> answer = (List<T>) known.answers.get(key);
        if (answer == null) known.answers.put(key, answer = List.copyOf(read.get()));
        return answer;
    }
}
