/**
 * Short summaries of what each Writing band asks for, per criterion.
 *
 * These are paraphrases written for this console, not the official public band
 * descriptors: the published wording is Cambridge's and is not reproduced here.
 * They exist so two markers reach for the same band for the same paper, which is
 * the thing a dropdown of numbers on its own does not help with at all.
 *
 * Only 4 to 9 are described. Below 4 the distinctions stop being useful to a
 * marker working through a practice paper, and a band that low is a judgement
 * about whether the response exists rather than about its qualities.
 */
export type CriterionKey =
  | 'taskAchievement'
  | 'coherenceCohesion'
  | 'lexicalResource'
  | 'grammaticalRange'

type Descriptors = Record<CriterionKey, Record<number, string>>

export const bandDescriptors: Descriptors = {
  taskAchievement: {
    9: 'Every part of the task is covered fully; the position is clear throughout and ideas are developed and well supported.',
    8: 'The task is covered sufficiently; the position is clear and well developed, with only occasional omissions.',
    7: 'All parts are addressed, though some more than others; the position is clear but development is uneven.',
    6: 'All parts are addressed, but unevenly; the position is present yet conclusions can be unclear or repetitive.',
    5: 'The task is addressed only partly; the format may be inappropriate and the position is unclear or not sustained.',
    4: 'The response is tangential, or the format is wrong; the position is hard to identify and ideas are barely developed.',
  },
  coherenceCohesion: {
    9: 'Cohesion is used so naturally it goes unnoticed; paragraphing is skilful.',
    8: 'Information is sequenced logically; cohesion is managed well, with only occasional lapses.',
    7: 'Ideas are organised with clear progression; cohesive devices are used well, if sometimes over- or under-used.',
    6: 'Information is arranged coherently overall; cohesion is used but can be faulty or mechanical, and paragraphing is not always logical.',
    5: 'Organisation is present but not fully logical; cohesion is inadequate, repetitive or inaccurate, and paragraphing may be missing.',
    4: 'Ideas are presented without clear progression; cohesion is confusing or absent.',
  },
  lexicalResource: {
    9: 'Vocabulary is wide, natural and precise, with only slips a native writer would also make.',
    8: 'Vocabulary is wide and used fluently; occasional inaccuracy in word choice or collocation.',
    7: 'Vocabulary is flexible enough for some precision and less common items appear, with some errors in choice or form.',
    6: 'Vocabulary is adequate for the task; some errors in choice, spelling or word formation, but meaning is clear.',
    5: 'Vocabulary is limited but minimally adequate; errors may cause difficulty for the reader.',
    4: 'Vocabulary is basic and often repeated; errors in word form may make meaning hard to follow.',
  },
  grammaticalRange: {
    9: 'A full range of structures used accurately and naturally; errors are rare.',
    8: 'A wide range of structures; the majority of sentences are error free.',
    7: 'A variety of complex structures; frequent error-free sentences with good control.',
    6: 'A mix of simple and complex forms; errors occur but rarely obstruct meaning.',
    5: 'Limited range with repeated structures; frequent errors that can cause the reader difficulty.',
    4: 'Very limited range; subordinate clauses are rare and errors are frequent enough to distort meaning.',
  },
}

/** The nearest described band at or below the mark, so half bands still say something. */
export function describeBand(criterion: CriterionKey, band: number): string | null {
  const described = bandDescriptors[criterion]
  for (let candidate = Math.floor(band); candidate >= 4; candidate--) {
    const text = described[candidate]
    if (text) {
      return candidate === band ? text : `Between bands. Band ${candidate}: ${text}`
    }
  }
  return null
}
