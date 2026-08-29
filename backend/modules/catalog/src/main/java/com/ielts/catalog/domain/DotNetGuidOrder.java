package com.ielts.catalog.domain;

import java.util.Comparator;
import java.util.UUID;

/**
 * Orders UUIDs the way .NET orders Guids, which is not the way Java orders them.
 *
 * <p>.NET compares a Guid's fields as unsigned, which comes out the same as
 * comparing its sixteen bytes big-endian — the order the hex spelling reads in.
 * Java's {@link UUID#compareTo} compares the two halves as <em>signed</em>
 * longs, so every id whose first byte is 0x80 or above sorts before all the
 * others instead of after them.
 *
 * <p>It matters because the content hash orders question groups by id. Getting
 * it wrong yields a different hash for identical content, and that hash is what
 * ties a submitted attempt to the material it was sat against.
 */
public final class DotNetGuidOrder {

    public static final Comparator<UUID> COMPARATOR = DotNetGuidOrder::compare;

    private DotNetGuidOrder() {
    }

    public static int compare(UUID left, UUID right) {
        int result = Long.compareUnsigned(left.getMostSignificantBits(), right.getMostSignificantBits());
        return result != 0
                ? result
                : Long.compareUnsigned(left.getLeastSignificantBits(), right.getLeastSignificantBits());
    }
}
