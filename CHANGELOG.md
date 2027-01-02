# Changelog

All notable changes to Palomar are recorded in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

The version line for an unreleased work-in-progress is `[Unreleased]`. When a
release is cut, that section is renamed to the version and date and a fresh
`[Unreleased]` section is opened above it.

## [Unreleased]

The pre-1.0 development line. The Sprint 0–6 substrate and the rich-pivot
work packages WP-0…WP-8 are landed (seven spokes → the LRMoo pivot → ten
targets, loss-aware; conformance; streaming; the full CLI). WP-9
(hardening + release) is in progress; see `docs/roadmap-v1.md`.

### Added

- **A code is never shown as a word** (ADR 0310): `Langue de l'original : hébreu`, not `heb`; `Italie`, not
  `IT`. A code with no name is left out, and declared; that of a function classifies its agent in Linked
  Art by the MARC relator that says the same (`2080`, costume designer), or as an identifier.
- **An agent assigned to a resource in Linked Art is classified by its function** (ADR 0311). **Breaking:**
  `assigned_property` no longer holds the function.
- **The number of a multimedia item without sound is no sound recording's, and a 490 with its 830 says it
  is traced** (ADR 0312).
- **An element is written once** (ADR 0313) in Dublin Core, MODS, MARC 21 and Linked Art.
- **A phrase of an imprint is no name** (ADR 0295): `impr. en Espagne` and `Lyon chez Brunet` are
  transcribed, and declared; a plain name, in lower case or in any script (`Iwanami shoten`, `서울`), is a
  Place or an actor of the graph and of Linked Art. **Breaking:** the graph has other places
  and actors of imprints.
- **A uniform title is the main entry where no name is** (ADR 0312): **Breaking:** MARC 21 has a 130, and a 245
  with first indicator 1, where it had a 240. An arrangement is `$o`; an 856 has the access
  method of its source.
- **An access point of Linked Art is a URI** (ADR 0311); a thing the record calls an object is a
  `HumanMadeObject`, whatever it bears (ADR 0271).
- **A code says what its list says** (ADR 0296): the surveys of a map, the review of a book (520 with first
  indicator 1), the type of a date, the list of a genre, a technique, and 37 more functions
  by name.
- **An annotator of a copy is of the copy** in UNIMARC too, and the body that drew a map none heads
  is its creator (ADR 0297).
- **A wrong ISBN is said to be wrong in every target**, and the years of a coin before our
  era are no longer years of ours (ADR 0298).
- **The audit holds the kind of a text** (ADR 0299), and not its words only.
- **An id does not depend on the printer's options of the caller**: with a `*print-length*` set, as
  many a REPL has, two entities could take one id.
- **MARC 21 has records it refused** (ADR 0290): a recording with no content type, a UNIMARC record
  whose label is blank and whose coded fields say what it is. An updated Web site
  is an integrating resource, no serial.
- **Linked Art gives the dates of a life** (ADR 0292), in a text beside the activity
  that names the person.
- **A 703 of an author is a contributor in INTERMARC too** (ADR 0291), a body of no stated form as a
  subject is a 653 and no 610 with a blank indicator, and a meeting entered under a body is that
  body's, in a 110 or a 710 (ADR 0293). **Breaking:** these people are
  agents of the graph, and no provenance.
- **The function of a meeting is the `$j` of its 711** and no longer its `$e`, a subordinate
  unit; the titles a UNIMARC 464 lists are contents, and an INTERMARC 255 `$e` is a
  numbering (ADR 0294).
- **A body is named with what tells it from another** (ADR 0280): `Geological survey
  (Etats-Unis)`, `Conseil d'État (13..-1791)`. A meeting has its number, its date and its
  place (MARC 21 111 and 711, MODS `conference`). An agent of a copy is named whole
  (`Louis XIV, roi de France`), and a UNIMARC 703 of a scenarist is a contributor.
  Most bodies that were a 720 have a 710. **Breaking:** the name of such a body, and
  the nodes of the graph made from it, change.
- **A concept is its list and its number** (ADR 0281): `Europe` of RAMEAU and `Europe`
  of FAST are two nodes, where one had both lists. MARC 21 names the lists the
  Library of Congress codes (`fast`, `gnd`, `swd`, `sears`, `frtav`), by their titles. The
  mark of a former catalogue follows its term. **Breaking:** the IRI of a subject
  with a list or a number changes.
- **An ISNI is the `$1` of its agent in MARC 21**, as its address, and 48 functions have
  their names (ADR 0282).
- **What MARC 21 has once is written once** (ADR 0283): a second uniform title is a
  730, the unknown status of a monograph is no serial's, and who made another title
  is said in a 500.
- **A loss names the field of its source** (ADR 0284): the report counts a loss of a
  canonical value under the source's own subfield too (`intermarc/f041_a`). The audit of
  Dublin Core, MODS and Linked Art no longer takes a value for written because another
  field has the same.
- **The uniform title of an anonymous classic or a sacred text** (INTERMARC 141, 741) is in
  every target (ADR 0285).
- **The codes of the audiovisual catalogue and of the reviews of children's books are
  written as their terms** (ADR 0286): `chanson`, `À partir de 9 ans`. A 649 keeps its
  second part, and a bookseller's class is an index term.
- **Who wrote the words of a score is no longer a maker of the Work** (ADR 0287). The binding said
  after a wrong ISBN is the right one's, a transcribed title is in no brackets, and a value that
  ends with a space is said once. **Breaking:** the IRI of such a Work changes.
- **About forty more subfields of the BnF's records are written** (ADR 0288): links to parents,
  supplements, other editions and reproductions, incipits, watermarks, the state of a print,
  the transcribed imprint of an old book. The others are declared, each by its name.
- **MARC 21 has the instruments of a piece in 048** and a responsibility in another script
  in 880 (ADR 0289). The function of a meeting is in the `$j` of its 711, not in `$e`.
- **The 005 of MARC 21 can be supplied** (ADR 0246): `--transaction-time
  2027-01-01T12:00:00`, `:transaction-time` in the library, for `convert`, `report`
  and `audit`. It is written in the records whose source has none. Without it the
  loss report says that the mandatory 005 is not written. The clock is never read.
- **The other titles, the links, the class marks and the agents of a BnF record
  say what they are** (ADR 0255 to 0259, 0270). A title the cataloguer made is
  bracketed, or `supplied` in MODS. `[sans réf.]` is no number. Each element of a
  uniform title has its MARC 21 subfield. Parallel, variant and form titles,
  related resources, Dewey and UDC marks are written with their type; a part of
  one alone in its field is declared. Dublin Core
  and MODS have the dates of a life; MODS has authority numbers, and the
  functions no MARC relator says, by their names. The participants of an INTERMARC
  703 or 713 are contributors.
- **Props, costumes and medals are objects, and performances are activities** in
  RDF and Linked Art (ADR 0271, 0272): an E22 and an E7, `HumanMadeObject` and
  `Activity`. The 120 performances of the acceptance records are no longer
  refused. **Breaking:** the IRI of such a resource is no longer an F3's.
- **A field is read in its order** (ADR 0275). Each title of a field keeps its own
  subtitle, each number its own qualifier. A wrong number is a MARC 21 `020 $z` and
  `invalid="yes"` in MODS. An actor is stated only with a name: `distribué en France
  par …` is transcribed. `Dokeo +` keeps its sign. The audit reads the fields again with
  tables of its own. **Breaking:** the IRIs made from such a name change.
- **Coded dates are kept as they are coded** (ADR 0276): `18??`, `1928-192?`, in every
  target. The year of a copyright (INTERMARC 260 `$i`) is read.
- **More fields of the BnF's records are read** (ADR 0277, 0279): theses (MARC 21 502,
  read and written), originals, provenance, old imprints, filming, coins, credits and
  durations of tracks, prices, survey dates, and the coded scale and coordinates of maps
  (MARC 21 034).
- **The making of an object is an E12 Production**, `produced_by` in Linked Art, with its time,
  place and makers (ADR 0278).
- **The type of a resource is said by its codes** (ADR 0274): MODS has a
  `typeOfResource`, RDF and Linked Art the content, when no designation says it.
  A trade mark is a description in Dublin Core and a note, `Marque : …`, in
  MARC 21 (ADR 0273).
- **What was declared lost and can be said truly is said** (ADR 0192, 0198, 0248, 0259,
  0270, 0272 to 0274). Former owners, donors and binders are named as such, of the copy.
  The language of an original, of a performance or of a prop, the country and the period
  a record codes, the number of a part and the label of a number are texts about the
  resource in RDF and Linked Art. Dublin Core has class marks with their scheme, uniform
  titles and copyright dates that say they are, and the coded type. MODS has the codes
  of the functions no list names, and the ARK of each BnF authority record, computed from its
  number. INTERMARC 385 and 393 and UNIMARC 371 are read. **Breaking:** a class mark
  of the BnF's own scheme is a MARC 21 500 and no longer an 084 without `$2`.
  The graph says in words a uniform title that no stated work has, Dublin Core what a
  variant title is. The filing mark `*` is no text in the title of a link, and the
  language of a collective title is `$l` of 243.

- **A year is of what its mark says** (ADR 0250). `1976 (printemps)`, `1998
  (Paris)` and `c. 1850` were copyright dates; `D.L. 1998` and `imp. 1888`
  publication dates. The marks are now a table of whole words. A statement of
  two agents in one subfield (`Le Seuil, diff. Belin`) makes no agent of that name.
- **An agent whose name a curator took out of force is gone** from every target,
  with its function and its dates; a corrected name is the one MARC 21 writes
  (ADR 0251).
- **The audit has tables of its own** for dates, names, numbers, subjects,
  contents and functions (ADR 0252): a fault of reading that the exporters share
  is refused. It no longer refuses a MARC 21 521 of its source's indicator, nor a
  260 with `$b` and `$f`.
- **Every subfield that is read is written or declared** (ADR 0253): INTERMARC
  309, 321, 331 and UNIMARC 321, 464 without `$a` are notes; a 650 of `$x` alone, the
  subdivisions of a 653 or a UNIMARC 610, an invalid code in an 041 and the parts of an
  INTERMARC 265 are declared. An INTERMARC record whose first 245 has no title
  takes the next. A second MARC 21 245 is no longer also declared lost. Punctuation
  alone is no value. A film without 336 is no longer a text by its 100.
- **No record takes minutes** (ADR 0254): 300 publication fields in Linked Art
  took 21 seconds, a run of 20,000 spaces minutes; now a few seconds.
- **The reading, the writing and the audit agree on what a BnF record says**
  (ADR 0114, 0137, 0197, 0201, 0252, 0254, 0255, 0258). `audit` has the verdict of
  `convert --guard` for every target. INTERMARC manuscripts of music and maps, and made
  objects, are produced and not published. Two names, or two dates, that share a value are
  each of their own field. In MARC 21, a former title has its ISSN in `$x`, a related
  resource its date in `$d`, a linking entry the first indicator of its source, a
  supplied title one pair of brackets; a 243 is not repeated. A UNIMARC 462 or 463 of no
  stated direction is a 787. `s.n.` in a name field is no agent. A native value corrected
  or rejected is so in every statement and joined text that holds it. The audit
  refuses a transcribed title marked as supplied and a performance of another agent, and
  no longer a supplied title that begins as the uniform title. 500 agents take seconds.
- **A MARC 21 record of the BnF follows the conventions of the format** (ADR 0245
  to 0249). Its 001 is its own number, its 003 `FrPBN`, its ARK an 024 of `$2
  ark`; authority numbers are `(FrPBN)…`; a 040 says who catalogued it, a 005 is
  written only when the source has one. A person's life dates are in `$d`. A
  title's filing indicator is always a digit, and one that may begin with an article is
  declared. Headings of the authority file leave 720 for 100 and 700;
  the BnF's UNIMARC 71X indicators are no longer taken for the form of a name
  (`The Beatles` was a jurisdiction). ISBNs have no hyphen. A MARC 21 source
  keeps its 005 and its 040.
  **Breaking:** the 001 of a converted BnF record is no longer its ARK, and its
  numbers are no longer in 035.
- **What a BnF record says of its publisher, its dates and its marks**
  (ADR 0240 to 0244). A performance is described in a MODS `venue` note and a
  Dublin Core description, and is published nowhere. A trade mark (INTERMARC
  723, UNIMARC 716) is a text about the resource, no body. A record with no
  imprint is dated and placed by its 008 or its 100 and 102. Each of several
  publishers keeps its own place. A serial of no title proper has its key
  title. INTERMARC's publisher headings (72X, 73X) reach Dublin Core, MODS and
  MARC 21, with a MARC relator where the BnF's conversion establishes it.
- **An imprint is called what its record says it is** in RDF and Linked Art: a
  manuscript's is a "Production Statement", one of several possible events an
  "Imprint Statement", no longer a "Publication Statement" (ADR 0243).
- **Every Linked Art document validates** against the published JSON Schema of
  its class (ADR 0243). The publication of a recording or a score is a
  statement; the work is `conceptually_part_of` or an `AttributeAssignment`,
  never `part_of`.

- **A gold file of records read by hand** (`test/fixtures/record-gold`): what the
  RDF view and Linked Art must and must not say of fifteen records, checked by a
  reader of its own.

- **The BnF's notes are read, each with its kind** (ADR 0233). The tracks of a
  recording (INTERMARC 331, UNIMARC 464), performers, places and dates of
  recording and performance, references, system requirements, frequency,
  audience and credits reach every target; MARC 21 writes and reads 310, 504,
  508, 521 and 538, MODS their elements. Of the 1968 INTERMARC note fields of
  the acceptance records 1909 are read, where 987 were. A note on a copy, or
  whose meaning is not established, is declared lost by its tag.
- **Series headings, hosts and INTERMARC's uniform titles** (ADR 0234).
  INTERMARC 290, 410, 450, 455, 460, 470, UNIMARC 410 and 461 are written as a
  MARC 21 830 and 773, a MODS `relatedItem`, and statements of the graph;
  INTERMARC 144 and 145 as a uniform title. `mul` is a language of the text.
- **INTERMARC's plate, ISMN and matrix numbers** (023, 024, 027) are read
  (ADR 0231).
- **MARC 21 writes the whole description** (ADR 0195, 0196, 0197). A record
  read from INTERMARC, UNIMARC or MARC 21 is written with its leader, its 008,
  its languages and countries (041, 044), its title (one 245, with its parts
  in their subfields), its edition, mathematical and music data, publication
  (260 or 264), physical description, numbering and series, each from what its
  source states, following the Library of Congress's UNIMARC to MARC 21
  specifications. An ISBN is an 020, an ISSN an 022, an EAN and an ISMN an 024
  of their type, a publisher's number an 028. A 6XX `$2` holds only a code of
  the Library of Congress's lists. INTERMARC types that were refused are read
  as the BnF converts them. The audit judges every new field by a table
  written from MARC 21.

- **Dublin Core and MODS write the areas of the description** (ADR 0192). A
  record of a MARC family is written with its subtitle and parts, publishers,
  languages, extent and series, and in MODS its places, responsibility,
  edition, scale, numbering and typed identifiers. What a target has no
  element for is declared lost part by part, from the table the writer uses.
  The fidelity audit checks each part in the element that is for it.
- **The RDF view and Linked Art say what the record describes** (ADR 0198). A
  MARC record's language is its Expression's; its subtitle, responsibility,
  edition, extent, series, scale and numbering are statements that refer to its
  Manifestation; a distribution and a manufacture are events of their own. The
  language of an original is declared lost. No id of an existing node changes.
- **Every named agent reaches the RDF view and Linked Art, in its function**
  (ADR 0199): a part in the creation, the publication or the manufacture, or
  an attribute assignment where the function claims no more. A person's dates
  are in the RDF view, a birth or a death only for a year given for certain.
- **Every value of a document is read or reported** (ADR 0205). One shared
  step, `palomar.plugins.unread`, makes each text and attribute a LIDO, EAD,
  EAC-CPF, IIIF or INTERMARC-NG reader did not read a named import loss.
- **IIIF input** (ADR 0206). FragmentSelectors and fragments of several
  dimensions are read as the region they are; a Collection, a Presentation 2
  manifest and any other JSON are refused; a JSON document is one value
  (`input/json-value`). Writing IIIF is guaranteed from IIIF only.
- **LIDO preferences and dates** (ADR 0206). `lido:pref` decides which name
  and title comes first; dates of activity are no birth and no death.
- **EAC-CPF** (ADR 0207). A lone death is a `046 $g`, never a birth; every
  `entityId` and `biogHist` is read; a record that marks no name authorized is
  reported.
- **EAD** (ADR 0207). A collector is no creator; what an item holds is a
  constituent of its Record; headings are not glued to notes; a date inside the
  title is read.
- **INTERMARC-NG** (ADR 0208). Described as the demonstration it is: it reports
  what it does not read, refuses several Manifestations, and no longer makes a
  translator the Work's creator or any id an ISNI.
- **The MARC 21 export keeps a ledger, and the audit checks it** (ADR 0168).
  For each fact of a record the exporter says where it wrote it or which loss
  accounts for it, in the pass that writes; the audit reads the document at
  that place, and no longer guesses which loss is about which value. The MARC
  21 retention figures are lower than before: a native value whose characters
  happen to be elsewhere in the output no longer counts as written.
- **The audit of an RDF view has its own terms** (ADR 0176). It no longer
  builds what it expects with the exporter's functions, so a term written for
  another, a note, an identifier or a type left out is flagged, also when the
  exporter declares it lost.
- **The MODS export keeps a ledger too** (ADR 0300). Its audit reads each
  element, with the attributes that say how to take it. MODS now types an ISBN
  or an ISSN whose qualifier is in the same subfield, and tells a person from a
  body of the same name.
- **MODS gives each class mark the edition and the scheme that follow it**, when one field has
  several, and every label of a variant title (ADR 0300).
- **MODS gives each printer of a field its own `originInfo`**, as it does each publisher, and a
  number given both as a barcode and as a publisher's of no stated kind the type of the barcode; MARC 21 has it
  in a 024 and in its 028; one that is a matrix number and an issue number is both in each (ADR 0300).
- **Two losses nobody declared are declared**, in every target (ADR 0300): a subfield of a
  UNIMARC 610 or a MARC 21 653 other than `$a`, and the control subfield `$w` of an
  INTERMARC 723.
- **The V1 perimeter** (ADR 0079). The conversions the V1 guarantees are
  those the campaign measures on real corpora: seven source formats
  (MARC21, UNIMARC, INTERMARC, MODS, Dublin Core, LIDO, IIIF, and OAI-PMH
  responses in them) to thirteen targets. `formats` lists them, a
  conversion outside them warns on stderr, and the run manifest records
  `:perimeter`. ADR 0079 also names the six classes of error (altered,
  misread, misattributed, invented, silently lost, invalid) and puts safety
  before loss.
