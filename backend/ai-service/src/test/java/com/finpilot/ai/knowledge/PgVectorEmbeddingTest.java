package com.finpilot.ai.knowledge;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PgVectorEmbeddingTest {
    @Test
    void padsCompactLocalVectorsWithoutChangingTheirValues() {
        float[] normalized = PgVectorEmbedding.normalize(new float[]{0.25f, -0.5f});
        assertThat(normalized).hasSize(1536);
        assertThat(normalized[0]).isEqualTo(0.25f);
        assertThat(normalized[1]).isEqualTo(-0.5f);
        assertThat(normalized[2]).isZero();
    }

    @Test
    void preservesAlreadyCompatibleVectors() {
        float[] source = new float[1536];
        assertThat(PgVectorEmbedding.normalize(source)).isSameAs(source);
    }

    @Test
    void rejectsVectorsThatCannotFitTheExistingDatabaseColumn() {
        assertThatThrownBy(() -> PgVectorEmbedding.normalize(new float[1537]))
                .isInstanceOf(IllegalStateException.class);
    }
}
