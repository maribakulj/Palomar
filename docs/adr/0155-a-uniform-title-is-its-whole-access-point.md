# 0155 — A uniform title is its whole access point

- Status: Accepted
- Date: 2026-12-30
- Amends: the uniform-title rules of the MARC 21 and UNIMARC mappings

## Context

A uniform title was read from its field's `$a` alone: MARC 21 240, UNIMARC
500. The `$a` names the work as a whole; the other elements of the access
point name what of it the resource is: a selection (`$k Selections`), a
translation (`$l English`), a medium of performance and a number (`$m
organ, $n no. 5`), a version (`$s`), a key (UNIMARC `$u Ré majeur`), a
form subheading. "Poems." stated for a book that is "Poems. Selections.
English" says that the book is the complete poems in their original
language: a false statement. On the LoC's MARC 21 lot, 240 has more than
its `$a` in 254 of 347 fields (`$a $k` 143, `$a $l` 48, `$a $k $l` 13);
on the BnF's UNIMARC lot, 500 has more in 245 of 380. The oracle's MARC 21
reader read the 240 `$a` alone too, as Palomar did, and could not see it
(ADR 0154).

## Decision

1. A MARC 21 240 is read whole: its subfields `$a $d $f $g $h $k $l $m $n
   $o $p $r $s`, in the field's order, joined by a space, as the source
   punctuates them ("Symphonies, organ, no. 5"). A UNIMARC 500 is read
   whole: `$a $h $i $k $l $m $n $q $r $s $u $w`, in the field's order,
   joined by ISBD's full stop and space. A repeated element is joined in
   its place; control subfields (digits) are no part of it.
   `:mapping/combine-order :source` joins one field's values in the order
   of its subfields rather than the rule's.
2. MARC 21 writes a MARC 21 source's 240 in its own subfields when they
   make the uniform title; otherwise the whole access point in one `$a`,
   and MODS in one `<title>` of its uniform `titleInfo`: both report, as
   under-specified, that the elements of the access point are not told
   apart (`marcxml/uniform-title-losses`).
3. The floor's uniform title is the whole access point, which names what
   of the work the resource is; the work is named by the elements that name
   it (`marcxml/uniform-work-title`): MARC 21 `$a $d $m $n $p $r`, UNIMARC
   `$a $h $i $r $s $u` (its title, its part, a musical work's medium,
   number and key). The WEMI projection keys the Work by that and names it
   so; the Expression's string is the whole uniform title. A translation
   and its original, "L'idiot de la famille. allemand. Extrait" and
   "L'idiot de la famille. français", stay one Work, "L'idiot de la
   famille", as before; "Symphonies, organ, no. 5" is no longer the same
   Work as every other of its composer's "Symphonies".
4. The audit re-reads a MARC 21 output's uniform titles as a MARC 21 reader
   joins them. The oracle's MARC 21 reader reads a 130 or 240 whole.

MARC 21 130 (a main entry by uniform title) is still not read and is
reported dropped, as before.

## Consequences

The 254 LoC and 245 BnF uniform titles of the lots keep what they say of
the resource. A uniform title from UNIMARC is written in one MARC 21 `$a`
with its elements joined, and the loss of their structure is declared.
