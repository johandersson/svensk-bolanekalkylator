(ns gui
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [ui-components :refer [scrollable-panel add-row!]]
            [ui-image :as image-ui]
            [ui-kalp :as kalp-ui]
            [ui-object-dialogs :as object-dialogs]
            [ui-style :refer [background surface text-primary text-secondary border-color
                              blue blue-hover green green-hover red red-hover ui-font
                              rounded-border shadow-panel rounded-button style-field! escape-html]]
            [ui-viewing :as viewing])
  (:import [java.awt BorderLayout Color Desktop Dimension Font GridLayout Insets]
           [java.awt.event InputEvent KeyEvent]
           [java.net URI]
           [javax.imageio ImageIO]
           [javax.swing AbstractAction BorderFactory JCheckBox JCheckBoxMenuItem JComboBox JComponent
            JEditorPane JFrame JLabel JMenu JMenuBar JMenuItem JOptionPane JPanel JScrollPane JSlider
            JTabbedPane JTextArea JTextField KeyStroke SwingConstants UIManager]
           [javax.swing.event HyperlinkEvent$EventType]
           [javax.swing.text AbstractDocument DocumentFilter]))

(def comment-max-length 40000)

(defn- application-icon []
  (let [resource (or (io/resource "icons/app-icon.png")
                     (throw (IllegalStateException. "Programmets ikon saknas.")))]
    (or (ImageIO/read ^java.net.URL resource)
        (throw (IllegalStateException. "Programmets ikon kan inte läsas.")))))

(defn limit-text-length! [field max-length]
  (let [document ^AbstractDocument (.getDocument field)]
    (.setDocumentFilter
     document
     (proxy [DocumentFilter] []
       (insertString [bypass offset text attributes]
         (let [available (- max-length (.getLength (.getDocument bypass)))
               accepted (subs (or text "") 0 (min available (count (or text ""))))]
           (when (seq accepted)
             (proxy-super insertString bypass offset accepted attributes))))
       (replace [bypass offset length text attributes]
         (let [available (+ (- max-length (.getLength (.getDocument bypass)))
                            length)
               accepted (subs (or text "") 0 (min available (count (or text ""))))]
           (proxy-super replace bypass offset length accepted attributes)))))
    field))

