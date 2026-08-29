package com.ielts.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DeterministicIdTests {

    /**
     * Produced by the .NET implementation. The first two are the ids a real
     * imported exam actually carries in the database, so this pins the port to
     * live content and not just to itself.
     */
    @ParameterizedTest
    @CsvSource({
            "exam:CAM-READING-TEST-01,     b4c378fa-56e4-aeb0-173e-0ddd7aeec9e5",
            "version:CAM-READING-TEST-01,  0ab83eb4-c6c3-285f-2d11-43435e3febe6",
            "part:p1,                      2fcb3ed8-3653-ac1a-edf2-dc26961d78a3",
            "question:q-1,                 ac024bd2-f319-47d6-cd58-c04e3b8f0a3f",
            "group:g-1,                    680c1dff-f3fa-dcdd-50b6-4ea194a07dc9"
    })
    @DisplayName("derives the same ids the .NET host derives")
    void derivesTheSameIds(String name, String expected) {
        assertThat(DeterministicId.forName(name)).hasToString(expected);
    }

    @Test
    @DisplayName("hashes the name as UTF-8, so non-ASCII names agree too")
    void hashesTheNameAsUtf8() {
        assertThat(DeterministicId.forName("exam:tiếng việt ✓"))
                .hasToString("0e475880-ee07-ccc8-5151-3a2ab154a4e6");
    }

    @Test
    @DisplayName("round-trips .NET's mixed-endian byte layout")
    void roundTripsTheDotNetByteLayout() {
        UUID uuid = UUID.fromString("bcedf690-b3bb-437f-a8df-ea6889a34f0d");
        byte[] bytes = DeterministicId.toDotNetBytes(uuid);

        // First three fields little-endian, the rest in order.
        assertThat(bytes[0]).isEqualTo((byte) 0x90);
        assertThat(bytes[3]).isEqualTo((byte) 0xBC);
        assertThat(bytes[4]).isEqualTo((byte) 0xBB);
        assertThat(bytes[8]).isEqualTo((byte) 0xA8);
        assertThat(DeterministicId.fromDotNetBytes(bytes)).isEqualTo(uuid);
    }

    @Test
    @DisplayName("is stable for the same name and different for a different one")
    void isStablePerName() {
        assertThat(DeterministicId.forName("part:x")).isEqualTo(DeterministicId.forName("part:x"));
        assertThat(DeterministicId.forName("part:x")).isNotEqualTo(DeterministicId.forName("part:y"));
    }
}
