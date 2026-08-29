package com.ielts.scoring.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WritingBandRoundingTests {

    /**
     * IELTS reports Writing to the nearest half band and rounds a midpoint upward.
     * The expected spelling matters as much as the value: the band is written into
     * a document the report hands to the client unchanged, so a whole band has to
     * stay "7" and not become "7.0".
     */
    @ParameterizedTest
    @CsvSource({
            "6.5000000000, 6.5",
            "6.8333333333, 7",
            "6.7500000000, 7",
            "6.2500000000, 6.5",
            "6.2400000000, 6",
            "7.0000000000, 7",
            "0.0000000000, 0",
            "8.7500000000, 9"
    })
    @DisplayName("rounds to the nearest half band, midpoints upward")
    void roundsToNearestHalfBand(String average, String expected) {
        assertThat(WritingSubmission.roundToHalfBand(new BigDecimal(average)))
                .hasToString(expected);
    }
}