- **A campaign that measures the fidelity audit on real data** (remediation
  2026-12-17, A1–A5, E1). `dev/campaign/` harvests eleven open corpora
  (BnF, Library of Congress, DNB, HAL, Städel, museum-digital, YCBA, IIIF;
  about 28 000 records, each corpus with its manifest of URLs, licence and
  digests), converts and audits every record to each target, checks the core
  elements with an oracle that reads the raw source without Palomar's code
  (`oracle.py`, lxml and rdflib), and scores the audit by mutating honest
  outputs (`mutate.clj`, 27 operators on six targets).
  `docs/eval/campaign-2026-12.md` sets the state before the remediation
  against the final one, on 14 624 records and thirteen targets: no export
  error, flagged records 4 878 -> 132, mutations caught 58.5% -> 95.3%, the
  creator in role in the published N-Triples 0% -> 67.7-98.7% from the MARC
  family. What is still missed is listed as a known limit.

- **A template and a disagreement guide for an independently annotated
  corpus** (remediation 2026-12, E3). `docs/eval/annotation/`: the protocol
  (two annotators who never built an engine, blind to every engine's
  output, across a library, a museum and archives; an adjudicator after
  both files are committed), the TSV template, and the guide's nine rules
  and five kinds of disagreement. `palomar.eval.annotation` reads a file,
  checks each row and compares two annotators (agreement by kind, Cohen's
  kappa, authority agreement). The annotation itself is human work, not
  done.

- **Curation decisions survive a re-import** (remediation 2026-12, E2; ADR
  0067). A decision is about a claim by its id, and an edit of the source
  record can change a local agent's id and so every claim's (ADR 0063,
  scenario B). `palomar.reimport/carry` (`api/carry-decisions`, `palomar
  carry-decisions <curated-ir> <reimported-ir>`) takes each decision of the
  curated record onto the re-import: kept by its claim's id, else
  re-anchored on the one claim with the same fingerprint (the record, the
  content of the local agent's occurrence without its ordinal, the
  predicate, the target), else kept about the old claim and reported by a
  `:curation/orphan-decision` warning, never guessed. A re-anchored or kept
  claim takes the decision's status; the CLI exits 1 when one is not
  applied.

- **O5 in an open world: protocol and harness** (remediation 2026-12, E1).
  `docs/eval/person-reconciliation-open-world.md` pre-registers a replay of
  the external test against O5's pool enlarged by a GND extract chosen by
  record type alone, with an adjudication rule for links to extract entries
  (BnF `sameAs`, else a blind hand) and decision rules that include the
  promotion policy's safety criteria. The harness
  (`palomar.eval.person-reconciliation-open-world`) reads the extract from a
  local authority index; it is tested on synthetic distractors. The
  protocol is frozen; the run, which needs the network, is described step by
  step and not done.

- **A written policy for promoting an engine or a model to a default**
  (remediation 2026-12, D4). `docs/eval/model-promotion.md` states what a
  candidate must show: a pre-registered external test, enough persons and
  mentions, person-cluster intervals for safety, gain and robustness, an
  open-world pool, the curation cost, and a recorded review. It places the
  shipped candidates against it: the N3 model is the nearest, held back by
  the closed world of O5 and the missing review. No default changes.

- **An installable jar** (remediation 2026-12, C4). `clojure -T:build uber`
  (tools.build) writes `target/palomar-<version>-standalone.jar`, which runs
  the CLI with `java -jar`, its `.sha256` and a minimal SBOM of the resolved
  libraries in CycloneDX JSON. The jar carries `palomar/build.edn` (version,
  commit, libraries), so a run manifest names them without a Clojure CLI
  basis. A CI job builds the jar and runs it outside the checkout under a
  POSIX locale (`dev/release/jar-smoke.sh`); a release tag builds it under
  the tag's version and attaches the jar, its checksum and its SBOM. The CI
  pins its tools: Clojure CLI 1.12.8.1686, clj-kondo 2024.11.14, cljfmt
  0.13.0.
- **A map between entity id schemes, and a migration that keeps the
  curation** (remediation 2026-12, C3; ADR 0066). `palomar ids-map <ir>
  [<new-ir>]` writes, as TSV, each entity id of one document with its id
  under the other scheme, or each id of an old document (scheme 1) with the
  id a re-import of the same sources gives it. `--same-as` writes
  `owl:sameAs` N-Triples between the entity IRIs (under `--base-iri`), and
  `--migrate` writes the old document moved onto the new ids, its curation
  decisions re-pointed to their claims' new ids. The run exits 1 when an id
  maps to nothing. API: `palomar.ids` (`ids-map`, `migrate`, `->tsv`,
  `->same-as`). Every minted entity keeps the key it was minted from
  (`:key`, `model/remint`), and the run manifest names the schemes
  (`:identifiers`).
- **An institution's base IRI for the minted nodes** (remediation 2026-12,
  C2). `:base-iri` (API `export`/`convert`/`convert-stream`) and
  `convert --base-iri <iri>` name the nodes Palomar mints (entities,
  records, fragments, appellations) `<base>ent/F1_Work.…` instead of
  `urn:palomar:ent:F1_Work.…`, in every RDF target and in Linked Art, so an
  output can be published as is. The base must be an absolute IRI ending in
  `/` or `#`, else the conversion is refused. The default is unchanged; the
  run manifest records the base. The provenance machinery's own nodes
  (statements, activities, evidence, graphs) keep their `urn:palomar:` names.
- **A fact must carry its provenance to be published** (remediation 2026-12,
  C1). `model/PublishableAssertion` is an assertion whose `:provenance`
  names the `:pass` it entered by (`model/sourced?`, `publishable?`,
  `explain-publishable`); the IR keeps provenance optional. A fact export
  gives an `:export/unsourced-fact` warning per record stating such a fact
  (`:unsourced-facts` in the conversion report, one line in its text), and
  `:require-provenance? true` / `convert --require-provenance` refuses it:
  exit 1, nothing written, the first facts named. A history target states no
  fact and is not checked. Every spoke's fixtures pass: their facts all carry
  a pass, though some carry no source evidence (a MARC leader, an
  INTERMARC-NG record), which this profile does not require.
- **`palomar audit`: the fidelity audit both ways, with a verdict**
  (remediation 2026-12, B6, ADR 0065). `palomar audit <file> --from X --to Y
  [--format text|edn|json]` reports what the output lost (values, relations,
  roles) and what it invented, and exits 0 when it is faithful, 1 when
  anything is flagged, 3 when the output or a part of the check could not be
  read back. `palomar.api/audit-verdict` and `format-audit` give the verdict
  and the text; `api/audit` documents `:roles` and `:invented`.
- **Candidate lanes in the API and the CLI; pool statistics prepared once**
  (lot O6, ADR 0060 amendment). `palomar reconcile`, `reconcile explain`
  and `reconcile clusters` take `--lanes name,identifier`; the API takes
  `:lanes`. The default is the name lane: its decisions are lot N2's and
  the output is byte for byte what it was (186 CLI runs compared). The
  probabilistic engine ranks the lanes' candidates with
  `candidates/rank-each`. The historical engine refuses any lane but the
  name lane (exit 2). Lanes asked are stated in the result and the run
  manifest; `explain` names the lanes and keys that found each candidate
  (`:generated-by`), and each decision and explanation carries the
  identifier lane's reports (an id several entries state, an unread or
  invalid id…). A pool's hand-made `:block` is still honoured. A candidate
  an identifier alone brings is for review at most. `reconcile/prepare`
  computes the pool's statistics once per run (surname frequencies and their mean, size, fingerprint, relations
  fingerprint); `agent-candidates` and `candidates/rank` take them as
  `:prepared`; the map is sealed, its pool checked by identity, the model
  and anchors by value. Results are unchanged. On a synthetic pool of 10 000
  entries and 1 000 mentions, `rank` goes from 207 s to 2.0 s (50 000
  entries: 1 289 s to 7.3 s). No eval number moves.
- **An external test of person reconciliation on transcribed mentions**
  (lot O5; `docs/eval/person-reconciliation-external.md`). N3's test split
  is spent, so a new one was pre-registered: a protocol (22 candidate
  authors, none of N3's or M2's, five picked by a hash order; N3's frozen
  construction; four frozen engines; fixed metrics with Wilson intervals;
  decision rules) hashed before the fetch. Five BnF corpora (Voltaire,
  Musset, Christine de Pizan, Mardrus, Rabelais; 500 records) give 566
  scored mentions, 519 linked, against a pool of 457. One run, as it
  came: the Jaccard 436 correct and 63 false merges (recall 0.840); the
  M2 model 347 and 0 (0.669); the N3 model 431 and 0 (0.830); the M2
  model with G = 6 is the M2 model exactly. The rules say: no gap for M2;
  the N3 model is better than M2 on transcribed mentions; the N3 model
  matches the Jaccard's recall with no false merge. No default changes in
  this lot. `run-once!` refuses a second run. After a contradictory
  review, post-run figures from `run.edn` alone: four persons hold 61.8 %
  of the linked mentions; rule 3 survives leaving out any one person or
  corpus, and its person-cluster interval for (c) − (b) is [0.036, 0.359];
  rule 4 flips without Mardrus. The raw headers, the scripts, the raw
  SHA-256 and the engine code's hashes (`postrun.edn`, recorded after the
  run, checked against the base commit by a dev script) are committed; the order is consistent with the protocol, not
  proven. The guard on eval files that read a shipped model now names
  them exactly.
- **Three rules of the Fellegi-Sunter model fixed** (lot O4, ADR 0062;
  `docs/eval/person-reconciliation-hard.md`, section O4). The form weight
  (heading or variant) counts only on an exact name: the variant cliff at
  0.0976 is gone, though the chain makes a new cluster of second
  candidates. The non-increasing chain of name weights skips unmeasured
  levels (fewer than 5 pairs on a side, or a bound that proves nothing);
  an unmeasured level that says the surnames agree takes the next
  measured weight below. A model may state a gap G (`:thresholds :gap`,
  a finite number above 0, else refused): a second candidate then
  competes only when it weighs less than G bits below the top one; a tie
  always competes; another above propose is `:review-reason :outranked`.
  A model states its `:rules` (`agent-match/o4-rules`); a file that states
  none follows `n4-rules` and keeps its N4 version. The N3 model file
  states its rules, thresholds 0.5 / 0.5 and G = 12, chosen on the folds of
  train; version `3cdf97d3…` / weights `20d0b836a1d2ca2c`. The M2 model
  file states the O4 rules and no gap; its weights are unchanged, its
  version is `d84056ed…`. On the hard benchmark the three rules make the
  same links as N4 and no new false merge. M4's calibration moves: Brier
  0.0360 → 0.0355, ECE 0.1082 → 0.1073; on N4's five folds the largest
  bin gap goes from 0.401 to 0.776 (3 predictions). The M4 stress set now
  counts ties apart: 122 right and 5 ties, against 126 and 1 under the N4
  rules. No gap is recommended for the M2 model before O5.

- **Reconciliation engines in the API and the CLI** (lot N2; ADR 0058
  amendment): `palomar.api/reconcile` and `palomar reconcile --engine
  historical|probabilistic`. The historical engine is the default, its
  output unchanged. The probabilistic one decides every mention of the
  batch (`palomar.mentions`: name, dates, roles, events), so INTERMARC
  7XX/110/710 and UNIMARC `$a, $b` headings reach their candidates, with
  the shipped Fellegi-Sunter model (`palomar/models/agent-match.edn`,
  fitted in-sample on the BnF M2 records, its provenance in the file, not
  calibrated: no confidence) or one given with `--model` (checked; a
  calibration in it is refused). A calibration report now names the model
  it measured, and proves no other. A candidate of another kind than the
  mention's is rejected before it is weighed, and a person candidate is now
  checked against the mention's events.
  `reconcile explain --mention <id>` (`api/reconcile-explain`) says why one
  mention was decided so; `reconcile clusters` (`api/reconcile-clusters`)
  groups the mentions into persons. `--format edn` writes what the API
  returns. The run manifest names the engine and the model's parameter
  file by path and SHA-256 under `:reconcile`.
- **A Fellegi-Sunter model fitted on the hard benchmark** (lot N4,
  `docs/eval/person-reconciliation-hard.md`, section N4; ADR 0058
  amendment): `palomar/models/agent-match-n3.edn`, m, u and the prior from
  the N3 train split, thresholds chosen by a 5-fold cross-validation of
  train under a stated criterion, its provenance in the file, not
  calibrated (its held-out report misses the bar). Named with `--model
  palomar/models/agent-match-n3.edn`: a path under `palomar/models/` is
  read from the classpath, the version says `:source :classpath`, and a
  `..` segment or a file shadowing a shipped model is refused. The M2
  model stays the default. It refuses to score its own training split and
  data files. A calibration report takes the review band it measures
  (`:band`), by default [0.5, 0.95) as before. The eval compares the Jaccard, names+dates and three
  Fellegi-Sunter runs (shipped, recalibrated, with a role feature) on the
  same candidates, per stratum, and reports one test run.
- **A hard person-reconciliation benchmark** (lot N3,
  `docs/eval/person-reconciliation-hard.md`): 1 300 BnF INTERMARC records
  (Etalab 2.0) and the 292 person authorities they cite
  (`test/fixtures/er-gold/bnf-transcribed/`). The 245 `$f`/`$g` (and the
  role clauses of `$a`) are cut into transcribed mentions, each with its
  role phrase. A stated rule links a mention to a heading of its record by
  its surname, an authority's `400` variant or `331` pseudonym, or a
  committed hand label; no-match cases are kept, a namesake in the pool as
  a hard negative; the rest is set aside and counted. Train and dev are
  the 9 design corpora, split by person; test is 4 corpora fetched after
  the rules were frozen (`freeze.edn`), run once. Results are reported by
  stratum (easy, homonym, variant/pseudonym, hand), a tie read as an
  abstention. On dev the Jaccard (and names+dates: a transcription has no
  dates) has precision 0.994, recall 0.919; M4's Fellegi-Sunter model
  proposes nothing on the name as transcribed, and is precise but cautious
  (recall 0.887) on the name put in heading order.
- **Collective reconciliation** (lot M8; ADR 0018 amendment):
  `palomar.agent-relations` makes a mention's relational neighbourhood
  evidence — the role it plays (`$4`) against the candidate's roles in
  validated links, and the informative validated agents of its record
  (hubs left out) against those the candidate co-occurs with in other
  records or its authority record states (the INTERMARC authority reader
  now reads 331, 321, 5xx and coded 320 `$3` as `:relations`, resolved to
  pool entries by record number). `reconcile/agent-candidates` takes
  `{:model m :anchors a}`, `a` accepted or asserted links frozen before
  scoring (`freeze-anchors`); the evidence never reads the judged mention's
  own link nor one whose validation's support reaches it, and that support
  is carried through `align-agents`, curation, `confirm-identity` and
  `accepted-links`. Without anchors, M4's output exactly. On the BnF gold,
  held out by family, it changes no decision in any setting: Férat stays
  for review (`docs/eval/person-reconciliation.md`).
