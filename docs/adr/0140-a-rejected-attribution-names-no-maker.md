# 0140 — A rejected attribution names no maker

- Status: Accepted
- Date: 2026-12-26
- Amends: the LIDO attribution qualifiers (post-audit 8, K2; lot M7)

## Context

A LIDO actor's `attributionQualifierActor` says what the source holds of
the actor's part in the making. Palomar reads it against
`resources/palomar/vocab/lido/attribution-qualifiers.edn`. A qualifier no
concept names leaves the actor's roles to decide.

The V9 control lot, which is now development data, showed that some
qualifiers were read wrongly. All 68 distinct qualifiers of the three
LIDO sources were then read one by one. Four errors were found:

- **A rejected attribution made the actor the maker.** The Städel writes
  "nach schriftlicher Mitteilung UND abgelehnt" ("by written note, and
  declined"), and the same with "Literatur" or "Passepartoutnotiz". The
  source states the attribution only to reject it. No concept named
  these, so the actor's role (draughtsman) made them the maker. The
  Städel's object 3084z was written in every target as made by Rembrandt.
- **An attribution based on a note read as an influence.** In "nach
  Passepartoutnotiz" ("according to a note on the mount"), `nach` names
  the attribution's source, not a work the object follows. The CRM view
  stated `P15_was_influenced_by` for an actor the source names as the
  maker.
- **An alternative attribution named the maker.** "alternativ" was read
  as no concept, so the actor was a stated maker.
- **A succession was not a related hand.** "succession" was read as no
  concept, so the actor was a stated maker. "Nachfolge" was already
  read as a related hand.

## Decision

- `:attribution/former` now covers an attribution the source rejects:
  rejected, declined, abgelehnt, verworfen, rejeté(e), écarté(e). Such an
  actor is handled like a former attribution: superseded, not the maker,
  and written in no target as one.
- After `nach`, a word that names where the attribution comes from
  (Passepartout…, Notiz…, Vermerk, Aufschrift, Beschriftung, Inschrift,
  Signatur) is not an influence. It joins the words already listed:
  schriftlich, mündlich, Angabe, Auskunft, Mitteilung, Literatur, Quelle,
  Information.
- "alternativ…" and "alternatively" are an uncertain attribution: a
  proposed maker, not a stated one.
- "succession" is a related hand.

## Consequences

- Every target changes for objects whose qualifiers say this: their
  makers, influences and proposals are now what the source says.
- A qualifier no concept names still leaves the roles to decide. "and",
  "accredited", "gesichert" and "by note on mount" are read this way.
- Tests: `palomar.rejected-attribution-test`, and
  `palomar.plugins.lido-test` (`an-attribution-qualifier-says-who-made-it`).
