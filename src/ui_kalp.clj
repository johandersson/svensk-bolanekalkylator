(ns ui-kalp
  (:require [calculator :as calc]
            [clojure.string :as str]
            [kalp :as kalp]
            [ui-components :refer [scrollable-panel add-row! result-section]]
            [ui-feedback :as feedback]
            [ui-style :refer [background text-primary text-secondary blue blue-hover green
                              green-hover red shadow-panel rounded-button style-field!
                              result-label escape-html]])
  (:import [java.awt BorderLayout Desktop Desktop$Action Dimension FlowLayout GridLayout]
           [java.net URI]
           [javax.swing BorderFactory JCheckBox JLabel JPanel JScrollPane JTextField]
           [javax.swing.event DocumentListener]))

(declare clear-kalp-result!)

(defn create-kalp-tab []
  (let [panel (scrollable-panel (BorderLayout. 0 16))
        form (shadow-panel (GridLayout. 0 2 12 12))
        fields (into {} (map (fn [[key _ default]]
                               [key (doto (JTextField. default) (style-field!))])
                             kalp/input-fields))
        tax-cb (JCheckBox. "Räkna med skattereduktion (kräver tillräcklig skatt)")
        calculate-btn (rounded-button "Beräkna Kvar att leva på" blue blue-hover)
        reference-btn (rounded-button "Konsumentverkets kostnader" blue blue-hover)
        result (JPanel. (BorderLayout.))
        source-label (result-label "Bostadsuppgifter hämtas från fliken Bolån."
                                   13 true blue)
        header (JPanel. (BorderLayout. 0 10))
        heading (JPanel. (BorderLayout. 0 4))
        instructions (shadow-panel (BorderLayout. 0 5))
        instruction-text
        (result-label
         (str "<html><body width='650'>"
              "Ange inkomster efter skatt och kostnader per månad för hela hushållet.<br>"
              "Ta med levnadskostnader, transport, barnomsorg och andra lån. "
              "Räkna inte el, vatten och försäkring dubbelt.<br>"
              "Kontrollera amorteringen med banken. Kalkylräntan 7 % är ett ändringsbart exempel.<br>"
              "Skattereduktion är ett årsgenomsnitt. Kalkylen är inget lånelöfte."
              "</body></html>")
         13 false text-secondary)
        scroll (JScrollPane. panel)]
    (.setBackground panel background)
    (.setBorder panel (BorderFactory/createEmptyBorder 20 24 20 24))
    (.setOpaque header false)
    (.setOpaque heading false)
    (.add heading (result-label "Kvar att leva på" 26 true text-primary) BorderLayout/NORTH)
    (.add heading source-label BorderLayout/SOUTH)
    (.add instructions (result-label "Så använder du kalkylen" 15 true blue) BorderLayout/NORTH)
    (.add instructions instruction-text BorderLayout/CENTER)
    (.add header heading BorderLayout/NORTH)
    (.add header instructions BorderLayout/CENTER)
    (doseq [[key label _] kalp/input-fields]
      (add-row! form label (get fields key)))
    (.setOpaque tax-cb false)
    (.setForeground tax-cb text-primary)
    (.add form tax-cb)
    (.add form (JLabel. "Utan skattereduktion som standard"))
    (.setPreferredSize calculate-btn (Dimension. 260 42))
    (.add form calculate-btn)
    (.add form (JLabel. "Sparas inte i objektet"))
    (.setPreferredSize reference-btn (Dimension. 260 42))
    (.add form reference-btn)
    (.add form (JLabel. "Referensvärden 2026, inte bankens schablon"))
    (.addActionListener
     reference-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (try
           (when-not (and (Desktop/isDesktopSupported)
                          (.isSupported (Desktop/getDesktop) Desktop$Action/BROWSE))
             (throw (UnsupportedOperationException. "Webbläsare saknas")))
           (.browse (Desktop/getDesktop)
                    (URI. "https://www.konsumentverket.se/ekonomi/vilka-kostnader-har-ett-hushall/"))
           (catch java.io.IOException _
             (feedback/show-error! (javax.swing.SwingUtilities/getWindowAncestor panel)
                                   "Kunde inte öppna källan" "Kontrollera din webbläsare."))
           (catch UnsupportedOperationException _
             (feedback/show-error! (javax.swing.SwingUtilities/getWindowAncestor panel)
                                   "Kunde inte öppna källan" "Webbläsare stöds inte på denna dator."))))))
    (.setOpaque result false)
    (.add panel header BorderLayout/NORTH)
    (.add panel form BorderLayout/CENTER)
    (.add panel result BorderLayout/SOUTH)
    (.setBorder scroll nil)
    (.setHorizontalScrollBarPolicy scroll JScrollPane/HORIZONTAL_SCROLLBAR_NEVER)
    (.setUnitIncrement (.getVerticalScrollBar scroll) 24)
    (let [clear-result (fn [] (clear-kalp-result! {:result result}))]
      (doseq [field (vals fields)]
        (.addDocumentListener
         (.getDocument field)
         (reify DocumentListener
           (insertUpdate [_ _] (clear-result))
           (removeUpdate [_ _] (clear-result))
           (changedUpdate [_ _] (clear-result)))))
      (.addActionListener
       tax-cb
       (reify java.awt.event.ActionListener
         (actionPerformed [_ _] (clear-result)))))
    {:panel scroll :fields fields :tax-cb tax-cb :calc-btn calculate-btn
     :source-label source-label
     :instructions instructions :instruction-text instruction-text
     :result result :source-state (atom nil)}))

