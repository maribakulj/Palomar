# 0069 — The creator is the actor of the creation of what the record carries

- Status: Accepted
- Date: 2026-12-17
- Extends: [ADR 0036](./0036-publication-events.md) (events
  of the MARC family) and [ADR 0046](./0046-an-identified-agent-names-its-occurrence.md)
  (an identified agent carries its name)

## Context

The RDF views (N-Triples, Turtle, JSON-LD, the CRM views) wrote no author.
A record's creators stayed `:canon/agent` literals, outside the view, and the
export declared them lost as "not expressible in the LRMoo RDF export". LRMoo
expresses them: F1 Work —R16i was created by→ F27 Work Creation
—P14 carried out by→ E39 Actor is, in its own words, the notion of the
creator of a work. The review of 2026-12-17 (§3.1–3.2) found thirty
*Madame Bovary* records converted to Turtle with "Flaubert" in none of them,
and 29 E21 Persons, minted from the INTERMARC ISNI, typed and nameless.
ADR 0046 §1 says an identified agent carries the name it identifies; the RDF
view did not honour it.

## Decision

1. **A record's creators carry out the creation of what it carries.** For a
   record of the MARC family with one Manifestation, a rule
   (`palomar.plugins.creation`, run after the publication events of ADR
   0036) writes one creation event keyed by the Manifestation:
   - an **F27 Work Creation —R16 created→ the Work** realised in the one
     Expression the Manifestation embodies;
   - else an **F28 Expression Creation —R17 created→ that Expression**;
   - else nothing: with no single Expression there is no node to hang it on.
2. **Each creator is an actor of it** (`P14_carried_out_by`): the agent the
   source identifies under that name (the INTERMARC ISNI Person), which then
   carries the name (`P190`, ADR 0046 §1), or else the occurrence's local
   agent (ADR 0063), named, the node reconciliation links to an authority.
   The name is written without the ISBD punctuation that ends the heading. A
   creator is an occurrence of the creator's responsibility
   (`palomar.mentions`); a contributor carries out no creation.
3. **The creation is as sure as the chain it extends.** Its claims take the
   weakest status of the links from the Manifestation to what it created
   (R4, and R3 for a Work): asserted for an INTERMARC record whose Work the
   source identifies, proposed where the floor only proposes its WEMI links
   (MARC21, UNIMARC). A creation hung on a proposed Work would otherwise state
   a fact about a node the published graph does not hold.
4. The pure-CRM views write F27 as an E65 Creation, F28 as an E12 Production
   and E65 Creation, R16 and R17 as P94 has created.
5. **The LRMoo view no longer declares lost an agent it writes** as the actor
   of an event (a creation or a publication); the audit counts such an agent
   present when an output's event of those classes is carried out by an
   actor so named.

## Alternatives considered

- **State the creation in any case.** With the Work proposed, a stated F27
  would float, linked to nothing the facts-only graph holds, and the audit
  would count the author as written where no consumer could reach it.
- **`dcterms:creator` on the Manifestation.** A shortcut outside LRMoo and
  CIDOC CRM, which the view does not otherwise mix in; the event path is the
  model's own.
- **An E39 Actor named and scoped to the Manifestation**, as a publisher
  is (ADR 0041). It would be a second node for the person the occurrence's
  local agent already stands for (ADR 0063), and a reconciled record would
  hold both.
- **One actor per name across the corpus.** A name is not an identity (ADR
  0018, 0041).

## Consequences

- INTERMARC records with an identified Work and author write the author in
  the published graph (facts only): Bovary to Turtle goes from 30 creators
  declared lost to 2.
- MARC21 and UNIMARC write their creators only with `--with-proposals`, as
  they write their Works; facts-only they stay declared lost, `:unimplemented`
  (ADR 0068).
- Linked Art, which writes its own production and creation paths, is not
  changed. MODS and DC, which make no events, get no creation.