- **Typed events as contrary evidence** (lot M7; ADR 0018 and 0056
  amendments): `palomar.agent-events` types what a record says a person
  did — a LIDO production or design carried out as its maker a creation;
  "after", a former attribution or a later making (posthumous cast,
  restrike, replica, reproduction, forgery), a printer, colourist or caster
  not; acquisitions, exhibitions and publications by their kind; a MARC21,
  INTERMARC or UNIMARC edition date (260/264/210, MARC21 008) a
  publication, never a creation. In `reconcile/agent-candidates` a
  mention's `:events` reject a candidate only for a creation that ends more
  than 10 years before the candidate's birth (`:reason
  :incompatible-events`); a creation after death never does (posthumous
  making is catalogued under the artist), nor a group's, nor one that
  contradicts the record's own dates. In `agent-cluster` it is a cannot-link
  for proposals; a curator's accepted link is kept and the constraint
  reported. Event dates are read no narrower than the source (`1880-85`,
  "after", "c1775", two dates named). Measured in
  `docs/eval/person-reconciliation.md`: no new evidence and no false block
  on the BnF editions; a synthetic creation 30 years before birth blocked
  21/21, after death 0/21, a posthumous edition 0/21.
- **Authority snapshots** (lot M6; ADR 0038 and 0030 amendments): a GND dump
  in the lobid JSON lines format (`palomar.plugins.gnd`, optionally gzipped)
  is indexed once by `palomar authorities index <dump> --out <index>`
  (`palomar.authority-index`): streamed, externally sorted, a sorted
  line-oriented EDN file with a header naming the dump's fingerprint and the
  build date, byte-identical for the same dump and date. `reconcile
  --authorities <index>` reads it offline and looks candidates up by
  blocking keys (tokens, and one-letter deletions of the surname), with the
  proposals of a full scan (`agent-candidates` `:block`); a dump is refused
  there. Names are case-folded in the root locale (`text/norm`), whatever
  the JVM's default. `reconcile --manifest` names each index with its fingerprint, its
  dump and its build date. A test traps every network request on these
  paths and on `convert`. Measured on the M2 mentions against a 197-record
  GND extract in `docs/eval/person-reconciliation.md`.
- **A Fellegi-Sunter score for agent reconciliation** (lot M4; ADR 0018
  amendment): `palomar.agent-match` compares a mention with a candidate into
  name, form and dates levels, weighs each by log2(m/u) from observed pairs
  only (unmeasured levels and unknown dates weigh 0, disagreements never
  weigh for), with a surname term-frequency adjustment from the pool matched
  against, and decides by posterior: proposed (at most one per mention), for
  review, or abstained (`reconcile/agent-candidates` with `{:model m}`).
  Incompatible dates still block. A posterior is written as an alignment's
  `:confidence` only with a proof that the model's held-out calibration, on
  the same pool, meets its bar; on the BnF person gold it does not, so none
  is written. The name-only Jaccard is no longer written as a confidence.
  Measured in `docs/eval/person-reconciliation.md`.
- **Rights through the floor** (lot M1; ADR 0003 and 0021 amendments): a
  IIIF manifest's `rights` (scoped to the digital surrogate),
  `requiredStatement` (value and label apart), `provider` (with its id), and a
  painted Image's and its Canvas's `rights` are carried instead of reported as
  lost, and written back by the IIIF export; rights are also
  `dc:rights`/`dcterms:rights`/`dcterms:license` (text or `rdf:resource`),
  MODS `accessCondition` (text or `xlink:href`) and MARC21 540 both ways, and
  in Linked Art a `Right` (`subject_to`) or a rights statement. A provider is
  not written by DC, MODS or MARC21, and never becomes an agent of the work.

- **EAC-CPF spoke and collectivities** (ADR 0045): `--from eac-cpf` reads an
  authority record as a RiC-O Person, CorporateBody or Family (names,
  existence dates, history; its `entityId` as IRI only when it is one;
  relations reported); reconciliation carries the authority's entity type, so
  a corporate body or family is applied as a `crm:E74_Group`.

- **Archival description** (ADR 0039): an EAD 2002 / EAD3 spoke (`--from
  ead`), one record per unit of description, with an archival projection — a
  Manifestation per unit, `P106i_forms_part_of` its parent's, no Work or
  Expression — and every unread element reported; EAC-CPF records read as
  reconciliation pools (`reconcile --authorities`).

- **Authority files** (ADR 0038): `palomar.rdfxml`, an RDF/XML reader;
  `palomar.plugins.authorities` reads MADS/RDF and SKOS (RDF/XML or N-Triples)
  into reconciliation pools, setting deleted MADS headings aside with their
  replacements; `palomar reconcile --authorities <file>` proposes matches.

- **OAI-PMH and DCMI Terms** (ADR 0037): `palomar.plugins.oai` reads a
  `GetRecord`/`ListRecords` response, imports each live record through the
  spoke of its metadata format (`oai_dc`, `marcxml`, `mods`) with its OAI
  header on its provenance, and `oai/harvest` follows resumption tokens
  through a caller-supplied fetch; `--from oai --metadata-prefix …`. The Dublin
  Core spoke reads `dcterms:` properties, reporting those with no home as loss.

- **Publication and production events** (ADR 0036): `palomar.plugins.events`
  turns MARC21 260/264, UNIMARC 210/214 and INTERMARC 260 into an LRMoo
  `F30_Manifestation_Creation` that `R24_created` the Manifestation, with its
  E52 time-span, E53 place and E39 actor; written in RDF, pure CRM (E12 + E65,
  P94) and Linked Art (a Publishing activity with place and time-span). A
  mapping may filter on its field's locator (`:mapping/where`, e.g. MARC 264
  second indicator): 264 _1 $b is now a publisher.

- **Graph templates in the rule language** (ADR 0035): a `:construct`
  production (a vector of `[s p o]` triples and `(mint kind part…)`
  declarations), the terms `mint` / `ref` / `norm` / `str` / `or`, and the
  match clauses `(optional …)`, `(not …)` and `(ref ?x)`, so a mapping to
  CIDOC-CRM or a WEMI chain can be written as data. `lrmoo.wemi-rules` is the
  floor WEMI chain as four such rules, shown equal to `project` on 126 fixture
  records.

- **Library API and EDN IR** (ADR 0034): `palomar.api`, the stable entry
  points (pivot, export, convert, curate, audit, manifest…), pinned by a
  contract test; `--to edn` writes the pivot records whole, one versioned
  envelope per line, deterministically, and `--from edn` reads them back,
  validated — import once, curate, export many times. `palomar ir-schema`
  prints the published record schema (`docs/ir/record-schema.edn`).

- **Loss aspects and relation fidelity** (ADR 0033): a loss may name what it
  touched (`:value`, `:relation`, `:qualifier`, `:class`, `:granularity`,
  `:provenance`), counted `:by-aspect` in the report; the WEMI projections
  report on a new `:projection` edge; a stating target reports the source
  evidence it does not write; and the fidelity audit checks, for the
  N-Triples family, that every relation survives (`:relations`).
- **Graded alignments** (ADR 0032): `reconcile/align-agents` puts agent
  proposals into the records as `:proposed` `skos:exactMatch` /
  `skos:closeMatch` claims, curated, exported (SKOS in RDF, by status graph in
  the datasets) and kept in history; `reconcile/accepted-links` feeds accepted
  exact matches to `apply-agent-links`. No `owl:sameAs` is ever written.
- **Source evidence** (ADR 0031): each value records where it was read —
  an XPath for MARC subfields and DC/MODS elements, the canvas and `xywh`
  region for IIIF images, the source document's SHA-256 — carried through
  normalisation and projection (`:provenance :evidence`,
  `model/evidence-of`) and written to PROV-O as W3C Web Annotation
  `oa:SpecificResource`s.
- **Run manifest** (ADR 0030): `convert --manifest <file>` writes an EDN record
  of the run — version, plugins with mapping and rule digests, ontology files,
  input and output SHA-256, options, active rules, loss summary, times;
  `manifest/diff` names what changed between two runs.
- **Named-graph datasets** (ADR 0029): `:nquads` and `:trig` targets write
  facts, proposals, history and provenance as separate named graphs, typed in
  the default graph; `ntriples/parse-quads` reads N-Quads; `convert
  --facts-only` exports only in-force claims to a flat target.
- **Curation history** (ADR 0028): each decision of `curate`/`supersede` is
  stamped on the record as an annotation (verdict, statuses, reason, the
  replacement's id, and the caller-supplied curator and time);
  `curate/history` reads it back; the PROV-O target writes it as activities
  (`used`, `wasInvalidatedBy`, `wasRevisionOf`, `endedAtTime`).
  `apply-repairs --by <curator>` names the curator.
- **Assertion identity and annotations** (ADR 0027): `model/assertion-id`, a
  content id over the canonical subject, predicate and value
  (`model/canonical`, `model/content-digest`) that survives curation; a
  record's `:annotations` hold statements *about* assertions (decisions, an
  application's own relations), out of reach of the matcher and the exporters.
  One fact is now one assertion: the merge keeps the stronger status, so a
  re-derived rejected claim stays rejected. PROV statement IRIs are assertion
  ids (they change once, then stay stable).
- **Ontology conformance** (ADR 0026): `palomar.ontology` checks RDF output
  against the domains and ranges declared by the vocabularies' own files (the
  vendored CIDOC CRM 7.1.3 RDFS and LRMoo 1.0 OWL, plus the PROV-O terms
  Palomar writes); every spoke's LRMoo, CRM, pure-CRM and PROV-O output is
  pinned at zero violations. PROV statements are now typed `prov:Entity`.
- **Interoperability audit follow-up (2026-10-25)** — new capabilities:
  `palomar.fidelity`, an occurrence-level audit that decodes a conversion's
  output (N-Triples, JSON, XML) and classifies every source value as present,
  reported or unaccounted (all 70 spoke × decodable-target pairs are at zero
  unaccounted); `palomar.plugins.lrmoo.ntriples`, an RDF 1.1 N-Triples reader
  (escapes, language tags, datatypes, blank nodes, located errors);
  `palomar.plugins.agents` (role-aware agent reading); `palomar.plugins.record-id`
  (readable, injective record ids); `palomar.plugins.export-coverage`;
  `convert/export-records` (one export path, one status policy, optional
  `:in-force-only?`); `palomar apply-repairs --to <fmt>`; `curate/supersede` and
  curation reasons; `:provenance :bindings` and `:provenance :also`; the
  `not-in?` rule guard; four canonical validation rules (agent role, note
  kind, blank value, date year).

- **Review of the audit follow-up (2026-10-25)** — fixes found by re-reading it:
  - Export coverage judges a native field by whether its value is written
    (through the canonical field a spoke mapping lifts it to), reports a
    qualifier coord only when its field is written, and skips derived WEMI
    strings; the fidelity audit no longer lets a projection diagnostic excuse
    an absent value.
  - A `{:from :as}` qualifier renames only the coords of its own field's
    fragments (the DC title rule was giving descriptions their `:canon/lang`).
  - MARC21: 260 $b is a publisher agent; the export writes one 260 with $b
    and $c, keeps a publisher who is also the main creator, and orders
    fields by tag. MODS: `tableOfContents` and `note[@type=performers]` are
    contents and credits notes, so they round-trip.
  - IIIF import reports a Choice, an id-less Image, a non-integer extent and
    several metadata strings; an unemitted manifest reports nothing but the
    warning and the unwritten predicates; the manifest id is the first
    HTTP(S) URI.
  - RDF: titles and concept labels go through an E41 Appellation (`P1` →
    `P190`); language tags are validated; only title languages key an
    Expression; crm-import reports a typed node's extra `rdf:type`; the
    N-Triples reader rejects non-scalar escapes, relative IRIs and escaped
    forbidden characters, and accepts the full blank-node label grammar and
    CR line ends.
  - Linked Art names a text by all its strings, uses the Work's own IRI and
    title, and reports record-level fields when there is no Manifestation;
    PROV associates activities with the engine as a `prov:SoftwareAgent` and
    the rule as its `prov:hadPlan`.
  - One SHA-256 helper (`model/sha256-hex`) replaces four copies.

- **`NOTICE`** — the Apache-2.0 copyright line (`Copyright 2026 maribakulj`)
  plus a pointer to the licences of the third-party material redistributed
  under `test/fixtures/`. `README.md` and `CONTRIBUTING.md` now name the
  licence explicitly instead of only linking to `LICENSE`.

- **Machine-readable loss report** (WP-9, loss-report UX) — `palomar report …
  --format edn` emits the raw `conversion-report` map (ADR 0015) instead of the
  human text: the complete per-edge / per-category / **per-source-field** account
  (not the text view's top-8 truncation), pretty-printed and lossless (namespaced
  keywords intact, e.g. `#:canon{:date 2}`). This is the auditor's machine
  surface — run-to-run diffs, CI loss thresholds, dashboards. `--format text`
  (the default) is unchanged; an unknown `--format` exits 2. **`--format json`**
  emits the same map for non-Clojure audit tooling, with every keyword — map key
  *and* vector element — rendered as a **namespace-qualified** string
  (`:canon/date` → `"canon/date"`), so the source-field keys that data.json's
  default `name` key-fn would otherwise collide stay distinct (`palomar.cli-test`).

- **Degenerate-input hardening** (WP-9) — `convert` now emits a stderr warning
  when a parse yields **0 records** (a wrong `--from`, or the wrong file), so a
  silent exit-0 that writes an empty output no longer masquerades as success.
  Exit stays 0 — an empty collection is legal, so this warns rather than fails.
  Malformed input (truncated / non-XML) already exits 2 with a parse error
  rather than crashing; both contracts are now pinned by `palomar.cli-test`.

- **Streaming conversion** (WP-7 / DoD #6) — `palomar.convert/convert-stream`
  converts a reducible/lazy record stream in **constant working set**: it `reduce`s
  one record at a time, emits each rendered document via a callback, and folds a
  loss report bounded by the distinct fields/categories/edges (not the record
  count), via a new `palomar.loss-report` fold (`empty-acc`/`accumulate`/
  `finalize`). Sound because Work convergence is id-collision, not a global pass
  (ADR 0008), so per-record conversion has no cross-record state — the converter
  streams its triples, a downstream store deduplicates by id (roadmap §10). The
  streamed output and loss report are byte-identical to batch `convert`, minus the
  one genuinely O(N) figure (`:distinct-losses`, batch-only). Measured budget:
  **100 000 records (MARC21→N-Triples) in a 512 MB heap, ~70 MB used, throughput
  flat ~4 000 rec/s**, the loss accumulator's footprint invariant in N
  (`docs/eval/scale.md`, `palomar.convert-stream-test`).
- **Lazy input parse + CLI `--stream`** (WP-7, the one-giant-file story closed for
  the MARC family). `marcxml/stream-records` pull-parses a `Reader`
  (`data.xml/parse`) into a **lazy** record seq — bounded to one record at a time —
  wired as a plugin `:stream-importer` on MARC21 / INTERMARC / UNIMARC
  (`convert/streamable?` / `stream-source`) and surfaced as `palomar convert <in>
  --from <marc-fmt> --to <fmt> --stream --out <file>`, which writes the document
  incrementally in bounded memory. End-to-end: a **97 MB / 56 000-record flat MARC
  dump → 64 MB N-Triples in a 256 MB heap, ~33 MB used**, where the eager
  `parse-str` path OOMs. Bounded by construction to the *flat-collection* shape
  (direct children — a deep tree-seq retains ancestors); SRU pages are small and stay
  eager (stream at page granularity), and the non-MARC single-record spokes don't
  stream (`--stream` rejects them with the streamable set). A new optional plugin key
  `:stream-importer` (`palomar.plugins` schema).
- **Uniform-title bridging** — the WEMI-derivation recall step the fidelity doc names
  ("D-series"). A ninth canonical predicate `:canon/uniform-title` (ADR 0003 growth
  discipline: the cataloguer's controlled work title, distinct from the transcribed
  `:canon/title`), mapped from MARC 240 `$a` (and emitted back on export, so the
  round-trip stays lossless). The floor projection (`lrmoo.project`) now keys the
  Work/Expression on the uniform title when a record carries one — so editions whose
  *transcribed* titles differ but whose *uniform* title agrees mint the same Work and
  cluster; the Manifestation keeps its transcribed title. Records without a uniform
  title fall back to the transcribed title (unchanged behaviour). Measured on the
  independent BIB-R gold: recall **0.775 → 0.823** at **no precision cost** (still
  1.000) — `docs/eval/bibr-work-clustering.md`.
  Wired across the floor family: MARC 240 `$a`, **UNIMARC 500 `$a`** (titre
  uniforme — on real BnF data it unifies the French editions and the German
  translation of one work into a single Work), and **MODS `<titleInfo
  type="uniform">`** (also round-tripped back on export). The MODS change is a
  latent-bug fix too: a uniform `titleInfo` was previously conflated into
  `:canon/title`; it now maps to `:canon/uniform-title`. (Dublin Core has no uniform
  title; INTERMARC keeps its richer `145 $3` authority-link rung.)
- Independent WEMI-derivation eval against the third-party **BIB-R** benchmark
  (`palomar.eval.bibr-work-clustering-test`, `test/fixtures/bibr-gold/`,
  `docs/eval/bibr-work-clustering.md`). BIB-R ("Benchmark of FRBRization solutions",
  bib-r.github.io, CC BY-NC) is a hand-curated MARC→FRBR/RDA gold with no
  dependence on the BnF `f145` link — the non-circular gold `wemi-fidelity.md`
  §3 called for, and a third corpus for ADR 0018's recall ceiling. Palomar ingests
  the 560 MARCXML records, clusters by minted F1 Work, and is scored pairwise against
  the gold Work grouping (records joined by normalised title): **P = 1.000,
  R = 0.775, F1 = 0.873** over the joinable subset (362 / 560 — the join coverage is
  asserted as a first-class number, since the MARC `001`s share no identifier with
  the gold's title-slug URIs). Precision-first with a *measured* title-variant recall
  gap, on a gold owing nothing to `f145`. The gold grouping is derived from the
  benchmark's FRBR RDF (provenance in the fixture README); the input is committed
  gzipped to respect repo footprint.
- `palomar.conformance` — the WP-6 conformance mechanism + three institutional
  profiles (Linked Art / Louvre, BnF INTERMARC, IIIF Presentation 3.0). A profile
  is a named set of checks expressed as ordinary diagnostics (ADR 0001) over a
  projected record; the report is those diagnostics filtered to the profile, plus
  a pass/fail verdict under the shared failure policy — mirroring
  `palomar.validate` one rung up. Dataless by construction: the checks encode a
  **public** model, and the only institution-specific input is the acceptance
  *threshold* (the `policy` knob). Two directions, one mechanism. The **Linked Art
  (Louvre)** *target* profile checks the WEMI projection's fitness to serialise (a
  HumanMadeObject root with a name as hard requirements; the carried Expression,
  its Work, an authority-identified creator as richness warnings); the **IIIF
  Presentation 3.0** *target* profile checks fitness to produce a Manifest (a label
  as the one hard requirement; a Canvas-bearing digital object and a dereferenceable
  HTTP id as warnings — a real IIIF manifest is fully conformant, a bibliographic
  record is flagged as having nothing to present). The **BnF INTERMARC** *source*
  profile checks a bibliographic record's own native `:intermarc/*` fields (a 001
  control number and a 245 title as essentials; the 003 ARK, an authority-linked
  100 heading — Transition bibliographique — and a 260 date as expectations; the
  145 Work-link as a WEMI-derivation-readiness hint), grounded in what real BnF SRU
  records carry. Surfaced as the CLI verb `conformance <input> --from <fmt>
  --profile <linked-art|intermarc|iiif> [--policy <p>]`, exiting non-zero when the
  threshold is breached. This is **not** the strict official-schema validation
  (that stays a test-only eval against the draft-2020-12 Linked Art schema); a
  profile is the institution's requirement set, some of it stricter
  than the schema, some looser.
- `palomar.curate` — the ADR 0005 repair-application / curation engine, the
  last dataless WP-8 gap. A pure function over a record's *pending* assertions
  (`:proposed`/`:needs-review`): a curator `(fn [assertion] -> :accept | :reject
  | :review)` resolves each into the workflow family (`:accepted` / `:rejected`
  / `:needs-review`), leaving every in-force or already-resolved assertion
  untouched. Named policies (`accept-all`, `reject-all`, `flag-all`,
  `accept-when`) are ordinary decision functions, so an ADR 0018 promotion guard
  composes (`accept-when` accepts only the proposals safe to commit, routes the
  rest to review). The returned transition log is the audit record — the
  Provenance schema is deliberately left unchanged. Surfaced as the CLI verb
  `apply-repairs <input> --from <fmt> [--policy flag|accept|reject]`, which
  curates the `:proposed` WEMI claims a real conversion emits (the DC/MARC21
  string-key inference). Supersession of a replaced in-force assertion is
  documented as out of scope (it needs replacement semantics the proposals do
  not yet carry).
- Sprint 6: canonical vocabulary plugin (`palomar.plugins.canonical`).
  Ships the eight `:canon/*` documentary predicates from ADR 0003
  §Decision as data, with a `documentary?` membership predicate, plus
  the first validation rule over the canonical layer — `title-required`,
  a `:validate`-phase rule that emits a `:missing-title` warning when a
  record carries no `:canon/title`. `:canon/lang` stays a fragment-borne
  qualifier coord (ADR 0011), not a ninth documentary predicate; no ADR
  amendment.
- End-to-end canonical integration test in
  `test/integration/palomar/canonical_integration_test.clj`: a
  registry-driven ingest → normalize → validate → diagnostics-report
  pipeline over a titled and an untitled record, exercising
  `palomar.diagnostics/format-report` and the `should-fail?`
  failure-policy surface.
- Sprint 5: plugin protocol (`palomar.plugins`) with closed schema,
  registry with `:requires` topological resolution and `:input-format`
  dispatch, transform stdlib (`palomar.plugins.transforms`), mapping
  schema and compiler (`palomar.plugins.mapping`), and the generic
  JSON/XML shape adapter (`palomar.plugins.shape`) wired as
  registrable plugins. Fragments for qualified values per ADR 0011 +
  ADR 0012 (single-place `mint-fragment-id` minted at ingest).
- End-to-end shape-adapter integration test in
  `test/integration/palomar/shape_integration_test.clj`: ingest a DC
  record in both JSON-LD and XML, run through the V1 :normalize
  phase, assert canonical convergence.
- `org.clojure/data.xml` 0.2.0-alpha9 and `org.clojure/data.json` 2.5.1
  in `:deps`. Both resolve from Maven Central and do not require
  `:sandbox` rewiring (ADR 0006).

### Fixed

