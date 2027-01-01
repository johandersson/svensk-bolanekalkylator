(ns object-search
  (:require [clojure.string :as str]
            [ui-style :as style]
            [ui-viewing :as viewing])
  (:import [java.awt BorderLayout Color Dimension FlowLayout GridLayout]
           [java.awt.event KeyEvent MouseAdapter WindowAdapter]
           [java.math BigInteger]
           [java.text NumberFormat]
           [java.time LocalDateTime]
           [java.util Locale]
           [javax.swing AbstractAction BorderFactory JCheckBox DefaultListModel JComponent JDialog
            JList JPanel JScrollPane JTextField KeyStroke ListCellRenderer ListSelectionModel
            WindowConstants]
           [javax.swing.event DocumentListener ListSelectionListener]))

(defn- normalize [value]
  (.toLowerCase ^String value Locale/ROOT))

(defn- searchable-values [value]
  (cond
    (nil? value) []
    (string? value) [value]
    (boolean? value) [(str value) (if value "ja" "nej")]
    (number? value) [(str value) (str/replace (str value) "." ",")]
    (map? value) (mapcat (fn [[key item]]
                           (when-not (#{:images :image-data} key)
                             (searchable-values item)))
                         value)
    (coll? value) (mapcat searchable-values value)
    :else [(str value)]))

(defn- image-count [object]
  (cond
    (vector? (:images object)) (count (:images object))
    (contains? object :images) nil
    (:image-data object) 1
    :else 0))

(defn- search-text [object]
  (let [object (merge {:visited? false :archived? false :extra-amortization? false} object)
        rate (:interest-slider-value object)
        images (image-count object)]
    (normalize
     (str/join " "
               (concat (searchable-values object)
                       (when (number? rate) (searchable-values (/ rate 20.0)))
                       (cond
                         (nil? images) ["ogiltig bildlista"]
                         (pos? images) [(str images) "bild bilder"])
                       [(if (:visited? object)
                          "varit på visning visad besökt"
                          "inte varit på visning")
                        (if (:archived? object) "arkiverad" "aktivt objekt")])))))

(defn search-objects
  ([objects query]
   (search-objects objects query false (LocalDateTime/now)))
  ([objects query upcoming-only? now]
   (let [terms (re-seq #"\S+" (normalize (str/trim query)))]
     (->> objects
          (keep-indexed (fn [index object]
                          (let [text (when (seq terms) (search-text object))
                                date (:viewing-at object)]
                            (when (and (or (empty? terms)
                                           (every? #(str/includes? text %) terms))
                                       (or (not upcoming-only?)
                                           (and date
                                                (viewing/valid-viewing-value? date)
                                                (.isAfter (LocalDateTime/parse date viewing/viewing-format)
                                                          now))))
                              {:index index :object object}))))
          vec))))

(defn- display-text [value]
  (-> (str (or value ""))
      (str/replace #"\s+" " ")
      str/trim))

(defn- clip-text [value limit]
  (let [text (display-text value)]
    (if (> (count text) limit)
      (str (subs text 0 (dec limit)) "…")
      text)))

(defn- amount-text [value]
  (let [text (display-text value)]
    (if (and (<= (count text) 25) (re-matches #"\d+" text))
      (.format (NumberFormat/getIntegerInstance (Locale/forLanguageTag "sv-SE"))
               (BigInteger. text))
      text)))

(defn- object-summary [index object]
  (let [name (display-text (:name object))
        address (display-text (:address object))
        viewing (display-text (:viewing-at object))
        price (amount-text (:purchase-price object))
        fee (amount-text (:monthly-fee object))]
    {:name (if (str/blank? name)
             (if (str/blank? address) (str "Objekt " (inc index)) address)
             name)
     :address (if (str/blank? address) "Adress saknas" address)
     :details (str/join "   ·   "
                        (cond-> []
                          (not (str/blank? viewing))
                          (conj (str "Visning: " (str/replace viewing "T" " ")))
                          (not (str/blank? price)) (conj (str "Pris: " price " kr"))
                          (not (str/blank? fee)) (conj (str "Avgift: " fee " kr/mån"))))
     :visited (if (:visited? object) "Varit på visning" "Inte varit på visning")
     :archive (if (:archived? object) "Arkiverad" "Aktivt objekt")
     :images (image-count object)}))

(defn- plain-label [text size bold? color]
  (doto (style/result-label "" size bold? color)
    (.putClientProperty "html.disable" true)
    (.setText text)))

(defn- result-card [{:keys [index object]} selected?]
  (let [{:keys [name address details visited archive images]} (object-summary index object)
        panel (JPanel. (GridLayout. 4 1 0 2))
        title (plain-label (clip-text name 85) 16 true style/blue)
        address-label (plain-label (clip-text address 110) 13 false style/text-secondary)
        details-label (plain-label (clip-text details 125) 13 false style/text-primary)
        status-panel (JPanel. (FlowLayout. FlowLayout/LEFT 0 0))
        visited-label (style/result-label visited 12 true
                                          (if (:visited? object) style/green style/text-secondary))
        archive-label (style/result-label (str "    ·    " archive) 12 true
                                          (if (:archived? object)
                                            (Color. 180 83 9)
                                            style/text-secondary))]
    (.setBackground panel (if selected? (Color. 235 242 255) style/surface))
    (.setOpaque status-panel false)
    (.add status-panel visited-label)
    (.add status-panel archive-label)
    (cond
      (nil? images)
      (.add status-panel (style/result-label "    ·    Ogiltig bildlista" 12 true style/red))
      (pos? images)
      (.add status-panel
            (style/result-label (str "    ·    " images (if (= images 1) " bild" " bilder"))
                                12 true style/text-secondary)))
    (.setBorder panel (BorderFactory/createCompoundBorder
                       (BorderFactory/createMatteBorder 0 0 1 0 style/border-color)
                       (BorderFactory/createEmptyBorder 8 14 8 14)))
    (doseq [label [title address-label details-label status-panel]]
      (.add panel label))
    panel))

(defn create-search-dialog [frame objects-fn open-index!]
  (let [dialog (JDialog. frame "Sök objekt" true)
        root (JPanel. (BorderLayout. 0 12))
        header (JPanel. (BorderLayout. 0 10))
        heading (JPanel. (GridLayout. 0 1 0 3))
        title (style/result-label "Sök bland dina objekt" 24 true style/text-primary)
        subtitle (style/result-label "Sök i sparade uppgifter, även i arkiverade objekt."
                                     13 false style/text-secondary)
        input-panel (JPanel. (BorderLayout. 0 5))
        input-label (style/result-label "Sökord" 13 true style/text-primary)
        search-field (JTextField.)
        upcoming-only (JCheckBox. "Endast kommande visningar")
        filter-panel (JPanel. (BorderLayout. 10 0))
        count-label (style/result-label "" 13 true style/text-secondary)
        model (DefaultListModel.)
        results (JList. model)
        scroll (JScrollPane. results)
        actions (JPanel. (FlowLayout. FlowLayout/RIGHT 8 0))
        close-btn (style/rounded-button "Stäng" (Color. 100 116 139) (Color. 71 85 105))
        open-btn (style/rounded-button "Öppna objekt" style/blue style/blue-hover)
        open-selected! (fn []
                         (when-let [entry (.getSelectedValue results)]
                           (when (open-index! (:index entry) dialog)
                             (.dispose dialog))))
        refresh! (fn []
                   (let [matches (search-objects (objects-fn) (.getText search-field)
                                                 (.isSelected upcoming-only)
                                                 (LocalDateTime/now))]
                     (.clear model)
                     (doseq [entry matches]
                       (.addElement model entry))
                     (.setText count-label (str (count matches)
                                                (if (= 1 (count matches)) " träff" " träffar")))
                     (when (seq matches)
                       (.setSelectedIndex results 0))
                     (.setEnabled open-btn (boolean (seq matches)))))]
    (.setDefaultCloseOperation dialog WindowConstants/DISPOSE_ON_CLOSE)
    (.addWindowListener dialog
                        (proxy [WindowAdapter] []
                          (windowOpened [_] (.requestFocusInWindow search-field))))
    (.setBackground root style/background)
    (.setBorder root (BorderFactory/createEmptyBorder 22 24 22 24))
    (.setOpaque header false)
    (.setOpaque heading false)
    (.setOpaque input-panel false)
    (.setOpaque filter-panel false)
    (.setOpaque upcoming-only false)
    (.setForeground upcoming-only style/text-primary)
    (.setToolTipText upcoming-only "Visa bara objekt med ett kommande visningsdatum")
    (.addActionListener upcoming-only
                        (reify java.awt.event.ActionListener
                          (actionPerformed [_ _] (refresh!))))
    (.add heading title)
    (.add heading subtitle)
    (style/style-field! search-field)
    (.setToolTipText search-field "Sök på namn, adress, kommentar, datum eller andra sparade uppgifter")
    (.setLabelFor input-label search-field)
    (.add input-panel input-label BorderLayout/NORTH)
    (.add input-panel search-field BorderLayout/CENTER)
    (.add header heading BorderLayout/NORTH)
    (.add header input-panel BorderLayout/CENTER)
    (.add filter-panel upcoming-only BorderLayout/WEST)
    (.add filter-panel count-label BorderLayout/EAST)
    (.add header filter-panel BorderLayout/SOUTH)
    (.setSelectionMode results ListSelectionModel/SINGLE_SELECTION)
    (.setFixedCellHeight results 108)
    (.setBackground results style/surface)
    (.setToolTipText results "Klicka på ett objekt för att öppna det")
    (.setCellRenderer results
                      (reify ListCellRenderer
                        (getListCellRendererComponent [_ _ value _ selected? _]
                          (result-card value selected?))))
    (.setBorder scroll (style/rounded-border style/border-color))
    (.setHorizontalScrollBarPolicy scroll JScrollPane/HORIZONTAL_SCROLLBAR_NEVER)
    (.setUnitIncrement (.getVerticalScrollBar scroll) 24)
    (.setBackground (.getViewport scroll) style/surface)
    (.setOpaque actions false)
    (.setPreferredSize close-btn (Dimension. 110 42))
    (.setPreferredSize open-btn (Dimension. 150 42))
    (.add actions close-btn)
    (.add actions open-btn)
    (.addActionListener close-btn
                        (reify java.awt.event.ActionListener
                          (actionPerformed [_ _] (.dispose dialog))))
    (.addActionListener open-btn
                        (reify java.awt.event.ActionListener
                          (actionPerformed [_ _] (open-selected!))))
    (.addListSelectionListener results
                               (reify ListSelectionListener
                                 (valueChanged [_ _]
                                   (.setEnabled open-btn (some? (.getSelectedValue results))))))
    (.addMouseListener results
                       (proxy [MouseAdapter] []
                         (mouseClicked [event]
                           (let [index (.locationToIndex results (.getPoint event))]
                             (when (and (<= 0 index)
                                        (.contains (.getCellBounds results index index)
                                                   (.getPoint event)))
                               (.setSelectedIndex results index)
                               (open-selected!))))))
    (.addDocumentListener
     (.getDocument search-field)
     (reify DocumentListener
       (insertUpdate [_ _] (refresh!))
       (removeUpdate [_ _] (refresh!))
       (changedUpdate [_ _] (refresh!))))
    (let [close-action (proxy [AbstractAction] []
                         (actionPerformed [_] (.dispose dialog)))
          open-action (proxy [AbstractAction] []
                        (actionPerformed [_] (open-selected!)))]
      (.put (.getInputMap (.getRootPane dialog) JComponent/WHEN_IN_FOCUSED_WINDOW)
            (KeyStroke/getKeyStroke KeyEvent/VK_ESCAPE 0) "close-search")
      (.put (.getActionMap (.getRootPane dialog)) "close-search" close-action)
      (.put (.getInputMap results JComponent/WHEN_FOCUSED)
            (KeyStroke/getKeyStroke KeyEvent/VK_ENTER 0) "open-result")
      (.put (.getActionMap results) "open-result" open-action))
    (.add root header BorderLayout/NORTH)
    (.add root scroll BorderLayout/CENTER)
    (.add root actions BorderLayout/SOUTH)
    (.setContentPane dialog root)
    (.setDefaultButton (.getRootPane dialog) open-btn)
    (.setSize dialog 760 650)
    (.setMinimumSize dialog (Dimension. 620 560))
    (.setLocationRelativeTo dialog frame)
    (refresh!)
    {:dialog dialog :search-field search-field :results results :model model
     :upcoming-only upcoming-only :count-label count-label
     :open-btn open-btn :close-btn close-btn}))

(defn show-search! [frame objects-fn open-index!]
  (let [{:keys [dialog]} (create-search-dialog frame objects-fn open-index!)]
    (.setVisible dialog true)))
