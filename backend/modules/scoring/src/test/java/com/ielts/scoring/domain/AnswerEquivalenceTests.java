package com.ielts.scoring.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * What counts as the same answer, and — at least as importantly — what does not.
 *
 * <p>Every rule here costs or saves a candidate a mark. The negative cases matter
 * more than the positive ones: a marker that accepts too much produces a band
 * that is easier to reach than the real thing, which is worse than useless for
 * someone deciding whether they are ready to sit the test.
 */
class AnswerEquivalenceTests {

    private static boolean same(String candidate, String key) {
        return AnswerEquivalence.matches(
                ObjectiveGrader.normalize(candidate), ObjectiveGrader.normalize(key));
    }

    @Nested
    @DisplayName("the same answer")
    class TheSameAnswer {

        @ParameterizedTest(name = "\"{0}\" answers a key of \"{1}\"")
        @CsvSource({
                // What the brackets in a printed Cambridge key mean, both directions.
                "the harbour,        harbour",
                "harbour,            the harbour",
                "a doctor,           doctor",
                "an architect,       architect",
                "the south west,     south west",
                // A hyphen is a hyphen, a space, or nothing.
                "orang-utan,         orang utan",
                "orang utan,         orang-utan",
                "orangutan,          orang-utan",
                "micro-organisms,    microorganisms",
                "car park,           car-park",
                // Same word, other dialect.
                "harbor,             harbour",
                "harbour,            harbor",
                "color,              colour",
                "center,             centre",
                "organization,       organisation",
                "traveled,           travelled",
                "the harbor,         harbour",
                // Which apostrophe arrives depends on the keyboard, not the candidate.
                "the architect’s,    the architect's",
                "architect's,        the architect’s",
                // A trailing full stop is not an error.
                "harbour.,           harbour",
                "salt.,              salt",
                // Case and spacing, as before.
                "  THE   Harbour ,   harbour",
        })
        void accepts(String candidate, String key) {
            assertThat(same(candidate, key)).isTrue();
        }
    }

    @Nested
    @DisplayName("not the same answer")
    class NotTheSameAnswer {

        @ParameterizedTest(name = "\"{0}\" does not answer a key of \"{1}\"")
        @CsvSource({
                // A spelling mistake costs the mark, which is the rule in the real test.
                "harbur,             harbour",
                "habitatt,           habitat",
                // A singular is not a plural.
                "house,              houses",
                "houses,             house",
                "opinion,            opinions",
                // A different word is a different word, however close.
                "clay,               salt",
                "harbour,            harbours",
                // Extra words are not free: the answer has to be the answer.
                "the large reward is,        large reward",
                "large reward for it,        large reward",
                // An article is optional at the front, not as a way to answer a
                // different question.
                "the,                the harbour",
                "a,                  a doctor",
                // The dialect list is a list. A blanket -ise/-ize rule would have
                // accepted every one of these, and every one is a misspelling.
                "surprize,           surprise",
                "exercize,           exercise",
                "promize,            promise",
                "advertize,          advertise",
        })
        void refuses(String candidate, String key) {
            assertThat(same(candidate, key)).isFalse();
        }
    }

    @Test
    @DisplayName("an answer that is itself an article is never reduced to nothing")
    void keepsAnAnswerThatIsAnArticle() {
        // Stripping "a" to the empty string would make every blank answer correct.
        assertThat(same("a", "a")).isTrue();
        assertThat(same("", "a")).isFalse();
        assertThat(same("the", "the")).isTrue();
    }

    @Test
    @DisplayName("option letters are left exactly as they are")
    void leavesOptionLettersAlone() {
        // "A" is an option id, not the article. Nothing about it is equivalent to
        // anything, and reducing it would make one option answer another.
        assertThat(same("a", "b")).isFalse();
        assertThat(AnswerEquivalence.variantsOf("a")).containsExactly("a");
    }

    @Test
    @DisplayName("stays bounded however awkward the answer")
    void staysBounded() {
        String awkward = "the co-operative micro-organisms of the harbour centre theatre programme";

        assertThat(AnswerEquivalence.variantsOf(ObjectiveGrader.normalize(awkward)))
                .hasSizeLessThanOrEqualTo(32)
                .isNotEmpty();
    }

    @Test
    @DisplayName("the rules carry a version, because they decide marks")
    void carriesAVersion() {
        assertThat(AnswerEquivalence.VERSION).isEqualTo(1);
    }
}
