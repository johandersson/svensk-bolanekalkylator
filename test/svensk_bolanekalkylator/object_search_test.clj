(ns svensk-bolanekalkylator.object-search-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [object-search :as search])
  (:import [java.awt Container GraphicsEnvironment]
           [java.awt.event MouseEvent]
           [java.time LocalDateTime]
           [javax.swing JFrame JLabel SwingUtilities Timer]))

(def objects
  [{:name "Södergården" :address "Björkvägen 14" :comment "Balkong mot parken"
    :listing-url "https://example.se/annons-739" :purchase-price "3299000"
    :down-payment "640000" :monthly-fee "4321" :monthly-operating-cost "1256"
    :annual-income "765432" :interest-slider-value 63 :borrower-count 2
    :visited? true :archived? true :extra-amortization? true
    :viewing-at "2030-05-12T15:30"
    :calculation {:loan 2659000.0 :monthly-payment-after-tax 14876.23}
    :result-text "Särskilt kalkylresultat" :extra-field {:note "Unik anteckning"}
    :images ["binary-image-only-token"] :image-data "legacy-image-only-token"}
   {:name "Villa Sjö" :address "Övägen 3" :visited? false :archived? false}])

(defn matches [query]
  (mapv :index (search/search-objects objects query)))

(deftest searches-all-readable-saved-fields
  (doseq [query ["SÖDERGÅRDEN" "BJÖRKVÄGEN" "parken" "annons-739"
                 "3299000" "640000" "4321" "1256" "765432" "63" "3,15"
                 "2030-05-12 15:30" "2659000" "14876,23"
                 "kalkylresultat" "anteckning" "arkiverad" "visad"
                 "visning 2030-05-12" "bild 1"]]
    (is (= [0] (matches query)) query))
  (testing "multiple words may match different fields"
    (is (= [0] (matches "söder parken 15:30")))
    (is (empty? (matches "söder saknas"))))
  (testing "blank queries include archived objects, in saved order"
    (is (= [0 1] (matches "   "))))
  (testing "raw image payloads are not searched as text"
    (is (empty? (matches "binary-image-only-token")))
    (is (empty? (matches "legacy-image-only-token")))
    (is (= [0] (mapv :index (search/search-objects
                             [{:name "Äldre" :image-data "encoded"}] "1 bild"))))
    (is (= [0] (mapv :index (search/search-objects
                             [{:name "Trasig" :images nil}] "ogiltig bildlista")))))
  (testing "boolean values support Swedish and EDN spelling"
    (is (= [0] (matches "true")))
    (is (= [0] (matches "ja")))
    (is (= [1] (matches "false")))
    (is (= [1] (matches "nej")))))

(deftest upcoming-filter-combines-with-search-and-keeps-original-indices
  (let [now (LocalDateTime/parse "2030-05-12T15:30:00")
        entries [{:name "Villa gammal" :viewing-at "2030-05-12T15:29"}
                 {:name "Villa nu" :viewing-at "2030-05-12T15:30"}
                 {:name "Villa framtid" :viewing-at "2030-05-12T15:31" :archived? true}
                 {:name "Lägenhet framtid" :viewing-at "2030-05-13T10:00"}
                 {:name "Villa utan datum"}
                 {:name "Villa fel" :viewing-at "2030-02-30T12:00"}
                 {:name "Villa trasig" :viewing-at 42}]
        indices (fn [query enabled?]
                  (mapv :index (search/search-objects entries query enabled? now)))]
    (is (= [2 3] (indices "" true)))
    (is (= [2] (indices "villa" true)))
    (is (= [0 1 2 4 5 6] (indices "villa" false)))
    (is (empty? (indices "saknas" true)))))

(defn components [root]
  (tree-seq #(instance? Container %)
            #(seq (.getComponents ^Container %))
            root))

