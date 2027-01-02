package tn.hydra.guard;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** T461 (CB-3): the account of a transfer is a check like the others: small = a reason, medium and large = a second person. */
class AccountInTheSetsTest {
    @Test
    void smallWritesAReason_mediumAndLargeAskASecondPerson() {
        assertThat(Arrays.stream(ControlSet.values()).map(s -> s.modes().get(Control.PAY_ACCOUNT)))
                .containsExactly(Control.Mode.REASON, Control.Mode.SECOND, Control.Mode.SECOND);
    }
}
