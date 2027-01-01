(ns palomar.plugins.unread-test
  "The accounting step of the tree readers (ADR 0205): a leaf no one read is
   a loss, whatever it is called."
  (:require [clojure.test :refer [deftest is testing]]
            [palomar.diagnostics :as dx]
            [palomar.plugins.unread :as unread]
            [palomar.xml :as rx]))

(defn- x [& steps] (apply str (map (fn [[n i]] (str "/*[local-name()='" n "'][" i "]")) (partition 2 steps))))

(deftest the-leaves-of-an-xml-tree
  (let [root [(rx/parse-str "<a k=\"v\" e=\"\"><b>1</b><b><c>2</c></b><n>mixed <i r=\"q\">in</i> text</n><b> </b></a>") (x "a" 1)]
        ls   (fn [read & more] (map (juxt :field :path :value) (apply unread/xml-leaves root read more)))]
    (testing "every text and every attribute, with the path the readers write; blank ones are none"
      (is (= [["a.k" (str (x "a" 1) "/@k") "v"]
              ["b" (x "a" 1 "b" 1) "1"]
              ["c" (x "a" 1 "b" 2 "c" 1) "2"]
              ["n" (x "a" 1 "n" 1) "mixed in text"]
              ["i.r" (str (x "a" 1 "n" 1 "i" 1) "/@r") "q"]]
             (ls #{}))))
    (testing "an element read whole is read with what it holds, its attributes and the elements apart excepted"
      (is (= ["a.k" "i.r"] (map first (ls #{(x "a" 1)}))))
      (is (= ["a.k" "c" "i.r"] (map first (ls #{(x "a" 1)} #{"c"})))))))

(deftest a-leaf-not-read-is-a-loss
  (let [leaves [{:field "b" :name "b" :path 1 :value "x"} {:field "b" :name "b" :path 2 :value "x"}
                {:field "b" :name "b" :path 3 :value "y"} {:field "b.t" :name "@t" :path 4 :value "z"}
                {:field "b.id" :name "@id" :path 5 :value "i"}]
        losses (unread/losses {:subject :r/one :format "f" :label "F" :read #{3} :ignored {"@id" "an anchor"}} leaves)]
    (testing "one per distinct field and value, named, but for what was read and what the reader gives a reason to ignore"
      (is (= [[:f/b "x" :value] [:f/b.t "z" :qualifier]]
             (map (juxt dx/loss-source-field #(get-in % [:detail :loss/value]) dx/loss-aspect) losses)))
      (is (every? #(= [:dropped :import :r/one] [(dx/loss-category %) (dx/loss-edge %) (:subject %)]) losses))
      (is (re-find #"2 times" (:message (first losses)))))))

(deftest the-leaves-of-a-json-value
  (testing "every scalar with the keys and ranks that lead to it; a null is no value"
    (is (= [["a" ["a" 0] "1"] ["b" ["b" "c"] "true"] ["d" ["d"] ""]]
           (map (juxt :field :path :value) (unread/json-leaves {"a" [1 nil] "b" {"c" true} "d" ""} [] first))))))
