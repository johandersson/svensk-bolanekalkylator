(ns svensk-bolanekalkylator.gui-test
  (:require [calculator :as calc]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [kalp :as kalp]
            [svensk-bolanekalkylator.kalp-test :as kalp-test]
            [gui :as gui]
            [ui-object-dialogs :as object-dialogs]
            [ui-mortgage-dialogs :as mortgage-dialogs]
            [ui-about :as about-ui]
            [ui-kalp :as kalp-ui]
            [ui-image :as image-ui]
            [ui-feedback :as feedback]
            [ui-viewing :as viewing])
  (:import [java.awt Container GraphicsEnvironment]
           [java.awt.datatransfer Clipboard DataFlavor]
           [java.awt.event ActionEvent WindowEvent]
           [java.awt.image BufferedImage]
           [java.io ByteArrayOutputStream]
           [java.util Base64 TimeZone]
           [javax.imageio ImageIO]
           [javax.swing JButton JCheckBox JComponent JDialog JFrame JLabel JList KeyStroke SwingUtilities Timer
            JTextArea JTextField WindowConstants]))

(defn components [root]
  (tree-seq #(instance? Container %)
            #(seq (.getComponents ^Container %))
            root))

(defn component-labels [root]
  (->> (components root)
       (filter #(instance? JLabel %))
       (map #(.getText ^JLabel %))
       set))

(deftest application-icon-is-readable
  (let [resource (io/resource "icons/app-icon.png")]
    (is (some? resource))
    (when resource
      (let [image (#'gui/application-icon)]
        (is (some? image))
        (when image
          (is (= [512 512] [(.getWidth image) (.getHeight image)]))))))
  (with-redefs [io/resource (constantly nil)]
    (is (thrown-with-msg? IllegalStateException #"ikon saknas"
                          (#'gui/application-icon))))
  (let [non-image (io/resource "icons/HEROICONS-LICENSE.txt")]
    (with-redefs [io/resource (constantly non-image)]
      (is (thrown-with-msg? IllegalStateException #"ikon kan inte läsas"
                            (#'gui/application-icon))))))

(deftest optional-viewing-picker-validates-and-round-trips
  (let [original-zone (TimeZone/getDefault)]
    (try
      (TimeZone/setDefault (TimeZone/getTimeZone "Europe/Stockholm"))
      (let [viewing (viewing/create-viewing-ui)]
        (is (nil? (viewing/viewing-value viewing)))
        (is (not (.isEnabled (:date viewing))))
        (viewing/restore-viewing! viewing "2030-05-12T15:30")
        (is (= "2030-05-12T15:30" (viewing/viewing-value viewing)))
        (is (.isEnabled (:date viewing)))
        (doseq [[spinner position] [[(:date viewing) 9] [(:time viewing) 4]]]
          (let [editor (.getEditor spinner)
                next-button (first (filter #(and (instance? JButton %)
                                                 (= "Spinner.nextButton" (.getName ^JButton %)))
                                           (components spinner)))]
            (.setCaretPosition (.getTextField editor) position)
            (.doClick ^JButton next-button)))
        (is (= "2030-05-13T15:31" (viewing/viewing-value viewing)))
        (.doClick (:enabled viewing))
        (is (nil? (viewing/viewing-value viewing)))
        (is (not (.isEnabled (:time viewing))))
        (is (viewing/valid-viewing-value? nil))
        (is (viewing/valid-viewing-value? "2030-05-12T15:30"))
        (is (not (viewing/valid-viewing-value? "2030-02-30T15:30")))
        (is (not (viewing/valid-viewing-value? "2030-03-31T02:30"))))
      (finally (TimeZone/setDefault original-zone)))))

(deftest startup-list-toggles-archived-and-selects-the-correct-object
  (when-not (GraphicsEnvironment/isHeadless)
    (SwingUtilities/invokeAndWait
     (bound-fn []
       (let [frame (JFrame.)
             entries [{:index 0 :label "Arkiv" :archived? true}
                      {:index 1 :label "Aktiv" :visited? true
                       :upcoming "2030-05-12 15:30"}]
             timer (Timer.
                    50
                    (reify java.awt.event.ActionListener
                      (actionPerformed [_ _]
                        (let [dialog (first (filter #(and (instance? JDialog %)
                                                          (.isShowing ^JDialog %))
                                                    (.getOwnedWindows frame)))
                              all (components (.getContentPane ^JDialog dialog))
                              list (first (filter #(instance? JList %) all))
                              toggle (first (filter #(and (instance? JCheckBox %)
                                                          (= "Visa arkiverade" (.getText ^JCheckBox %)))
                                                    all))]
                          (try
                            (is (= 1 (.getSize (.getModel ^JList list))))
                            (is (.contains (str (.getElementAt (.getModel ^JList list) 0))
                                           "2030-05-12 15:30"))
                            (.doClick ^JCheckBox toggle)
                            (is (= 2 (.getSize (.getModel ^JList list))))
                            (.setSelectedIndex ^JList list 0)
                            (.doClick (.getDefaultButton (.getRootPane ^JDialog dialog)))
                            (finally (.dispose ^JDialog dialog)))))))]
         (try
           (.setRepeats timer false)
           (.start timer)
           (is (= 0 (object-dialogs/choose-object! frame entries)))
           (finally
             (.stop timer)
             (.dispose frame))))))))

(deftest comment-field-is-limited-to-40000-characters
  (let [field (gui/limit-text-length! (JTextField.) gui/comment-max-length)]
    (.setText field (apply str (repeat 40001 "a")))
    (is (= 40000 (count (.getText field))))
    (.select field 39998 40000)
    (.replaceSelection field "bbbb")
    (is (= 40000 (count (.getText field))))
    (is (.endsWith (.getText field) "bb"))))

(deftest invalid-saved-image-is-reported-and-preserved
  (let [ui (image-ui/create-object-image-ui nil)
        errors (atom [])]
    (with-redefs [feedback/show-error! (fn [_ title message]
                                         (swap! errors conj [title message]))]
      (image-ui/set-object-images! ui ["invalid!"])
      (is (= ["invalid!"] @(:data ui)))
      (is (nil? @(:picture ui)))
      (is (= 1 (count @errors)))
      (is (.isEnabled (:remove-btn ui)))
      (is (.isEnabled (:preview-btn ui)))
      (.doClick (:remove-btn ui))
      (is (empty? @(:data ui)))
      (is (not (.isEnabled (:remove-btn ui)))))))

(deftest gallery-preserves-other-images-when-a-cover-is-invalid
  (let [make-image (fn [color]
                     (let [picture (BufferedImage. 1 1 BufferedImage/TYPE_INT_RGB)
                           output (ByteArrayOutputStream.)]
                       (.setRGB picture 0 0 color)
                       (ImageIO/write picture "png" output)
                       (.encodeToString (Base64/getEncoder) (.toByteArray output))))
        first-image (make-image 0xff0000)
        last-image (make-image 0x0000ff)
        ui (image-ui/create-object-image-ui nil)
        errors (atom [])]
    (with-redefs [feedback/show-error! (fn [_ title message]
                                         (swap! errors conj [title message]))]
      (image-ui/set-object-images! ui [first-image "invalid!" last-image])
      (is (= 0xff0000 (bit-and 0xffffff (.getRGB ^BufferedImage @(:picture ui) 0 0))))
      (is (.contains (.getText (:count-label ui)) "3 bilder"))
      (.doClick (:remove-btn ui))
      (is (= ["invalid!" last-image] @(:data ui)))
      (is (nil? @(:picture ui)))
      (is (= 1 (count @errors)))
      (is (.isEnabled (:preview-btn ui)))
      (.doClick (:remove-btn ui))
      (is (= [last-image] @(:data ui)))
      (is (= 0x0000ff (bit-and 0xffffff (.getRGB ^BufferedImage @(:picture ui) 0 0))))
      (is (= "1 bild" (.getText (:count-label ui))))
      (.doClick (:remove-btn ui))
      (is (empty? @(:data ui)))
      (is (not (.isEnabled (:preview-btn ui)))))))

(deftest expanded-comment-editor-works-with-the-form
  (when-not (GraphicsEnvironment/isHeadless)
    (SwingUtilities/invokeAndWait
     (bound-fn []
       (let [ui (gui/create-ui)
             frame (:frame ui)
             field (:comment-f ui)
             open-btn (first (filter #(and (instance? JButton %)
                                           (= "Öppna kommentar"
                                              (.getText ^JButton %)))
                                     (components (.getContentPane frame))))
             long-comment (apply str (repeat 120 "En lång kommentarrad.\n"))]
         (try
           (is (some? (.getIconImage frame)))
           (is (some? open-btn))
           (.setText field long-comment)
           (doseq [size [820 940]]
             (.setSize frame size size)
             (.validate frame)
             (is (>= (.getWidth ^JButton open-btn)
                     (.width (.getPreferredSize ^JButton open-btn))))
             (let [label (first (filter #(instance? JLabel %)
                                        (components (.getParent ^JButton open-btn))))]
               (is (>= (.getWidth ^JLabel label)
                       (.width (.getPreferredSize ^JLabel label))))))
           (doseq [close-method [:button :escape :window]]
             (let [timer (Timer.
                          50
                          (reify java.awt.event.ActionListener
                            (actionPerformed [_ _]
                              (let [dialog (first (filter #(and (instance? JDialog %)
                                                                (.isShowing ^JDialog %))
                                                          (.getOwnedWindows frame)))
                                    editor (first (filter #(instance? JTextArea %)
                                                          (components (.getContentPane ^JDialog dialog))))
                                    close-btn (first (filter #(and (instance? JButton %)
                                                                   (= "Stäng" (.getText ^JButton %)))
                                                             (components (.getContentPane ^JDialog dialog))))]
                                (try
                                  (is (.isResizable ^JDialog dialog))
                                  (is (= (.getDocument field) (.getDocument ^JTextArea editor)))
                                  (is (= long-comment (.getText ^JTextArea editor)))
                                  (.setText ^JTextArea editor "Redigerad kommentar")
                                  (is (= "Redigerad kommentar" (.getText field)))
                                  (.setText ^JTextArea editor (apply str (repeat 40001 "x")))
                                  (is (= 40000 (count (.getText field))))
                                  (.setText ^JTextArea editor long-comment)
                                  (case close-method
                                    :button (.doClick ^JButton close-btn)
                                    :escape (.actionPerformed
                                             (.get (.getActionMap (.getRootPane ^JDialog dialog))
                                                   "close-comment")
                                             (ActionEvent. dialog ActionEvent/ACTION_PERFORMED "escape"))
                                    :window (.dispatchEvent
                                             ^JDialog dialog
                                             (WindowEvent. dialog WindowEvent/WINDOW_CLOSING)))
                                  (finally (.dispose ^JDialog dialog)))))))]
               (.setRepeats timer false)
               (.start timer)
               (.doClick ^JButton open-btn)
               (is (= long-comment (.getText field)))))
           (finally (.dispose frame))))))))

(deftest about-help-covers-every-major-function
  (let [titles (set (map first about-ui/about-help-sections))
        help-text (apply str (map second about-ui/about-help-sections))]
    (is (= #{"Bolånekalkyl" "Maximal boendekostnad" "Kvar att leva på"
             "Spara och hantera objekt" "Resultat och jämförelse"}
           titles))
    (is (.contains help-text "kalkylr"))
    (is (.contains help-text "bankens kreditpr"))))

(deftest about-card-text-wraps-within-card
  (doseq [[title body] about-ui/about-help-sections]
    (let [card (#'about-ui/help-section title body)
          body-label (last (filter #(instance? JLabel %)
                                   (components card)))]
      (is (<= (.width (.getPreferredSize ^JLabel body-label))
              about-ui/about-text-width)
          title)
      (is (.contains (.getText ^JLabel body-label)
                     (str "width='" about-ui/about-text-width "'"))
          title))))

(deftest calculation-dialog-layout-and-lifecycle
  (if (GraphicsEnvironment/isHeadless)
    (println "Skipping window lifecycle test in a headless environment.")
    (SwingUtilities/invokeAndWait
     (bound-fn []
       (let [frame (doto (JFrame.)
                     (.setSize 940 940))
             data (calc/calculate-loan
                   3000000.0 500000.0 4.0 4000.0 1000.0 0.0 30.0 21.0 false 2)
             details {:object-name "Test <b>bostad</b>"
                      :address "Testgatan 1"
                      :purchase-price 3000000.0
                      :down-payment 500000.0
                      :interest 4.0
                      :monthly-fee 4000.0
                      :monthly-operating-cost 1000.0}]
         (try
           (.setVisible frame true)
           (doseq [size [940 820]
                   close-method [:button :escape :window]]
             (.setSize frame size size)
             (let [dialog (mortgage-dialogs/create-calculation-dialog frame data details)
                   root-pane (.getRootPane dialog)
                   clipboard (Clipboard. "test")
                   toasts (atom [])
                   observed (atom nil)
                   timer (Timer.
                          50
                          (reify java.awt.event.ActionListener
                            (actionPerformed [_ _]
                              (reset! observed (.isShowing dialog))
                              (let [copy-btn
                                    (first (filter
                                            #(and (instance? JButton %)
                                                  (= "Kopiera till urklipp"
                                                     (.getText ^JButton %)))
                                            (components (.getContentPane dialog))))]
                                (with-redefs [feedback/system-clipboard (fn [] clipboard)
                                              feedback/show-toast!
                                              (fn [owner message]
                                                (swap! toasts conj [owner message]))]
                                  (.doClick ^JButton copy-btn))
                                (let [copied (.getData clipboard DataFlavor/stringFlavor)]
                                  (is (.startsWith ^String copied
                                                   "Din bolånekalkyl\nTest <b>bostad</b> · Testgatan 1\n\n"))
                                  (is (.endsWith ^String copied
                                                 "2 låntagare med jämn räntefördelning och tillräcklig skatt."))
                                  (is (not (.contains ^String copied "<html>")))
                                  (doseq [label (component-labels (.getContentPane dialog))
                                          :when (not (.startsWith ^String label "<html>"))]
                                    (is (.contains ^String copied label) label)))
                                (is (= [[dialog "Sparad till urklipp!"]] @toasts))
                                (is (.isShowing dialog))
                                (feedback/show-toast! dialog "Sparad till urklipp!")
                                (let [toast (first (.getOwnedWindows dialog))]
                                  (is (some? toast))
                                  (when toast
                                    (is (.isShowing toast))
                                    (is (contains? (component-labels toast)
                                                   "Sparad till urklipp!"))
                                    (.dispose toast))))
                              (doseq [component
                                      (tree-seq
                                       #(instance? Container %)
                                       #(seq (.getComponents ^Container %))
                                       (.getContentPane dialog))
                                      :when (instance? JLabel component)]
                                (is (>= (.getWidth ^JLabel component)
                                        (.width (.getPreferredSize ^JLabel component)))
                                    (.getText ^JLabel component)))
                              (case close-method
                                :button (.doClick (.getDefaultButton root-pane))
                                :escape
                                (let [key (.get (.getInputMap
                                                 root-pane
                                                 JComponent/WHEN_IN_FOCUSED_WINDOW)
                                                (KeyStroke/getKeyStroke "ESCAPE"))]
                                  (.actionPerformed
                                   (.get (.getActionMap root-pane) key)
                                   (ActionEvent. dialog ActionEvent/ACTION_PERFORMED
                                                 "close")))
                                :window
                                (.dispatchEvent
                                 dialog
                                 (WindowEvent. dialog WindowEvent/WINDOW_CLOSING))))))]
               (try
                 (is (.isModal dialog))
                 (is (identical? frame (.getOwner dialog)))
                 (is (= WindowConstants/DISPOSE_ON_CLOSE
                        (.getDefaultCloseOperation dialog)))
                 (is (= (int (* 0.85 size)) (.getWidth dialog)))
                 (is (= (int (* 0.85 size)) (.getHeight dialog)))
                 (is (not (.isResizable dialog)))
                 (let [labels (component-labels (.getContentPane dialog))]
                   (doseq [label ["Din bolånekalkyl" "Bostad och lån"
                                  "Månadskostnad" "Amortering"
                                  "Total månadskostnad efter skattereduktion"
                                  "Antal låntagare" "2" "Ränta efter skattereduktion"]]
                     (is (contains? labels label)))
                   (is (some #(.contains ^String % "&lt;b&gt;bostad&lt;/b&gt;")
                             labels)))
                 (.setRepeats timer false)
                 (.start timer)
                 (.setVisible dialog true)
                 (is (true? @observed))
                 (is (not (.isDisplayable dialog)))
                 (is (.isShowing frame))
                 (finally
                   (.stop timer)
                   (.dispose dialog)))))
           (finally
             (.dispose frame))))))))

(deftest failed-copy-does-not-show-success-toast
  (doseq [error [(IllegalStateException. "busy")
                 (SecurityException. "denied")]]
    (let [messages (atom [])
          toasts (atom [])]
      (with-redefs [feedback/system-clipboard (fn [] (throw error))
                    feedback/show-error! (fn [& args] (swap! messages conj args))
                    feedback/show-toast! (fn [& args] (swap! toasts conj args))]
        (feedback/copy-to-clipboard! nil "Exact text"))
      (is (= 1 (count @messages)))
      (is (= "Kunde inte kopiera" (second (first @messages))))
      (is (empty? @toasts)))))

(deftest kalp-result-can-be-copied
  (let [ui (kalp-ui/create-kalp-tab)
        clipboard (Clipboard. "kalp-test")
        toasts (atom [])]
    (kalp-ui/show-kalp-result! ui (kalp/calculate kalp-test/inputs))
    (let [copy-btn (first (filter
                           #(and (instance? JButton %)
                                 (= "Kopiera till urklipp" (.getText ^JButton %)))
                           (components (:result ui))))]
      (is (some? copy-btn))
      (with-redefs [feedback/system-clipboard (fn [] clipboard)
                    feedback/show-toast! (fn [owner message]
                                           (swap! toasts conj [owner message]))]
        (.doClick ^JButton copy-btn))
      (let [copied (.getData clipboard DataFlavor/stringFlavor)]
        (is (.startsWith ^String copied
                         "Kvar att leva på\n\nSammanfattning\n"))
        (is (.contains ^String copied
                       "Kvar vid kalkylränta: 1000,00 kr/mån"))
        (is (.contains ^String copied
                       "Budgeten har ett överskott vid kalkylräntan."))
        (is (.endsWith ^String copied
                       "Detta är inte bankens kreditprövning. Kontrollera alla kostnader."))
        (is (not (.contains ^String copied "<html>"))))
      (is (= [[nil "Sparad till urklipp!"]] @toasts)))))

(deftest kalp-tab-and-readable-summary
  (when-not (GraphicsEnvironment/isHeadless)
    (SwingUtilities/invokeAndWait
     (bound-fn []
       (let [ui (gui/create-ui)
             frame (:frame ui)
             tabs (:tabs ui)
             kalp-ui (:kalp ui)]
         (try
           (is (= ["Bolån" "Kvar att leva på"]
                  (mapv #(.getTitleAt tabs %) (range (.getTabCount tabs)))))
           (.setSelectedIndex tabs 0)
           (doseq [size [940 820]]
             (.setSize frame size size)
             (.validate frame)
             (doseq [button [(:maximum-cost-btn ui) (:calc-btn ui)
                             (:save-btn ui) (:delete-btn ui)]]
               (let [bounds (SwingUtilities/convertRectangle
                             (.getParent button) (.getBounds button) tabs)]
                 (is (pos? (.height bounds)) (.getText button))
                 (is (<= (+ (.y bounds) (.height bounds)) (.getHeight tabs))
                     (.getText button)))))
           (.setSelectedIndex tabs 1)
           (is (= "Beräkna Kvar att leva på" (.getText (:calc-btn kalp-ui))))
           (is (not (.isSelected (:tax-cb kalp-ui))))
           (kalp-ui/show-kalp-result! kalp-ui (kalp/calculate kalp-test/inputs))
           (doseq [size [940 820]]
             (.setSize frame size size)
             (.validate frame)
             (let [instructions (:instructions kalp-ui)
                   text (:instruction-text kalp-ui)
                   source (:source-label kalp-ui)
                   title (first (filter #(and (instance? JLabel %)
                                              (= "Kvar att leva på" (.getText ^JLabel %)))
                                        (components (:panel kalp-ui))))
                   title-bounds (SwingUtilities/convertRectangle
                                 (.getParent ^JLabel title) (.getBounds ^JLabel title)
                                 (:panel kalp-ui))
                   source-bounds (SwingUtilities/convertRectangle
                                  (.getParent source) (.getBounds source)
                                  (:panel kalp-ui))]
               (is (<= (.getHeight instructions) 180))
               (is (>= (.getHeight text) (.height (.getPreferredSize text))))
               (is (<= (- (.y source-bounds)
                          (+ (.y title-bounds) (.height title-bounds)))
                       8)))
             (doseq [component (components (:panel kalp-ui))
                     :when (instance? JLabel component)]
               (is (>= (.getWidth ^JLabel component)
                       (.width (.getPreferredSize ^JLabel component)))
                   (.getText ^JLabel component))))
           (is (contains? (component-labels (:result kalp-ui)) "1000,00 kr/mån"))
           (is (some #(.contains ^String % "överskott")
                     (component-labels (:result kalp-ui))))
           (.setText (get-in kalp-ui [:fields :net-income]) "50000")
           (is (zero? (.getComponentCount (:result kalp-ui))))
           (kalp-ui/show-kalp-result! kalp-ui
                                      (kalp/calculate
                                       (assoc kalp-test/inputs :net-income 30000.0)))
           (is (some #(.contains ^String % "Underskott")
                     (component-labels (:result kalp-ui))))
           (kalp-ui/show-kalp-result! kalp-ui
                                      (kalp/calculate
                                       (assoc kalp-test/inputs :net-income 39000.0)))
           (is (some #(.contains ^String % "utan marginal")
                     (component-labels (:result kalp-ui))))
           (.doClick (:tax-cb kalp-ui))
           (is (zero? (.getComponentCount (:result kalp-ui))))
           (finally (.dispose frame))))))))