(defn show-kalp-source! [ui object-name]
  (.setText (:source-label ui)
            (str "<html>Bostadsuppgifter från: "
                 (escape-html (if (str/blank? object-name) "Nytt objekt" object-name))
                 "</html>")))

(defn show-kalp-result! [ui data]
  (let [result (:result ui)
        {:keys [actual stress income expenses inputs]} data
        amount #(str (calc/money %) " kr/mån")
        rows [["Nettoinkomst inklusive bidrag" (amount income)]
              ["Övriga utgifter inklusive buffert" (amount expenses)]
              ["Boendekostnad vid avtalad ränta" (amount (:housing actual))]
              ["Ränta vid avtalad ränta" (amount (:interest actual))]
              ["Skattereduktion vid avtalad ränta" (amount (:tax-reduction actual))]
              ["Amortering" (amount (:amortization inputs))]
              ["Månadsavgift" (amount (:fee inputs))]
              ["Driftskostnad" (amount (:operating-cost inputs))]
              ["Kvar vid avtalad ränta" (amount (:remaining actual))]
              ["Boendekostnad vid kalkylränta" (amount (:housing stress))]
              ["Kvar vid kalkylränta" (amount (:remaining stress))]
              ["Ränta vid kalkylränta" (amount (:interest stress))]
              ["Skattereduktion vid kalkylränta" (amount (:tax-reduction stress))]]
        status-message (cond
                         (neg? (:remaining stress)) "Underskott vid kalkylräntan."
                         (zero? (:remaining stress))
                         "Budgeten är i balans utan marginal vid kalkylräntan."
                         :else "Budgeten har ett överskott vid kalkylräntan.")
        rate-message (str "Kalkylränta: " (calc/percent (:stress-interest inputs))
                          " %. Oförändrat lånebelopp och amortering.")
        disclaimer "Detta är inte bankens kreditprövning. Kontrollera alla kostnader."
        clipboard-text (str/join
                        "\n"
                        (concat ["Kvar att leva på" "" "Sammanfattning"]
                                (map (fn [[label value]] (str label ": " value)) rows)
                                ["" status-message rate-message disclaimer]))
        card (result-section "Sammanfattning · Kvar att leva på" rows)
        status (result-label
                (str "<html>" status-message "<br>" rate-message
                     "<br>" disclaimer "</html>")
                13 true (if (neg? (:remaining stress)) red green))
        footer (JPanel. (BorderLayout. 0 8))
        actions (JPanel. (FlowLayout. FlowLayout/RIGHT 0 0))
        copy-btn (rounded-button "Kopiera till urklipp" green green-hover)]
    (.setOpaque footer false)
    (.setOpaque actions false)
    (.setPreferredSize copy-btn (Dimension. 180 42))
    (.add actions copy-btn)
    (.add footer status BorderLayout/CENTER)
    (.add footer actions BorderLayout/SOUTH)
    (.addActionListener
     copy-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (feedback/copy-to-clipboard!
          (javax.swing.SwingUtilities/getWindowAncestor result)
          clipboard-text))))
    (.add card footer BorderLayout/SOUTH)
    (.removeAll result)
    (.add result card BorderLayout/CENTER)
    (.revalidate result)
    (.repaint result)))

(defn clear-kalp-result! [ui]
  (.removeAll (:result ui))
  (.revalidate (:result ui))
  (.repaint (:result ui)))
