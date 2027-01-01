(ns ui-about
  (:require [ui-components :refer [scrollable-panel]]
            [ui-style :refer [background text-primary text-secondary blue blue-hover ui-font
                              shadow-panel rounded-button escape-html]])
  (:import [java.awt BorderLayout Dimension FlowLayout Font GridLayout]
           [javax.swing BorderFactory JDialog JLabel JPanel JScrollPane WindowConstants]))

(def about-text-width 430)

(def about-help-sections
  [["Bolånekalkyl"
    (str "Beräkna ränta, amortering, skattereduktion och total månadskostnad. "
         "Ränteslidern visar snabbt hur kostnaden påverkas av en annan ränta, "
         "och extra amortering kan räknas med vid hög skuldkvot.")]
   ["Maximal boendekostnad"
    (str "Ange hur mycket boendet högst får kosta per månad för att uppskatta "
         "en passande köpeskilling utifrån kontantinsats, avgift och drift.")]
   ["Kvar att leva på"
    (str "Gör en enkel hushållsbudget med inkomster, boende och övriga "
         "utgifter. Du ser vad som återstår både vid avtalad ränta och vid en "
         "högre kalkylränta. Det är särskilt användbart för att pröva "
         "marginalerna inför ett bostadsköp eller en räntehöjning, men "
         "ersätter inte bankens kreditprövning.")]
   ["Spara och hantera objekt"
    (str "Spara flera bostäder med namn, adress, kommentar, annonslänk och bilder. "
         "Sök, öppna, uppdatera eller radera objekt via menyn; ändringar i ett "
         "öppnat objekt sparas automatiskt. Markera visningar och arkivera "
         "objekt som du vill dölja. Öppna kommentaren i ett större "
         "fönster för att läsa och redigera längre texter.")]
   ["Resultat och jämförelse"
    (str "Öppna den detaljerade kalkylen för en tydlig kostnadsöversikt och "
         "kopiera den till urklipp. Växla mellan sparade objekt för att "
         "jämföra olika bostäder och ekonomiska förutsättningar.")]])

(defn- help-section [title-text body-text]
  (let [panel (shadow-panel (BorderLayout. 0 8))
        title (JLabel. title-text)
        body (JLabel. (str "<html><body width='" about-text-width "'>"
                           (escape-html body-text)
                           "</body></html>"))]
    (.setFont title (Font. ui-font Font/BOLD 16))
    (.setForeground title blue)
    (.setFont body (Font. ui-font Font/PLAIN 13))
    (.setForeground body text-secondary)
    (.add panel title BorderLayout/NORTH)
    (.add panel body BorderLayout/CENTER)
    panel))

(defn show-about! [frame]
  (let [dialog (JDialog. frame "Om Bolånekalkylator" true)
        root (JPanel. (BorderLayout. 0 16))
        heading (JPanel. (GridLayout. 0 1 0 4))
        title (JLabel. "Bolånekalkylator")
        subtitle (JLabel. "Ett enklare beslutsunderlag för ditt nästa boende")
        content (scrollable-panel (GridLayout. 0 1 0 12))
        content-wrapper (JPanel. (BorderLayout.))
        content-scroll (JScrollPane. content)
        license-text (JLabel. (str "<html><body width='" about-text-width "'>"
                                   "<b>Fri programvara</b> · GNU General Public "
                                   "License version 3 (GPLv3)<br>"
                                   "Copyright © 2026 Johan Andersson"
                                   "</body></html>"))
        actions (JPanel. (FlowLayout. FlowLayout/RIGHT 0 0))
        close-btn (rounded-button "Stäng" blue blue-hover)]
    (.setDefaultCloseOperation dialog WindowConstants/DISPOSE_ON_CLOSE)
    (.setBackground root background)
    (.setBorder root (BorderFactory/createEmptyBorder 24 24 20 24))
    (.setOpaque heading false)
    (.setFont title (Font. ui-font Font/BOLD 28))
    (.setForeground title text-primary)
    (.setFont subtitle (Font. ui-font Font/PLAIN 14))
    (.setForeground subtitle text-secondary)
    (.add heading title)
    (.add heading subtitle)
    (doseq [[section-title section-body] about-help-sections]
      (.add content (help-section section-title section-body)))
    (.setFont license-text (Font. ui-font Font/PLAIN 13))
    (.setForeground license-text text-secondary)
    (.add content license-text)
    (.setOpaque content false)
    (.setOpaque content-wrapper false)
    (.setBorder content-scroll nil)
    (.setHorizontalScrollBarPolicy
     content-scroll JScrollPane/HORIZONTAL_SCROLLBAR_NEVER)
    (.setUnitIncrement (.getVerticalScrollBar content-scroll) 18)
    (.setBackground (.getViewport content-scroll) background)
    (.add content-wrapper content-scroll BorderLayout/CENTER)
    (.setOpaque actions false)
    (.setPreferredSize close-btn (Dimension. 110 42))
    (.add actions close-btn)
    (.addActionListener
     close-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (.dispose dialog))))
    (.add root heading BorderLayout/NORTH)
    (.add root content-wrapper BorderLayout/CENTER)
    (.add root actions BorderLayout/SOUTH)
    (.setContentPane dialog root)
    (.setDefaultButton (.getRootPane dialog) close-btn)
    (.setSize dialog 610 720)
    (.setResizable dialog false)
    (.setLocationRelativeTo dialog frame)
    (.setVisible dialog true)))
