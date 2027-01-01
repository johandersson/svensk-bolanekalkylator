(ns ui-mortgage-dialogs
  (:require [calculator :as calc]
            [clojure.string :as str]
            [ui-components :refer [scrollable-panel result-section]]
            [ui-feedback :as feedback]
            [ui-style :refer [background text-primary text-secondary blue blue-hover green
                              green-hover ui-font shadow-panel rounded-button style-field!
                              result-label escape-html]])
  (:import [java.awt BorderLayout Color Dimension FlowLayout Font GridLayout]
           [java.awt.event KeyEvent]
           [java.text NumberFormat]
           [java.util Locale]
           [javax.swing AbstractAction BorderFactory JComponent JDialog JFrame JLabel JPanel
            JScrollPane JTextField KeyStroke SwingConstants WindowConstants]))

(defn create-calculation-dialog
  [^JFrame frame data {:keys [object-name address purchase-price down-payment
                              interest monthly-fee monthly-operating-cost]}]
  (let [dialog (JDialog. frame "Bolånekalkyl" true)
        root (JPanel. (BorderLayout. 0 16))
        heading (JPanel. (GridLayout. 0 1 0 6))
        body (scrollable-panel (GridLayout. 0 1 0 12))
        cards (JPanel. (BorderLayout. 0 12))
        sections (JPanel. (GridLayout. 0 1 0 12))
        summary (shadow-panel (GridLayout. 0 1 0 6))
        scroll-pane (JScrollPane. body)
        footer (JPanel. (BorderLayout. 12 0))
        actions (JPanel. (FlowLayout. FlowLayout/RIGHT 10 0))
        copy-btn (rounded-button "Kopiera till urklipp" green green-hover)
        close-btn (rounded-button "Stäng" blue blue-hover)
        currency (doto (NumberFormat/getNumberInstance
                        (Locale/forLanguageTag "sv-SE"))
                   (.setMinimumFractionDigits 2)
                   (.setMaximumFractionDigits 2))
        kronor (fn [value] (str (.format currency (double value)) " kr"))
        percentage (fn [value] (str (calc/percent value) " %"))
        context (str/join " · " (remove str/blank? [object-name address]))
        summary-title "Total månadskostnad efter skattereduktion"
        summary-value (str (kronor (:monthly-payment-after-tax data)) "/mån")
        before-tax (str "Före skattereduktion: "
                        (kronor (:monthly-payment-before-tax data)) "/mån")
        section-data
        [["Bostad och lån"
          [["Köpeskilling" (kronor purchase-price)]
           ["Kontantinsats" (kronor down-payment)]
           ["Lånebelopp" (kronor (:loan data))]
           ["Belåningsgrad" (percentage (* 100.0 (:loan-to-value data)))]
           ["Räntesats" (percentage interest)]
           ["Antal låntagare" (str (:borrower-count data))]]]
         ["Månadskostnad"
          [["Ränta före skattereduktion" (kronor (:monthly-interest-cost data))]
           ["Beräknad skattereduktion" (kronor (:monthly-tax-reduction data))]
           ["Ränta efter skattereduktion" (kronor (:monthly-interest-after-tax data))]
           ["Amortering" (kronor (:monthly-amortization data))]
           ["Månadsavgift" (kronor monthly-fee)]
           ["Driftskostnad" (kronor monthly-operating-cost)]]]
         ["Amortering"
          [["Grundläggande amortering"
            (str (percentage (:basic-amortization-percent data)) " per år")]
           ["Extra amortering"
            (str (percentage (:extra-amortization-percent data)) " per år")]
           ["Total amortering"
            (str (percentage (:total-amortization-percent data)) " per år")]]]]
        note (str "Genomsnitt per månad under första året.\n"
                  "Prognosen antar ett bolån med bostaden som säkerhet,\n"
                  (:borrower-count data)
                  " låntagare med jämn räntefördelning och tillräcklig skatt.")
        clipboard-text
        (str/join "\n\n"
                  (concat
                   [(str "Din bolånekalkyl"
                         (when-not (str/blank? context) (str "\n" context)))
                    (str summary-title "\n" summary-value "\n" before-tax)]
                   (map (fn [[title rows]]
                          (str title "\n"
                               (str/join "\n" (map (fn [[label value]]
                                                     (str label ": " value))
                                                   rows))))
                        section-data)
                   [note]))
        close-action (proxy [AbstractAction] []
                       (actionPerformed [_] (.dispose dialog)))]
    (.setDefaultCloseOperation dialog WindowConstants/DISPOSE_ON_CLOSE)
    (.setBackground root background)
    (.setBorder root (BorderFactory/createEmptyBorder 24 24 20 24))
    (doseq [panel [heading body cards sections footer actions]]
      (.setOpaque panel false))
    (.add heading (result-label "Din bolånekalkyl" 26 true text-primary))
    (when-not (str/blank? context)
      (.add heading
            (result-label (str "<html>" (escape-html context) "</html>")
                          14 false text-secondary)))
    (.add summary (result-label summary-title 15 false text-secondary))
    (.add summary (result-label summary-value 32 true blue))
    (.add summary (result-label before-tax 14 false text-secondary))
    (doseq [[title rows] section-data]
      (.add sections (result-section title rows)))
    (.add cards summary BorderLayout/NORTH)
    (.add cards sections BorderLayout/CENTER)
    (.add body cards)
    (.setBorder scroll-pane nil)
    (.setHorizontalScrollBarPolicy scroll-pane JScrollPane/HORIZONTAL_SCROLLBAR_NEVER)
    (.setBackground (.getViewport scroll-pane) background)
    (.setUnitIncrement (.getVerticalScrollBar scroll-pane) 24)
    (.add footer
          (result-label
           (str "<html>" (str/replace (escape-html note) "\n" "<br>") "</html>")
           12 false text-secondary)
          BorderLayout/CENTER)
    (.setPreferredSize copy-btn (Dimension. 180 42))
    (.setPreferredSize close-btn (Dimension. 100 42))
    (.add actions copy-btn)
    (.add actions close-btn)
    (.add footer actions BorderLayout/SOUTH)
    (.addActionListener
     copy-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (feedback/copy-to-clipboard! dialog clipboard-text))))
    (.addActionListener close-btn close-action)
    (.setDefaultButton (.getRootPane dialog) close-btn)
    (.put (.getInputMap (.getRootPane dialog) JComponent/WHEN_IN_FOCUSED_WINDOW)
          (KeyStroke/getKeyStroke KeyEvent/VK_ESCAPE 0) "close-results")
    (.put (.getActionMap (.getRootPane dialog)) "close-results" close-action)
    (.add root heading BorderLayout/NORTH)
    (.add root scroll-pane BorderLayout/CENTER)
    (.add root footer BorderLayout/SOUTH)
    (.setContentPane dialog root)
    (.setSize dialog
              (int (min 800 (* 0.85 (.getWidth frame))))
              (int (min 800 (* 0.85 (.getHeight frame)))))
    (.setResizable dialog false)
    (.setLocationRelativeTo dialog frame)
    dialog))

