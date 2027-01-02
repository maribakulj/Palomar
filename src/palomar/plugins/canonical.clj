(ns palomar.plugins.canonical
  "Canonical documentary vocabulary plugin (ADR 0003).

   Two things live here, both as plain data:

   1. The `:canon/*` documentary vocabulary — the predicates that
      format plugins (Dublin Core, MARC, CIDOC, …) map their native
      terms onto so cross-source rules, validation, and projection can
      operate on a commensurable layer (ADR 0003 §Decision). The V1 set of
      eight has grown by two — `:canon/uniform-title` and `:canon/rights`
      (see below) — under ADR 0003's growth discipline.
   2. The first validation rules over that layer. Sprint 5 stood up the
      ingest → normalize path (native source → `:canon/*` assertions);
      this plugin closes the loop by *enforcing* the canonical layer —
      `title-required` is the V1 rule and the template every later
      canonical rule follows.

   ## What is and isn't a documentary predicate

   The canonical predicates describe *what* a resource is. They do not
   describe *how* a value is qualified — language, script, certainty.
   Qualifiers ride on fragments (ADR 0011), not on new top-level
   predicates. `:canon/lang` is the first such case: it is a qualifier
   coord on a fragment, minted by the shape adapter and renamed by
   qualified mappings (ADR 0009 §Qualifier). `:canon/lang` is *not* a
   documentary predicate — it is absent from `documentary-vocabulary` by
   design, not by omission. A *uniform title*, by contrast, is documentary
   (it names what the work is), so it earns a predicate, not a fragment coord.

   `:canon/role` is the second qualifier coord (added 2026-10-25, after the
   interoperability audit). It qualifies a `:canon/agent` occurrence with the
   responsibility the source states — `:creator`, `:contributor`,
   `:publisher` or `:provider` (`agent-roles`; `:provider`, added 2026-11-09,
   is a IIIF `provider`: who makes the digital resource available). It is a constant qualifier: the mapping rule
   knows the role (`dc:publisher` is always a publisher), so normalize mints the
   fragment (ADR 0009 §Qualifier). An agent with no role is one whose source did
   not say; consumers that need a creator (the Work key, Linked Art
   `created_by`) take creators first and fall back to role-less agents, never to
   a contributor or publisher.

   `:canon/relator` (added 2026-12-20, ADR 0071) qualifies a `:canon/agent`
   occurrence with what the source says the agent did: a relator code, one
   coord per code, MARC21's (`aut`, `trl`, `edt`) or, with no equivalent,
   one of its own scheme (`unimarc:330`). It is kept apart from
   `:canon/role`, which says where the record puts the agent (a 100 is
   `:creator` whatever its `$4`), and from the creation the relator is
   interpreted as (`palomar.plugins.relators`).

   Subjects (added 2026-12-22, ADR 0075). `:canon/subject` is documentary:
   an indexing assertion, the heading of what the resource is about or what
   form it has, on a fragment the record references. Its coords say what
   the heading names (`:canon/subject-kind`, `subject-kinds`), how it bears
   on the resource (`:canon/subject-relation`, `subject-relations`), its
   vocabulary (`:canon/subject-scheme`, a Subject Heading and Term Source
   code), its authority id (`:canon/subject-id`, the whole heading's; a structured
   `:canon/subject-element-id` `{:order :id}`, one element's), its indexing agency
   (`:canon/subject-source`) and, one per subdivision, a structured
   `:canon/subject-subdivision` `{:order :kind :text}`.

   Statements (added 2026-12-31, ADR 0190). `:canon/statement` is
   documentary: one area of the resource's description as its source divides
   it (title and responsibility, edition, publication, physical description,
   series, language…), on a fragment the record references. Its coords say
   which area (`:canon/statement-area`), what a publication area states
   (`:canon/statement-event`) and, one per part, a structured
   `:canon/statement-part` `{:order :kind :text}`. The fields are read by
   `palomar.plugins.statements`, which holds the values each coord takes.

   `:canon/width` and `:canon/height` (added 2026-10-25) qualify a
   `:canon/digital-object` with the extent of the IIIF Canvas it is painted on
   (positive integers). The IIIF importer reads them from the source; a Canvas
   MUST have an extent, so the IIIF exporter places an image only when both
   are known.

   `:canon/note-kind` (added 2026-10-25) is a constant qualifier on a
   `:canon/note` saying what kind of note the source field was: `:abstract`
   (MODS abstract, MARC 520, UNIMARC 330), `:contents` (MARC 505, UNIMARC 327),
   `:credits` the performers (MARC 511, UNIMARC 323), `:production-credits`
   (MARC 508, UNIMARC 322), `:bibliography` (MARC 504, UNIMARC 320),
   `:thesis` (MARC 502, UNIMARC and INTERMARC 328; ADR 0277),
   `:frequency` (MARC 310, UNIMARC 326), `:audience` (MARC 521, UNIMARC 333),
   `:system-requirements` (MARC 538, UNIMARC 337; ADR 0233), `:access`, who may consult it (MARC 506,
   UNIMARC 371), `:holding`, what the library has of it (INTERMARC 393 and 385,
   a MARC 500 of `$5`; ADR 0270), or `:attribution` (a IIIF `requiredStatement`, written
   \"label: value\"; added 2026-11-09). A general note has none. It lets the
   MARC, MODS and IIIF exports write each note back to its own field.

   Rights (added 2026-11-09). `:canon/rights` is documentary: a rights
   statement — a URI (Creative Commons, RightsStatements.org) or a text (DC
   `dc:rights`, IIIF `rights`, MODS `accessCondition`, MARC 540). A rights
   statement with no `:canon/rights-scope` is the described resource's own;
   `:canon/rights-scope :digital-surrogate` (`rights-scopes`) says it holds for
   the digital surrogate only (a IIIF manifest's rights), not for the work.
   Rights that hold for one image only qualify that `:canon/digital-object`:
   `:canon/image-rights` (a IIIF painted Image body's `rights`) and
   `:canon/canvas-rights` (its Canvas's). An attribution note (a IIIF
   `requiredStatement`) keeps its label apart, `:canon/note-label`, with the
   label's language, `:canon/note-label-lang`.
   `:canon/agent-id` qualifies a `:canon/agent` with an identifier its source
   gives the agent itself (a IIIF Agent's `id`, which an Agent MUST have; a
   MARC21 `$1`, a MODS `nameIdentifier`), and `:canon/agent-authority` with
   the authority record its source controls the name by (a MARC21 `$0`, a
   UNIMARC or INTERMARC `$3`, a MODS name's `@valueURI`; ADR 0110). Each is
   the source's own value, as written, not a reconciled authority.

   ## The core stays vocabulary-blind

   This is a plugin like any other (ADR 0003 §Consequences). The core —
   model, rules, runtime, diagnostics — never sees `:canon/*`; to it
   these are opaque keywords. The dependency arrow points one way: the
   core never depends on this namespace (guarded by
   `palomar.architecture-test`). Everything here is plain data
   (ADR 0007): no requires, nothing to load-order. Deep rule validity is
   the compiler's job — consumers `compile-rules` these, and
   `palomar.plugins.canonical-test` asserts they do so cleanly.
   Accordingly the vocabulary is versioned with this plugin, independent
   of the core spec-version (ADR 0003 §Consequences).")

;; ---------------------------------------------------------------------------
;; Documentary vocabulary (ADR 0003 §Decision)
;;
;; The closed V1 starter set. It grows by deliberate addition justified
;; by a concrete use case, never by anticipation (ADR 0003 §Consequences,
;; growth discipline). Mirrors `palomar.model/structural-vocabulary` for
;; the `:meta/*` layer: a set plus a membership predicate.
;; ---------------------------------------------------------------------------

(def documentary-vocabulary
  "The canonical documentary predicates (ADR 0003 §Decision, grown by discipline).

   Each names *what* is described; qualifiers such as `:canon/lang` are
   excluded by design — they ride on fragments (ADR 0011), see the
   namespace doc.

   `:canon/uniform-title` is the ninth, added 2026-06-06 under the growth
   discipline for a concrete, measured use case: the cataloguer's controlled
   work title (MARC 240, MODS/UNIMARC uniform title) is the WEMI-derivation Work key
   that unifies an edition's transcribed-title variants — the floor projection
   keys the Work on it when present, raising recall against an independent gold
   (`docs/eval/bibr-work-clustering.md`). It describes *what the work is*, distinct
   from `:canon/title` (the manifestation's transcribed title).

   `:canon/rights` is the tenth, added 2026-11-09: every floor spoke
   but one has a field for the rights a resource is under (DC `dc:rights`, MODS
   `accessCondition`, MARC 540, IIIF `rights`), and a IIIF manifest's rights
   were reported as import loss for want of a home."
  #{:canon/title
    :canon/uniform-title
    :canon/rights
    :canon/identifier
    :canon/agent
    :canon/date
    :canon/relation
    :canon/note
    :canon/subject
    :canon/statement
    :canon/digital-object
    :canon/loss-marker})

(def qualifier-coords
  "The canonical qualifier coords (ADR 0011): predicates that ride on a
   fragment to qualify a documentary value, never documentary themselves."
  #{:canon/lang :canon/role :canon/width :canon/height :canon/note-kind
    :canon/image-rights :canon/canvas-rights :canon/agent-id :canon/agent-authority :canon/rights-scope
    :canon/note-label :canon/note-label-lang :canon/relator
    :canon/subject-kind :canon/subject-relation :canon/subject-scheme :canon/subject-id :canon/subject-element-id
    :canon/subject-source :canon/subject-subdivision
    :canon/statement-area :canon/statement-event :canon/statement-part})

(def rights-scopes
  "The values a `:canon/rights-scope` coord takes on a `:canon/rights` fragment:
   `:digital-surrogate`, rights of the digital reproduction (a IIIF manifest's),
   not of the work. A rights statement with no scope is the resource's own."
  #{:digital-surrogate})

(def agent-roles
  "The values a `:canon/role` coord takes on a `:canon/agent` fragment."
  #{:creator :contributor :publisher :provider})

(def subject-kinds
  "The values a `:canon/subject-kind` coord takes: what a subject's heading
   names (ADR 0075). `:term` is an index term whose source states no type:
   no topic, place or name is to be guessed of it (ADR 0084)."
  #{:topic :person :family :corporate :meeting :work :place :period :event :genre :term})

(def subject-relations
  "The values a `:canon/subject-relation` coord takes: how a subject bears on
   the resource, what it is about, what form it has, what it shows; an
   `:index-term` is one its source files it under and says no more of."
  #{:about :form :depicts :index-term})

(def note-kinds
  "The values a `:canon/note-kind` coord takes on a `:canon/note` fragment."
  #{:abstract :contents :credits :attribution :production-credits :bibliography :thesis :frequency :audience :system-requirements :holding :access})

(defn documentary?
  "True if `predicate` is one of the canonical documentary
   predicates (ADR 0003 §Decision).

   The parallel of `palomar.model/structural?` for the documentary
   layer. Qualifier coords (`:canon/lang`, …), structural predicates
   (`:meta/*`) and native source predicates (`:dc/title`, …) are all
   false: only the canonical set are documentary."
  [predicate]
  (contains? documentary-vocabulary predicate))

;; ---------------------------------------------------------------------------
;; Validation rules (ADR 0002 rule DSL, run in the :validate phase)
;;
;; Validation rules are first-class data: they emit `:diagnostic`
;; productions, never throw, and attach the diagnostic to its subject
;; (ADR 0001). The runtime stamps each diagnostic's provenance with this
;; rule's id and the :validate phase, so `palomar.diagnostics` can filter
;; by rule or phase downstream.
;; ---------------------------------------------------------------------------

(def title-required-rule
  "Every record should carry a `:canon/title`. The `[?r :meta/kind ?k]`
   pattern anchors `?r` to the record id (every record has exactly one
   `:meta/kind`); the `absent?` guard then queries the record's unified
   triple view for any `:canon/title` and fires only when none is found.

   Severity is `:warning`, not `:error`: a titleless record is
   incomplete, not malformed — it still round-trips and projects. Under
   the default `:errors-only` failure policy a missing title does not
   fail a run; callers wanting stricter gating pass `:errors-and-warnings`
   to `palomar.diagnostics/should-fail?`. The `:missing-title` code
   matches the diagnostic vocabulary the runtime's own examples use."
  {:id      :rule.canonical/title-required
   :phase   :validate
   :match   '[[?r :meta/kind ?k]
              (absent? ?r :canon/title)]
   :produce {:diagnostic {:severity :warning
                          :code     :missing-title
                          :subject  '?r
                          :message  "Record has no :canon/title assertion"}}
   :doc     "Warn when a record carries no :canon/title (ADR 0003)."})

(def agent-role-known-rule
  "A `:canon/role` coord takes a value from `agent-roles`. A mapping that writes
   another value would silently change what keys the Work (only `:creator` does),
   so it is flagged."
  {:id      :rule.canonical/agent-role-known
   :phase   :validate
   :match   [['?f :canon/role '?role]
             (list 'not-in? '?role (vec (sort agent-roles)))]
   :produce {:diagnostic {:severity :warning
                          :code     :unknown-agent-role
                          :subject  '?f
                          :message  "agent role is not :creator, :contributor, :publisher or :provider"}}
   :doc     "Warn on a :canon/role outside the agent-role vocabulary."})

(def note-kind-known-rule
  "A `:canon/note-kind` coord takes a value from `note-kinds`; another value
   would send the note to no field on export."
  {:id      :rule.canonical/note-kind-known
   :phase   :validate
   :match   [['?f :canon/note-kind '?kind]
             (list 'not-in? '?kind (vec (sort note-kinds)))]
   :produce {:diagnostic {:severity :warning
                          :code     :unknown-note-kind
                          :subject  '?f
                          :message  "note kind is not :abstract, :contents, :credits or :attribution"}}
   :doc     "Warn on a :canon/note-kind outside the note-kind vocabulary."})

(def no-blank-value-rule
  "A documentary value that is empty or whitespace once trimmed carries nothing
   and is usually a mapping or source defect."
  {:id      :rule.canonical/no-blank-value
   :phase   :validate
   :match   '[[?s ?p ?v]
              (in? ?p [:canon/title :canon/uniform-title :canon/identifier :canon/agent
                       :canon/date :canon/relation :canon/note :canon/digital-object :canon/rights
                       :canon/subject])
              (matches? ?v "^[\\s\u00A0]*$")]
   :produce {:diagnostic {:severity :warning
                          :code     :blank-value
                          :subject  '?s
                          :message  "a canonical documentary value is blank"}}
   :doc     "Warn on a blank canonical documentary value."})

(def subject-kind-known-rule
  "A `:canon/subject-kind` takes a value from `subject-kinds`, and a
   `:canon/subject-relation` one from `subject-relations`: another value
   sends the subject to no field on export."
  {:id      :rule.canonical/subject-kind-known
   :phase   :validate
   :match   [['?f '?p '?v]
             (list 'in? '?p [:canon/subject-kind :canon/subject-relation])
             (list 'not-in? '?v (vec (sort (concat subject-kinds subject-relations))))]
   :produce {:diagnostic {:severity :warning
                          :code     :unknown-subject-kind
                          :subject  '?f
                          :message  "a subject's kind or relation is outside the subject vocabulary"}}
   :doc     "Warn on a subject kind or relation outside its vocabulary."})

(def date-has-a-year-rule
  "A `:canon/date` normally carries a year (`1862`, `[1957?]`, `c1999`, an ISO
   date). One with no run of three or four digits cannot be placed in time by
   any consumer; it is kept, and reported for review."
  {:id      :rule.canonical/date-has-a-year
   :phase   :validate
   :match   '[[?s :canon/date ?d]
              (matches? ?d "(?s)^(?!.*\\d{3,4})")]
   :produce {:diagnostic {:severity :info
                          :code     :date-without-year
                          :subject  '?s
                          :message  "the :canon/date has no recognisable year"}}
   :doc     "Report a :canon/date with no three- or four-digit year."})

(def rules
  "The canonical validation rule set, exercised end-to-end by
   `palomar.canonical-integration-test`: a title is present, an agent role and a
   note kind and a subject kind are from their vocabularies, no documentary value is blank, a date has a year
   (validation was the title rule alone, so VALID meant little).
   Each rule checks a predicate a spoke actually produces (growth discipline,
   ADR 0003 §Consequences). None is an error: they report incompleteness or
   likely defects, and the caller's policy decides what fails."
  [title-required-rule agent-role-known-rule note-kind-known-rule subject-kind-known-rule no-blank-value-rule date-has-a-year-rule])

;; ---------------------------------------------------------------------------
;; Plugin map (ADR 0007)
;;
;; A plain data plugin carrying only `:rules`. It declares no importer or
;; mapping: format plugins produce `:canon/*`; this plugin validates it.
;; `palomar.plugins/all-rules` pools these for compilation, and any
;; registry that also holds a documentary plugin gets canonical
;; validation for free.
;; ---------------------------------------------------------------------------

(def plugin
  "The canonical vocabulary plugin (ADR 0003/0007): ships the documentary
   vocabulary (as the `documentary-vocabulary` value) and the canonical
   validation `rules`. Register it alongside any documentary plugin to
   enforce the canonical layer over that plugin's normalized output."
  {:plugin/spec-version 1
   :id                  :palomar/canonical
   :rules               rules
   :doc                 "Canonical documentary vocabulary and its V1 validation rules (ADR 0003)."})
