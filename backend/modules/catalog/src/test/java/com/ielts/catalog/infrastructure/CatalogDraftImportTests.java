package com.ielts.catalog.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CatalogDraftImportTests {

    @Test
    @DisplayName("reads a word bank entry's numbering as the option id")
    void readsWordBankNumbering() {
        assertThat(CatalogDraftImport.parseWordBankEntry("i. Coastal erosion"))
                .isEqualTo(new CatalogDraftImport.WordBankOption("i", "Coastal erosion"));
        assertThat(CatalogDraftImport.parseWordBankEntry("ii) Tidal power"))
                .isEqualTo(new CatalogDraftImport.WordBankOption("ii", "Tidal power"));
        assertThat(CatalogDraftImport.parseWordBankEntry("3. Plain entry"))
                .isEqualTo(new CatalogDraftImport.WordBankOption("3", "Plain entry"));
        assertThat(CatalogDraftImport.parseWordBankEntry("IV) Upper case numeral"))
                .isEqualTo(new CatalogDraftImport.WordBankOption("iv", "Upper case numeral"));
    }

    @Test
    @DisplayName("keeps an unnumbered entry as both id and label")
    void keepsAnUnnumberedEntryWhole() {
        assertThat(CatalogDraftImport.parseWordBankEntry("  no prefix here  "))
                .isEqualTo(new CatalogDraftImport.WordBankOption("no prefix here", "no prefix here"));
    }
}