(defn show-calculation! [frame data details]
  (.setVisible (create-calculation-dialog frame data details) true))

(defn ask-maximum-cost! [frame]
  (let [value (atom nil)
        dialog (JDialog. frame "Maximal totalkostnad" true)
        root (JPanel. (BorderLayout. 0 18))
        heading (JPanel. (GridLayout. 0 1 0 4))
        title (JLabel. "Ange din månadsgräns")
        subtitle (JLabel. "Köpeskillingen anpassas efter din budget")
        input-panel (shadow-panel (GridLayout. 0 1 0 8))
        input-label (JLabel. "Maximal totalkostnad efter skattereduktion (kr/mån)")
        cost-field (JTextField.)
        hint (JLabel. (str "<html><div style='width:430px'>"
                           "Kontantinsats, månadsavgift och driftskostnad "
                           "behålls oförändrade."
                           "</div></html>"))
        actions (JPanel. (FlowLayout. FlowLayout/RIGHT 10 0))
        cancel-btn (rounded-button "Avbryt" (Color. 100 116 139)
                                   (Color. 71 85 105))
        apply-btn (rounded-button "Beräkna" blue blue-hover)
        apply-value! (fn []
                       (reset! value (str/trim (.getText cost-field)))
                       (.dispose dialog))]
    (.setDefaultCloseOperation dialog WindowConstants/DISPOSE_ON_CLOSE)
    (.setBackground root background)
    (.setBorder root (BorderFactory/createEmptyBorder 28 28 24 28))
    (.setOpaque heading false)
    (.setFont title (Font. ui-font Font/BOLD 24))
    (.setForeground title text-primary)
    (.setFont subtitle (Font. ui-font Font/PLAIN 14))
    (.setForeground subtitle text-secondary)
    (.add heading title)
    (.add heading subtitle)
    (.setFont input-label (Font. ui-font Font/BOLD 13))
    (.setForeground input-label text-primary)
    (style-field! cost-field)
    (.setPreferredSize cost-field (Dimension. 430 42))
    (.setFont hint (Font. ui-font Font/PLAIN 13))
    (.setForeground hint text-secondary)
    (.add input-panel input-label)
    (.add input-panel cost-field)
    (.add input-panel hint)
    (.setOpaque actions false)
    (.setPreferredSize cancel-btn (Dimension. 110 42))
    (.setPreferredSize apply-btn (Dimension. 120 42))
    (.add actions cancel-btn)
    (.add actions apply-btn)
    (.addActionListener
     cancel-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (.dispose dialog))))
    (.addActionListener
     apply-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (apply-value!))))
    (.add root heading BorderLayout/NORTH)
    (.add root input-panel BorderLayout/CENTER)
    (.add root actions BorderLayout/SOUTH)
    (.setContentPane dialog root)
    (.setDefaultButton (.getRootPane dialog) apply-btn)
    (.pack dialog)
    (.setResizable dialog false)
    (.setLocationRelativeTo dialog frame)
    (.requestFocusInWindow cost-field)
    (.setVisible dialog true)
    @value))