- **The name of an actor held its function** ("distrib. Abeille musique",
  "Téléota prod. délégué"): it is the name alone. The ids of those actors
  change (ADR 0244).
- **A publisher's number was given the chapter after it** when INTERMARC 028
  names the chapter first (ADR 0242).
- **A loss of a part of the description named no field of the source**
  (`:canon/statement-part`): it names the native one, `:intermarc/f245_f`, as
  does an element's authority number (ADR 0244).

- **The creator of the whole is the main author** (ADR 0220). A UNIMARC 702, a
  MARC 21 700, the composer of a film or the author of a song's words was
  published as the creator of the resource; each is now a part of its creation,
  in its function. INTERMARC and UNIMARC records of one resource name the same
  creators.
- **The author of a work is not the maker of its translation, coded or named,
  nor of its recording** (ADR 0221). The author is related to the resource in
  the function the record gives.
- **An identity IRI is a valid ISNI, and of the agent of its own field** (ADR
  0222). `IdKantar 506205` and a number of zeros named persons, and a homonym
  took another's ISNI. The Work proposed for an author and a title is keyed by
  the author's authority number too. The ids of these persons, and of these
  proposed Works, change.
- **An INTERMARC performance is no Manifestation** (ADR 0223): the RDF views and
  Linked Art refuse the record, and say why.
- **Dublin Core and MODS do not name the agent of a copy**, and write a presumed
  author of a BnF record as a contributor (ADR 0224).
- **A distributor is no publisher, and `cop.`, `P` or `DL` no publication date**
  (ADR 0225), in the graph, Linked Art, MODS and, for the dates, Dublin Core.
- **One BnF record read in two formats has one Expression** (ADR 0226). The id
  of the Expression of a UNIMARC record whose uniform title is unlike its
  transcribed one changes. Its 500 `$3`, and an INTERMARC 144 `$3`, name the
  Work, stated.
- A MARC 21 300 that ends with ` +` no longer gives ` + +`, and "C++" keeps its
  signs (ADR 0234). A MODS `nonSort` ending with an apostrophe, a hyphen or a
  bracket is joined to its title without a space ("L'art").
- **MODS**: a part's number and title are `partNumber` and `partName`, no
  longer merged in the title; a `location/url` that is no URI is declared
  lost, no longer written against the schema.
- **A Linked Art document of an image, a recording or a program is no
  `LinguisticObject`** (ADR 0200): its class is its content's. A record with no
  title is labelled "[no title in its source]", no longer by an internal
  URN, and its Manifestation embodies an Expression.
- **An INTERMARC added entry of a body keeps its subordinate units**: a 73X
  `$a France $b Dépôt de la guerre` was read "France".
- **The IIIF export declares the statements of the description it does not
  write.**
- A conversion that withheld records exited 0. It exits 4 when any record of the
  document is missing from the output, 3 when all are; the report and the
  manifest count every record by its fate (ADR 0214). **A guarded run that
  quarantines a record now exits 4.**
- A document that is not what `--from` says was converted to empty or wrong
  records, found faithful: HTML or several descriptions as Dublin Core, one MARC
  family as another, the first of several concatenated documents. It is refused
  (ADR 0213).
- `--stream` dropped MARCXChange records with no `id` attribute, in silence.
- A write error on stdout, and an input nested too deeply, exit 2.
- `report`, `validate` and `conformance` no longer pass a file `convert`
  withholds records of; an OAI-PMH page names its records without metadata and
  its resumption token; the library refuses an unknown request key.
- A superseded or rejected title, agent, subject or date was still stated as a fact by
  RDF and Linked Art, which copied it. A supersession corrects the copies, what
  else rests on a withdrawn claim goes to review, and both are named
  (ADR 0201).
- A withdrawn agent, note or subject was still written by every exporter,
  beside its replacement: its fragment goes with its link (ADR 0202).
- Of two copies of one record a curator decided otherwise, the first was
  converted and the second said to repeat it. They are a collision (ADR 0203).
- The IR wrote lines it could not read back (a decision dated by a
  `java.time.Instant`, a Java object). Each line is read again; what does not
  come back equal is refused, and instants are `#inst` (ADR 0203).
- `carry-decisions` undid every supersession and said "kept", exit 0. It is done
  again on the re-import; a decision that does not hold there is "not applied",
  exit 1 (ADR 0204).
- `supersede` dropped the provenance given for the replacement, which
  `--require-provenance` then refused.
- A rule whose guard stands before the clause that binds its variable compiled,
  and threw on some records. It is refused at compile time.
- The merge kept the first of two confidences, entity kinds, types or
  identifiers, or fragment contents in silence. It reports a `:merge-clash`.

- `reconcile` compared truncated names: Louis XIV could be proposed as another
  Louis, King Sr. as Jr., a ministry as the State. Both engines and the INTERMARC
  pool now read the whole heading (ADR 0211).
- `reconcile` ignored the authority numbers the records state (`$3`, ISNI, GND,
  LCNAF) and could link a mention to a namesake they contradict. They now decide
  first, in both engines and in the clusters (ADR 0210): different numbers of
  one source are never one person, the same number is proposed (`:basis :stated`).
- Two words that differ by an Indic, Thai or Khmer vowel sign or a Japanese
  voicing mark (ハハ and パパ) had one matching form, so one Work id. The marks
  are kept (ADR 0212): such a title's Work id changes, and an authority index
  built before is refused and must be built again.
- **A numeral after a surname reads as part of the name** (ADR 0168). MARC 21
  `700 $a Le Blond, Jean $c II` was read "Le Blond, Jean, II", not the "Le
  Blond, Jean II" of INTERMARC and UNIMARC: 82 of 1 032 BnF UNIMARC records
  did not come back with the same names.
  Only in `$c`: a forename's initial ("Linck, I.") is no numeral.
- A MARC 21 name with several added entries was written with the function term of the first in each (an artist's 700 said "Illustrator"): each keeps its own.
- A native value on no canonical field was not declared lost when another field of the record held the same value (the authority number of an INTERMARC 600's subdivision, also a 607's) (ADR 0168).
- Every input was decoded as UTF-8 whatever it declared: an ISO-8859-1
  document lost its accented letters to U+FFFD with no error, and one with a
  byte-order mark was refused. A document is read in the encoding it states,
  and bytes that are no character of it are an error (ADR 0170).
- An INTERMARC 145 `$3`, the authority of the title, was read as an
  Expression every linked record shared: an original and its translations were
  stated to be one Expression. It names the Work, and each record has its own
  Expression. **The published ids of the Works and Expressions of INTERMARC
  records with a 145 link change** (`ids-map --by-record`) (ADR 0171).
- A MARC 21 authority record was converted as a description, its heading as
  the resource's creator. It is read as INTERMARC's and UNIMARC's are, and so
  are holdings, classification and community information records (ADR 0172).
- A IIIF Canvas with several images, or a `Choice`, was exported as several
  Canvases of one id. It is one Canvas, and the `Choice` a `Choice`
  (ADR 0173).
- The CLI ignored an option it does not know (`--gaurd`), an option without
  its value and an argument too many: each is refused, exit 2 (ADR 0174).
- The EAD reader kept the first title, identifier, date and abstract of a
  unit and reported nothing of the others: each is read (ADR 0175).
- The Spanish formulas for no place, no publisher and no date (`[Lugar de publicación no identificado]`, `[editor no identificado]`, `[s.f.]`) and more English ones (`undated`, `publisher unknown`) made a Place, an actor and a time-span in the graph and Linked Art: they name nothing, as the others do (ADR 0114, 0150).
- The format of an INTERMARC authority file was told only when `format` came before `type` in its record element: written the other way round, it was read as RDF/XML. The order of the attributes no longer matters.
- A subject whose text is only a no-break space, a zero-width space or a format character (a joiner, a direction mark, a soft hyphen) was written as a blank subject; it is no subject, as such a name or note was already no value (ADR 0096), and a value of format characters alone is none in any field.
- An INTERMARC or UNIMARC record without the BnF's `id` attribute was refused, although its 001 was there, so that no other library's UNIMARC could be converted; and an `id` that is no ARK was taken for one, merging the `rec1` of two files. The id is the ARK's, of the attribute or of a BnF record's 003, else the 001's, qualified by the agency of the 801 (ADR 0182).
- A UNIMARC 214 was read with the second indicators of a MARC 21 264, so that the graph and Linked Art called a publication (214 #0) a production and a production (214 #1) a publication; and its date reached no other target. Its indicators are its own (0 publication, 1 production), and its `$d` is a date of the event they state in every target (ADR 0181).
- A BnF main entry (INTERMARC 1XX, UNIMARC 7X0) whose only function code Palomar cannot read (a preface writer, 0550; a performer) was a creator in Dublin Core and MODS and a proposed creator in the graph, with nothing to say the role was a guess: it is a contributor, and reported; only a code the BnF defines as a presumed author's presumes one (ADR 0180).
- A record of many names took a time cubic in their number (160 names: 41 s): the record's edition events were read again for each name, and all its occurrences for each agent of a creation. Both are read once (160 names: 0.3 s).
- A conversion read the machine's default locale: under a Turkish one a term in capitals (`$e ILLUSTRATOR.`) was not recognised and its role vanished from MODS and MARC 21, and under one with its own digits Linked Art wrote its timestamps in them. Case folding and formatting are in the root locale (`palomar.text`); the audit (`fidelity`) and the EAD reader still format in the default one.
- A MODS `originInfo` of a digitization, a manufacture or a distribution made its `publisher` the resource's publisher; an INTERMARC 260 of a distribution or a production was read as a publication; the MARC 21 export of a meeting wrote its session's `$0` with the series' heading; Linked Art typed ISBN a 020 `$a` holding a qualifier; a conversion that withheld the records of a collision exited 0. Each now says only what its source says, and a collision exits 4 (ADR 0167).
- A MARC 21 main entry whose function the source abbreviates as AACR2 does (`$e ed.`, `comp.`, `tr.`) made the editor or the translator the Work's author in every target: the abbreviations are read as their terms, and a function term Palomar does not know makes its agent no author, a contributor in Dublin Core and MODS (ADR 0166).
- The repeated `$a` of a MARC 21 653 or a UNIMARC 610 were joined into one subject heading that no source states ("Alpha Beta" for `653 $a Alpha $a Beta`): each uncontrolled term is now a subject of its own, in every target (ADR 0165).
- A MARC 21 meeting entered under a jurisdiction was named by its `$a` alone, the jurisdiction ("Paris." for the Paris Peace Conference): a meeting's name is its `$a`, `$q` and `$e`, in the field's order (ADR 0164).
- The audit accepted a Dublin Core or MODS output that wrote a creator a main entry whose coded functions make it no author (an editor, a publisher, an engraver), which these targets write a contributor: such an output is now flagged (ADR 0163).
- A MODS title that names a part (`partNumber`, `partName`) was written as the title of the whole, the series' or the set's: its title proper now holds the part, in document order (ADR 0162).
- Linked Art typed a publisher of no stated kind by an author of the same name, and wrote it with no `id`, which the Linked Art schema refuses: a publisher is typed only by its own mentions, with their node, else is a statement (ADR 0161).
- A title's parts are joined in the field's order: a part named before it is numbered (INTERMARC `245 $a $i $h $i`, MARC 21 `245 $a $p $n`) was reordered, its number first (ADR 0160).
- The MARC 21 export wrote a person's or a body's name from UNIMARC,
  INTERMARC, MODS, Dublin Core or LIDO as a 100 or 700 of a blank first
  indicator, which MARC 21 does not define, and the EAD profile guessed
  it. The form is now written where the source's structure establishes it
  (a numeration: 0; forenames apart: 1), and otherwise the name is a 720
  of its kind, declared. A MARC 21 720 of first indicator 1 or 2 is now
  read as a person or a group (ADR 0159). A name in two roles written as
  two 720s declares the loss of each role, and the audit tells such a name
  written from one dropped by the relators each occurrence alone attests.
- An INTERMARC Manifestation, and each INTERMARC-NG entity, was named in
  every RDF target and in Linked Art by an IRI built from its ARK, which
  data.bnf.fr gives the BnF's description (a `skos:Concept`): Palomar's
  statements, its inferences included, were published under the BnF's
  IRI. Each is now Palomar's node, and the ARK an identifier of it
  (ADR 0158).
- No test imitated an error of Palomar's reading. Four are now mutated:
  the audit sees a name reduced to its entry element; the oracle, which
  now compares a subject's kind, sees a subject of another kind, a
  qualified date read as firm and a host's title read as the resource's
  (ADR 0157).
- Linked Art wrote a LIDO year before the common era with its sign as an
  `xsd:dateTime`: museum-digital's `-0200`, "200 v. Chr.", read as 201 BCE
  under XSD 1.1, and its `-9999` placeholder as a year. Such a bound is now
  declared lost and the display date kept (ADR 0156).
- A uniform title was read from its `$a` alone: "Poems." for "Poems.
  Selections. English" says the resource is the complete work in its
  original language. MARC 21 240 and UNIMARC 500 are now read whole, in
  the field's order (ADR 0155).
- The oracle (`dev/oracle/compare.py`) explained a value that was a strict
  part of the institution's or of a source field (a name cut to its entry
  element, a subject cut to its head) and some of its readings copied
  Palomar's. Such a value is now to examine, never explained, and keeps the
  bound from being given; the readers follow each format's documentation
  (ADR 0154).
- An illustrator's or an engraver's main entry (`100 $4 ill`) was a
  creator in Dublin Core and MODS and no creator in Linked Art and the CRM
  graph. A main entry whose coded functions make it no author is now a
  contributor in every target that names creators (ADR 0153).
- Linked Art classified every identifier of a text as a record identifier
  (AAT 300435704), an ISBN included. An identifier is now classified by the
  kind its source field states (ISBN, ISSN, record identifier), else not
  classified (ADR 0152).
- A title that names a part (`245 $a Annual report. $n Part 2, $p
  Statistics`, UNIMARC 200 and INTERMARC 245 `$h $i`) was written as the
  title of the whole publication. It is now the part's title in every
  target; MARC 21 writes it in `$a $n $p` (ADR 0151).
- A transcribed "s.d." or "[n.d.]" became a time-span in the RDF view
  and in Linked Art. A formula for no date now makes none (ADR 0150).
- MODS: a link labelled "Table of contents only" was written as the
  resource's digital object, an identifier marked `invalid="yes"` as the
  resource's identifier, a transcribed date `qualifier="questionable"` as
  a firm date, a transcribed range as two dates, and typed name parts as
  "Smith John 1900-1980". Each is now read with what the record says of
  it, and what is not read is reported. Linked Art no longer classifies a
  text's links as images (ADR 0149).
- A subject that names a work by its author and title (`600 $a
  Shakespeare, William. $t Hamlet.`) was a `Person` in Linked Art, and
  MARC 21 wrote a subject's dates and title in its `$a`. It is now a work
  (`PropositionalObject`); MARC 21 writes a MARC 21 source's subject with
  its own subfields, and reports a heading it writes in one subfield
  (ADR 0148).
- A person was named by the entry element of its heading alone: `Louis
  $b XIV, $c King of France` was written "Louis", `John $b XXIII, $c
  Pope` "John", in every target, and the audit accepted it. A person is
  now named by its name, numeration and titles in MARC 21, INTERMARC and
  UNIMARC; MARC 21 writes them in `$a`, `$b` and `$c`; the audit flags an
  entry element written for the name (ADR 0147).
- A LIDO attribution the source rejects ("nach schriftlicher Mitteilung UND
  abgelehnt", "by written note and declined") named the actor as the
  maker in every target. It is now a former attribution. "nach
  Passepartoutnotiz" (an attribution by a note on the mount) is no longer
  an influence, "alternativ" is an uncertain attribution and "succession"
  a related hand (ADR 0140).
- The Linked Art object profile wrote no bound for a LIDO date to the
  month ("1890-06") and wrote "1890-02-30" as a date. A month is now a
  time-span of that month. A bound that is no day of the calendar is
  reported lost (ADR 0141).
- The fidelity audit flagged the creator of a design as misattributed.
  It let through a contributor written as a creator, a name dropped that
  was still the publisher's, and a subdivision written as a heading. It
  checked no acquisition's time-span and compared time-spans by year
  only. Each is corrected (ADR 0141, 0142).
- The fidelity audit flagged a uniform title that Dublin Core does not
  write, and whose loss is declared, when the genre of the same string
  ("Songs.") was written as `dc:type`. It now counts the value as reported
  (ADR 0143).
- The fidelity audit, as ADR 0142 left it, flagged a DNB record whose
  subject field states one string twice, as a GND heading and a keyword,
  though Dublin Core and MODS write it twice. A value written as often as
  it is stated is now accounted for by the loss of its role (ADR 0144).
- MARC 21 wrote an index term of no stated type with subdivisions (an
  INTERMARC 619 with a `$x`) as its main part alone, a term the source does
  not give ("Guerres étrangères" for "Guerres étrangères -- Guerre de la
  Succession d'Autriche, prise de Gand (1745)"). The 653 `$a` now holds the
  heading whole. The audit now reads a publisher an event writes without
  the parentheses that wrap it in the source as written (ADR 0145).
- A LIDO production that names its maker and also records a former
  attribution to the same authority's actor ("Formerly attributed to"
  beside the maker, at the YCBA and the Städel) lost its maker in every
  target: the former attribution's superseded claim took the stated one
  out of force, and Linked Art reported the maker as one who only took
  part. The maker is now written, and the former attribution's occurrence
  is no part of the production (ADR 0146).
- The MODS reader dropped silently what an `originInfo` holds and it does
  not read: MODS 3.8's `agent` (the LoC's publisher), `place`, `edition`,
  `issuance`, a copyright date, a date's machine form beside its
  transcription. Each value is now reported lost at import (ADR 0139).
- A Linked Art Creation's actor that only its MODS relator code made an
  author had no `id` and failed the Linked Art schema (8 LoC MODS
  records). It now has its occurrence's local node (ADR 0138).
- A UNIMARC manuscript (record label position 6 `b`, `d`, `f`) with a
  210 of blank second indicator was stated published, its 210 `$d` a
  publication date. That date now has no stated event. The MARC 21 export
  writes the publication of a record written as unpublished in a 264 _1,
  not in the 260, which dates a creation (ADR 0137).
- The 260 of a MARC 21 record of an unpublished type (Leader/06 `d`, `f`,
  `p`, `t`: a manuscript, an archival collection) was read as a
  publication, its `$c` a publication date and its `$b` a publisher. Its
  `$c` is now the date of creation, the field a production, and its `$b`
  is no publisher (ADR 0136).
- The fidelity audit took a declared loss of a value's qualifier (the event
  of a date, a role) as accounting for that value even when the output wrote
  it outside its field, so a publication date moved from `dc:date` to
  `dc:coverage` went unflagged. Such a loss now accounts only for a value
  read back in its field (ADR 0135).
