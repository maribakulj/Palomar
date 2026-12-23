# Vendored XML schemas

Kept at the path of their URL, so the LIDO validator
(`palomar.plugins.lido-schema`) resolves every import from here and never
fetches one. Downloaded on 2026-10-28, unmodified.

- `www.lido-schema.org/schema/v1.0/lido-v1.0.xsd`: LIDO 1.0. Copyright
  2009-2010 ICOM-CIDOC for the Data Harvesting and Interchange Working Group,
  licensed under the Creative Commons Attribution-ShareAlike 3.0 License
  (see the notice in the file).
- `www.lido-schema.org/schema/v1.1/lido-v1.1.xsd`: LIDO 1.1. Copyright
  2009-2021 ICOM-CIDOC for the LIDO Working Group, licensed under
  CC BY 4.0 (see the notice in the file).
- `schemas.opengis.net/gml/3.1.1/`: GML 3.1.1, which both LIDO schemas
  import. Copyright Open Geospatial Consortium, under the terms of
  <http://www.opengeospatial.org/legal/> (its SMIL 2.0 part: copyright W3C,
  <http://www.w3.org/Consortium/Legal/>).
- `www.w3.org/`: the XML namespace schemas (`xml.xsd`) and XLink
  (`1999/xlink.xsd`), which GML imports. Copyright W3C, under the W3C
  Software and Document License.
- `www.loc.gov/standards/marcxml/schema/MARC21slim.xsd`: the MARC 21 XML
  schema, version 1.2; `www.loc.gov/standards/mods/v3/mods-3-7.xsd`: MODS
  3.7, with the XML namespace schema (`www.loc.gov/mods/xml.xsd`) and the
  XLink schema (`www.loc.gov/standards/xlink/xlink.xsd`) it imports, each
  at the URL its import names. Library of Congress, downloaded on
  2026-12-22, unmodified. The output invariants
  (`palomar.eval.output-invariants`, ADR 0081) validate the MARC 21 and
  MODS outputs against them.
