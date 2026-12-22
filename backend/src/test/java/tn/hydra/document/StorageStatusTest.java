package tn.hydra.document;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import tn.hydra.document.service.StorageStatusService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** When the owner sees the red banner « files are not kept » (T54). No database. */
class StorageStatusTest {

    private boolean persistent(MockEnvironment env) {
        AppUser owner = new AppUser();
        owner.setIsOwner(true);
        AppUserRepository users = mock(AppUserRepository.class);
        when(users.findByEmail("owner@hydra.test")).thenReturn(Optional.of(owner));
        return new StorageStatusService(env, users)
                .status(new UsernamePasswordAuthenticationToken("owner@hydra.test", null, List.of())).persistent();
    }

    @Test
    void aContainerDiskIsNotKept() {
        assertThat(persistent(new MockEnvironment())).isFalse();
    }

    @Test
    void aSavedDiskSaidByTheServerIsKept() {
        assertThat(persistent(new MockEnvironment().withProperty("hydra.storage.persistent", "true"))).isTrue();
    }

    @Test
    void s3IsKept() {
        assertThat(persistent(new MockEnvironment().withProperty("hydra.storage.type", "s3"))).isTrue();
    }
}