- A IIIF manifest written from a IIIF source gave its Canvases ids made up
  in the source's namespace, and painted each image on the whole Canvas
  with no annotation `target`. A Canvas now keeps the source's id, and the
  annotation targets it with the region the source painted. A Linked Art
  event whose kind no field states is no longer classified a publishing
  (ADR 0134).
- A Linked Art creator the source does not identify is referenced by the IRI
  of its occurrence's local agent, which is the record's own and claims no
  identity, instead of a label with no `id` that the schema rejects. An
  agent of no stated responsibility is no Linked Art creator (ADR 0133).
- A conversion counted the records it handed the target, not those the
  target wrote: a MODS file converted to MARC 21 said "1 record converted",
  exited 0 and published an empty collection. `:records` now counts the
  records written, `:refused` those the target cannot write, and a
  conversion whose target refuses every record fails, exit 3 (ADR 0131).
- The MARC 21 object profile wrote Leader/06 `r` for an object of no
  stated type, a first indicator 1 or 2 for a name whose form LIDO does
  not state, and 0 nonfiling characters for a title beginning with an
  article. Such an object is no longer written, and those indicators are
  blank. Both MARC 21 exporters write the nonfiling count only when it is
  certain, and declare each indicator of a value MARC 21 does not define
  (ADR 0132).
- `inspect`, `reconcile` and `curate` dropped unsaid the records of an
  identifier two different records share. Such a collision now refuses
  them, exit 2, and a repeat is read once and said (ADR 0127).
- The WEMI rules and the INTERMARC-NG importer read an agent of no stated
  role as a creator. The rules no longer do, and the importer writes each
  creator on a fragment of its own, with the role its "A pour créateur"
  relation gives (ADR 0130).
- An agent whose role the source does not state, such as a MODS name of
  the role term "editor", was taken for a creator when no agent of the
  record was one. Linked Art then named it the creator of the text, the
  LRMoo Work was keyed by it, and the audit accepted it. It is no creator
  now, in every target and in the audit (ADR 0130).
- A date whose event the source does not state was written as a
  publication date (MODS `dateIssued`, MARC 21 260 `$c`). The cases were a
  `dc:date`, a MARC 21 264 of no valid second indicator and a UNIMARC 210
  of a resource not published. It is now a date of no stated event. MODS
  writes it as a `dateOther` and MARC 21 does not write it, reporting it
  lost. `dcterms:created` and MODS `dateCreated` are creation dates. A
  MODS machine-form date beside its transcription is no second date, a
  machine-form range is one value, and a machine form the institution
  qualifies as uncertain is not read as a firm date (ADR 0128).
- A UNIMARC 701, 711 or 721 (an alternative responsibility) was read as
  a creator. The BnF derives it from an INTERMARC added entry, which
  Palomar reads as a contributor, and the BnF's own Dublin Core of five
  such records writes a contributor. It is now read as a contributor
  (ADR 0129).
- A conversion wrote two different records of one identifier merged
  into one resource; a guarded one wrote the first. Records of one
  identifier are now compared before any is written. Different records
  are a collision, and none of them is written, guarded or not, in
  batch and in stream from a file (read twice), with an `error:` line
  naming their places. A stream read once refuses the conversion. A
  record repeated identically is written once (ADR 0127).
- `reconcile/agent-kind` made every authority type other than a
  corporate body or a family a person, an absent or undifferentiated
  type included. It now gives an `E39_Actor` for any type that is not a
  person's, a body's or a family's, as `mentions/node-class` does. No
  path of the compiler called it (ADR 0126).
- The audit flagged a Linked Art subject of the right type: a body that
  a 610 names, written as a `Group`, was compared with a publisher of
  the same name and no stated kind (1 record in 2 000 LoC MARC21
  records). The audit now also expects the type that a subject's field
  states. A subject written with the wrong type is flagged, which it was
  not when no actor had its name (ADR 0125).
- Linked Art wrote an identifier that no source states: the data.bnf.fr
  IRI that Palomar builds from an INTERMARC record's ARK, as a
  System-Assigned Number. That IRI is now only the node's `id`. The ARK
  the record states, in its 003, is written as before.
- A subject heading with subdivisions ("Scotland -- History -- Sources")
  was typed by its entry element, as a place or a person. It is now a
  concept, an `E55_Type` and a Linked Art `Type`, and the entry
  element's kind is reported lost (ADR 0123). This changes 899 headings
  in the LoC MARC21 corpus, 1 162 in the BnF INTERMARC corpus and 706 in
  the LoC MODS corpus.
- The MARC21 export wrote blank most indicators that the source states
  (ADR 0124):
  - A MARC21 source's 245 and subject-field indicators are now copied.
    In the LoC corpus this covers 4 000 245s and 347 600/610/611s.
  - A UNIMARC name's coded form indicator is written as the first
    indicator.
  - With no MARC21 245 to copy, the 245's first indicator says whether
    a main entry is written.
- One record decided the fate of a whole conversion (ADR 0122):
  - A MARC21 record with no 001, or a MODS record with no identifier,
    failed the whole file, even under `--guard`. A MARCXChange record
    with no ARK was silently not read.
  - Such a record is no longer converted, but the others are. The report
    names it by its place in the document, in batch, in stream and under
    the guard.
  - Two records of one conversion with one identifier merged into one
    resource without a word. Each record after the first now carries an
    error: it is counted as not valid, a guarded conversion withholds
    it, and `--fail-on-invalid` refuses the conversion.
  - A conversion that writes no record now exits 3 and publishes
    nothing.
  - The MODS reader refuses a document that is not MODS.
- A link to a part of the resource was published as the resource's
  digital object: the 856 41 `$3 Table of contents` of LoC 988615 was a
  MODS `location/url`, a Linked Art `representation`, and a MARC21 856
  without its `$3`. An 856 with a `$3` is no longer read as the
  resource's digital object; it stays native and is reported lost (ADR
  0121). This covers 80 links in the LoC corpus and 10 in the DNB
  corpus. A MODS `url` that the record also gives as the location of a
  `relatedItem` is that item's, and is kept native too. A mapping
  condition can now require a locator key to be absent.
- A date of production, distribution or manufacture was published as a
  date of publication. In a MARC21 264 of second indicator 0, 2 or 3, the
  `$c` was written as:
  - a MODS `dateIssued`;
  - a MARC21 260 `$c`;
  - in Linked Art, a Publishing. LoC in00024857810, an unreleased tape,
    shows it.

  The floor now keeps the event as the date's role (ADR 0120). MODS writes
  it as an `originInfo` of that `eventType` with a `dateOther`, and reads
  it back. MARC21 writes a 264 of that indicator. Linked Art classifies a
  production as a Production. Dublin Core writes a `dc:date` and reports
  the event lost.

  The audit, which judged the wrong output faithful, now flags it. LoC
  records whose dated event disagrees with the LoC's MODS went from 12 to
  0.
- A main entry coded with a function of no part in the content was
  published as its creator. The 100 of BnF 41037928 codes Bertrand de
  Bacilly an editor; Dublin Core wrote him `dc:creator`, and MODS wrote a
  `creator` role term beside his `edt` code. Dublin Core and MODS now
  write such a name a contributor, and report the change as a loss. This
  covers a 100 whose every coded function is an editor's, a translator's,
  a publisher's or another function of no part in the content, or a BnF
  presumed or alleged authorship. The floor, MARC21 and Linked Art keep
  the field's role (ADR 0119). A MARC21 analytical 711 is now read, as a
  710 is. The oracle now compares roles as sets.
  - BnF records whose roles disagree with the BnF's Dublin Core went
    from 14 to 1 (INTERMARC) and from 17 to 4 (UNIMARC); each remaining
    record is explained in ADR 0119.
  - Records whose roles disagree with the LoC's MODS stay at 0.
- A name whose source states no kind was made a person: a Dublin Core or
  HAL creator ("ATLAS Collaboration"), a MODS `name` with no type, a
  MARC21 720 was an E21 Person, and Linked Art wrote it as a `Person`.
  Such a name is now an E39 Actor, unless its authority states a type, and
  Linked Art writes it as a statement of the Creation (ADR 0118). The MODS
  reader ignored `name/@type`, with no loss reported: all 452 agent names
  of 300 LoC MODS records were read with no kind. It now reads the type,
  and the MODS export writes it back. A MARC21 711 is now read as an added
  meeting, and a meeting is written as a 111 or 711.
- The audit did not compare an agent's kind in the output. A MARC21
  export that wrote a corporate body as a 100, or a Linked Art Group
  written as a Person, kept every name and role and was called faithful.
  The re-import of a MARC21 or MODS output, and a Linked Art output's
  Person and Group nodes, are now compared with the kinds the record
  states (ADR 0117). The Linked Art export no longer writes a publisher
  of no stated kind as a Group: it becomes a statement of the Publishing
  activity. An identity claim about one of two homonymous occurrences no
  longer goes to the other one's actor by name.
- The MARC21 export wrote every agent as a personal name, a 100 or 700
  with blank indicators: "France. Parlement de Paris" was a 100. A body
  is now a 110 or 710, its entry element in `$a` and its subordinate
  units in `$b`. A family is a 100 or 700 with first indicator 3, a
  MARC21 source's first indicator is kept, and an agent whose source
  states no kind is a 720 (ADR 0116). The audit reads a joined name as a
  MARC21 reader joins it.
- A LIDO actor whose type said neither a person nor a group (an
  `institution`, a `constituent`, or no type, as every museum-digital
  actor has) was made a Person, in every target. It is now a group when
  its type says so, else an `E39_Actor`. Linked Art, which has only
  Person and Group, does not write it and reports it. MARC21 writes it
  as a 720 or a 653 of no kind. The audit checks a LIDO actor's class
  against its type (ADR 0115).
- The formulas a cataloguer writes when the resource names no place or
  publisher (`[S.l.]`, `(S. l. n. d.)`, `s.n.`, `o. O.`, `[publisher
  not identified]`) were treated as names. The graph targets had a Place
  "(S. l. n. d.)" and an Actor "s. n.", and Linked Art a Place and a
  Group. These formulas now name no entity, and Linked Art reports the
  publisher as lost (ADR 0114).
- The graph targets wrote every creation's actor as a person, and a
  corporate body by its entry element alone: "France $b Parlement de
  Paris" became a person named "France" carrying the Parlement's ISNI
  (ADR 0113). An actor now has its field's kind and its whole name, and
  Linked Art writes a `Group` for a body. The audit checks each inferred
  actor against the floor read from the same field, so a wrong inference
  no longer explains its own output.