(defn- web-uri [address]
  (let [address (str/trim address)
        address (if (re-find #"(?i)^https?://" address)
                  address
                  (str "https://" address))
        uri (URI. address)]
    (when (contains? #{"http" "https"} (.toLowerCase (.getScheme uri)))
      uri)))

(defn show-link! [link-pane address]
  (let [address (str/trim (or address ""))]
    (if (str/blank? address)
      (.setText link-pane "")
      (try
        (if-let [uri (web-uri address)]
          (.setText link-pane
                    (str "<html><a href=\"" (escape-html (str uri)) "\">"
                         (escape-html address) "</a></html>"))
          (.setText link-pane "Ogiltig webbadress"))
        (catch Exception _
          (.setText link-pane "Ogiltig webbadress"))))))

(defn show-current-object! [ui object-name]
  (.setText (:current-object-label ui) (str "Öppet objekt: " object-name))
  (.setTitle (:frame ui)
             (str object-name " · Svensk bolånekalkylator")))

(defn bind-save-shortcut! [frame save!]
  (let [root-pane (.getRootPane frame)
        input-map (.getInputMap root-pane JComponent/WHEN_IN_FOCUSED_WINDOW)
        action-map (.getActionMap root-pane)
        action-key "save-object"]
    (.put input-map
          (KeyStroke/getKeyStroke KeyEvent/VK_S InputEvent/CTRL_DOWN_MASK)
          action-key)
    (.put action-map
          action-key
          (proxy [AbstractAction] []
            (actionPerformed [_]
              (save!))))))

(defn- populate-object-form!
  [form {:keys [name-f address-f comment-label-panel comment-scroll-pane listing-url-f
                listing-link visited-cb viewing-ui archived-cb p-price-f d-pay-f
                rate-slider rate-label fee-f op-cost-f income-f borrower-count-cb
                t-low-f t-high-f extra-amort-cb]}]
  (add-row! form "Objektnamn (krävs för att spara):" name-f)
  (add-row! form "Adress:" address-f)
  (.add form comment-label-panel)
  (.add form comment-scroll-pane)
  (add-row! form "Annonsens webbadress:" listing-url-f)
  (add-row! form "Sparad länk:" listing-link)
  (add-row! form "Varit på visning:" visited-cb)
  (add-row! form "Visningsdatum och tid:" (:panel viewing-ui))
  (add-row! form "Arkiverat:" archived-cb)
  (add-row! form "Köpeskilling (kr):" p-price-f)
  (add-row! form "Kontantinsats (kr):" d-pay-f)
  (.add form (JLabel. "Räntesats:"))
  (let [rate-panel (JPanel. (BorderLayout. 8 0))]
    (.add rate-panel rate-slider BorderLayout/CENTER)
    (.add rate-panel rate-label BorderLayout/EAST)
    (.add form rate-panel))
  (add-row! form "Månadsavgift (kr):" fee-f)
  (add-row! form "Driftskostnad per månad (kr):" op-cost-f)
  (add-row! form "Hushållets bruttoinkomst per år (kr):" income-f)
  (add-row! form "Antal låntagare:" borrower-count-cb)
  (add-row! form "Skattereduktion upp till 100 000 kr (%):" t-low-f)
  (add-row! form "Skattereduktion över 100 000 kr (%):" t-high-f)
  (.add form extra-amort-cb)
  (.add form (JLabel. "")))

(defn- create-mortgage-panel
  [{:keys [form results maximum-cost-btn calc-btn save-btn delete-btn image-ui
           current-object-label]}]
  (let [main-panel (scrollable-panel (BorderLayout. 0 16))
        object-panel (JPanel. (BorderLayout. 0 16))
        header (JPanel. (BorderLayout.))
        heading (JPanel. (GridLayout. 0 1 0 2))
        title (JLabel. "Kalkylresultat")
        subtitle (JLabel. "Månadskostnad, ränta och amortering")
        results-scroll-pane (JScrollPane. results)
        results-panel (shadow-panel (BorderLayout.))
        btn-panel (JPanel.)
        app-scroll-pane (JScrollPane. main-panel)
        mortgage-panel (JPanel. (BorderLayout.))]
    (.setBackground main-panel background)
    (.setBorder main-panel (BorderFactory/createEmptyBorder 20 24 20 24))
    (.setPreferredSize main-panel (Dimension. 860 1450))
    (.setOpaque object-panel false)
    (.add object-panel (:panel image-ui) BorderLayout/NORTH)
    (.add object-panel form BorderLayout/CENTER)
    (.setOpaque header false)
    (.setOpaque heading false)
    (.setFont title (Font. ui-font Font/BOLD 26))
    (.setForeground title text-primary)
    (.setFont subtitle (Font. ui-font Font/PLAIN 14))
    (.setForeground subtitle text-secondary)
    (.add heading title)
    (.add heading subtitle)
    (.add header heading BorderLayout/CENTER)
    (.add header current-object-label BorderLayout/EAST)
    (.setRows results 22)
    (.setColumns results 72)
    (.setBorder results-scroll-pane (rounded-border border-color))
    (.setBackground (.getViewport results-scroll-pane) surface)
    (.setPreferredSize results-panel (Dimension. 810 470))
    (.setMinimumSize results-panel (Dimension. 730 360))
    (.add results-panel results-scroll-pane BorderLayout/CENTER)
    (.setOpaque btn-panel false)
    (.setBackground btn-panel background)
    (.setBorder btn-panel (BorderFactory/createEmptyBorder 8 0 10 0))
    (.setPreferredSize maximum-cost-btn (Dimension. 210 42))
    (.setPreferredSize calc-btn (Dimension. 145 42))
    (.setPreferredSize save-btn (Dimension. 140 42))
    (.setPreferredSize delete-btn (Dimension. 110 42))
    (.add main-panel object-panel BorderLayout/NORTH)
    (.add results-panel header BorderLayout/NORTH)
    (.add main-panel results-panel BorderLayout/CENTER)
    (.add btn-panel maximum-cost-btn)
    (.add btn-panel calc-btn)
    (.add btn-panel save-btn)
    (.add btn-panel delete-btn)
    (.setBorder app-scroll-pane nil)
    (.setHorizontalScrollBarPolicy
     app-scroll-pane JScrollPane/HORIZONTAL_SCROLLBAR_NEVER)
    (.setUnitIncrement (.getVerticalScrollBar app-scroll-pane) 20)
    (.setBackground (.getViewport app-scroll-pane) background)
    (.setBackground mortgage-panel background)
    (.add mortgage-panel app-scroll-pane BorderLayout/CENTER)
    (.add mortgage-panel btn-panel BorderLayout/SOUTH)
    mortgage-panel))

(defn create-ui []
  (doseq [key ["Label.font" "Menu.font" "MenuItem.font" "OptionPane.font"
               "CheckBox.font"]]
    (UIManager/put key (Font. ui-font Font/PLAIN 14)))
  (let [frame (JFrame. "Svensk bolånekalkylator")
        form (shadow-panel (GridLayout. 0 2 12 12))
        results (JTextArea.)
        calc-btn (rounded-button "Beräkna bolån" blue blue-hover)
        maximum-cost-btn (rounded-button "Ange maximal totalkostnad"
                                         blue blue-hover)
        save-btn (rounded-button "Spara objekt" green green-hover)
        delete-btn (rounded-button "Radera" red red-hover)
        menu-bar (JMenuBar.)
        file-menu (JMenu. "File")
        new-object-item (JMenuItem. "Nytt objekt")
        search-object-item (JMenuItem. "Sök objekt")
        objects-menu (JMenu. "Objekt")
        show-archived-item (JCheckBoxMenuItem. "Visa arkiverade")
        help-menu (JMenu. "Hjälp")
        about-item (JMenuItem. "Om Bolånekalkylator")
        rate-slider (JSlider. 0 200 0)
        rate-label (JLabel. "")
        name-f (JTextField.)
        address-f (JTextField.)
        comment-f (limit-text-length! (JTextArea. 2 30) comment-max-length)
        comment-scroll-pane (JScrollPane. comment-f)
        comment-label-panel (JPanel. (BorderLayout. 8 0))
        comment-label (JLabel. "Kommentar:" SwingConstants/LEFT)
        comment-open-btn (rounded-button "Öppna kommentar" blue blue-hover)
        listing-url-f (JTextField.)
        visited-cb (JCheckBox.)
        archived-cb (JCheckBox.)
        viewing-ui (viewing/create-viewing-ui)
        listing-link (JEditorPane.)
        current-object-label (JLabel. "Öppet objekt: Nytt objekt"
                                      SwingConstants/CENTER)
        p-price-f (JTextField.)
        d-pay-f (JTextField.)
        fee-f (JTextField.)
        op-cost-f (JTextField.)
        income-f (JTextField.)
        t-low-f (JTextField. "30")
        t-high-f (JTextField. "21")
        borrower-count-cb (JComboBox. (into-array Integer
                                                  [(Integer/valueOf 1)
                                                   (Integer/valueOf 2)]))
        extra-amort-cb (JCheckBox. "Räkna med extra amortering vid hög skuldkvot")
        tabs (JTabbedPane.)
        image-ui (image-ui/create-object-image-ui frame)
        kalp-ui (kalp-ui/create-kalp-tab)]

    (.setIconImage frame (application-icon))
    (.setDefaultCloseOperation frame JFrame/EXIT_ON_CLOSE)
    (.setSize frame 940 940)
    (.setMinimumSize frame (Dimension. 820 820))
    (.setLocationRelativeTo frame nil)
    (.add file-menu new-object-item)
    (.add file-menu search-object-item)
    (.addSeparator file-menu)
    (.add file-menu objects-menu)
    (.add menu-bar file-menu)
    (.add help-menu about-item)
    (.add menu-bar help-menu)
    (.setJMenuBar frame menu-bar)
    (.setBackground menu-bar surface)
    (.setBorder menu-bar (BorderFactory/createMatteBorder 0 0 1 0 border-color))
    (.setEnabled delete-btn false)
    (doseq [field [name-f address-f comment-f listing-url-f p-price-f d-pay-f
                   fee-f op-cost-f income-f t-low-f t-high-f]]
      (style-field! field))
    (.setLineWrap comment-f true)
    (.setWrapStyleWord comment-f true)
    (.setMargin comment-f (Insets. 7 10 7 10))
    (.setBorder comment-f nil)
    (.setBorder comment-scroll-pane (rounded-border border-color))
    (.setHorizontalScrollBarPolicy
     comment-scroll-pane JScrollPane/HORIZONTAL_SCROLLBAR_NEVER)
    (.setVerticalScrollBarPolicy
     comment-scroll-pane JScrollPane/VERTICAL_SCROLLBAR_AS_NEEDED)
    (.setBackground (.getViewport comment-scroll-pane) surface)
    (.setOpaque comment-label-panel false)
    (.setFont comment-label (Font. ui-font Font/PLAIN 13))
    (.setForeground comment-label text-secondary)
    (.setPreferredSize comment-open-btn (Dimension. 170 42))
    (.setToolTipText comment-open-btn "Läs och redigera kommentaren i ett större fönster")
    (.addActionListener
     comment-open-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (.setVisible (object-dialogs/create-comment-dialog frame comment-f) true))))
    (.add comment-label-panel comment-label BorderLayout/CENTER)
    (.add comment-label-panel comment-open-btn BorderLayout/EAST)
    (.setEditable t-low-f false)
    (.setEditable t-high-f false)
    (.setFont extra-amort-cb (Font. ui-font Font/PLAIN 13))
    (.setForeground extra-amort-cb text-primary)
    (.setOpaque extra-amort-cb false)
    (.setOpaque rate-slider false)
    (.setForeground rate-slider blue)
    (.setFont rate-label (Font. ui-font Font/BOLD 13))
    (.setForeground rate-label blue)
    (.setEditable results false)
    (.setFont results (Font. "Consolas" Font/PLAIN 13))
    (.setBackground results surface)
    (.setForeground results text-primary)
    (.setMargin results (Insets. 16 16 16 16))
    (.setContentType listing-link "text/html")
    (.setEditable listing-link false)
    (.setOpaque listing-link false)
    (.setFont listing-link (Font. ui-font Font/PLAIN 13))
    (.setFont current-object-label (Font. ui-font Font/BOLD 13))
    (.setForeground current-object-label blue)
    (.setBorder current-object-label
                (BorderFactory/createCompoundBorder
                 (rounded-border (Color. 191 219 254))
                 (BorderFactory/createEmptyBorder 4 10 4 10)))
    (.addHyperlinkListener
     listing-link
     (reify javax.swing.event.HyperlinkListener
       (hyperlinkUpdate [_ event]
         (when (= HyperlinkEvent$EventType/ACTIVATED (.getEventType event))
           (try
             (when (Desktop/isDesktopSupported)
               (.browse (Desktop/getDesktop) (web-uri (.getDescription event))))
             (catch Exception _
               (JOptionPane/showMessageDialog
                frame "Kunde inte öppna länken." "Länkfel"
                JOptionPane/ERROR_MESSAGE)))))))

    (populate-object-form! form
                           {:name-f name-f :address-f address-f
                            :comment-label-panel comment-label-panel
                            :comment-scroll-pane comment-scroll-pane
                            :listing-url-f listing-url-f :listing-link listing-link
                            :visited-cb visited-cb :viewing-ui viewing-ui :archived-cb archived-cb
                            :p-price-f p-price-f :d-pay-f d-pay-f
                            :rate-slider rate-slider :rate-label rate-label
                            :fee-f fee-f :op-cost-f op-cost-f :income-f income-f
                            :borrower-count-cb borrower-count-cb
                            :t-low-f t-low-f :t-high-f t-high-f :extra-amort-cb extra-amort-cb})

    (let [mortgage-panel (create-mortgage-panel
                          {:form form :results results :maximum-cost-btn maximum-cost-btn
                           :calc-btn calc-btn :save-btn save-btn :delete-btn delete-btn
                           :image-ui image-ui :current-object-label current-object-label})]
      (.setFont tabs (Font. ui-font Font/BOLD 14))
      (.addTab tabs "Bolån" mortgage-panel)
      (.addTab tabs "Kvar att leva på" (:panel kalp-ui))
      (.add frame tabs))

    (.setVisible frame true)

    {:frame frame :results results :calc-btn calc-btn :tabs tabs :kalp kalp-ui
     :image image-ui
     :maximum-cost-btn maximum-cost-btn :save-btn save-btn
     :delete-btn delete-btn
     :new-object-item new-object-item :search-object-item search-object-item
     :objects-menu objects-menu
     :show-archived-item show-archived-item
     :about-item about-item
     :name-f name-f :address-f address-f :comment-f comment-f
     :visited-cb visited-cb :archived-cb archived-cb :viewing viewing-ui
     :listing-url-f listing-url-f :listing-link listing-link
     :current-object-label current-object-label
     :rate-slider rate-slider :rate-label rate-label :p-price-f p-price-f
     :d-pay-f d-pay-f :fee-f fee-f :op-cost-f op-cost-f :income-f income-f
     :t-low-f t-low-f :t-high-f t-high-f :borrower-count-cb borrower-count-cb
     :extra-amort-cb extra-amort-cb}))
