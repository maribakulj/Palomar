# 0076 — A subject's node in the RDF view and Linked Art

- Status: Accepted
- Date: 2026-12-22
- Details: [ADR 0075](./0075-a-subject-is-a-qualified-indexing-assertion.md)
  (decisions 3, 4, 7 and 8)

## Context

ADR 0075 puts a subject on the record's own Expression (`P129_is_about`,
`P2_has_type`) and makes it a node: its authority IRI's, else one local to
the record. It does not say of what class that node is, nor how Linked Art
writes it. Two constraints bear on the choice. A node typed `E21_Person` or
`E74_Group` with an IRI is read by `agents/identified` as an identified
agent of the record, which a subject is not (decision 8). Linked Art's
`about` holds references, each with an `id` and a type from a closed list;
its `classified_as` holds `Type`s.

## Decision

1. **The link.** A step after the projection (`subjects/add-subject-links`)
   links each subject to the Expression the record's one Manifestation
   embodies, as sure as that `R4`: `P129_is_about` for `:about`,
   `P2_has_type` for `:form`. A record with no single Manifestation and
   Expression links none, and its subjects stay reported lost.
2. **The node.** Its IRI is the subject's id when that id is an IRI;
   otherwise it is minted from the record, the heading and the kind. Its
   heading is its `P190_has_symbolic_content`, written through an
   appellation (ADR 0022).
3. **The class.** A topic or a genre is an `E55_Type`, a place an
   `E53_Place`, a period an `E4_Period`, an event an `E5_Event`; a form is
   always an `E55_Type`. A person, a family, a body, a meeting or a work is
   an `E1_CRM_Entity`: typed as an agent it would become an identified
   agent of the record. The view does not say those kinds; it reports them
   lost.
4. **Linked Art.** The text's `about` holds a reference per `:about`
   subject: `id` the node's IRI, `type` by its kind (`Type`, `Person`,
   `Group` for a family, a body or a meeting, `Place`, `Period`, `Event`,
   `PropositionalObject` for a work), `_label` the heading. Its
   `classified_as` holds each form as a `Type` classified as a genre
   (aat:300435443). A reference in `about` is no agent of the text.
5. **What is reported.** Neither view writes a scheme, an indexing source or
   the subdivisions; an id that is no IRI names no node; a kind the class or
   the type does not tell (an `E1`, a `Group`, a genre named as a subject
   read back as a topic) is lost. Each is reported per subject and coord,
   by the same read-back as MARC21 and MODS (`subjects/unwritten-coords`).

## Consequences

- The RDF view and Linked Art say what a text is about for MARC21, UNIMARC
  and MODS records; the oracle can count a subject in role there.
- A person named as a subject is a Person in Linked Art but an
  `E1_CRM_Entity` in the RDF view: the view keeps the agent readings clean
  at the cost of the kind.
- Dublin Core is not settled here: its `dc:subject` carries a language the
  floor does not model, and reading `dc:type` as a form is a choice of its
  own.

## Alternatives considered

- **`E21_Person` and `E74_Group` for a subject person or body**: the more
  exact class, but the agent readings take any such node with an IRI as an
  identified agent of the record.
- **Every node an `E55_Type`**: simpler, but it says a place or a period is
  a concept.
