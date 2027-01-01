(ns ui-image
  (:require [object-image :as object-image]
            [ui-feedback :as feedback]
            [ui-style :refer [surface text-primary text-secondary border-color blue blue-hover
                              red red-hover ui-font rounded-border rounded-button]])
  (:import [java.awt BorderLayout Dialog$ModalityType Dimension FlowLayout Font Graphics2D
            GridLayout RenderingHints Window]
           [java.awt.event KeyEvent]
           [java.awt.image BufferedImage]
           [java.io IOException]
           [javax.swing AbstractAction JComponent JDialog JFileChooser JLabel JPanel KeyStroke
            SwingConstants WindowConstants]
           [javax.swing.filechooser FileNameExtensionFilter]))

(defn- image-view [image]
  (doto
   (proxy [JPanel] []
     (paintComponent [graphics]
       (proxy-super paintComponent graphics)
       (when-let [^BufferedImage picture @image]
         (let [width (.getWidth this)
               height (.getHeight this)
               scale (min (/ (double width) (.getWidth picture))
                          (/ (double height) (.getHeight picture)))
               image-width (int (* scale (.getWidth picture)))
               image-height (int (* scale (.getHeight picture)))
               ^Graphics2D g (.create graphics)]
           (.setRenderingHint g RenderingHints/KEY_INTERPOLATION
                              RenderingHints/VALUE_INTERPOLATION_BILINEAR)
           (.drawImage g picture (int (/ (- width image-width) 2))
                       (int (/ (- height image-height) 2))
                       image-width image-height nil)
           (.dispose g)))))
    (.setBackground surface)))

(defn- display-image! [frame encoded picture placeholder view]
  (try
    (reset! picture (when encoded (object-image/decode-image encoded)))
    (.setText placeholder (if encoded "" "Ingen bild vald"))
    (catch IOException e
      (reset! picture nil)
      (.setText placeholder "Bilden kunde inte läsas")
      (feedback/show-error! frame "Kunde inte läsa bilden" (.getMessage e))))
  (.repaint view))

(defn set-object-images! [image-ui images]
  (reset! (:data image-ui) images)
  (display-image! (:frame image-ui) (first images) (:picture image-ui)
                  (:placeholder image-ui) (:view image-ui))
  (.setText (:count-label image-ui)
            (case (count images)
              0 "Ingen bild"
              1 "1 bild"
              (str (count images) " bilder · Visa bilder för att bläddra")))
  (.setEnabled (:preview-btn image-ui) (boolean (seq images)))
  (.setEnabled (:remove-btn image-ui) (boolean (seq images))))

(defn- choose-images! [frame]
  (let [chooser (JFileChooser.)]
    (.setDialogTitle chooser "Välj bilder")
    (.setMultiSelectionEnabled chooser true)
    (.setFileFilter chooser
                    (FileNameExtensionFilter. "JPEG- och PNG-bilder"
                                              (into-array String ["jpg" "jpeg" "png"])))
    (when (= JFileChooser/APPROVE_OPTION (.showOpenDialog chooser frame))
      (let [files (vec (.getSelectedFiles chooser))]
        (if (seq files)
          files
          (if-let [file (.getSelectedFile chooser)]
            [file]
            (feedback/show-error! frame "Ingen bild vald" "Välj minst en bild.")))))))

