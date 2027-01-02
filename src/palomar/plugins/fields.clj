(ns palomar.plugins.fields
  "The fields of a MARC-family record, each whole (ADR 0320).

   The importer keeps every field as a fragment, whose locator holds its tag,
   its occurrence, its indicators and its subfields in order
   (`palomar.plugins.marcxml`). That fragment is the node of the field. A reader
   that needs what stood together, or in what order, takes it from here, and a
   claim cites what it was read from by the same address: the fragment, and the
   place of a subfield in it.")

(defn address
  "`[tag code]` of a native predicate (`:intermarc/f245_a`), `[tag nil]` of a
   control field's (`:intermarc/f001`), or nil when it names no field."
  [predicate]
  (when-let [[_ tag code] (re-matches #"f([A-Za-z0-9]+?)(?:_(.+))?" (name predicate))]
    [tag code]))

(defn occurrences
  "The fields of `record`, in its order: `{:id :tag :occurrence :locator
   :subfields}`, each subfield `{:i :code :nth :value}`: its place in the field,
   its code, its rank among those of that code, from 1, and its text, nil when it
   has none that is read. A control field has one, of code nil."
  [record]
  (for [{:keys [id locator]} (:fragments record)
        :let  [{:keys [tag occurrence value subfields]} locator]
        :when (and tag occurrence)]
    {:id id :tag tag :occurrence occurrence :locator locator
     :subfields (if (contains? locator :value)
                  [{:i 0 :code nil :nth 1 :value value}]
                  (first (reduce (fn [[acc seen] [i [code v]]]
                                   (let [n (inc (get seen code 0))]
                                     [(conj acc {:i i :code code :nth n :value v}) (assoc seen code n)]))
                                 [[] {}] (map-indexed vector subfields))))}))

(defn- step [local attribute v n]
  (str "*[local-name()='" local "'][@" attribute "='" v "'][" n "]"))

(defn evidence
  "The evidence (ADR 0031) of the subfield at place `i` of `field`, one of
   `occurrences`."
  [{:keys [id tag occurrence subfields]} i]
  (let [{:keys [code nth]} (get subfields i)]
    {:selector {:type :xpath :value (if code
                                      (str (step "datafield" "tag" tag (inc occurrence)) "/" (step "subfield" "code" code nth))
                                      (step "controlfield" "tag" tag (inc occurrence)))}
     :fragment id}))
