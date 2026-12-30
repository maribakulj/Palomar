# 0158 — No node is named by an IRI built from its source record's ARK

- Status: Accepted
- Date: 2026-12-30
- Amends: [ADR 0123](./0123-a-built-value-is-not-a-stated-one.md)

## Context

The WEMI view of an INTERMARC record named its Manifestation by an IRI it
built from the record's ARK: `http://data.bnf.fr/` followed by the ARK.
The INTERMARC-NG import did the same for each Work, Expression,
Manifestation and subject entity record. Every export wrote the node under
that IRI: Linked Art's `LinguisticObject`, the LRMoo and CIDOC CRM graphs,
the inferences included (the Expression Palomar mints, the Work it
proposes). ADR 0123 withdrew the built IRI as an identifier, not as the
node's name. The final independent review (B6) suspected that the IRI is
not what data.bnf.fr names so.

Checked on data.bnf.fr (cb33843532q, content negotiation, 2026-12-30): the
document at `https://data.bnf.fr/ark:/12148/cb33843532q` describes
`…/cb33843532q` as a `skos:Concept`, whose `foaf:focus` is
`…/cb33843532q#about`, the `Manifestation` (RDA's class C10007, FRBR's
Manifestation); the Expression is `…#Expression`. Palomar's built IRI is
the BnF's concept, under `http` where the BnF writes `https`. Typing it a
`LinguisticObject`, an F3 Manifestation, an F1 Work or an E53 Place says of
the BnF's description what Palomar says of the resource, under the BnF's
name.

## Decision

1. No node is named by an IRI Palomar builds from a record's identifier.
   The Manifestation of an INTERMARC record, and each entity of an
   INTERMARC-NG record, is Palomar's node, under Palomar's IRI
   (`urn:palomar:`, or the base IRI the caller gives).
2. The identifier the source states stays an identifier of the node:
   - an INTERMARC record's 003 (ADR 0123);
   - an INTERMARC-NG Manifestation's ARK (`:canon/identifier`);
   - each other INTERMARC-NG entity record's ARK, an entity's
     `:identifiers`, written as an `E42_Identifier` of its node and, for a
     Work, as an `Identifier` of Linked Art's `PropositionalObject`.

   No equivalent is written. `#about` is what data.bnf.fr names the
   Manifestation, but no record states it, and that data.bnf.fr gives every
   ARK a document was not established.
3. An IRI a source states that names the entity itself is kept as its
   node's: an ISNI, a LIDO actor's or concept's URI, an authority
   reconciliation's (ADR 0061).
4. An entity that an identifier its source states fixes is certified, as
   one with an authority IRI is.

## Consequences

No Palomar statement is published under a data.bnf.fr IRI. A consumer
that joined Palomar's output with data.bnf.fr by IRI joins it by the ARK
the identifiers give. The gold sets of the reconciliation benchmarks name
agents by their data.bnf.fr IRIs; agents are not concerned.