(deftest upcoming-toggle-updates-results-and-opens-original-object
  (when-not (GraphicsEnvironment/isHeadless)
    (SwingUtilities/invokeAndWait
     (bound-fn []
       (let [frame (JFrame.)
             entries [{:name "Villa gammal" :viewing-at "2000-01-01T10:00"}
                      {:name "Villa framtid" :viewing-at "2099-01-01T10:00" :archived? true}
                      {:name "Lägenhet framtid" :viewing-at "2099-01-02T10:00"}]
             opened (atom [])
             ui (search/create-search-dialog frame (constantly entries)
                                             (fn [index _] (swap! opened conj index) true))
             model (:model ui)]
         (try
           (is (= 3 (.getSize model)))
           (.doClick (:upcoming-only ui))
           (is (= [1 2] (mapv #(:index (.getElementAt model %)) (range (.getSize model)))))
           (is (= "2 träffar" (.getText (:count-label ui))))
           (.setText (:search-field ui) "villa")
           (is (= 1 (.getSize model)))
           (is (= 1 (:index (.getElementAt model 0))))
           (.doClick (:upcoming-only ui))
           (is (= [0 1] (mapv #(:index (.getElementAt model %)) (range (.getSize model)))))
           (.doClick (:upcoming-only ui))
           (.doClick (:open-btn ui))
           (is (= [1] @opened))
           (finally
             (.dispose (:dialog ui))
             (.dispose frame))))))))

(deftest search-window-filters-renders-and-opens-a-clicked-hit
  (when-not (GraphicsEnvironment/isHeadless)
    (SwingUtilities/invokeAndWait
     (bound-fn []
       (let [frame (JFrame.)
             calls (atom [])
             error (atom nil)
             data (atom objects)
             ui (search/create-search-dialog
                 frame #(deref data)
                 (fn [index owner]
                   (swap! calls conj [index owner])
                   (< 1 (count @calls))))
             dialog (:dialog ui)
             results (:results ui)
             timer (Timer.
                    50
                    (reify java.awt.event.ActionListener
                      (actionPerformed [_ _]
                        (try
                          (.setSize dialog 620 560)
                          (.validate dialog)
                          (is (>= (.getHeight (.getParent results)) 216))
                          (is (= 2 (.getSize (:model ui))))
                          (is (= "2 träffar" (.getText (:count-label ui))))
                          (.setText (:search-field ui) "saknas")
                          (is (= 0 (.getSize (:model ui))))
                          (is (not (.isEnabled (:open-btn ui))))
                          (.setText (:search-field ui) "parken 15:30")
                          (is (= 1 (.getSize (:model ui))))
                          (let [entry (.getElementAt (:model ui) 0)
                                renderer (.getCellRenderer results)
                                card (.getListCellRendererComponent renderer results entry 0 false false)
                                labels (set (map #(.getText ^JLabel %)
                                                 (filter #(instance? JLabel %) (components card))))]
                            (is (some #(.contains ^String % "2030-05-12 15:30") labels))
                            (is (some #(.contains ^String % "Arkiverad") labels))
                            (is (some #(str/includes? (str/replace % #"[^\d]" "") "3299000") labels))
                            (let [untrusted {:index 0 :object {:name "<html>Falsk</html>"}}
                                  safe-card (.getListCellRendererComponent renderer results untrusted
                                                                           0 false false)
                                  safe-title (first (filter #(and (instance? JLabel %)
                                                                  (= "<html>Falsk</html>"
                                                                     (.getText ^JLabel %)))
                                                            (components safe-card)))]
                              (is (some? safe-title))
                              (is (true? (.getClientProperty ^JLabel safe-title "html.disable")))
                              (is (nil? (.getClientProperty ^JLabel safe-title "html")))))
                          (let [bounds (.getCellBounds results 0 0)
                                click #(MouseEvent. results MouseEvent/MOUSE_CLICKED
                                                    (System/currentTimeMillis) 0
                                                    (+ (.x bounds) 5) (+ (.y bounds) 5)
                                                    1 false)]
                            (.dispatchEvent results (click))
                            (is (.isShowing dialog))
                            (is (= [[0 dialog]] @calls))
                            (.dispatchEvent results (click))
                            (is (= [[0 dialog] [0 dialog]] @calls))
                            (is (not (.isDisplayable dialog))))
                          (catch Throwable e (reset! error e))
                          (finally (.dispose dialog))))))]
         (try
           (.setSize frame 820 820)
           (.setRepeats timer false)
           (.start timer)
           (.setVisible dialog true)
           (is (nil? @error) (str @error))
           (finally
             (.stop timer)
             (.dispose dialog)
             (.dispose frame))))))))
