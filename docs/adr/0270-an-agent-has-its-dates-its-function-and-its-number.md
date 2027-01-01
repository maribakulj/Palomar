# 0270 — An agent has its dates, its function and its number in every document format

- Status: Accepted
- Date: 2027-01-01
- Amends: [ADR 0224](./0224-dublin-core-names-who-the-bnf-s-names.md),
  [ADR 0104](./0104-an-intermarc-record-s-agents-are-its-headings.md) (point 3: a 703 is a provenance)

## Context

The dates of a life were lost in Dublin Core and MODS, the authority number in
MODS, and a function with no MARC relator in MODS and MARC 21 (40 % of the
functions of INTERMARC).

## Decision

1. **Dates.** MODS has `namePart type="date"`. Dublin Core writes them after
   the name, as the BnF's does: `Boll, André (1896-1983)`.
2. **Functions.** One that a MARC relator says is written as that relator. Any
   other is written by the name the BnF's own list gives it
   (`vocab/functions.edn`): MODS `roleTerm type="text"`, MARC 21 `$e`. A code that no list
   Palomar has names is that code in MODS, with the list it is a code of: `roleTerm
   type="code" authority="intermarc"`, whose `authorityURI` is the vocabulary the BnF
   publishes its functions in as data, `http://data.bnf.fr/vocabulary/roles/`, or
   `authority="unimarc"`. The Library of Congress's list of sources has no code for
   either, and a URI of the function itself is not written: that each exists was
   not verified. MARC 21 declares it: `$4` takes a code of MARC's list or a URI.
3. **Numbers.** MODS has `nameIdentifier type="local"` with the organization's code in
   front, `(FrPBN)12345678`, as MARC 21 `$0`. A number of a record of the BnF's has
   a URI too, `valueURI="http://catalogue.bnf.fr/ark:/12148/cb…"`, on the name and on
   the subject, on the element of a compound subject when the number is that element's.
   It is a derivation and no invention: the ARK of the catalogue is `cb`, the
   number and a check character of the NOID algorithm, which that number alone
   determines. It is exact on the 1375 bibliographic records of the acceptance set, each
   of which gives both (001, 003), and on the 380 authority records of the fixtures.
   It is written for no other organization's number.
4. **Participants.** An INTERMARC 703 or 713 of the function `0920`,
   *Participant*, is a contributor. The BnF converts each of the 12 of the
   acceptance records to a UNIMARC 702 or 712 `460`, and Dublin Core has them as
   `Participant`; they speak in the recording described. A 703 or 713 of any
   other function, or of none, stays a copy's. UNIMARC's 703 and 713
   (`320`, `390`) are always that.
5. **The agents of one copy.** A former owner, a donor, a binder (INTERMARC 4010 to
   4990, a 703 or 713; UNIMARC `390`, `320`, `110`) is said as what it is, and never as
   an agent of the resource: Dublin Core, as the BnF's own, has the description `Ancien possesseur :
   Côte, Claudius (1881-1956)`; MODS a note of the copy
   (`location/holdingSimple/copyInformation/note`); RDF and Linked Art a text about the
   resource of the type Provenance Statement (Getty AAT 300435438); MARC 21 an added
   entry with its relator (`fmo`, `dnr`, `bnd`) and, in `$5`, the institution whose copy it
   is. INTERMARC's 4030 is a former owner, as the BnF converts it to `390`. A function of
   no known name is `Intervenant sur l'exemplaire`. One entered as the main entry is no
   creator.
6. **What the library holds** (INTERMARC 393 `$a`, 385) is a note of it: a 500 of `$5`,
   a MODS note of the copy. The conditions of access (UNIMARC 371) are a 506 and an
   `accessCondition`. The codes of a 393 `$c` have no published meaning and are
   declared.
7. **The audit** (`fidelity.wording`) holds each of them against the field of the
   agent of that name.

## Consequences

Two agents of one name and different dates are told apart in Dublin Core. The
number of an element of a compound subject stays declared in MARC 21, whose `$0` is
the number of the heading (ADR 0230).
