package tn.hydra.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The same reading of the same page is done once; a page that writes always reads again (docs/modules/platform/vitesse.md). */
class OncePerReadTest {

    private final AtomicInteger readings = new AtomicInteger();

    @AfterEach
    void end() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization();
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
    }

    private List<Integer> read(String person) { return OncePerRead.list(List.of("sum", person), () -> List.of(readings.incrementAndGet())); }

    private void begin(boolean readOnly) {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(readOnly);
    }

    @Test
    void aPageThatOnlyReads_readsOnce_andNeverMixesTwoPersons() {
        begin(true);
        assertThat(read("A")).containsExactly(1);
        assertThat(read("A")).containsExactly(1);
        assertThat(read("B")).containsExactly(2);
    }

    @Test
    void theNextPage_readsAgain() {
        begin(true);
        read("A");
        TransactionSynchronizationManager.clearSynchronization();
        begin(true);
        assertThat(read("A")).containsExactly(2);
    }

    @Test
    void aPageThatWrites_orNoTransaction_readsEachTime() {
        read("A");
        begin(false);
        read("A");
        assertThat(read("A")).containsExactly(3);
    }
}
