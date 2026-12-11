package br.com.fabrica.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class ApprovalTest {

    private final Approval approval = new Approval(
            Gate.SPEC, ContentHash.of("spec"), "pessoa", Instant.parse("2027-01-10T12:00:00Z"));

    @Test
    void coversOnlyTheExactContent() {
        assertThat(approval.covers(ContentHash.of("spec"))).isTrue();
        assertThat(approval.covers(ContentHash.of("spec "))).isFalse();
    }

    @Test
    void hashMatchesKnownSha256() {
        assertThat(ContentHash.of("abc").hex())
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void rejectsTextThatIsNotAHash() {
        assertThatThrownBy(() -> new ContentHash("abc")).isInstanceOf(IllegalArgumentException.class);
    }
}
