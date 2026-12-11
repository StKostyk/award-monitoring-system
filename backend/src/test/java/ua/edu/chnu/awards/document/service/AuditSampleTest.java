package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.SplittableRandom;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.document.config.OcrRiskProperties;
import ua.edu.chnu.awards.document.entity.DocumentType;

class AuditSampleTest {

    private static final double SHARE = 0.10;
    private static final int UPLOADS = 100_000;

    @Test
    void ac1_aDrawJoinsTheSampleBelowTheShareOnly() {
        assertThat(new AuditSample(SHARE, () -> 0.0999).draw(DocumentType.CERTIFICATE)).isTrue();
        assertThat(new AuditSample(SHARE, () -> 0.10).draw(DocumentType.CERTIFICATE)).isFalse();
        assertThat(new AuditSample(0, () -> 0.0).draw(DocumentType.CERTIFICATE)).isFalse();
        assertThat(new AuditSample(1, () -> 0.9999).draw(DocumentType.CERTIFICATE)).isTrue();
    }

    @Test
    void ac1_aDocumentThatIsNotReadNeverJoins() {
        AuditSample always = new AuditSample(1, () -> 0.0);

        assertThat(always.draw(DocumentType.PHOTO)).isFalse();
        assertThat(always.draw(DocumentType.DIPLOMA)).isTrue();
    }

    @Test
    void ac1_aboutOneUploadInTenJoinsWithUniformDraws() {
        SplittableRandom random = new SplittableRandom(42);
        AuditSample sample = new AuditSample(SHARE, random::nextDouble);

        long joined = IntStream.range(0, UPLOADS).filter(upload -> sample.draw(DocumentType.DIPLOMA)).count();

        assertThat(joined).isBetween(9_700L, 10_300L);
    }

    @Test
    void ac1_theDefaultShareIsOneInTen() {
        assertThat(OcrPropertiesHelper.risk().auditShare()).isEqualTo(SHARE);
        assertThat(new AuditSample(OcrPropertiesHelper.risk())).isNotNull();
    }

    @Test
    void ac1_aShareOutsideZeroToOneIsRefused() {
        assertThatThrownBy(() -> new AuditSample(1.5, () -> 0.0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AuditSample(Double.NaN, () -> 0.0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AuditSample(new OcrRiskProperties(null, null, 0, 0, -0.1, 0, null)))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