- The V1 bound rested on a check by a person that was never made
  (ADR 0079). It now rests on concordance with the institutions' own
  conversions (ADR 0112): with no *palomar-only* fact among *n* records,
  3/*n* at 95 %. The final campaign is reported in
  `docs/eval/v8-campagne-finale-2026-12.md`, and the release note drafted
  in `docs/note-de-version-v1.md`. The campaign's loss tool stopped on a
  page that does not import; it now skips it, as the run does. The draft
  is suspended: an independent review
  (`docs/eval/revue-independante-v1-2026-12.md`) found wrong values the
  campaign does not see, in the graph targets and the MARC 21 export.
- The RDF views wrote no agent's authority record or identifier
  (ADR 0111). They are now written on the node of the actor the view
  writes for the agent, as an `E42_Identifier`; the audit reads an
  actor's name from its appellations only, so an id is not taken for a
  second name.
- A heading's authority link was read only to reconcile agents: no target
  wrote it, even MARC21 to MARC21 lost a `$0`, and the MODS reader dropped
  a name's `@valueURI` and `nameIdentifier` without reporting them
  (ADR 0110). A MARC21 `$0` and `$1`, a UNIMARC or INTERMARC `$3` and
  `$o`/`$1`, a MODS `@valueURI` and `nameIdentifier` are now kept on the
  agent as written; MARC21 writes them back in `$0` and `$1`, MODS a URI
  authority as `@valueURI` and each id as a `nameIdentifier`.
- The MODS reader read a name's role only when it said creator, and the
  MODS writer wrote no relator: 107 relators of 300 LoC MARC 21 records,
  378 of 300 BnF UNIMARC ones, were reported lost by the MODS export
  (ADR 0109). A name's MARC relator code (`roleTerm type="code"
  authority="marcrelator"`) is now read as its agent's relator, and the
  MODS export writes each MARC relator of an agent's name.
- The RDF view wrote a subject's authority id only when it was an IRI: a
  "(OCoLC)fst…" `$0` or a BnF `$3` record number was reported lost (197 in
  300 LoC MARC 21 records, 208 in 300 BnF UNIMARC ones) (ADR 0108). It is
  now an identifier of the subject's node (`P1 → E42_Identifier`).
- The RDF view did not write a subject's scheme ("lcsh", "fast", "rameau"):
  on 300 records each, 1,012 schemes of LoC MARC 21, 1,473 of LoC MODS and
  398 of BnF UNIMARC were reported lost (ADR 0107). The scheme is now the
  authority document that lists the subject's node
  (`E32_Authority_Document —P71_lists→`), identified by its code.
- A MARC21 720 (an uncontrolled name: a narrator, a composer named in the
  record but not in an authority file) was read by no mapping and written
  by no target (ADR 0106). Its `$a` is now a contributor, unless it names
  a work.
- The MARC21 number fields other than 010, 020, 022, 024 and 035 were read
  by no mapping (ADR 0105): the national bibliography number (015), the
  national agency's control number (016, every DNB record), the copyright
  number (017), the publisher's number (028, 1,616 LoC and 613 DNB fields)
  and the stock number (037) reached no target. Their `$a` is now an
  identifier; their source stays native.
- An INTERMARC record's only agent on the canonical floor was its 100 main
  entry: co-authors, performers, collaborators and corporate authors (700–702,
  110, 710–712) were written by no target (ADR 0104). They are now agents, a
  contributor in a 7XX and a creator in a 1XX. A heading whose function is a
  copy's (a former owner, a binder: 4010–4990) names no agent, nor does a
  100 with such a function; one 100 in the BnF corpus was written as the
  creator. Against the BnF's own Dublin Core of 6,015 records, confirmed
  agents go from 2,754 to 3,785, and none is unexplained. A person heading
  whose name part repeats in one field (two `$m`) states no name: which is
  the person's is not said (ADR 0080); a body's repeated `$b` units are
  still joined (ADR 0101).
- **A MODS part number and part name are read** (ADR 0103). A
  `titleInfo`'s `partNumber` ("Vol. 1") and `partName` were neither read
  nor reported. They are now natives, reported as dropped wherever they
  are not written. Found by the V5 oracle: 8 of the 1,500 LoC MODS
  records. A `subject` naming a part of a work ("Bible" / "Genesis") was
  read by the work's title alone, a broader subject than the record's (5
  records); it is now "Bible. Genesis -- …".
- **An IIIF loss names what it loses** (ADR 0102). A painted body that
  is no Image (Sound, Video, an image region), and each string of a
  `metadata` entry beyond the one kept, was reported once per manifest
  with no value. Each is now its own loss naming the body's id or the
  string. Found by the V5 re-reading: 15 facts of the 39 manifests.
- **A corporate name is read with its subordinate units** (ADR 0101).
  MARC21 110/710 and UNIMARC 710–712 gave the entry element alone:
  "Indiana." for the Department of public instruction of Indiana, "France"
  for the Parlement de Paris, written as the creator in every target (194
  of the 4,000 Library of Congress records, 7 DNB, 244 of the 5,964 BnF
  UNIMARC records harvested). The name is now `$a` and its `$b`s in the
  field's order, joined by ". " without doubling a source's own period; a
  repeated subfield of one field is joined, not called ambiguous. Found by
  the V5 oracles.
- **A numeric subfield is no part of a MARC21 heading** (ADR 0100). The
  subject reading took `$7` and `$9` for heading subfields: the DNB's
  `$9 rswk-swf` gave "Symboldidaktik rswk-swf" beside "Symboldidaktik",
  in every target (223 subject fields of 67 of the 3,000 DNB records).
  Every numeric subfield is now a control subfield. Found by the V5
  oracle (the DNB's Dublin Core of its own MARC).
- **Two rules of one field place their values by occurrence** (ADR
  0099). The added-entry and analytical name/title rules both read MARC21
  700 $a (and 710 $a) and each counted its names from 0: on a record with
  both kinds of entry, the first analytical entry's name shared the
  fragment of the first added entry's, and took its relators. Library of
  Congress record 18924851 made George Herbert the editor of his own
  poems; 119 of the 4,000 Library of Congress records were affected. A
  rule with a `:mapping/where` now places a value by the occurrence of
  the field it read it in. Found by the V5 oracle (the Library of
  Congress's MODS of its own MARC).
- **An object not said to be made shows nothing in Linked Art** (ADR
  0098). Of a LIDO object with no production and no work type naming an
  artefact, the CRM view states neither what it depicts nor what it is
  about; Linked Art wrote every subject as `about`, a role chosen by
  default. 1,215 labels on 58 of the 140 museum-digital pages were audited
  invented. They are now reported dropped at export. The Linked Art audit
  also reads the names of an object stated of nothing but its title.
- **A UNIMARC name repeated in two fields is read in each** (ADR 0097).
  Two 702 of one family name ("Boydell, Josiah", "Boydell, John") share
  one source value `Boydell`; the per-field grouping of ADR 0083 took only
  the first field it was attested in, so the second person was read as no
  agent, unreported, and a third field's relator went to the first person.
  On the BnF UNIMARC corpus, 11 of 2,532 records lost 12 persons. Each
  field is now a group, with its own values and attestations. Found by
  the audit of a corpus page during plan V5.
- **A value of white space only is no value** (ADR 0096). The `:trim`
  transform kept a value of no-break spaces (U+00A0, U+2007, U+202F),
  zero-width spaces or byte-order marks, and trimmed a value of other
  white space to `""`, which was placed: four HAL `dc:subject` of one
  no-break space became subject headings in every target, and a blank
  `dc:creator` or `dc:description` became an empty agent or note. `:trim`
  now strips white space of every kind from both edges and gives no value
  when none is left; the DC subject reading does the same, and the audit
  does not check a blank native value and compares values trimmed the same
  way. Found by the HAL oracle of plan V5.
- **The RDF view writes the record's notes** (ADR 0095). A MARC 21 5XX, a
  UNIMARC 3XX, a MODS abstract or note, a DC description: the floor's
  `:canon/note`, written by Linked Art, DC, MODS and MARC 21, was lost in
  every RDF target. It is now written on the record's one Manifestation,
  F3 —P3_has_note→ the text. The note's kind stays reported. The audit
  expects these triples and flags a note dropped or on another node.
- **Linked Art reports no loss of what its document writes** (ADR 0094).
  Every native field outside the profile was reported dropped, including a
  245 `$a`, 100 `$a`, 020 `$a` or 653 `$a` whose value the document writes
  through the canonical fact read from it, and so were the floor's title
  and date, written as a Name and on a time-span. A native field, title
  or date is no longer reported when every value of it is written where
  the profile puts it. The output does not change. On one page of six
  corpora, the export losses reported fall from 28,965 to 23,736. A DC or
  MODS element, whose evidence names no fragment, is now the source field
  of its twin, in Linked Art, the RDF view and the audit.
- **The RDF view writes the record's identifiers** (ADR 0093). An ISBN,
  an ISSN, an LCCN, a 024 or 035 number, a BnF record number or ARK, a DC
  `dc:identifier`: the floor's `:canon/identifier`, written by Linked Art,
  DC, MODS and MARC 21, was lost in every RDF target. It is now written on
  the record's one Manifestation, F3 —P1_is_identified_by→ E42_Identifier
  —P190_has_symbolic_content→ the value, with no type the floor does not
  give. The audit expects these triples and flags one on another node. The
  CRM re-import, which read any node an entity is identified by as its
  title, no longer reads an identifier as one: it reports the E42 triples
  as unrecovered.
- **The RDF view reports no loss of what it writes** (ADR 0092). A
  source field read into the floor is written through its canonical twin
  (a 653 keyword as a subject, a 245 `$a` as the title): the view's loss
  report no longer says it is lost, nor the floor's title and date, which
  it writes on the WEMI entities and a time-span; the audit counts such a
  field present in RDF. On 100 DNB records the measured RDF retention is
  0.44, where the false losses made it 0.30.
- **Descriptive retention and the record's own fields** (ADR 0091).
  `palomar.retention` declares, per format and from its own
  documentation (LoC, IFLA, BnF, LIDO), the fields that describe the
  record or a copy; the audit counts their facts apart (`:record-checked`,
  `:record-present`) and gives each reported value's field and cause
  (`:lost-fields`); the campaign prints the descriptive retention beside
  the raw one; `dev/campaign/losses.clj` tallies the losses by field and
  class. Dublin Core, which has no element for the record, now reports
  such a field `:inexpressible`.
- **A guarded conversion** (ADR 0090). `convert --guard` (`:guard? true`)
  audits each record as it writes it and quarantines, instead of writing,
  any record the audit flags or cannot check, that its target does not
  describe, that is not valid, or that is outside the V1 perimeter; the
  report names each with its reasons. A stream quarantines record by
  record. Unguarded, nothing changes.
- **An occurrence of a value accounts for no other** (ADR 0089). Three
  blind spots the replayed mutation campaign found: one loss of a name's
  role accounted for two facts of that name, its creator dropped too; a
  form dropped from a text's Linked Art was found as what the text is
  about; a creator dropped went unchecked while its name was still
  written as a subject. The audit now counts role losses per fact,
  compares a text's Linked Art roles, and checks a value as the string
  audit finds it.
- **A MARC authority record is not a bibliographic description** (ADR
  0088). An INTERMARC or UNIMARC authority record went through the
  bibliographic pipeline: a person's record became a resource created by
  that person, its biographical note (600), its address (605) and its
  sources (610) became subjects, and the graph targets wrote it as a
  manifestation. Its floor is no longer projected, no subject is read from
  it, and no record target writes it; it is still read as a reconciliation
  pool and for its mentions.
- **Dublin Core writes a form as `dc:type`** (ADR 0087). A genre or form
  term (a MARC 655, a UNIMARC 608, a MODS `<genre>`) was written as
  `dc:subject`, which DCMI defines as the topic: the resource was said to
  be about `Excerpts`. It is now a `dc:type`, as the LoC's MARC to DC
  stylesheet writes it, reported as no subject on a DC reading. The audit
  no longer lets a loss of a value excuse that value read back in another
  role, and the DC reader reports each value it does not read.
- **A MARC 21 value of another resource is not the record's** (ADR 0086).
  Compared value by value with the LoC's own MARC to MODS and DC
  stylesheets, Palomar read a 264 copyright notice (`©2021`) as the
  resource's date, an 856 of second indicator 2 (a publisher's description,
  a table of contents: 3,809 links in the DNB's corpus) as its digital
  object, and the author of a related work (700/710 with `$t`, of second
  indicator other than 2) as its contributor. None is read now; each is
  reported.
- **A loss accounts only for what it names** (ADR 0085). The MODS export
  reported a contributor's role not carried with one loss naming no value,
  which the audit took for every role-less name: a creator's role dropped
  went unseen on any record with a contributor (39 of 125 mutations on the
  BnF's UNIMARC records). The loss now names each contributor, and only a
  value-less loss about the roles themselves excuses a role-less name.
  Linked Art counts every subject a shared node stands for as written: a
  second "Portraits" subject was reported as not expressed, and that loss
  excused the first one's heading, dropped.
- **An index term of no stated type** (ADR 0084). A MARC 21 653 of blank
  second indicator, a UNIMARC 610, an INTERMARC 619 of blank second
  indicator and a `dc:subject` state no type, and were read as topics: the
  MARC 21 target wrote them as 650 topical terms (57,637 DNB 653s; an
  INTERMARC place, "Champs-Elysées (Paris)", whose UNIMARC 610 lost its
  type). They are now `:term`, a kind that guesses nothing: MARC 21 writes a
  653 of blank indicators, MODS a `<topic>` as LoC's MARC to MODS stylesheet
  writes a 653, the RDF view a node of no kind.
- **A UNIMARC name is read within its field** (ADR 0083). The INTERMARC and
  UNIMARC readings of the BnF's records, keyed by ARK
  (`dev/campaign/crosscheck.clj`), disagreed on every agent: a UNIMARC
  700 `$a Eaubonne $b Gabriel-Joseph d'` was read, and written to every
  bibliographic target, as "Eaubonne". A combine mapping can now join the
  subfields of one field occurrence (`:mapping/combine-within :field`), and
  UNIMARC 700 to 702 map `$a, $b` so: two authors keep each their own
  forename. UNIMARC 001 and 003 are read as identifiers, as INTERMARC's are.
- **The audit's blind spots** (ADR 0082). The mutation campaigns counted
  rewrites as mutations (two actors of one event swapped, an identical type
  dropped): an operator now applies only when it changes what the output
  says. Of the misses left, each was a blind spot, and is closed: a Linked
  Art time-span reversed within its year; a name excused, missing or written
  as a statement, by the loss of its language; a label in a role the record
  never gives it, excused by a loss naming it; a missing maker excused by
  the loss of his other occurrence. A name whose role the source does not
  state is written to Dublin Core as `dc:contributor`, as the Library of
  Congress MODS → DC stylesheet does, no longer as a guessed `dc:creator`,
  and the audit reads it as no role, not as any. The MODS importer reads a
  `roleTerm` creator (or `cre`), which the MODS export writes back, and
  reports every other role term and `usage` it does not read.
- **What every output is** (ADR 0081). Every output of a guaranteed
  conversion holds no control character, is in Unicode NFC and is valid
  in its syntax: MARCXML against the MARC 21 slim schema, MODS against MODS
  3.7 (both vendored, never fetched), Dublin Core to the fifteen elements,
  RDF through Jena, IIIF and Linked Art as JSON documents with their
  context. A property test checks it on generated hostile records of the
  seven source formats, and every campaign on every record. Text is read
  in NFC (the DNB corpus came in NFD). The MARC 21 export now writes the
  leader the schema requires, its type of record and bibliographic level
  from the source's own leader through documented code tables (MARC 21,
  UNIMARC, INTERMARC); a record whose source states no type MARC 21 has a
  code for is not written, and the export says so and reports every value
  lost. No MARC 21 output was valid MARCXML before.
- **Known errors read out at the source** (ADR 0080). The MARC family's
  non-sorting marks (U+0098/U+009C in MARC 21, U+0088/U+0089 in the BnF's
  UNIMARC) are no longer written: a value is read without them and the
  sorting instruction is reported lost (605 to 638 DNB records out of 2 000
  wrote them in every target). A value holding a control character no
  format gives a meaning to is withheld for review, the character replaced
  by U+FFFD, and reported lost. An undated INTERMARC 619 `$z` is no longer
  read as the term's source ("Antiquité" is a period). A repeated
  INTERMARC 100 states no name rather than a wrong one. The audit reads the
  import losses a record carries, and no longer flags a 540 `$3` "digital
  reproduction", a provider's label language or an empty IIIF export's
  attribution.
- **INTERMARC's subjects are read** (ADR 0078, lot S8), as the BnF's
  INTERMARC (B) reference documents them: 600 to 608 and 610 (RAMEAU
  headings), 616 and 617 (map themes and geographic headings), 619
  (uncontrolled terms, kind by second indicator, `$z` a period when it is
  a date and the term's source otherwise), 641, 646 and 647 (BnF genre
  tables). The heading is built as the BnF displays it (`$g` in
  parentheses, `$s` after a space, a coded date by its label); 690, 691,
  676, 680 and 621 are not subjects. Each subject is linked to the
  record's Expression. The re-import audit reads a coded heading part as
  its label, and sees a heading written as a chain-valued main part
  followed by its subdivisions.
- **Dublin Core reads and writes subjects, with their language** (ADR
  0077, lot S6). A `dc:subject` or `dcterms:subject` is a topic the
  resource is about, its `xml:lang` on the subject's fragment as
  `:canon/lang`; it is no longer reported unmodelled. DC writes each
  subject, a form too, as `dc:subject` and reports what it cannot say of
  it. MODS reads and writes a subject's `@lang`, and the RDF view tags the
  heading of its node; MARC21 and Linked Art report it lost. `dc:type` is
  not read as a form.
- **MODS writes a subject's `@valueURI` only for a URI** (campaign S7). A
  RAMEAU record number (UNIMARC `$3`) or a MARC21 `$0` control number was
  written as `valueURI`, which holds a URI; it is now reported lost.
- **Two defects the subjects' first campaign found** (lot S5 measured on
  LoC and BnF). A UNIMARC 608 whose `$z` came before its `$a` gave no
  subject, and its values were lost unreported (1 BnF record, flagged on
  MARC21 and MODS); the main part is now read wherever it stands. Dublin
  Core, which writes no subject, reported the subject field without its
  values, so a subdivision written for another field ("Mississippi." as a
  place) was taken for the subject's (9 LoC MARC21 and 18 LoC MODS
  records, flagged); each subject and each of its parts is now named.
- **The RDF view and Linked Art say what a text is about** (ADR 0076, lot
  S6). A subject of a MARC21, UNIMARC or MODS record is linked to the
  record's own Expression by `P129_is_about`, or by `P2_has_type` for a
  form, as a node labelled with its heading (its authority IRI's, else the
  record's own); Linked Art writes it in the text's `about`, a form in its
  `classified_as`. What neither says (scheme, source, subdivisions, some
  kinds) is reported per subject. Dublin Core waits for a decision.
- **MODS reads subjects; MARC21 and MODS write them, and the audit checks
  them** (ADR 0075, lots S3–S5). A MODS `subject` or `genre` reaches
  `:canon/subject`. MARC21 writes each subject in the 6XX of its kind, with
  its scheme in the second indicator or `$2`, its subdivisions, `$0` and
  `$5`; MODS writes it as a `subject` or a `genre`. What a target does not
  carry is reported coord by coord. The re-import audit takes the kind as
  the role of a heading and ties scheme, id, source and subdivisions to it;
  the 6XX fields are no longer reported as dropped by the floor. A UNIMARC
  subdivision's own `$3` is reported, not carried.
- **Subjects reach the canonical floor from MARC21 and UNIMARC** (ADR
  0075, lots S1–S2). Every subject field was a native field, declared
  lost by every other target. `:canon/subject` now holds the heading, on a
  fragment qualified by its kind, relation, scheme, authority id, indexing
  source and ordered subdivisions (`palomar.plugins.subjects`). The targets
  do not write it yet and declare it lost, as before; MARC21 and MODS
  follow (S4).
- **The BnF's function codes are read** (ADR 0073). ADR 0072 read only the
  author and the translator among UNIMARC and INTERMARC codes: a score's
  composer or a map's cartographer was a presumed author, its creation a
  proposal. `resources/palomar/vocab/bnf/function-codes.edn` gives the
  MARC21 relator of 101 UNIMARC codes (the Library of Congress's conversion
  table, checked against the BnF's Appendix C) and 37 INTERMARC codes (the
  BnF's label of the same UNIMARC code, checked against the BnF's own
  conversion of 2 481 records served in both formats); excluded codes are
  listed with the reason. On the campaign's BnF corpora, stated authors go
  from 5 to 444 UNIMARC records and from 1 118 to 1 824 INTERMARC ones;
  prints, whose main entry is an engraver (`egr`), have no creation instead
  of a proposed one. `pnt`, no MARC21 code, and `prm`, which RDA does not
  name a creator of the Work, leave the creator relators.
- **A composer creates the Work; an unread code makes a presumed author**
  (review of 2026-12-20, found by the E1 campaign, ADR 0072). ADR 0071 made
  an author of `aut` and `cre` alone, so a composer, an artist or a
  cartographer in a main entry created nothing, nor did a BnF main entry
  whose UNIMARC or INTERMARC code Palomar keeps in its scheme: UNIMARC
  creators in role in the published N-Triples fell from 98.7 % to 0.3 %. The
  MARC21 creator relators RDA names now make an author; a main entry
  attesting only codes of another scheme is a presumed author, whose part in
  the creation is proposed (absent from the facts, present with the
  proposals); Linked Art declares it lost as such.
- **The creation audit reads an agent the floor does not hold** (review of
  2026-12-20, found by the E1 campaign). The INTERMARC floor lifts the 100
  alone; a translator in a 700 rightly created the Expression, and the audit,
  reading the floor, flagged 203 BnF records in every RDF target. It now
  reads such an agent from the source's occurrence, as the creation does,
  and so does Linked Art's text creator.
- **MARC21 writes no relator the source does not attest** (review of
  2026-12-20, found by the E1 campaign). A 700 that repeats the 100's name
  with no relator of its own was written with `$e contributor`, the floor's
  role, which the re-import reads as a stated relator (`ctb` since C1): the
  audit flagged 96 BnF UNIMARC records converted to MARC21, a limit the
  2026-12-17 campaign recorded, and 9 Library of Congress records whose 700
  repeats the main entry as a name-title entry. The 700 now carries only the source's
  `$e` and the MARC21 codes its occurrence attests; the tag tells the two
  fields apart.
- **A native value a mapping leaves out by its condition is declared**
  (review of 2026-12-20, C5, found by the campaign's smoke run). A MARC21
  264 `$b` is lifted to a publisher only with second indicator 1; a
  distributor's or a manufacturer's `$b` (2, 3) reached no canonical field,
  and since the 264 `$b` has a mapping the floor exporters took it for
  written: its value was neither written nor reported, and the audit
  flagged the record. Each value of a native a mapping lifts only under a
  condition (`:mapping/where`) that no canonical field holds is now one
  `:dropped` loss naming it, in DC, MARC21, MODS and IIIF.
- **An agent's attested relator is kept on the floor** (review of
  2026-12-20, C1, ADR 0071). A MARC21 `$4` code or `$e` term, a UNIMARC or
  INTERMARC `$4` code, was read only to tell occurrences apart: the floor
  kept the field's role (a 100 is `:creator`) and lost what the source says
  the agent did, so an editor in a 100 read as an author. Each code is now
  asserted on the agent's canonical fragment as `:canon/relator`, evidenced
  by its field: MARC21's code (a `$e` term through the LC relator terms),
  `aut` and `trl` for the UNIMARC and INTERMARC author and translator, any
  other code in its own scheme (`unimarc:340`). The MARC21 export writes a
  MARC21 code as the agent's `$4` and declares any other lost; the re-import
  audit compares relators agent by agent, so a relator written on another
  agent is flagged; DC, MODS and the RDF targets declare the relator lost.
- **A creation is read from the responsibility the source attests**
  (review of 2026-12-20, C2, ADR 0071). The creation step took every main
  entry for an author: a 100 `$4 trl` was proposed as the creator of the
  Work, a 100 `$4 edt` carried out the creation of the Expression as an
  author does, and a 700 `$4 trl` created nothing. The step now reads the
  agent's relators (`:canon/relator`): an author (an author relator, or a
  main entry attesting none, in whichever field) creates the Work or the
  Expression as before (ADR 0069/0070); a translator creates the record's
  Expression (an F28, asserted), its authors then the Work; an agent
  attesting any other relator carries out no creation, its relator staying
  on the floor. An added entry the source calls an author is a co-author.
  Linked Art's `created_by` follows the same reading: a translated text is
  its translator's, and an editor is no creator.
- **The audit checks the creation against the relators** (review of
  2026-12-20, C3, ADR 0071). The three cases above passed the audit as
  faithful: it checked that an agent's name was written as an event's
  actor, not which creation. An RDF or Linked Art output whose creation is
  carried out by an agent the record's relators do not make its creator (a
  Work's by a non-author, an Expression's by an editor, or by an author
  when the text is a translation) now has the actor reported
  `:misattributed`, and the verdict is flagged.
- **A split identity is migrated record by record** (review of 2026-12-20,
  C4, ADR 0071). ADR 0070 gave each record its own Expression, where one
  keyed by creator and title had been shared by several records, and a
  MARC21 record id now reads the 003 (B1): one old id became several new
  ones, which `ids-map` (one id for one) cannot say. `palomar ids-map <old>
  <new> --by-record` aligns each old record with its re-import (by id, else
  by its 001 and 003) and writes, record by record, the old and new ids of
  the record, its Manifestation, its Expression and its Work; it exits 1
  when an old record has no re-imported one. ADR 0071 documents the
  migration.
- **`--require-provenance` holds a dataset's facts graph to its sources**
  (review of 2026-12-20, B6). The check skipped every target that keeps
  history, so N-Quads and TriG wrote a fact with no provenance that
  N-Triples refused. Their facts graph states facts (ADR 0029): its
  in-force claims are now checked like N-Triples; the proposals and history
  graphs, which quote claims, and PROV-O, which records them, are not.
- **A batch digests its source once** (review of 2026-12-20, B5). Each
  record of a batch took the SHA-256 of the whole document again, so the
  import was quadratic in the document's size: 2 079 MARC21 records (3.1 MB)
  took 19.5 s to import, 1.3 s now. The digest is taken once and named by
  every record.
- **A curated record missing from its re-import reports its decisions**
  (review of 2026-12-20, B4). `carry-records` carried the decisions of each
  re-imported record and dropped, without a word, those of a curated record
  the re-import no longer holds. Each is now reported `:orphaned` for
  `:record-absent`, the summary counts them, and `palomar carry-decisions`
  exits 1.
- **A literal's language and datatype are part of its value** (review of
  2026-12-20, B3). The audit compared an RDF literal by its string alone, so
  an appellation rewritten from `@fr` to `@de`, or a plain year given a
  datatype, passed. A literal is now compared by its string, its language
  tag and its datatype (`xsd:string` read as none); the language expected is
  the one the record gives the title. Doing so showed an exporter defect: in
  N-Quads and TriG a title lost its language in the proposals and history
  graphs, whose part of the record held no language; every graph now writes
  the title's language.
- **A source with no record is not a faithful conversion** (review of
  2026-12-20, B2). `<not-a-marc-record/>` read as MARC21 gave 0 records, a
  retention of 100%, the verdict `faithful` and a validation without error.
  A MARC21 document whose root is neither a record, a collection nor an SRU
  or OAI-PMH envelope is refused; a source that holds no record fails
  `validate` (`:source/no-record`, an error), and its audit is `:unchecked`
  (exit 3) with no retention.
- **A MARC21 control number is qualified by its organisation** (review of
  2026-12-20, B1). Two records with one 001 and two 003s got one record id
  and so one Manifestation. A record with a 003 is now `:marc/o<003>-<001>-h…`
  (the digest of the pair); one without keeps `:marc/r<001>`. The MARC21
  export writes the 003 back, so the id round-trips. The ids of records with
  a 003 change: see ADR 0071 for the migration.
- **The published graph names the author** (remediation 2026-12-17, D9;
  ADR 0070). Of 200 BnF INTERMARC records, 90 name their author and none
  had a Work or an Expression without a 145 Work link; the floor proposed
  every WEMI link, so the author of 0.0% of Library of Congress records was
  in role in the published N-Triples. The Expression a Manifestation embodies
  is now the record's own, its R4 stated, and the creators carry out its
  creation (F28), stated; the Work, which clusters editions, stays proposed.
  A record that names a translator keeps the author's creation on the Work.
- **MARC21 writes an identifier with no type it may not have** (remediation
  2026-12-17, D10). The floor keeps an identifier without its MARC tag, and
  the export wrote every one in 010, an LCCN, a URL or a DOI included. It
  writes them in 024 with first indicator 8, a standard number or code of
  unspecified type, and the reader takes 024 `$a` as an identifier.
- **The Linked Art audit reads what the object is said to be about**
  (remediation 2026-12-17, D6). The structural audit read `about` and
  `represents` only on the object's visual items; a maker written as what the
  object itself is about went unseen (0 of 150 Städel records). It reads
  them on the object too now.
- **A MODS alternative title is no title proper** (remediation 2026-12-17,
  D5). The MODS reader took every `titleInfo` but the uniform one as the
  title proper, so an alternative, abbreviated or translated title (about
  530 in 2 000 Library of Congress records) became a second `:canon/title`,
  and an exporter that wrote the title as an alternative one passed the
  audit. Only the untyped `titleInfo` is the title proper now; the others
  are kept as native `:mods/variant-title`, which the floor does not lift.
- **A lost role no longer excuses a lost name** (remediation 2026-12-17,
  D4). MARC21 writes co-creators as 700 added entries and declares their
  creator role lost; the audit took that loss, which names the person, as
  accounting for the name itself, so an exporter that dropped a 700 passed
  (27 of 150 HAL records). A loss on a value's qualifier, granularity or
  provenance now accounts only for a qualifier's own value, never for the
  absence of the value it qualifies.
- **The audit sees the title and the date an RDF view writes** (remediation
  2026-12-17, D3). The floor's title is written on the record's Work,
  Expression and Manifestation appellations, its date on its publication's
  time-span; the audit looked for them on the record's own node, counted
  them lost, and the verdict of ADR 0068 named them. Bovary to Turtle now
  names the 2 authors really lost, not 30 titles and 30 dates.
- **A name written without its ISBD punctuation is present** (remediation
  2026-12-17, D2). Linked Art names a publisher "Heinemann Educational
  Books" where MARC transcribes "Heinemann Educational Books ;"; the audit
  looked for the transcription and flagged a third of the Library of
  Congress records. 500 of 500 now read faithful.
- **A value written for another field is not misplaced** (remediation
  2026-12-17, D1). A HAL record gives one URL as an identifier and as a
  relation; MARC21 and MODS write the identifier and drop the relation,
  declared. The audit took the URL in the output for a misplaced relation
  and flagged every HAL record (2 000 of 2 000); it now reports the relation
  as not written.
- **The RDF views name the author** (ADR 0069, remediation 2026-12-17, C1).
  A record's creators were left out of the LRMoo and CRM graphs and declared
  "not expressible", which LRMoo is not: thirty INTERMARC *Madame Bovary*
  records to Turtle wrote no "Flaubert" and 29 nameless ISNI Persons. The
  MARC family now writes an F27 Work Creation of the Work (or an F28
  Expression Creation) carried out by each creator, the ISNI Person named
  when the source identifies it, as sure as the WEMI links it extends:
  stated for INTERMARC with an identified Work, proposed for MARC21 and
  UNIMARC. Bovary to Turtle declares 2 creators lost instead of 30.
- **The fidelity audit measures retention and names the cause of each loss**
  (ADR 0068, remediation 2026-12-17, B5). `faithful` said nothing was lost
  unreported; it did not say anything was kept: thirty INTERMARC records of
  *Madame Bovary* to Turtle read `faithful` with 174 values written of 1 460
  and no author. The report now gives `:retention`, `:ingest-lost`,
  `:declared` (by cause: `:inexpressible`, `:unimplemented`,
  `:unclassified`) and `:core-lost`, and the text reads "faithful as
  declared … but agent, date, title values are declared lost" when one is. A
  loss may name its `:cause`; the LRMoo RDF view's "not expressible" loss
  now reads "not written by the LRMoo RDF view", `:unimplemented`. Exit codes
  are unchanged.
- **The fidelity audit judges the published output** (remediation
  2026-12-17, B4). It used to write the target with every proposal and
  without a base IRI, whatever `convert` would publish, so it could pass an
  output nobody gets. `palomar audit` now takes `--with-proposals` and
  `--base-iri` and judges what `convert` writes with them; `fidelity/audit`
  takes the same options under `:export`.
- **The fidelity audit reads Linked Art and IIIF by role** (remediation
  2026-12-17, B2, B3). Linked Art: a label in a role the record does not give
  it is invented even when the record states it elsewhere (a maker written
  as a type), and the object's names, statements and the production's begin
  and end years are compared; before, a title written as a note and swapped
  production dates passed (0 of 59 on real Städel records). IIIF: the output
  is read back by the IIIF reader and compared like DC, so a label written
  as a summary no longer passes as faithful.

- **The fidelity audit sees roles** (remediation 2026-12-17, B1). The
  re-import check of DC, MODS and MARC21 compared `[field value]`, so an
  author, a contributor and an illustrator, all `:canon/agent`, were one
  fact: an author demoted to contributor, a 100 written as a 700, or a name
  written in a second role besides its own passed as faithful (a mutation
  bench on real records: 0 of 33 to 60 such sabotages seen). Facts are now
  `[field role value]`, an invention is a fact of a field and role the record
  never states, and a value the format's reader cannot place (a `dc:subject`,
  a 600) is invented. It found one real defect: a co-creator (a UNIMARC 701
  `$4 070`) written as a MARC21 700 comes back as a contributor; the MARC21
  export now reports that role loss.

- **One authority claimed for thousands of agents** (remediation 2026-12, D2).
  The export's identity check compared every two claims to one authority
  IRI: 2 000 agents on one authority took 5.6 s, 8 000 about 90 s. The first
  claim in conflict with each is now found by bounds on the group's life
  years and event dates (`agent-events/birth-bound`), and the cannot-links
  are indexed by agent: O(k log k), 8 000 agents in 0.7 s, 20 000 in 1.7 s,
  with the same conflicts, reasons and `:with` as comparing every pair.
  The test pins the scaling, not the machine: four times the agents (2 000 →
  8 000) under eight times the time, and 8 000 under a 30 s cap that a
  coverage run's instrumentation still meets.

- **A LIDO record converts about 17 % faster to N-Triples** (remediation
  2026-12, D1). A profile of a streamed LIDO record (`docs/eval/scale.md`)
  puts the rule phases first (36 %, no single hot spot), then building the
  record (20 %) and the export (19 %). The IRI check of every triple written
  was 37 % of the export; it is now one pass over the string (19.8 → 16.5 ms
  a record). A mapping rule no longer indexes a record's attestations when
  nothing matches it.

- **The CLI writes UTF-8 whatever the locale** (remediation 2026-12, C4).
  Under a POSIX locale the JVM's stdout encoding is ASCII, and the CLI wrote
  every non-ASCII character of a document, or of its loss report, as `?`.
  `cli/emit!` now writes both streams as UTF-8 bytes. The jar smoke test
  found it.

- **The fidelity audit checks predicates, and inventions** (remediation
  2026-12, B1-B2). A harness wraps each exporter in a mutation and asks
  the audit to see it. For the N-Triples family a value is now present only
  as its own triple, predicate included, and every output triple must be
  explained by an assertion of the record (`:invented`), a dataset's graphs
  each by the assertions of its status. Before, a value moved to another
  predicate on its node, or a fact the exporter invented, went unseen.
- **Linked Art is audited by its structure** (remediation 2026-12, B5). The
  fidelity audit reads a museum object's roles from the Linked Art model's
  paths (`produced_by/carried_out_by`, `technique`, `made_of`,
  `classified_as`, `current_custodian`, `current_owner`, a VisualItem's
  `represents` and `about`) and compares them with the CIDOC-CRM paths the
  record states, under `:roles` and `:invented`. A material written as a
  technique, a type moved to what the object represents, or an invented
  actor passed before, the strings being there. A label the exporter could
  not write in its role (no URI) is accounted for by the loss that names it.
  On the six LIDO fixtures (YCBA included), every label is in its role or
  reported, and none is invented.
- **DC, MODS and MARC21 outputs are read back to check each value's role**
  (remediation 2026-12, B4). The fidelity audit re-imports these outputs
  with Palomar's own readers and compares canonical facts (an agent's name,
  a title, a date, a note…) field by field, under `:roles`; a canonical fact
  of the re-import the record never stated is `:invented`. Before, an
  author written as a subject (`dc:creator` ↔ `dc:subject`, a MODS name
  moved under `<subject>`, MARC 100 → 600) passed, since the string was
  there. Only a loss naming the field and the value accounts for a
  misplaced one. An output that cannot be read back is reported as
  `:unchecked` (intermarc-ng → MARC21: no 001).
- **Turtle, TriG and JSON-LD are audited as graphs; two Turtle writer bugs**
  (remediation 2026-12, B3). `palomar.plugins.lrmoo.rdf-read` reads back
  a stated subset of Turtle, TriG and compacted JSON-LD, and refuses the
  rest with its position; the fidelity audit checks these three outputs
  triple by triple, as the N-Triples family (before, Turtle and TriG were
  unchecked and JSON-LD only searched for strings, so a dropped or moved
  value went unseen). Apache Jena 5.2.0, a test-only dependency, is the
  reference: on every fixture record and on generated triples, rendering
  then reading gives the triples back with both readers. The generated
  triples found two writer bugs, now fixed: an IRI under a known namespace
  was compacted even when its local name is not Turtle (`crm:-x`), and a
  subject's prefix was not declared.

- **The IR refuses an inconsistent record** (remediation 2026-12, A3):
  reading or writing a record whose claim or diagnostic names a subject it
  does not carry now throws, with the offending claims.
- **A stream refuses an identity claim it cannot check** (remediation
  2026-12, A4): `convert-stream` throws on a record holding an in-force
  identity claim, which only a batch export can check against the other
  records. No streamable source states one; the documentation that called
  per-record conversion free of cross-record state is corrected
  (`docs/eval/scale.md`, A5), and so is the BIB-R claim that its limit is
  the data's, not the model's.

- **The status of a merged fact no longer depends on arrival order**
  (remediation 2026-12, A2, ADR 0064). An acceptance and a rejection of
  one fact merged to whichever came first; a duplicate proposal demoted a
  status-less fact. Merging statuses is now a join, and two decisions that
  disagree make a new pending status, `:conflicted`, which a curator
  resolves. An assertion with no status is asserted everywhere.

- **The export's identity check is linear in the batch** (remediation
  2026-12, A1). A batch conversion to an RDF target or Linked Art checked
  its records' identity claims with a scan of the batch per record and a
  scan of the alignments per agent: 20 000 curated records took 97 s, a
  million would have taken days. Both lookups are indexed once; 20 000
  records take 1.4 s. `palomar.identity-check-scale-test`.

- **No command writes over a file it reads** (lot O1, ADR 0030 amendment):
  `palomar reconcile --authorities a.edn --manifest a.edn` replaced the
  authority file with the manifest and exited 0, as `--manifest` naming
  `--model` replaced the model: only the input was compared. Every command
  now declares the files it reads and writes beside its entry in the
  dispatch table, and one guard, run before any command reads or writes,
  refuses (exit 2, naming both roles and the path) a written path that
  names another of the run's files, by any spelling, a symbolic or a hard
  link. The per-command checks of `convert` and `authorities index` are
  replaced by it, with their wording (`convert: --manifest is --out (…)`,
  `authorities index: --out is the dump (…)`); a refusal names the second
  path too when it is spelled otherwise, and a read file that is not there
  is still reported as not found first. Each written path is checked again
  just before it is published: one that came to name a file the run reads
  (a link or a hard link made during the run), or to be a link where
  nothing was, publishes nothing. A directory as `--out` or `--manifest` is
  refused (`authorities index --out <dir>` replaced an empty directory);
  `--out /dev/stdout` into a pipe is written into instead of failing;
  names are compared in NFC, folded in the root locale where case folds.
  `dev/eval/ycba/convert.clj` refuses an output name that is its input.

- **The PROV-O record keeps the history** (ADR 0025): rejected, superseded and
  retracted assertions reach the `:prov` output, reified with their status,
  where they used to be dropped while the target declared no loss. Every other
  target still leaves them out.
- **No invalid IRI is written** (ADR 0025): the RDF writers refuse one, a keyword
  id is percent-encoded (`--record-id` from a file name with a space), a blank
  node read by crm-import gets a minted id, and `apply-agent-links` refuses an
  authority id that is no IRI.
- **Interoperability audit (2026-10-25)**, items S01–S20 and several P2/P3:
  - Linked Art: a Manifestation is exported as a `LinguisticObject` (the text of
    an edition), not a `HumanMadeObject`; only an F5 Item is a physical object.
    One document per Manifestation and per Item, each following its own links.
    Publishers are a Publishing activity; contributors are reported as loss.
  - A publisher or contributor no longer keys a Work: agents carry a
    `:canon/role` (DC, MARC21 1XX/7XX, UNIMARC, INTERMARC, MODS publisher).
  - CRM import no longer downcasts an `E89` to a Work or an `E24` to an Item.
  - Rules no longer match rejected, superseded or retracted assertions, and no
    export emits them.
  - MARC field occurrences, indicators, subfield order and the leader are kept
    at ingest (as fragments and `:ns/leader`).
  - IIIF: every label/summary language and the Canvas extent are kept; only
    painted images are digital objects; a manifest missing a Presentation 3.0
    MUST is refused with a diagnostic instead of emitted invalid.
  - Exports report every predicate they do not write; a refused IIIF manifest
    reports all of them; Linked Art keeps Expression and Work titles.
  - An Expression is keyed on its title's language (original vs translation).
  - Record ids no longer collide when slugging drops information (a 40-bit
    digest of the full identifier is appended).
  - Two rules deriving one fact keep both justifications.
  - `convert --stream` no longer deletes `--out` before the move succeeds, and
    refuses an `--out` that is its own input.
  - Entity titles and concept labels are written to RDF through an E41
    Appellation (`P1_is_identified_by` → `P190_has_symbolic_content`), as
    neither R33 nor P190 may sit on a Work or a concept; the earlier Nomen form
    is still read.
  - Eval docs (BIB-R, OpenLibrary) no longer claim more than they measure.

- Self-review remediation of this line's WP-6/7 work: (1) the WEMI projection's
  loss accounting (`lrmoo.project` `language-losses`/`ambiguity-losses`) now keys
  on the same `work-title` condition that decides whether an Expression is minted
  (a new `work-title-of`), so a uniform-title-only record no longer under-reports
  language loss nor falsely reports `:ambiguity-collapsed` (latent — introduced by
  uniform-title bridging; guarded by a test). (2) `palomar.convert/convert-stream`
  via the CLI now writes `--out` atomically (temp file + rename), so a mid-stream
  parse error leaves no partial output, matching the batch path. (3)
  `curate/format-curation` tolerates a single-record `curate-record` result (no
  `:summary`) instead of NPE-ing. Plus docstring honesty (the canonical set is
  nine, not "eight"; the streamed-report import-edge caveat; DC needs `:record-id`).
- `palomar.plugins.mapping/compile-mappings` now rejects a batch whose
  mapping rules derive the same compiled rule id (a cross-plugin
  `:mapping/id` name collision), instead of silently conflating their
  provenance in the trace (ADR 0009 §Open V2).
- `palomar.model/mint-fragment-id` now rejects inputs that could collapse
  two distinct fragments onto one id: a `-` in a locator predicate's
  namespace, or a `.` in any record-id or predicate segment. Predicate
  *names* may still contain hyphens. This enforces ADR 0012's injectivity
  preconditions at construction, so a minted id always round-trips.
- `palomar.rules` produce-template substitution no longer treats a variable
  bound to `false` or `nil` as unbound. `substitute` tested a binding's truth
  instead of its presence, so a legitimately falsey-bound `:produce` variable
  raised "Unbound variable in produce template"; it now distinguishes presence
  from truth (`find` + `if-let`, as `position-match` does). Latent (no current
  rule binds a falsey value) and guarded against regression by a behavioural test.

### Changed

- **A subject says what its field says** (ADR 0230). Each BnF `$3` identifies
  the element it governs: a compound heading has no number of its own and is
  not listed by its scheme, and the RDF view gives its elements nodes with
  their numbers. An index term (653, 610, 619) is no longer what the Expression
  is about (P129): it is a text of type "Index Term" that refers to the
  resource; a trade code is a `dc:description` and a MODS note. A form is the
  type of the Manifestation or the Expression as its vocabulary states, or of
  neither. The bounds of a coded period are declared lost.
- **An identifier says what it is the number of** (ADR 0231). The ISBN of one
  volume no longer identifies the set: it is an 020 with its `$q`, a MODS
  constituent, and is declared lost elsewhere. A malformed number is an 020
  `$z`, an 022 `$y`, an 024 `$z`, or a MODS identifier with `invalid="yes"`.
- `reconcile` runs the probabilistic engine by default: 0 false merges in the
  external test, against 63 for the former default, which `--engine historical`
  keeps (ADR 0058, amendment). Without `--authorities` the output is the same.
- **Docstrings and comments describe the code, not its history**
  (remediation 2026-12, D3). `CONTRIBUTING.md` states the convention: a
  docstring in the present tense, with no reference to an audit, a
  remediation item or a work lot; those belong to the ADRs and this file.
  The references in `src/` (about 450 lines: `post-audit N, Kx`, `lot M7`,
  `remediation C1`, `audit S08`) are removed or replaced by the ADR they
  stood for; `palomar.docstring-convention-test` keeps them out. One
  diagnostic message changes with them: the LIDO natural-object warning no
  longer ends with `(post-audit 6, H2)`.

- **Entity ids are 128 bits (scheme 2) and the IR is version 2**
  (remediation 2026-12, C3; ADR 0066). `mint-entity-id` keeps 32 hex digits
  of the digest instead of 16, so two entities of one kind collide with a
  probability of about 10⁻²⁰ among 10⁹, not 3·10⁻². Every entity id changes
  once. `mint-entity-id-v1` still computes the old ids. The IR is written as
  version 2 and versions 1 and 2 are read; an older Palomar refuses a
  version 2 document rather than mixing its ids with its own. One id minted
  from two keys is an `:entity-id-collision` error, as one id with two IRIs
  already was. Assertion ids stay at 64 bits (ADR 0066 says why).

- **A local agent per occurrence; an applied link keeps it** (lot O3, ADR
  0063; ADR 0058 and 0041 amended; revised after a contradictory review).
  Three levels: the occurrence (a mention), the local agent (a hypothetical
  person or group, minted per occurrence), the identity (an authority or a
  cluster, reached by reconciliation). Two fields of one record with one
  heading are now two local agents. A name given once keeps its id (record
  and name); a name given twice or more is keyed by each occurrence's
  content (field, relators, dates, name parts), so an edit orphans an id
  and never re-points it. On the fixtures, 66 of 730 occurrence ids change,
  22 of 613 agent ones. A local agent's IRI is no stable identifier and must
  not be published as an identity. A mention id is taken only when its
  occurrence has the name and is an agent's; a proposal no occurrence takes
  is reported (`:reconcile/unplaced-proposal`). Two occurrences of one name
  are a `:proposed` `palomar:sameAgentAs` (`mentions/same-agent-proposals`),
  made by `agent-cluster/cluster-records` first and shown by `palomar
  reconcile` (`:same-agent-proposals`), unless their life dates cannot
  overlap, they give one name part two values, or, in one field (a MARC tag,
  a LIDO event), their relators (`$4`, role IRIs, MARC21 `$e` by the relator
  table) differ without the same dates. A curator's acceptance of that
  claim alone joins the two in the clustering; a policy's acceptance is a
  candidate for review; a rejection keeps them apart everywhere, the export
  and `apply-agent-links` included. `apply-agent-links` no longer types the
  authority's IRI as the person: the local agent keeps its node and an
  in-force `palomar:matchesAuthority` links it to an untyped authority. It
  never decides a pending or for-review claim (`:pending-here`,
  `:needs-review`), refuses a conflict with a
  `:reconcile/apply-identity-conflict` diagnostic, and removes a node an
  older version applied once a claim covers it. `agents/identified` reads
  the claims too (`:via`). Linked Art writes two creator occurrences of one
  name as two `Person`s; MARC21 writes a contributor named as the main entry
  as a 700 with its relator; DC, MODS and MARC21 report two identical
  occurrences they write as one name (`:ambiguity-collapsed`). No eval
  number moves.
- **An agent is no SKOS concept** (lot O2, ADR 0061). SKOS gives
  `skos:exactMatch` and `skos:closeMatch` the domain and range
  `skos:Concept` (SKOS Reference S19, S20, S39–S42), so a reasoner typed
  every linked person as a concept. Identity between agents now has
  Palomar's own relations (`palomar.identity`, `urn:palomar:vocab#`):
  `matchesAuthority` (an identity claim to an authority, was
  `exactMatch`), `resemblesAuthority` (a candidate for review, was
  `closeMatch`), `inCluster` (a membership, was `exactMatch` to the person
  node) and `sameEntityAs` (the clustering's equivalence links). Status,
  evidence, provenance and curation are unchanged. One rule says what each
  destination writes (`identity/export-rule`): in RDF, a `matchesAuthority`
  is `owl:sameAs` only when a curator accepted it, one claim at a time and
  signed (a bulk policy, `--policy accept --by` included, never qualifies:
  only `curate/decide-one` and `curate/supersede` mark a decision
  `:curated`), no conflict names it (the last clustering's, or one the
  export finds itself over the records it writes, named in the
  conversion report's `:identity-conflicts`), the authority's stated type agrees with the
  agent's kind (the `:reconcile/authority` entity now carries
  `:entity-type`), and its IRI names the person itself (an ISNI, not a
  catalogue record; GND, VIAF, Wikidata and data.bnf.fr only with a stated
  type); else Palomar's relation. Linked Art writes such a claim as the
  `equivalent` of the actor of its type, and none on a name shared by
  actors of two types; MARC21, DC, MODS and IIIF are unchanged. An old and
  a new claim of one fact are made one on upgrade. A record IRI typed as
  the person after `apply-agent-links` is left to lot O3. Concepts keep SKOS. Old IR documents, curation decisions
  included, are upgraded when read (`identity/upgrade`). A property test
  checks that no person or group gets a SKOS mapping in any fixture and
  any RDF export. The claim ids of identity claims change; the eval
  numbers do not.

- The archival view is RiC-O (ADR 0045): EAD units are `rico:RecordSet` /
  `rico:Record` with their record set type, title, identifier, date, scope,
  typed creators and `rico:isOrWasIncludedIn`, instead of LRMoo
  Manifestations; RiC-O 1.1 is vendored and checked; pure CRM reports it as
  loss.

- Archives (ADR 0044): the direction is RiC-O, not WEMI, and the EAD spoke is
  experimental until it lands; EAD unit ids now come from the finding aid's
  agency and record id and the unit's `unitid` (or position), not from the
  document's digest, so editing a note renames nothing.

- The manifest names the code that ran (`[:palomar :code]`, a digest of every
  loaded Palomar namespace's source), not only a version string; and
  `docs/guarantees.md` is checked by `palomar.guarantees-test` — every cited
  test exists, and its format lists are the registered ones.

- Occurrences and node fidelity (ADR 0043): events keep every place, agent
  and date of their field; each repeated IIIF painting is reported; `convert`
  returns an OAI response's `:deleted` identifiers; harvested records carry
  the metadata document's digest beside the response's; the RDF fidelity
  audit checks each value on its own node.

- **Facts only by default** (ADR 0042): a stating target (N-Triples, Turtle,
  JSON-LD, CRM, Linked Art, DC, MARC, MODS, IIIF) no longer states pending
  claims; `--with-proposals` / `:with-proposals? true` opts in, the report
  counts what was withheld (`:withheld-proposals`), and PROV-O, N-Quads, TriG
  and EDN keep every claim with its status. Publication events are now
  `:asserted` (transcription, scoped to their record).

- Resemblance is not identity (ADR 0041): an accepted alignment applies only
  to the records it was accepted in (`:records`, or a curator's explicit
  `:all`; an unscoped link is refused); event places and actors are scoped to
  their Manifestation; a creator-less Expression is scoped to its record.

- Identity keys are tuples (ADR 0040): minted ids hash `model/tuple-key` of
  their parts instead of a `|`-joined string, so `["a|b" "c"]` and `["a"
  "b|c"]` no longer collide; every minted id changes once. OAI record ids are
  injective and reversible (`oai/record-identifier`); the RDF/XML reader keeps
  its blank nodes apart from the document's `nodeID`s and resolves a nested
  relative `xml:base`.

- Assertion ids are spelled `:asr/h<16 hex>` (ADR 0034, amending ADR 0027):
  a name starting with a digit does not read back as EDN. PROV statement IRIs
  follow (`urn:palomar:stmt:h…`).
- The INTERMARC-NG and CRM importers stamp `:pass :ingest` (they wrote
  `:import`, which is no phase: their records failed the record schema).
- `--record-id` and the file-derived DC record id start with a letter.

- **Behaviour changes from the interoperability audit (2026-10-25):** a MARC
  record with only added entries (no 1XX) derives no Work; MARC21→DC emits 7XX
  agents as `dc:contributor` (the LoC oracle eval now reads 4/9 exact element
  types, with the divergence asserted); Linked Art roots are `LinguisticObject`;
  IIIF record ids carry a digest (`:iiif/m-<label>-h<digest>`); MARC21→IIIF
  emits no manifest (no URI id, no canvas extent) and says why; loss counts
  grow where losses used to be silent.

- **The project is now named Palomar**, and every identifier that carried the
  former name was migrated with it. Sources live under `src/palomar/` and tests
  under `test/{unit,property,integration,junit}/palomar/`; every namespace is
  `palomar.*`; the CLI is invoked as `palomar …`, with `palomar.cli` and
  `palomar.junit-runner` as the entry points. Two of the renamed identifiers
  reach the output: the synthetic fallback IRI scheme is now `urn:palomar:`
  (ADR 0013 — it applies only to minted `:ent/*` entities that carry no
  authority IRI), and the plugin ids are `:palomar/canonical`,
  `:palomar/dublin-core`, `:palomar/iiif`, `:palomar/intermarc`,
  `:palomar/intermarc-ng`, `:palomar/lrmoo`, `:palomar/marc21`, `:palomar/mods`
  and `:palomar/unimarc`, alongside the rule key `:palomar.rules/runner`.
  Consumers pinned to the previous IRI scheme or plugin ids must update.
  No mapping, rule, fixture or eval result changed: 599 tests / 2436 assertions
  pass unchanged, and the C2 Bovary, showcase-boundary and BIB-R evals return
  byte-identical numbers.

- Terminology: *FRBRisation* → *WEMI derivation (LRMoo)* across code, ADRs and
  evals; `palomar.plugins.intermarc.frbrise` → `palomar.plugins.intermarc.wemi`,
  `frbrise` → `derive-wemi`, rule `:rule.intermarc/frbrise` →
  `:rule.intermarc/derive-wemi`. No behavioural change.

- **Phases are now a single pass (ADR 0020, supersedes ADR 0004).** Each phase
  fires every matching rule once against the record as it entered the phase;
  multi-cycle execution is gone. `run-phase` loses its `{:cycles N}` options
  arity (and `run-phase-once` folds into it); `run-pipeline` / `PhaseSpec` no
  longer accept a `:cycles` key. Intra-phase chaining (rule B reacting to rule
  A's output) is now expressed across phases, not by re-running one. Dedup at
  merge (ADR 0008) is retained — it now collapses same-fact productions from
  two rules in a single pass. No pipeline used `:cycles`, so callers are
  unaffected.

- Post-Sprint-5 audit cleanup (no feature change): documentation and config
  reconciled with the tree (removed the phantom `dev.clj` / `resources`
  references); a test now guards that the core never depends on
  `palomar.plugins.*`; `palomar.plugins/topo-order` is marked `^:no-doc`
  (provisional — no consumer yet, still callable). Tracked in
  `docs/cleanup/remediation-pass.md`.

### Removed

- **Reconciliation code no command reached** (ADR 0209): the writing of
  proposals, links and memberships into records, the relational evidence
  (`palomar.agent-relations`), the EM estimate and the lane recall, with their
  tests and guarantees. `reconcile`, the identity claims an IR document holds
  and every export are unchanged.

- **The `:project` pipeline phase and multi-cycle execution (`:cycles`)** —
  both dormant (ADR 0020). `:project` appeared in every phase enum but was
  targeted by no rule: projection to the ten targets is done by exporters
  after the pipeline, and canonical→WEMI runs in `:infer`. `:cycles` (with
  `max-cycles` and `validate-cycles!`) drove a multi-pass loop no pipeline
  ever requested. The phase enum is now
  `:ingest :normalize :validate :infer :repair`. The `:repair` phase stays
  and is newly documented (ADR 0020, README, the `Phase` schema). `clj-kondo`
  and `cljfmt` stay clean.

- **Substrate right-sizing (no behaviour change): dead code with no production
  consumer.** Removed the `:requires` dependency-graph machinery from
  `palomar.plugins` — `requires-graph`, `validate-requires!`, `topo-order` and
  the private Kahn topological sort. It was documentary-only (it isolated
  nothing — no stdlib visibility or rule pools depended on it) and the real
  spoke dispatch is the `palomar.spokes` map; it was exercised only by its own
  unit tests. This resolves the provisional `^:no-doc topo-order` note above by
  removal rather than deprecation. Also removed `palomar.model/parse-fragment-id`,
  the inverse fragment-id decoder: fragments are minted by the shape adapter and
  never decoded back, so it had no caller — `mint-fragment-id` and its
  injectivity guards are unchanged. Tests for the removed code were deleted with
  it; `clj-kondo` and `cljfmt` stay clean.

- **Shape adapter reduced to its production path (XML only).** The generic shape
  adapter shipped JSON-LD *and* XML walkers plus `shape-json-plugin` /
  `shape-xml-plugin` factories, but no production spoke used them: Dublin Core
  (the sole consumer) inlines `rewrite-tags` + `ingest-xml` directly, and IIIF —
  the only JSON spoke — parses with `clojure.data.json`, not the shape JSON
  walker. Removed the JSON walker (`ingest-json` and its helpers) and both
  factories; `palomar.plugins.shape` no longer requires `palomar.xml` or
  `clojure.data.json`. The cross-format JSON↔XML equivalence (ADR 0012) was a
  tested-but-unused promise; its unit/integration tests were removed (the
  redundant `shape-integration-test` deleted; the `canonical` and
  `universal-pivot` integration tests rewritten to inline XML plugins). XML
  ingestion, fragments, the `xml:lang` qualifier and the `:trim` reconciliation
  stay fully covered by `dc-test` and the XML half of `shape-test`.

- **Plugin registry trimmed to its used surface.** Removed the unused
  `:input-format` dispatch (`select-importer` + the `:matches?` sniffing and
  "exactly one eligible" rule) — the production spoke dispatch is the
  `palomar.spokes` `format → plugin` map, not this registry — together with the
  test-only query helpers (`plugins-for-format`, `importers-for`,
  `exporters-for`) and the dead predicate-side stdlib accessors
  (`effective-predicates`, `predicate-source`): no plugin declares
  `:predicates`, so they had nothing to resolve. Kept: the Plugin schema,
  `register` / `unregister` / `lookup` / `registered-ids`, rule/mapping pooling
  (`all-rules` / `all-mappings`), the `effective-stdlib` merge with its
  collision detection, and `effective-transforms` / `transform-source` (the live
  transform side).

- **Runtime trace-query helpers removed.** `trace`, `assertions-by-rule`,
  `diagnostics-by-rule` and `productions-by-phase` were a read-side API over the
  provenance the runtime stamps, with no production consumer. The provenance
  itself is unchanged — every merged assertion/diagnostic still carries
  `[:provenance :rule]` and `[:provenance :pass]` — and the few tests that
  verified attribution now read those keys directly, so the contract stays
  covered without the helper layer.

### Security

- **XML input hardening (WP-9).** All XML importers now parse through a single
  façade, `palomar.xml`, which **refuses DTDs** (`:support-dtd false`) instead of
  calling `clojure.data.xml` directly. This closes a real `billion laughs`
  entity-expansion denial of service: `clojure.data.xml` expands internal
  general entities with no size bound and the JDK's `entityExpansionLimit` does
  not fire through its StAX path (verified — a small nested-entity payload
  expanded unbounded). Refusing DTDs also removes any DTD-borne XXE surface
  (external `SYSTEM`/`PUBLIC` entities were already unresolved by data.xml;
  `:supporting-external-entities false` is now pinned for defence in depth). No
  fixture or supported format uses a DTD, so the policy is total. Wired across
  MARC-XML (and its INTERMARC/UNIMARC/INTERMARC-NG dialects), MODS, Dublin Core
  and the generic shape adapter; pinned by `palomar.xml-test` on both the eager
  and streaming parse paths; documented in `SECURITY.md` (Hardening).

### Earlier in this line

- Property-based tests covering rule-engine determinism, triple-view
  losslessness, provenance, merge accumulation and severity ordering
  (test/palomar/property_test.clj).
- `cloverage` coverage report published as a CI workflow artifact, with
  a per-namespace plaintext summary in the run summary panel.
- `CONTRIBUTING.md`, `SECURITY.md`, GitHub issue templates and this
  changelog.
- End-to-end integration test scenario covering all four V1 phases
  (test/integration/palomar/integration_test.clj).
- Test layout reorganized into `test/unit/`, `test/property/`,
  `test/integration/` with matching `:test/unit`, `:test/property`,
  `:test/integration` aliases for category-scoped runs.
- JUnit XML output via a custom `:test/junit` runner, published to the
  GitHub check panel through `EnricoMi/publish-unit-test-result-action`.
- README badges (CI status, license, Clojure / Java version).
- Codecov integration: cloverage reports are uploaded to Codecov on
  every CI run via `codecov/codecov-action`. PRs receive a per-file
  diff coverage comment. Thresholds configured in `codecov.yml`:
  project = `auto` with 1% noise floor, patch (new code) = 80%.

### Changed

- Plugin architecture documentation: ADR 0007 revised in place to
  specify the `source` contract, reducible records, `:requires`
  topo-sort, `:input-format` dispatch, and `:plugin/spec-version`.
  ADR 0009 introduces the `:mapping` schema; ADR 0010 specifies how
  plugins extend the predicate / transform stdlib safely.
- `record-triples` now exposes the full structural vocabulary (six
  predicates, was three). `absent?` / `present?` query the unified
  triple-view rather than `:assertions` only — fixes a silent
  matcher / guard divergence.
- Productions deduplicate at merge time by structural identity
  (ADR 0008). Identical assertions or diagnostics no longer accumulate
  across cycles. `:cycles N` has clear semantics for the first time.
- `palomar.diagnostics` severity tolerance is consistent: every
  function rejects unknown severities (the schema already pins the
  enum). Format strings use uniform `pr-str` rendering across
  subjects and codes.
- `Primitive` schema rejects NaN and the infinities at validate time,
  not just at generation time.
- Rule production provenance: engine fields (`:rule`, `:pass`) are
  authoritative; template-supplied `:source`, `:derivation` and
  `:timestamp` are preserved by deep-merge.
- `compile-rule` now distinguishes pattern-bindings from guard-usages.
  A variable referenced only by a guard fails at compile time.
- `compile-rule`'s internal runner key renamed `::run` →
  `:palomar.rules/runner` for clarity in pprint / inspection.

### Added (model)

- `record-consistent?` and `explain-consistency` enforce the contract
  that assertion / diagnostic subjects match the record id or one of
  its fragment ids. Importer authors now have a first-class predicate
  to assert against.
- `finite-double?` is public so importers can guard inputs.

### Deprecated

- Nothing yet.

### Removed

- The `dev` extra-path in the `:dev` alias of `deps.edn`. The
  directory never existed; the entry was cargo-culted.

### Fixed

- See "Changed" above for the matcher / guard coherence fix and the
  no-dedup runtime drift.

### Security

- No security advisories at this time. See SECURITY.md for the
  disclosure policy.
