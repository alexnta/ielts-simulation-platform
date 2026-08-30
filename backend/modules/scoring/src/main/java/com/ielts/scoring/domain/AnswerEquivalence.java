package com.ielts.scoring.domain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The variants of a written answer that mean the same thing.
 *
 * <p>A Cambridge answer key prints optional words in brackets — {@code (the)
 * harbour}, {@code (a) doctor} — and alternatives with a slash. That convention
 * does not survive being flattened into a string, so before this every variant
 * had to be listed by hand in the key, and of the answers currently published
 * 430 of 446 carry exactly one. A candidate who wrote "the harbour" against a key
 * that says "harbour" lost a mark they had earned, and nothing in the platform
 * would ever have shown that it happened.
 *
 * <p>What is here is only what a marker actually accepts. Spelling mistakes stay
 * wrong, a singular is not a plural, and a different word is a different word —
 * being lenient would be its own failure, because a band that is easier to reach
 * than the real one is not a practice estimate of anything.
 *
 * <p>Versioned, because it decides marks: {@link #VERSION} changes whenever the
 * rules do, and a change needs the same review as a band table.
 *
 * <h2>Version 1</h2>
 * <ol>
 *   <li>Typographic punctuation folds to ASCII. A curly apostrophe is the same
 *       character as a straight one; which one arrives depends on the keyboard.</li>
 *   <li>Surrounding punctuation is dropped, so a trailing full stop is not an error.</li>
 *   <li>A leading {@code the}, {@code a} or {@code an} is optional, which is what
 *       the brackets in a printed key mean. Never to nothing: an answer that is
 *       itself an article stays itself.</li>
 *   <li>A hyphen may be a hyphen, a space, or nothing: {@code orang-utan},
 *       {@code orang utan}, {@code orangutan}.</li>
 *   <li>British and American spellings of the same word are the same answer,
 *       from a fixed list rather than a rule. {@code -ise} to {@code -ize} as a
 *       blanket rule would accept "surprize", which is a misspelling and should
 *       cost the mark; a list cannot do that. Anything not on it still has to be
 *       listed in the key.</li>
 * </ol>
 */
public final class AnswerEquivalence {

    /** Bumped whenever the rules below change. A change to these changes marks. */
    public static final int VERSION = 1;

    /**
     * A written answer is a few words, so the variants of one are a handful. The
     * cap is only there so a pathological key cannot make grading expensive.
     */
    private static final int MAX_VARIANTS = 32;

    private static final Set<String> OPTIONAL_LEADING_WORDS = Set.of("the", "a", "an");

    /**
     * Same word, two dialects. A list rather than a rule, and only pairs that mean
     * the same thing wherever they appear as an answer — no {@code -ise}/{@code -ize}
     * rule, because "surprise" and "exercise" are spelled that way in both and the
     * rule would accept a misspelling of them.
     */
    private static final Map<String, String> DIALECT_PAIRS = Map.ofEntries(
            Map.entry("colour", "color"),
            Map.entry("favour", "favor"),
            Map.entry("favourite", "favorite"),
            Map.entry("flavour", "flavor"),
            Map.entry("harbour", "harbor"),
            Map.entry("honour", "honor"),
            Map.entry("humour", "humor"),
            Map.entry("labour", "labor"),
            Map.entry("neighbour", "neighbor"),
            Map.entry("behaviour", "behavior"),
            Map.entry("odour", "odor"),
            Map.entry("rumour", "rumor"),
            Map.entry("vapour", "vapor"),
            Map.entry("vigour", "vigor"),
            Map.entry("armour", "armor"),
            Map.entry("endeavour", "endeavor"),
            Map.entry("splendour", "splendor"),
            Map.entry("tumour", "tumor"),
            Map.entry("centre", "center"),
            Map.entry("metre", "meter"),
            Map.entry("litre", "liter"),
            Map.entry("theatre", "theater"),
            Map.entry("fibre", "fiber"),
            Map.entry("organise", "organize"),
            Map.entry("organisation", "organization"),
            Map.entry("realise", "realize"),
            Map.entry("recognise", "recognize"),
            Map.entry("apologise", "apologize"),
            Map.entry("criticise", "criticize"),
            Map.entry("emphasise", "emphasize"),
            Map.entry("minimise", "minimize"),
            Map.entry("maximise", "maximize"),
            Map.entry("specialise", "specialize"),
            Map.entry("standardise", "standardize"),
            Map.entry("summarise", "summarize"),
            Map.entry("analyse", "analyze"),
            Map.entry("paralyse", "paralyze"),
            Map.entry("travelled", "traveled"),
            Map.entry("travelling", "traveling"),
            Map.entry("cancelled", "canceled"),
            Map.entry("labelled", "labeled"),
            Map.entry("modelling", "modeling"),
            Map.entry("jewellery", "jewelry"),
            Map.entry("defence", "defense"),
            Map.entry("licence", "license"),
            Map.entry("offence", "offense"),
            Map.entry("practise", "practice"),
            Map.entry("programme", "program"),
            Map.entry("catalogue", "catalog"),
            Map.entry("dialogue", "dialog"),
            Map.entry("aluminium", "aluminum"),
            Map.entry("grey", "gray"),
            Map.entry("tyre", "tire"),
            Map.entry("kerb", "curb"),
            Map.entry("plough", "plow"),
            Map.entry("mould", "mold"),
            Map.entry("moustache", "mustache"),
            Map.entry("pyjamas", "pajamas"),
            Map.entry("sceptical", "skeptical"),
            Map.entry("storey", "story"),
            Map.entry("draught", "draft"),
            Map.entry("aeroplane", "airplane"),
            Map.entry("maths", "math"),
            Map.entry("cheque", "check"),
            Map.entry("sulphur", "sulfur"),
            Map.entry("manoeuvre", "maneuver"),
            Map.entry("archaeology", "archeology"),
            Map.entry("foetus", "fetus"));

    /** Both directions, built once from the pairs above. */
    private static final Map<String, String> DIALECT_LOOKUP = buildDialectLookup();

    private AnswerEquivalence() {
    }

    /**
     * Every spelling of one answer that means the same answer. Compared as sets on
     * both sides, so "the harbour" matches a key of "harbour" and "harbour"
     * matches a key of "the harbour" — a key does not have to have anticipated
     * which way round the candidate would write it.
     */
    public static Set<String> variantsOf(String normalized) {
        Set<String> variants = new LinkedHashSet<>();
        String base = stripSurroundingPunctuation(foldPunctuation(normalized));
        if (base.isEmpty()) {
            variants.add(normalized);
            return variants;
        }

        variants.add(base);
        addAll(variants, withoutLeadingArticle(base));
        addAll(variants, expand(variants, AnswerEquivalence::hyphenVariants));
        addAll(variants, expand(variants, AnswerEquivalence::dialectVariants));
        return variants;
    }

    /** Whether two written answers are the same answer. */
    public static boolean matches(String normalizedCandidate, String normalizedAccepted) {
        Set<String> accepted = variantsOf(normalizedAccepted);
        for (String variant : variantsOf(normalizedCandidate)) {
            if (accepted.contains(variant)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> expand(Set<String> current, java.util.function.Function<String, List<String>> rule) {
        List<String> produced = new ArrayList<>();
        for (String value : List.copyOf(current)) {
            produced.addAll(rule.apply(value));
        }
        return produced;
    }

    private static void addAll(Set<String> variants, List<String> produced) {
        for (String value : produced) {
            if (variants.size() >= MAX_VARIANTS) {
                return;
            }
            if (!value.isEmpty()) {
                variants.add(value);
            }
        }
    }

    private static void addAll(Set<String> variants, String produced) {
        if (produced != null && !produced.isEmpty() && variants.size() < MAX_VARIANTS) {
            variants.add(produced);
        }
    }

    /** Curly quotes and dashes are the same characters as their ASCII forms. */
    private static String foldPunctuation(String value) {
        StringBuilder folded = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            folded.append(switch (character) {
                case '‘', '’', 'ʼ' -> '\'';
                case '“', '”' -> '"';
                case '‐', '‑', '‒', '–', '—', '−' -> '-';
                case ' ' -> ' ';
                default -> character;
            });
        }
        return folded.toString().trim();
    }

    /** A trailing full stop is not a wrong answer. */
    private static String stripSurroundingPunctuation(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isTrimmablePunctuation(value.charAt(start))) {
            start++;
        }
        while (end > start && isTrimmablePunctuation(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    private static boolean isTrimmablePunctuation(char character) {
        return ".,;:!?\"".indexOf(character) >= 0;
    }

    /**
     * What the brackets in a printed key mean. Never reduces an answer to nothing:
     * a question whose answer is "a" keeps it.
     */
    private static String withoutLeadingArticle(String value) {
        int space = value.indexOf(' ');
        if (space <= 0) {
            return null;
        }

        String first = value.substring(0, space);
        return OPTIONAL_LEADING_WORDS.contains(first) ? value.substring(space + 1).trim() : null;
    }

    private static List<String> hyphenVariants(String value) {
        if (value.indexOf('-') < 0) {
            return List.of();
        }

        String spaced = collapse(value.replace('-', ' '));
        String joined = value.replace("-", "");
        return joined.isEmpty() ? List.of(spaced) : List.of(spaced, joined);
    }

    private static List<String> dialectVariants(String value) {
        String[] words = value.split(" ");
        boolean changed = false;
        for (int index = 0; index < words.length; index++) {
            String other = DIALECT_LOOKUP.get(words[index]);
            if (other != null) {
                words[index] = other;
                changed = true;
            }
        }
        return changed ? List.of(String.join(" ", words)) : List.of();
    }

    private static String collapse(String value) {
        return String.join(" ", value.trim().split("\\s+")).trim();
    }

    private static Map<String, String> buildDialectLookup() {
        Map<String, String> lookup = new java.util.HashMap<>(DIALECT_PAIRS.size() * 2);
        DIALECT_PAIRS.forEach((british, american) -> {
            lookup.put(british.toLowerCase(Locale.ROOT), american.toLowerCase(Locale.ROOT));
            lookup.put(american.toLowerCase(Locale.ROOT), british.toLowerCase(Locale.ROOT));
        });
        return Map.copyOf(lookup);
    }
}
