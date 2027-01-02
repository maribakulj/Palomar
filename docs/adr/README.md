# Architecture Decision Records

Structural decisions that shape the Palomar core. Each ADR is a standalone
document: context, decision, consequences. New major decisions get their own
ADR; supersessions are explicit, not silent edits.

**Status convention.** Status records the *decision*, not the build. An accepted
decision may be only partly implemented; where the gap is material the ADR carries
an `## Implementation status` section listing what is built vs decided-but-unbuilt,
and the index below is annotated *"partially implemented — see ADR"*. This keeps a
decision from being read as shipped code (an audit honesty rule).

## Index

| # | Title | Status |
|---|---|---|
| [0001](./0001-assertion-based-ir.md) | Assertion-based internal representation | Accepted |
| [0002](./0002-edn-as-dsl.md) | EDN as the rule DSL, no parser | Accepted (extended by 0035) |
| [0003](./0003-core-vs-canonical-vocabulary.md) | Structural vocabulary at core, documentary vocabulary in a plugin | Accepted (extended by 0013, 0021; `:canon/rights` added 2026-11-09) |
| [0004](./0004-fixed-passes-over-fixpoint.md) | Fixed passes in V1, fixpoint deferred | Superseded by 0020 |
| [0005](./0005-status-model.md) | Dual status model: machine truth and human workflow | Accepted (extended by 0023, 0028; amended by 0064) |
| [0006](./0006-deps-resolution-and-sandbox.md) | Maven coordinates by default, git override alias for restricted networks | Accepted |
| [0007](./0007-plugins-as-data.md) | Plugins as data, not protocols | Accepted |
| [0008](./0008-idempotency-at-merge.md) | Idempotency at merge: productions deduplicate by structural identity | Accepted (amended by 0020, 0023, 0027) |
| [0009](./0009-mapping-schema.md) | Mapping schema: data-shaped sugar over rules | Accepted (partially superseded by 0011; extended by 0021, 0036 and 0083) |
| [0010](./0010-stdlib-extensibility.md) | Stdlib extensibility: predicates and transforms via plugins | Accepted |
| [0011](./0011-fragments-for-qualified-values.md) | Fragments as the canonical home for qualified values | Accepted (entity-minting added by 0014; normalize-minted fragments by 0021) |
| [0012](./0012-fragment-identity-scheme.md) | Fragment identity scheme | Accepted (extended by 0016) |
| [0013](./0013-lrmoo-rich-pivot.md) | LRMoo as the rich pivot vocabulary, via a derived typed view | Accepted (partially implemented — see ADR; the floor's Expression amended by 0070) |
| [0014](./0014-runtime-entity-minting.md) | Runtime entity minting (amends 0011) | Accepted |
| [0015](./0015-loss-model.md) | Loss model: unit, edges, categories, metric | Accepted (partially implemented — see ADR; extended by 0024, 0033 and 0068) |
| [0016](./0016-wemi-derivation.md) | WEMI derivation under LRMoo: synthesizing entities, identity, and reconciliation | Accepted (partially implemented; scale layer in 0018; id width amended by 0066; a record without a Work link amended by 0070; the 145 link amended by 0171; a performance and the key of the proposed Work amended by 0222, 0223) |
| [0017](./0017-entity-representation.md) | Synthesized entity representation (entities on records) | Accepted (`:key` added by 0066) |
| [0018](./0018-entity-resolution-at-scale.md) | Entity resolution at scale: reconcile-to-authority, equivalence as assertion, revisability | Accepted (partially implemented — see ADR; §2 amended by 0032; the amendments M4 (EM) and M8, and the writing of proposals, withdrawn by 0209) |
| [0019](./0019-conversion-directionality.md) | Conversion directionality: spokes bidirectional, hub a target, CRM→LRM a downcast | Accepted (partially implemented — see ADR; partially superseded by 0022) |
| [0020](./0020-single-pass-and-retire-project-phase.md) | Single pass per phase; retire the `:project` phase and `:cycles` | Accepted |
| [0021](./0021-responsibility-kind-and-extent-qualifiers.md) | Responsibility, note kind and extent as qualifier coords; constant qualifiers | Accepted (amended 2026-11-09: rights, attribution, provider) |
| [0022](./0022-domain-faithful-serialisation.md) | Domain-faithful serialisation: no super-class downcast, titles through a Nomen, editions are texts | Accepted |
| [0023](./0023-justifications-and-status-at-export.md) | Every justification is kept; out-of-force claims are never read or written | Accepted (amended by 0025) |
| [0024](./0024-observed-loss.md) | Observed loss: occurrence-level fidelity audit, exports name what they omit | Accepted |
| [0025](./0025-history-target-and-iri-safety.md) | The provenance record keeps the history; no invalid IRI is ever written | Accepted |
| [0026](./0026-ontology-conformance.md) | RDF output is checked against the vocabularies' own files | Accepted |
| [0027](./0027-assertion-identity-and-annotations.md) | An assertion is identified by its content; statements about it are annotations | Accepted (id spelling amended by 0034; merged status amended by 0064) |
| [0028](./0028-curation-decisions-as-annotations.md) | Curation decisions are kept on the record and written to PROV-O | Accepted |
| [0029](./0029-named-graph-datasets.md) | Facts, proposals, history and provenance in separate named graphs | Accepted |
| [0030](./0030-run-manifest.md) | A conversion can write a manifest of everything its output depends on | Accepted |
| [0031](./0031-source-evidence.md) | Every value keeps where it was read in its source | Accepted (the images of one Canvas amended by 0173) |
| [0032](./0032-graded-alignments.md) | Alignments are graded SKOS mapping claims, never owl:sameAs | Accepted (how proposals are written withdrawn by 0209; the predicates stand) |
| [0033](./0033-loss-taxonomy-and-relation-fidelity.md) | Loss aspects, a projection edge, and relation fidelity | Accepted (extended by 0065) |
| [0034](./0034-library-api-and-edn-ir.md) | A stable library API and the pivot as an EDN file | Accepted (IR version 2 by 0066; `carry-decisions` added by 0067) |
| [0035](./0035-construct-templates.md) | Graph templates in the rule language: construct, mint, optional, not | Accepted |
| [0036](./0036-publication-events.md) | Publication and production events | Accepted (the creation of what a record carries added by 0069; the values of a UNIMARC 214 amended by 0181; the groups of one field amended by 0225) |
| [0037](./0037-oai-pmh-and-dcmi-terms.md) | OAI-PMH responses and DCMI Terms | Accepted |
| [0038](./0038-authority-files.md) | Authority files as reconciliation pools | Accepted |
| [0039](./0039-archival-description.md) | Archival description: EAD units and EAC-CPF authorities | Accepted (amended by 0044; repeated elements amended by 0175) |
| [0040](./0040-tuple-keys.md) | Identity keys are tuples, never joined strings | Accepted |
| [0041](./0041-resemblance-identity-shared-node.md) | Resemblance is not identity, and identity alone shares a node | Accepted (amended by 0063) |
| [0042](./0042-facts-only-by-default.md) | A target that states facts states only facts, by default | Accepted |
| [0043](./0043-occurrences-and-node-fidelity.md) | Occurrences are kept, deletions reported, values checked on their node | Accepted |
| [0044](./0044-archives-toward-ric-o.md) | Archives project to RiC-O, not to WEMI; EAD ids come from the source | Accepted (direction) |
| [0045](./0045-ric-o-projection.md) | The archival view is RiC-O | Accepted |
| [0046](./0046-an-identified-agent-names-its-occurrence.md) | An identified agent names the occurrence it identifies | Accepted (honoured in the RDF view by 0069) |
| [0047](./0047-durable-archival-ids.md) | An archival id moves only when the source gives no better | Accepted |
| [0048](./0048-a-manifest-independent-of-what-is-loaded.md) | A manifest names the source tree and the runtime, not what is loaded | Accepted |
| [0049](./0049-a-target-says-what-it-can-describe.md) | A target says what it can describe | Accepted |
| [0050](./0050-marc21-for-archives.md) | MARC21 for archives is a profile of its own | Accepted |
| [0051](./0051-marc21-authority-for-eac-cpf.md) | An EAC-CPF record is a MARC21 authority record | Accepted |
| [0052](./0052-museum-objects-from-lido.md) | A museum object is a CIDOC CRM object, read from LIDO | Accepted |
| [0053](./0053-marc21-for-museum-objects.md) | MARC21 for museum objects is a profile of its own | Accepted |
| [0054](./0054-who-created-a-museum-object.md) | Who created a museum object is said by the role, not by the event | Accepted |
| [0055](./0055-a-projection-states-what-its-rules-declare.md) | A projection states as facts only the relations its rules declare | Accepted |
| [0056](./0056-who-did-what-and-what-it-shows-are-rules.md) | Who did what in an event, and what a work shows, are rules | Accepted |
| [0057](./0057-the-identity-relation-between-persons.md) | Persons are clustered under constraints, and `skos:exactMatch` is written only where its transitivity holds | Accepted (amended by 0061; memberships written into records withdrawn by 0209) |
| [0058](./0058-a-mention-is-one-occurrence.md) | A mention is one occurrence, read from itself alone, whatever the format | Accepted (amended by 0063; partially superseded by 0241 for trade marks) |
| [0059](./0059-record-identity-is-not-entity-identity.md) | Record identity is not entity identity | Accepted |
| [0060](./0060-candidate-generation-is-not-ranking.md) | Candidate generation is not ranking: lanes find, the matcher decides | Accepted (`rank`, `candidate-sets` and `recall` removed by 0209; what a `$3` may do amended by 0210) |
| [0061](./0061-an-agent-is-no-skos-concept.md) | An agent is no SKOS concept: identity has its own relations, and each export writes its own term | Accepted (amended by 0063) |
| [0062](./0062-what-a-weight-may-say-and-when-a-candidate-competes.md) | What a weight may say, and when a second candidate competes | Accepted |
| [0063](./0063-occurrence-local-agent-identity.md) | The occurrence, the local agent and the identity; a pseudonym is a relation between two identities | Accepted (the writers of claims removed by 0209; decisions carried across re-imports by 0067) |
| [0064](./0064-merging-statuses-is-a-join.md) | Merging statuses is a join; two decisions that disagree are a conflict | Accepted |
| [0065](./0065-fidelity-is-checked-both-ways.md) | Fidelity is checked both ways | Accepted (verdict text and report amended by 0068) |
| [0066](./0066-entity-ids-scheme-2.md) | Entity ids, scheme 2: 128 bits, a kept key, a map between schemes | Accepted |
| [0067](./0067-decisions-survive-a-reimport.md) | A curation decision survives a re-import: it is carried by the claim's fingerprint | Accepted |
| [0068](./0068-retention-and-the-causes-of-loss.md) | The audit measures retention and names the cause of each loss | Accepted |
| [0069](./0069-the-creator-is-the-actor-of-a-creation.md) | The creator is the actor of the creation of what the record carries | Accepted (target and status amended by 0070; who creates, by the attested relator, amended by 0071) |
| [0070](./0070-the-record-s-own-expression-is-stated.md) | The Expression a record carries is its own, and stated | Accepted (the translator and the migration of its ids amended by 0071; the 145 link amended by 0171; the author of an uncoded translation superseded by 0221; the key of a UNIMARC Expression amended by 0226) |
| [0071](./0071-the-attested-responsibility-is-kept-apart-from-its-interpretation.md) | The responsibility a source attests is kept apart from its interpretation | Accepted (who is an author amended by 0072; decision 2 superseded for the MARC family by 0220) |
| [0072](./0072-a-creator-s-relator-is-read-or-presumed.md) | A creator's relator is read, or the creation is presumed | Accepted (the creator relators and the BnF codes amended by 0073; decision 2 partially superseded by 0180) |
| [0073](./0073-bnf-function-codes-are-read-through-the-published-lists.md) | The BnF's function codes are read through the published lists | Accepted (the engraver settled by 0074; INTERMARC 0590 added by 0220) |
| [0074](./0074-a-print-s-engraver-is-a-contributor.md) | A print's engraver is a contributor | Accepted |
| [0075](./0075-a-subject-is-a-qualified-indexing-assertion.md) | A subject is a qualified indexing assertion on the floor | Accepted (its views detailed by 0076; its language and Dublin Core by 0077; INTERMARC by 0078; a term of no stated type amended by 0084) |
| [0076](./0076-a-subject-s-node-in-the-rdf-view-and-linked-art.md) | A subject's node in the RDF view and Linked Art | Accepted |
| [0077](./0077-a-subject-s-language-and-dublin-core-subjects.md) | A subject's language, and Dublin Core's subjects | Accepted (a `dc:subject`'s kind amended by 0084; a form written as `dc:type` by 0087) |
| [0078](./0078-intermarc-subjects-as-the-bnf-documents-them.md) | INTERMARC's subjects, as the BnF documents them | Accepted (an undated 619 `$z` amended by 0080; a 619 of blank second indicator by 0084) |
| [0079](./0079-the-v1-perimeter-and-what-counts-as-an-error.md) | The V1 perimeter, and what counts as an error | Accepted (its perimeter amended by 0088: MARC authority records are not converted) |
| [0080](./0080-known-errors-read-out-at-the-source.md) | Known errors, read out at the source | Accepted |
| [0081](./0081-what-every-output-is.md) | What every output is | Accepted (the refused types partially superseded by 0195) |
| [0082](./0082-the-audit-s-blind-spots.md) | The audit's blind spots | Accepted |
| [0083](./0083-a-unimarc-name-is-read-within-its-field.md) | A UNIMARC name is read within its field | Accepted |
| [0084](./0084-an-index-term-of-no-stated-type.md) | An index term of no stated type | Accepted |
| [0085](./0085-a-loss-accounts-only-for-what-it-names.md) | A loss accounts only for what it names | Accepted |
| [0086](./0086-a-marc21-value-of-another-resource.md) | A MARC 21 value of another resource is not the record's | Accepted |
| [0087](./0087-a-form-is-a-dc-type.md) | Dublin Core writes a form as `dc:type` | Accepted |
| [0088](./0088-an-authority-record-is-no-description.md) | A MARC authority record is not a bibliographic description | Accepted (extended to MARC 21 by 0172) |
| [0089](./0089-an-occurrence-accounts-for-no-other.md) | An occurrence of a value accounts for no other | Accepted |
| [0090](./0090-a-guarded-conversion.md) | A guarded conversion writes only what the audit vouches for | Accepted |
| [0091](./0091-the-record-s-own-fields.md) | The record's own fields, and descriptive retention | Accepted |
| [0092](./0092-a-field-written-through-its-twin.md) | A source field written through its canonical twin is written | Accepted |
| [0093](./0093-identifiers-in-the-rdf-view.md) | The RDF view writes the record's identifiers on its Manifestation | Accepted |
| [0094](./0094-linked-art-reports-what-it-does-not-write.md) | Linked Art reports no loss of what its document writes | Accepted |
| [0095](./0095-notes-in-the-rdf-view.md) | The RDF view writes the record's notes on its Manifestation | Accepted |
| [0096](./0096-a-blank-value-is-no-value.md) | A value of white space only is no value | Accepted |
| [0097](./0097-a-value-read-in-two-fields-is-read-in-each.md) | A value read in two fields is read in each | Accepted |
| [0098](./0098-an-object-not-said-to-be-made-shows-nothing-in-linked-art.md) | An object not said to be made shows nothing in Linked Art | Accepted |
| [0099](./0099-two-rules-of-one-field-place-by-occurrence.md) | Two rules of one field place their values by occurrence | Accepted |
| [0100](./0100-a-numeric-subfield-is-no-part-of-a-heading.md) | A numeric subfield is no part of a MARC21 heading | Accepted |
| [0101](./0101-a-corporate-name-is-read-with-its-subordinate-units.md) | A corporate name is read with its subordinate units | Accepted |
| [0102](./0102-an-iiif-loss-names-what-it-loses.md) | An IIIF loss names what it loses | Accepted |
| [0103](./0103-a-mods-part-number-and-name-are-read.md) | A MODS part number and part name are read, in a title and in a subject | Accepted |
| [0104](./0104-an-intermarc-record-s-agents-are-its-headings.md) | An INTERMARC record's agents are its 1XX and 7XX headings | Accepted (72X and 73X on the floor: partially superseded by 0242) |
| [0105](./0105-a-marc21-number-field-is-an-identifier.md) | A MARC21 number field is an identifier of the resource | Accepted (the field it is written in amended by 0196) |
| [0106](./0106-a-marc21-uncontrolled-name-is-a-contributor.md) | A MARC21 uncontrolled name is a contributor | Accepted |
| [0107](./0107-a-subject-s-scheme-in-the-rdf-view.md) | The RDF view writes a subject's scheme as its authority document | Accepted |
| [0108](./0108-a-subject-s-id-in-the-rdf-view.md) | The RDF view writes a subject's id that is no IRI on its node | Accepted |
| [0109](./0109-a-mods-name-s-marc-relator-code.md) | A MODS name's MARC relator code is read and written | Accepted |
| [0110](./0110-an-agent-s-authority-and-id.md) | An agent's authority record and identifier are kept and written | Accepted |
| [0111](./0111-an-agent-s-ids-in-the-rdf-view.md) | An agent's authority and ids in the RDF view | Accepted |
| [0112](./0112-the-v1-bound-rests-on-institutional-concordance.md) | The V1 bound rests on concordance with the institutions' conversions | Accepted |
| [0113](./0113-an-inferred-actor-is-stated-as-its-field-reads-it.md) | An inferred actor is stated as its field reads it | Accepted |
| [0114](./0114-an-unnamed-place-or-publisher-is-no-entity.md) | An unnamed place or publisher is no entity | Accepted |
| [0115](./0115-a-lido-actor-of-no-stated-kind-is-no-person.md) | A LIDO actor of no stated kind is no person | Accepted |
| [0116](./0116-marc21-writes-an-agent-in-the-field-of-its-kind.md) | MARC21 writes an agent in the field of its kind | Accepted |
| [0117](./0117-the-audit-compares-the-kind-of-each-agent.md) | The audit compares the kind of each agent | Accepted |
| [0118](./0118-a-name-of-no-stated-kind-is-no-person.md) | A name of no stated kind is no person | Accepted |
| [0119](./0119-a-coded-function-that-does-not-assert-creation-wins.md) | A coded function that does not assert creation wins over the field | Accepted |
| [0120](./0120-a-date-is-of-the-event-its-field-states.md) | A date is of the event its field states | Accepted |
| [0121](./0121-a-link-to-a-part-is-not-the-resource-s-object.md) | A link to a part is not the resource's digital object | Accepted |
| [0122](./0122-one-record-does-not-decide-the-batch.md) | One record does not decide the fate of the batch | Accepted (a MARCXChange record with no ARK amended by 0182) |
| [0123](./0123-a-built-value-is-not-a-stated-one.md) | A built value is not a stated one, and a heading is typed whole | Accepted |
| [0124](./0124-the-marc21-export-writes-the-indicators-a-source-states.md) | The MARC21 export writes the indicators a source states | Accepted |
| [0125](./0125-a-subject-is-checked-by-the-kind-its-field-states.md) | A subject is checked by the kind its field states | Accepted |
| [0126](./0126-an-authority-of-no-stated-type-is-no-person.md) | An authority of no stated type is no person | Accepted |
| [0127](./0127-records-of-one-identifier-are-sorted-before-any-is-written.md) | Records of one identifier are sorted before any is written | Accepted |
| [0128](./0128-a-date-of-no-stated-event-is-no-publication-date.md) | A date of no stated event is no publication date | Accepted |
| [0129](./0129-a-unimarc-alternative-responsibility-is-a-contributor.md) | A UNIMARC alternative responsibility is a contributor | Accepted |
| [0130](./0130-an-agent-of-no-stated-role-is-no-creator.md) | An agent of no stated role is no creator | Accepted |
| [0131](./0131-a-record-the-target-cannot-write-is-counted-refused.md) | A record the target cannot write is counted refused | Accepted |
| [0132](./0132-a-marc-21-indicator-is-never-guessed.md) | A MARC 21 indicator is never guessed | Accepted (partially superseded by 0247) |
| [0133](./0133-a-linked-art-actor-is-referenced-by-its-record-s-own-node.md) | A Linked Art actor is referenced by its record's own node | Accepted |
| [0134](./0134-an-output-states-no-identifier-or-event-kind-its-source-does-not.md) | An output states no identifier or event kind its source does not | Accepted (the images of one Canvas amended by 0173) |
| [0135](./0135-a-qualifier-loss-accounts-only-for-a-value-read-back-in-its-field.md) | A qualifier loss accounts only for a value read back in its field | Accepted |
| [0136](./0136-the-imprint-of-an-unpublished-resource-dates-its-creation.md) | The imprint of an unpublished resource dates its creation | Accepted |
| [0137](./0137-a-manuscript-is-not-published.md) | A manuscript is not published, and a publication stays one | Accepted (a statement of no stated event partially superseded by 0197) |
| [0138](./0138-a-creator-by-its-relator-code-is-referenced.md) | A creator that only its relator code makes one is referenced | Accepted |
| [0139](./0139-an-origin-info-value-not-read-is-reported.md) | An originInfo value the MODS reader does not read is reported | Accepted |
| [0140](./0140-a-rejected-attribution-names-no-maker.md) | A rejected attribution names no maker | Accepted |
| [0141](./0141-a-month-is-a-time-span-and-a-bound-not-written-is-lost.md) | A month is a time-span, and a bound not written is reported | Accepted |
| [0142](./0142-the-audit-checks-a-design-and-no-role-loss-excuses-more.md) | The audit checks a design's creator, and a lost role excuses no more | Accepted |
| [0143](./0143-a-field-lost-beside-a-form-of-the-same-string-is-reported.md) | A field lost beside a form of the same string is reported | Accepted |
| [0144](./0144-a-value-written-as-often-as-stated-is-written.md) | A value written as often as it is stated is written | Accepted |
| [0145](./0145-what-the-v10-control-lot-showed.md) | What the V10 control lot showed | Accepted |
| [0146](./0146-what-the-v11-control-lot-showed.md) | What the V11 control lot showed | Accepted |
| [0147](./0147-a-person-is-named-by-the-whole-heading.md) | A person is named by the whole heading | Accepted |
| [0148](./0148-a-name-and-a-title-name-a-work.md) | A name and a title name a work | Accepted |
| [0149](./0149-what-a-mods-record-says-of-a-value-is-read-with-it.md) | What a MODS record says of a value is read with it | Accepted |
| [0150](./0150-a-formula-for-no-date-is-no-date.md) | A formula for no date is no date | Accepted |
| [0151](./0151-a-title-with-a-part-is-the-part-s-title.md) | A title with a part is the part's title | Accepted |
| [0152](./0152-an-identifier-is-of-the-kind-its-source-states.md) | An identifier is of the kind its source states | Accepted |
| [0153](./0153-a-main-entry-that-is-no-author-is-a-contributor-in-every-target.md) | A main entry that is not an author is a contributor in every target | Accepted (agents of a copy amended by 0224) |
| [0154](./0154-the-oracle-explains-no-strict-part.md) | The oracle explains no strict part | Accepted |
| [0155](./0155-a-uniform-title-is-its-whole-access-point.md) | A uniform title is its whole access point | Accepted |
| [0156](./0156-a-year-before-the-common-era-is-no-linked-art-bound.md) | A year before the common era is no Linked Art bound | Accepted |
| [0157](./0157-errors-of-reading-are-mutated-and-seen.md) | Errors of reading are mutated and seen | Accepted |
| [0158](./0158-no-node-is-named-by-an-iri-built-from-an-ark.md) | No node is named by an IRI built from its source record's ARK | Accepted |
| [0159](./0159-a-name-s-form-is-written-only-where-it-is-established.md) | A name's form is written only where it is established | Accepted (partially superseded by 0248) |
| [0160](./0160-a-title-s-parts-are-in-the-field-s-order.md) | A title's parts are in the field's order | Accepted |
| [0161](./0161-a-publisher-is-typed-by-its-own-mentions.md) | A publisher is typed by its own mentions | Accepted |
| [0162](./0162-a-mods-title-with-a-part-is-the-part-s-title.md) | A MODS title with a part is the part's title | Accepted |
| [0163](./0163-a-main-entry-of-no-author-written-a-creator-is-flagged.md) | A main entry of no author written a creator is flagged | Accepted |
| [0164](./0164-a-meeting-is-named-with-its-parts.md) | A meeting is named with its parts | Accepted |
| [0165](./0165-each-uncontrolled-term-is-a-subject.md) | Each uncontrolled term is a subject | Accepted |
| [0166](./0166-a-function-term-is-read-as-the-source-writes-it.md) | A function term is read as the source writes it | Accepted |
| [0167](./0167-a-statement-s-agent-and-date-are-of-the-event-it-states.md) | A statement's agent and date are of the event it states | Accepted (the groups of one field amended by 0225) |
| [0168](./0168-an-export-says-where-each-fact-is-or-why-not.md) | An export says, fact by fact, where it is written or why not | Accepted |
| [0170](./0170-a-document-is-read-in-the-encoding-it-states.md) | A document is read in the encoding it states | Accepted |
| [0171](./0171-a-145-link-names-the-work.md) | A 145 link names the Work | Accepted (UNIMARC 500 and INTERMARC 144 added by 0226) |
| [0172](./0172-a-marc21-record-is-of-the-format-its-leader-states.md) | A MARC 21 record is of the format its Leader states | Accepted |
| [0173](./0173-the-images-of-one-canvas-stay-on-it.md) | The images of one Canvas stay on it | Accepted |
| [0174](./0174-an-option-a-command-does-not-take-is-refused.md) | An option a command does not take is refused | Accepted |
| [0175](./0175-every-occurrence-of-an-archival-element-is-read.md) | Every occurrence of an archival element is read | Accepted |
| [0176](./0176-the-audit-of-an-rdf-view-has-its-own-terms.md) | The audit of an RDF view says what it expects with its own terms | Accepted |
| [0180](./0180-a-function-palomar-cannot-read-presumes-no-author.md) | A function Palomar cannot read presumes no author | Accepted |
| [0181](./0181-a-unimarc-214-says-its-event-by-its-own-indicator.md) | A UNIMARC 214 says its event by its own indicator | Accepted |
| [0182](./0182-a-marcxchange-record-is-identified-by-its-ark-or-its-001.md) | A MARCXChange record is identified by its ARK, or by its 001 | Accepted |
| [0190](./0190-the-floor-carries-the-areas-of-the-description.md) | The floor carries the areas of the description | Accepted |
| [0191](./0191-a-bnf-main-entry-is-the-creator-as-the-bnf-publishes-it.md) | A BnF main entry is the creator, as the BnF publishes it | Accepted (copies and presumed authors superseded by 0224) |
| [0192](./0192-dublin-core-and-mods-write-the-statements-from-one-table.md) | Dublin Core and MODS write the statements from one table | Accepted |
| [0195](./0195-the-marc-21-type-of-a-bnf-record-is-the-bnf-s-own.md) | The MARC 21 type of a BnF record is the one the BnF gives it | Accepted |
| [0196](./0196-a-marc-21-coded-field-says-what-the-source-codes.md) | A MARC 21 coded field says what its source codes, and a number is in its field | Accepted |
| [0197](./0197-the-marc-21-description-is-its-source-s-areas.md) | The MARC 21 description is written from its source's areas | Accepted |
| [0198](./0198-the-graph-says-what-the-record-describes.md) | The graph says what the record describes | Accepted (coded dates and country partially superseded by 0244) |
| [0199](./0199-every-named-agent-is-stated-in-its-function.md) | Every named agent is stated, in its function | Accepted (main authors, translations and recordings amended by 0220, 0221; a 723 is no agent: partially superseded by 0241) |
| [0200](./0200-linked-art-types-a-document-by-what-it-holds.md) | Linked Art types a document by what it holds | Accepted (non-validating documents and part_of partially superseded by 0243) |
| [0201](./0201-a-claim-taken-out-of-force-takes-what-rests-on-it.md) | A claim taken out of force takes what rests on it | Accepted |
| [0202](./0202-a-fragment-goes-with-the-link-to-it.md) | A fragment goes with the link to it | Accepted |
| [0203](./0203-two-decisions-on-one-record-are-a-collision.md) | Two decisions on one record are a collision | Accepted |
| [0204](./0204-a-decision-is-carried-only-if-it-holds.md) | A decision is carried only if it holds | Accepted |
| [0205](./0205-a-reader-accounts-for-every-leaf-of-its-document.md) | A reader accounts for every leaf of its document | Accepted |
| [0206](./0206-a-reader-reads-what-the-source-prefers-and-qualifies.md) | A reader follows what the source says of its values | Accepted |
| [0207](./0207-archival-readers-write-no-role-or-date-the-source-does-not.md) | The archival readers write no role and no date the source does not state | Accepted |
| [0208](./0208-intermarc-ng-is-a-demonstration-and-says-so.md) | INTERMARC-NG is a demonstration, and says what it does not read | Accepted |
| [0209](./0209-no-command-writes-an-identity-claim.md) | No command writes an identity claim, so no code does | Accepted |
| [0210](./0210-the-numbers-a-record-states-decide-first.md) | The authority numbers a record states decide before its names | Accepted |
| [0211](./0211-reconciliation-compares-whole-headings.md) | Reconciliation compares whole headings | Accepted |
| [0212](./0212-a-mark-that-carries-the-word-is-kept.md) | A mark that carries the word is kept | Accepted |
| [0213](./0213-a-document-that-is-not-what-it-is-said-to-be-is-refused.md) | A document that is not what it is said to be is refused | Accepted |
| [0214](./0214-every-record-read-has-a-fate.md) | Every record read has a fate | Accepted |
| [0220](./0220-the-main-author-made-the-whole-an-added-entry-a-part.md) | The main author made the whole, an added entry a part | Accepted |
| [0221](./0221-the-author-of-a-work-is-not-the-maker-of-its-translation.md) | The author of a work is not the maker of its translation, nor of its recording | Accepted |
| [0222](./0222-an-identity-is-the-isni-of-its-own-field.md) | An identity is a valid ISNI, and of the agent of its own field | Accepted |
| [0223](./0223-a-performance-is-no-manifestation.md) | A performance is no Manifestation, and a serial is one in a state | Accepted |
| [0224](./0224-dublin-core-names-who-the-bnf-s-names.md) | An agent of a copy is not written, a presumed author is a contributor | Accepted |
| [0225](./0225-a-publication-field-is-read-group-by-group.md) | A publication field is read group by group | Accepted |
| [0226](./0226-one-record-in-the-bnf-s-two-formats-has-one-expression.md) | One record in the BnF's two formats has one Expression, and one Work | Accepted |
| [0230](./0230-a-subject-says-what-its-field-says.md) | A subject says what its field says: which element a number identifies, and what a term is to the resource | Accepted |
| [0231](./0231-an-identifier-says-what-it-is-the-number-of.md) | An identifier says what it is the number of, and a malformed one is not of its kind | Accepted |
| [0233](./0233-a-note-is-read-by-what-its-field-is-for.md) | A note is read by what its field is for, and one on a copy is declared | Accepted |
| [0234](./0234-a-series-has-a-heading-and-a-part-a-host.md) | A series has a heading and a part a host; a uniform title is read in INTERMARC too | Accepted |
| [0240](./0240-a-performance-is-no-publication.md) | A performance is no publication | Accepted |
| [0241](./0241-a-trade-mark-is-no-agent.md) | A trade mark is no agent | Accepted |
| [0242](./0242-the-key-title-and-the-publisher-s-headings-of-intermarc.md) | The key title and the publisher's headings of INTERMARC are on the floor | Accepted |
| [0243](./0243-every-linked-art-document-validates.md) | Every Linked Art document validates against the published schema | Accepted |
| [0244](./0244-a-creation-is-dated-and-placed-by-what-the-record-codes.md) | A creation is dated and placed by what the record codes, and each publisher by its own group | Accepted |
| [0245](./0245-a-number-is-written-with-whose-it-is.md) | A MARC 21 number is written with whose it is | Accepted |
| [0246](./0246-a-marc-21-record-says-who-made-it-and-not-when-it-was-converted.md) | A MARC 21 record says who made it, and not when it was converted | Accepted |
| [0247](./0247-a-title-with-no-filing-mark-is-filed-from-its-first-character.md) | A title with no filing mark is filed from its first character | Accepted |
| [0248](./0248-the-form-of-a-name-is-read-from-its-heading.md) | The form of a name is read from its heading | Accepted |
| [0249](./0249-a-life-date-and-a-number-have-marc-21-s-form.md) | A life date, a number and a single date have MARC 21's form | Accepted |
| [0255](./0255-what-the-cataloguer-made-is-not-transcribed.md) | What the cataloguer made is not given as transcribed | Accepted |
| [0256](./0256-each-element-of-a-uniform-title-has-its-place.md) | Each element of a uniform title has its place | Accepted |
| [0257](./0257-the-other-subject-lists-of-the-bnf-are-subjects.md) | The other subject lists of the BnF are subjects | Accepted |
| [0258](./0258-another-title-and-a-related-resource-say-what-they-are.md) | Another title and a related resource say what they are | Accepted |
| [0259](./0259-a-class-mark-has-its-scheme.md) | A class mark has its scheme | Accepted |
| [0270](./0270-an-agent-has-its-dates-its-function-and-its-number.md) | An agent has its dates, its function and its number in every document format | Accepted |
| [0271](./0271-a-made-thing-is-no-manifestation.md) | A made thing is no Manifestation | Accepted |
| [0272](./0272-a-performance-is-an-activity.md) | A performance is an activity | Accepted |
| [0273](./0273-a-trade-mark-is-a-note-where-nothing-is-made-for-it.md) | A trade mark is a note where a format has nothing for it | Accepted |
| [0274](./0274-the-type-of-a-resource-is-said-by-its-codes.md) | The type of a resource is said by its codes too | Accepted |
| [0275](./0275-the-order-of-a-field-says-what-goes-with-what.md) | The order of a field says what goes with what | Accepted |
| [0276](./0276-a-coded-year-is-kept-as-it-is-coded.md) | A coded year is kept as it is coded | Accepted |
| [0277](./0277-a-note-is-read-with-what-its-field-says-it-is.md) | A note is read with what its field says it is | Accepted |
| [0278](./0278-the-making-of-an-object-is-a-production.md) | The making of an object is a production | Accepted |
| [0279](./0279-what-is-measured-of-a-coin-a-track-or-a-map.md) | What is measured or credited of a coin, a track or a map is said | Accepted |
| [0250](./0250-a-mark-says-what-a-year-is-of.md) | A mark says what a year is of | Accepted |
| [0251](./0251-nothing-is-said-of-an-agent-whose-name-is-out-of-force.md) | Nothing is said of an agent whose name is out of force | Accepted |
| [0252](./0252-the-audit-holds-an-output-against-tables-of-its-own.md) | The audit holds an output against tables of its own | Accepted |
| [0253](./0253-a-subfield-that-is-read-is-written-or-declared.md) | A subfield that is read is written or declared | Accepted |
| [0254](./0254-a-record-takes-a-time-proportional-to-its-length.md) | A record takes a time proportional to its length | Accepted |
| [0280](./0280-a-body-is-named-with-what-tells-it-from-another.md) | A body is named with what tells it from another | Accepted |
| [0281](./0281-a-concept-is-its-list-and-its-number.md) | A concept is its list and its number | Accepted |
| [0282](./0282-an-isni-is-an-address-and-a-function-has-its-name.md) | An ISNI is an address, and a function has its name | Accepted |
| [0283](./0283-a-field-marc-21-has-once.md) | A field MARC 21 has once | Accepted |
| [0284](./0284-a-value-is-judged-in-its-own-field.md) | A value is judged in its own field | Accepted |
| [0285](./0285-the-uniform-title-of-an-anonymous-work.md) | The uniform title of an anonymous work | Accepted |
| [0286](./0286-a-code-is-its-term.md) | A code is its term, and a heading is whole | Accepted |
| [0287](./0287-who-made-the-words-of-a-score.md) | Who made the words of a score did not make the work | Accepted |
| [0288](./0288-what-the-other-subfields-say.md) | What the other subfields say | Accepted |
| [0289](./0289-what-marc-21-has-a-field-for.md) | What MARC 21 has a field for | Accepted |
| [0290](./0290-a-record-has-the-type-its-other-codes-say.md) | A record has the type its other codes say | Accepted |
| [0291](./0291-a-703-of-an-author-names-an-author.md) | A 703 of an author names an author | Accepted |
| [0292](./0292-linked-art-gives-the-dates-of-a-life.md) | Linked Art gives the dates of a life | Accepted |
| [0293](./0293-a-body-of-no-stated-form-is-an-index-term.md) | A body of no stated form is an index term | Accepted |
| [0294](./0294-the-audit-takes-an-element-where-marc-21-has-it.md) | The audit takes an element where MARC 21 has it | Accepted |
| [0295](./0295-an-imprint-names-only-what-is-a-plain-name.md) | An imprint names only what is a plain name | Accepted |
| [0296](./0296-a-code-says-what-its-list-says.md) | A code says what its list says, for its own subfield | Accepted |
| [0297](./0297-who-did-something-to-a-copy-and-who-drew-a-map.md) | Who did something to a copy, and who drew a map | Accepted |
| [0298](./0298-a-wrong-number-and-a-year-before-our-era.md) | A wrong number, and a year before our era, are said to be so | Accepted |
| [0299](./0299-the-audit-holds-the-kind-of-a-text.md) | The audit holds the kind of a text, and not its words only | Accepted |
| [0300](./0300-the-mods-export-keeps-a-ledger.md) | The MODS export keeps a ledger | Accepted |
| [0310](./0310-a-code-is-never-shown-as-a-word.md) | A code is never shown as a word | Accepted |
| [0311](./0311-an-assigned-agent-is-classified-by-its-function.md) | An assigned agent is classified by its function | Accepted |
| [0312](./0312-the-first-indicators-of-028-and-490.md) | The first indicators of 028 and 490 say what the source says | Accepted |
| [0313](./0313-an-element-is-written-once.md) | An element is written once | Accepted |
| [0314](./0314-what-stays-declared-of-a-list-and-of-an-agent.md) | What stays declared of a list, and of an agent of several records | Accepted |