(defn- show-image-preview! [image-ui]
  (let [frame (:frame image-ui)
        dialog (JDialog. ^Window frame "Bildförhandsvisning"
                         Dialog$ModalityType/APPLICATION_MODAL)
        index (atom 0)
        picture (atom nil)
        view (image-view picture)
        placeholder (JLabel. "" SwingConstants/CENTER)
        previous-btn (rounded-button "Föregående" blue blue-hover)
        next-btn (rounded-button "Nästa" blue blue-hover)
        count-label (JLabel. "" SwingConstants/CENTER)
        remove-btn (rounded-button "Ta bort bilden" red red-hover)
        close-btn (rounded-button "Stäng" blue blue-hover)
        close-action (proxy [AbstractAction] []
                       (actionPerformed [_] (.dispose dialog)))
        navigation (JPanel. (FlowLayout. FlowLayout/CENTER 12 4))
        actions (JPanel. (FlowLayout. FlowLayout/RIGHT 8 4))
        footer (JPanel. (BorderLayout.))
        update-preview! (fn []
                          (let [images @(:data image-ui)
                                size (count images)]
                            (if (zero? size)
                              (.dispose dialog)
                              (do
                                (swap! index #(min % (dec size)))
                                (display-image! (if (.isShowing dialog) dialog frame)
                                                (nth images @index)
                                                picture placeholder view)
                                (.setText count-label (str "Bild " (inc @index) " av " size))
                                (.setEnabled previous-btn (pos? @index))
                                (.setEnabled next-btn (< @index (dec size)))))))]
    (.setDefaultCloseOperation dialog WindowConstants/DISPOSE_ON_CLOSE)
    (.setLayout view (BorderLayout.))
    (.setForeground placeholder text-secondary)
    (.add view placeholder BorderLayout/CENTER)
    (.setFont count-label (Font. ui-font Font/BOLD 14))
    (.setForeground count-label text-primary)
    (doseq [[button width] [[previous-btn 130] [next-btn 100]
                            [remove-btn 150] [close-btn 100]]]
      (.setPreferredSize button (Dimension. width 42)))
    (.addActionListener previous-btn
                        (reify java.awt.event.ActionListener
                          (actionPerformed [_ _]
                            (swap! index dec)
                            (update-preview!))))
    (.addActionListener next-btn
                        (reify java.awt.event.ActionListener
                          (actionPerformed [_ _]
                            (swap! index inc)
                            (update-preview!))))
    (.addActionListener remove-btn
                        (reify java.awt.event.ActionListener
                          (actionPerformed [_ _]
                            (let [images @(:data image-ui)]
                              (set-object-images! image-ui
                                                  (into (subvec images 0 @index)
                                                        (subvec images (inc @index))))
                              (update-preview!)))))
    (.addActionListener close-btn close-action)
    (.add navigation previous-btn)
    (.add navigation count-label)
    (.add navigation next-btn)
    (.add actions remove-btn)
    (.add actions close-btn)
    (.add footer navigation BorderLayout/NORTH)
    (.add footer actions BorderLayout/SOUTH)
    (.add dialog view BorderLayout/CENTER)
    (.add dialog footer BorderLayout/SOUTH)
    (.put (.getInputMap (.getRootPane dialog) JComponent/WHEN_IN_FOCUSED_WINDOW)
          (KeyStroke/getKeyStroke KeyEvent/VK_ESCAPE 0) "close-image")
    (.put (.getActionMap (.getRootPane dialog)) "close-image" close-action)
    (doseq [[key action button] [[KeyEvent/VK_LEFT "previous-image" previous-btn]
                                 [KeyEvent/VK_RIGHT "next-image" next-btn]]]
      (.put (.getInputMap (.getRootPane dialog) JComponent/WHEN_IN_FOCUSED_WINDOW)
            (KeyStroke/getKeyStroke key 0) action)
      (.put (.getActionMap (.getRootPane dialog)) action
            (proxy [AbstractAction] []
              (actionPerformed [_] (.doClick button)))))
    (.setSize dialog (int (min 900 (* 0.9 (.getWidth frame))))
              (int (min 800 (* 0.9 (.getHeight frame)))))
    (.setMinimumSize dialog (Dimension. 400 300))
    (.setLocationRelativeTo dialog frame)
    (update-preview!)
    (.setVisible dialog true)))

(defn create-object-image-ui [frame]
  (let [data (atom [])
        picture (atom nil)
        view (image-view picture)
        placeholder (JLabel. "Ingen bild vald" SwingConstants/CENTER)
        count-label (JLabel. "Ingen bild" SwingConstants/CENTER)
        preview-btn (rounded-button "Visa bilder" blue blue-hover)
        select-btn (rounded-button "Lägg till bilder" blue blue-hover)
        remove-btn (rounded-button "Ta bort omslag" red red-hover)
        controls (JPanel. (GridLayout. 3 1 0 6))
        panel (JPanel. (BorderLayout. 12 0))
        image-panel (JPanel. (BorderLayout. 0 4))
        image-ui {:frame frame :data data :picture picture :view view
                  :placeholder placeholder :count-label count-label :preview-btn preview-btn
                  :remove-btn remove-btn :select-btn select-btn :panel panel}]
    (.setLayout view (BorderLayout.))
    (.setForeground placeholder text-secondary)
    (.add view placeholder BorderLayout/CENTER)
    (.setBorder view (rounded-border border-color))
    (.setForeground count-label text-secondary)
    (.setFont count-label (Font. ui-font Font/PLAIN 13))
    (.setOpaque image-panel false)
    (.add image-panel view BorderLayout/CENTER)
    (.add image-panel count-label BorderLayout/SOUTH)
    (.setOpaque controls false)
    (doseq [button [select-btn preview-btn remove-btn]]
      (.setPreferredSize button (Dimension. 150 42))
      (.add controls button))
    (.setEnabled preview-btn false)
    (.setEnabled remove-btn false)
    (.addActionListener
     select-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (when-let [files (seq (choose-images! frame))]
           (try
             (let [images (mapv (fn [file]
                                  (try
                                    (object-image/read-image-file file)
                                    (catch IOException e
                                      (throw (IOException.
                                              (str (.getName file) ": " (.getMessage e)) e)))))
                                files)]
               (set-object-images! image-ui (into @data images)))
             (catch IOException e
               (feedback/show-error! frame "Kunde inte lägga till bilder"
                                     (str (.getMessage e) " Inga bilder lades till."))))))))
    (.addActionListener preview-btn
                        (reify java.awt.event.ActionListener
                          (actionPerformed [_ _]
                            (show-image-preview! image-ui))))
    (.addActionListener remove-btn
                        (reify java.awt.event.ActionListener
                          (actionPerformed [_ _]
                            (set-object-images! image-ui (subvec @data 1)))))
    (.setOpaque panel false)
    (.setPreferredSize panel (Dimension. 0 150))
    (.add panel image-panel BorderLayout/CENTER)
    (.add panel controls BorderLayout/EAST)
    image-ui))
