# Why parts of this code look the way they do

The backend was ported from ASP.NET Core to Spring Boot, and the .NET host has
since been removed. Most of it translated directly. This is the part that did
not.

These are not stylistic leftovers. Content hashes, derived import ids and admin
password hashes were all written by the .NET host and are still in the database;
reproducing how .NET computed them is what keeps existing attempts tied to the
material they were sat against, existing imports matching instead of duplicating,
and existing administrators able to log in.

Each is pinned by a test. If one of those tests fails, the reason is here — and
the fix is almost never to change the expected value.

## Guid ordering is unsigned in .NET and signed in Java

`Guid.CompareTo` casts each field to `uint` before comparing, which comes out the
same as comparing the sixteen bytes big-endian — the order the hex spelling
reads in. `UUID.compareTo` compares the two halves as *signed* longs, so every id
whose first byte is `0x80` or above sorts before all the others instead of after.

This matters because the content hash orders question groups by id. Real exam
content hashed differently under the two orderings.

`DotNetGuidOrder`, pinned by `DotNetGuidOrderTests` and by
`CatalogContentHashCompatibilityTests`, which recomputes the hash of five real
published versions and compares it to what the .NET host stored.

## .NET escapes more JSON than JSON requires

`Utf8JsonWriter`'s default encoder escapes eight ASCII characters that no JSON
library escapes on its own — `"` `&` `'` `+` `<` `>` `` ` `` and `\` — plus every
character above `0x7E`, in **uppercase** hex. Control characters take the short
forms (`\n`, `\t`, `\b`, `\f`, `\r`), and numbers are copied verbatim: `2.50`
stays `2.50`.

The content hash is taken over canonicalised JSON, so this decides the hash.
Thirteen question groups in the current content hold non-ASCII characters and
thirty-nine questions hold characters in that escape set, so it was not
hypothetical.

`JsonCanonicalizer`. The escape table was not guessed: it was read off the .NET
implementation by running every ASCII character through it.

## Guid byte arrays are mixed-endian in .NET

`Guid.ToByteArray` writes the first three fields little-endian — a leftover of
the Windows GUID struct — and `new Guid(byte[])` reads them back the same way.
Java treats the sixteen bytes as big-endian throughout.

Import derives ids by hashing a namespace Guid together with a name, so doing
this the Java way would derive different ids for the same source, and
re-importing existing content would create a second copy instead of matching the
first.

`DeterministicId`, pinned by `DeterministicIdTests` against ids that two real
imported exams actually carry.

## Decimal division keeps the scale it needs, and no more

`14m / 2m` is `7` in .NET, not `7.0`. `BigDecimal.divide` with a forced scale
gives `7.0`. The Writing band is computed this way and lands in a document the
report hands to the client verbatim, so the spelling is part of the response.

`WritingSubmission.roundToHalfBand`, pinned by `WritingBandRoundingTests`.

## Two things Spring does that .NET does not

Neither is a .NET compatibility problem; both are Java defaults that quietly
removed a guarantee the platform depends on, and both were found by comparing
against the .NET host rather than by reading the code.

**`save` merges when the id is assigned.** Spring Data decides between an insert
and a merge by asking whether the entity is new, and its answer for an entity
with an id already set is "no". An import whose derived ids collided with an
existing exam therefore reassigned that exam's rows to the new one instead of
failing on the primary key. Measured on the collision, the first exam went from
three parts to one, silently. The entities now implement `Persistable` and say
they are new when they are.

**`@Transactional` does nothing on a self-invoked method.** Spring's proxy does
not see a call a bean makes to itself, so the annotation on the method holding
`SELECT … FOR UPDATE` had no effect and the row lock was released immediately.
Four concurrent submits all succeeded. `AttemptService` and
`AttemptBufferFlusher` now open those transactions explicitly with
`TransactionTemplate`.

## What still holds the line now that the .NET host is gone

Nothing can be compared against it any more, so the tests are the record:

- `CatalogContentHashCompatibilityTests` recomputes the content hash for five
  real published versions and compares it to the hash the .NET host stored. The
  fixture, `catalog-dotnet-fixture.sql`, is a copy of a live .NET database.
- `CatalogSeedPostgreSqlIntegrationTests` reproduces both hashes of the seeded
  exam, including the legacy version's own simpler hash function.
- `DeterministicIdTests` checks derived ids against ids two real imported exams
  actually carry.
- `AdminPasswordHasherTests` verifies a PBKDF2 hash taken from a live database.
- `WritingBandRoundingTests` pins the band spelling, `7` and not `7.0`.

If content ever needs re-hashing deliberately, that is a migration with a
decision behind it, not a test to update.
