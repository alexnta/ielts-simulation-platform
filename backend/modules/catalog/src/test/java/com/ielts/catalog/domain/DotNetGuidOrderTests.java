package com.ielts.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DotNetGuidOrderTests {

    @Test
    @DisplayName("orders by the hex spelling, where Java's own ordering does not")
    void ordersByHexSpelling() {
        UUID low = UUID.fromString("1370f4c1-4f9d-56ed-be81-0c2f02912f4e");
        UUID high = UUID.fromString("a924429e-1295-d84f-273c-a345fb9ac596");

        assertThat(DotNetGuidOrder.compare(low, high)).isNegative();
        // Java disagrees: it reads the leading byte as a sign.
        assertThat(low.compareTo(high)).isPositive();
    }

    @Test
    @DisplayName("sorts a mixed list the way the hex strings sort")
    void sortsLikeTheHexStrings() {
        List<UUID> ids = List.of(
                UUID.fromString("ffffffff-0000-0000-0000-000000000000"),
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                UUID.fromString("80000000-0000-0000-0000-000000000000"),
                UUID.fromString("7fffffff-ffff-ffff-ffff-ffffffffffff"));

        assertThat(ids.stream().sorted(DotNetGuidOrder.COMPARATOR).map(UUID::toString).toList())
                .isEqualTo(ids.stream().sorted(Comparator.comparing(UUID::toString)).map(UUID::toString).toList());
    }

    @Test
    @DisplayName("falls through to the low half when the high half ties")
    void comparesTheLowHalfWhenTheHighHalfTies() {
        UUID first = UUID.fromString("11111111-1111-1111-0000-000000000001");
        UUID second = UUID.fromString("11111111-1111-1111-8000-000000000000");

        assertThat(DotNetGuidOrder.compare(first, second)).isNegative();
        assertThat(DotNetGuidOrder.compare(second, first)).isPositive();
        assertThat(DotNetGuidOrder.compare(first, first)).isZero();
    }
}
