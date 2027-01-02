(ns palomar.plugins.agent-ids-test
  "The identifiers a MARC-family heading gives its agent are kept on the
   agent's canonical fragment, as the source writes them: the authority
   record the name is controlled by (MARC21 `$0`, UNIMARC and INTERMARC
   `$3`) as `:canon/agent-authority`, an identifier of the agent itself
   (MARC21 `$1`, UNIMARC `$o`, INTERMARC `$1`) as `:canon/agent-id`. MARC21
   writes them back in `$0` and `$1`; MODS writes an authority URI as the
   name's `@valueURI` and an agent's identifier as a `nameIdentifier`, and
   reads them so (ADR 0110)."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [palomar.convert :as convert]
            [palomar.fidelity :as fid]
            [palomar.model :as model]))

(defn- marc-field [tag ind1 ind2 & sfs]
  (str "<datafield tag=\"" tag "\" ind1=\"" ind1 "\" ind2=\"" ind2 "\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<subfield code=\"" c "\">" v "</subfield>")))
       "</datafield>"))

(def ^:private marc-source
  (str "<collection xmlns=\"http://www.loc.gov/MARC21/slim\"><record>"
       "<leader>00000cam a2200000 i 4500</leader>"
       "<controlfield tag=\"001\">ids1</controlfield>"
       (marc-field "100" "1" " " "a" "Hugo, Victor" "e" "author." "0" "(DE-588)118554727"
                   "0" "http://id.loc.gov/authorities/names/n79091479" "1" "http://id.loc.gov/rwo/agents/n79091479")
       (marc-field "245" "1" "0" "a" "Hernani")
       (marc-field "700" "1" " " "a" "Dupont, Jean" "4" "edt" "0" "(DE-588)1")
       (marc-field "700" "1" "2" "a" "Racine, Jean." "t" "Phèdre." "0" "(DE-588)nt1")
       "</record></collection>"))

(defn- mxc-field [tag & sfs]
  (str "<mxc:datafield tag=\"" tag "\" ind1=\" \" ind2=\"1\">"
       (apply str (for [[c v] (partition 2 sfs)] (str "<mxc:subfield code=\"" c "\">" v "</mxc:subfield>")))
       "</mxc:datafield>"))

(defn- mxc-record [fmt leader & fields]
  (str "<srw:searchRetrieveResponse xmlns:srw=\"http://www.loc.gov/zing/srw/\"><srw:records><srw:record><srw:recordData>"
       "<mxc:record xmlns:mxc=\"info:lc/xmlns/marcxchange-v2\" format=\"" fmt "\" id=\"ark:/12148/cb30000002x\" type=\"Bibliographic\">"
       "<mxc:leader>" leader "</mxc:leader>"
       "<mxc:controlfield tag=\"001\">FRBNF300000020000003</mxc:controlfield>"
       (apply str fields)
       "</mxc:record></srw:recordData></srw:record></srw:records></srw:searchRetrieveResponse>"))

(def ^:private unimarc-source
  (mxc-record "UNIMARC" "     cam  22        450 "
              (mxc-field "200" "a" "Le livre")
              (mxc-field "700" "3" "16328097" "o" "ISNI0000000121187300" "a" "Cathala" "b" "Joanne" "4" "070")))

(def ^:private intermarc-source
  (mxc-record "InterMARC" "00374n6 m 22000271h 45a "
              (mxc-field "100" "3" "12508186" "1" "ISNI0000000121187300" "a" "Blegny" "m" "Nicolas de" "4" "0070")
              (mxc-field "245" "a" "Le livre")
              (mxc-field "700" "a" "Vallotti" "m" "Francesco" "3" "10245174" "4" "4010")))

(defn- ids
  "`#{[predicate agent-name id]}` of the first record of `source`."
  [from source]
  (let [r     (first (:records (convert/to-wemi from {} source)))
        live  (filter model/in-force? (:assertions r))
        names (into {} (keep #(when (and (= :canon/agent (:predicate %)) (string? (:value %))) [(:subject %) (:value %)])) live)]
    (set (keep #(when-let [n (and (#{:canon/agent-authority :canon/agent-id} (:predicate %)) (names (:subject %)))]
                  [(:predicate %) n (:value %)])
               live))))

(deftest a-heading-s-identifiers-are-its-agent-s
  (testing "MARC21: each $0 an authority, each $1 an id; a name/title entry's $0 is the work's"
    (is (= #{[:canon/agent-authority "Hugo, Victor" "(DE-588)118554727"]
             [:canon/agent-authority "Hugo, Victor" "http://id.loc.gov/authorities/names/n79091479"]
             [:canon/agent-id "Hugo, Victor" "http://id.loc.gov/rwo/agents/n79091479"]
             [:canon/agent-authority "Dupont, Jean" "(DE-588)1"]}
           (ids :marc21 marc-source))))
  (testing "UNIMARC: $3 an authority, $o an id, as written"
    (is (= #{[:canon/agent-authority "Cathala, Joanne" "16328097"]
             [:canon/agent-id "Cathala, Joanne" "ISNI0000000121187300"]}
           (ids :unimarc unimarc-source))))
  (testing "INTERMARC: $3 an authority, $1 an id; a copy's former owner is no agent"
    (is (= #{[:canon/agent-authority "Blegny, Nicolas de" "12508186"]
             [:canon/agent-id "Blegny, Nicolas de" "ISNI0000000121187300"]}
           (ids :intermarc intermarc-source)))))

(deftest marc21-writes-them-in-their-subfields
  (let [out (:output (convert/convert {:from :marc21 :to :marc21 :source marc-source}))]
    (doseq [v ["(DE-588)118554727" "http://id.loc.gov/authorities/names/n79091479" "(DE-588)1"]]
      (is (str/includes? out (str "<subfield code=\"0\">" v "</subfield>")) v))
    (is (str/includes? out "<subfield code=\"1\">http://id.loc.gov/rwo/agents/n79091479</subfield>")))
  (testing "a UNIMARC $3 is a MARC21 $0, after the code of its organization"
    (is (str/includes? (:output (convert/convert {:from :unimarc :to :marc21 :source unimarc-source}))
                       "<subfield code=\"0\">(FrPBN)16328097</subfield>"))))

(deftest mods-writes-an-authority-uri-and-an-agent-s-id
  (let [out (:output (convert/convert {:from :marc21 :to :mods :source marc-source}))]
    (is (str/includes? out "valueURI=\"http://id.loc.gov/authorities/names/n79091479\""))
    (is (str/includes? out "<nameIdentifier>http://id.loc.gov/rwo/agents/n79091479</nameIdentifier>"))
    (testing "the number of an authority record is a local identifier of the name (ADR 0270)"
      (let [loss (:loss (convert/export-records :mods (:records (convert/to-wemi :marc21 {} marc-source)) {}))
            lost (set (keep #(when (= :canon/agent-authority (get-in % [:detail :loss/source-field])) (get-in % [:detail :loss/value])) loss))]
        (is (= #{} lost))
        (doseq [n ["(DE-588)118554727" "(DE-588)1"]]
          (is (str/includes? out (str "<nameIdentifier type=\"local\">" n "</nameIdentifier>")) n))))))

(def ^:private mods-source
  (str "<mods xmlns=\"http://www.loc.gov/mods/v3\" version=\"3.7\">"
       "<titleInfo><title>Hernani</title></titleInfo>"
       "<name type=\"personal\" valueURI=\"http://id.loc.gov/authorities/names/n79091479\">"
       "<namePart>Hugo, Victor</namePart>"
       "<nameIdentifier>http://id.loc.gov/rwo/agents/n79091479</nameIdentifier></name>"
       "<name type=\"personal\"><namePart>Dupont, Jean</namePart></name>"
       "<recordInfo><recordIdentifier>ids2</recordIdentifier></recordInfo>"
       "</mods>"))

(deftest mods-reads-them
  (is (= #{[:canon/agent-authority "Hugo, Victor" "http://id.loc.gov/authorities/names/n79091479"]
           [:canon/agent-id "Hugo, Victor" "http://id.loc.gov/rwo/agents/n79091479"]}
         (ids :mods mods-source))))

(deftest every-round-trip-is-faithful
  (doseq [[from src] [[:marc21 marc-source] [:unimarc unimarc-source] [:intermarc intermarc-source] [:mods mods-source]]
          to [:marc21 :mods :dc :ntriples :turtle :jsonld :crm :linked-art]]
    (testing (str (name from) " → " (name to))
      (is (= :faithful (fid/verdict (fid/audit {:from from :to to :source src :export {:with-proposals? false}})))))))
