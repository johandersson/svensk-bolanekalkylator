(ns ui-feedback
  (:require [ui-style :refer [background text-primary text-secondary blue blue-hover green
                              ui-font enable-antialiasing! rounded-button escape-html]])
  (:import [java.awt BorderLayout Color Dialog$ModalityType Dimension FlowLayout Font
            Graphics2D Point Toolkit Window]
           [java.awt.datatransfer StringSelection]
           [javax.swing BorderFactory JDialog JLabel JPanel JWindow SwingConstants Timer WindowConstants]))

(defn show-toast! [^Window frame message]
  (let [toast (JWindow. frame)
        panel (proxy [JPanel] [(BorderLayout.)]
                (paintComponent [graphics]
                  (let [graphics-2d (.create ^Graphics2D graphics)]
                    (enable-antialiasing! graphics-2d)
                    (.setColor graphics-2d (Color. 15 23 42 45))
                    (.fillRoundRect graphics-2d 4 5
                                    (- (.getWidth this) 8)
                                    (- (.getHeight this) 9) 16 16)
                    (.setColor graphics-2d
                               (Color. (.getRed green)
                                       (.getGreen green)
                                       (.getBlue green)
                                       210))
                    (.fillRoundRect graphics-2d 0 0
                                    (- (.getWidth this) 8)
                                    (- (.getHeight this) 9) 16 16)
                    (.dispose graphics-2d))))
        label (JLabel. message SwingConstants/CENTER)
        timer (Timer. 2000 nil)]
    (.setOpaque panel false)
    (.setBorder panel (BorderFactory/createEmptyBorder 12 24 17 28))
    (.setFont label (Font. ui-font Font/BOLD 15))
    (.setForeground label Color/WHITE)
    (.add panel label BorderLayout/CENTER)
    (.setContentPane toast panel)
    (.setFocusableWindowState toast false)
    (.setAlwaysOnTop toast true)
    (.setBackground toast (Color. 0 0 0 0))
    (.pack toast)
    (let [frame-location (.getLocationOnScreen frame)
          x (+ (.x ^Point frame-location)
               (quot (- (.getWidth frame) (.getWidth toast)) 2))
          y (+ (.y ^Point frame-location)
               (quot (- (.getHeight frame) (.getHeight toast)) 2))]
      (.setLocation toast x y))
    (.addActionListener
     timer
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (.dispose toast))))
    (.setRepeats timer false)
    (.setVisible toast true)
    (.start timer)))

(defn- show-message! [^Window frame title-text message]
  (let [dialog (JDialog. frame title-text Dialog$ModalityType/APPLICATION_MODAL)
        root (JPanel. (BorderLayout. 0 18))
        title (JLabel. title-text)
        body (JLabel. (str "<html><div style='width:320px'>"
                           (escape-html message) "</div></html>"))
        actions (JPanel. (FlowLayout. FlowLayout/RIGHT 0 0))
        close-btn (rounded-button "Okej" blue blue-hover)]
    (.setDefaultCloseOperation dialog WindowConstants/DISPOSE_ON_CLOSE)
    (.setBackground root background)
    (.setBorder root (BorderFactory/createEmptyBorder 24 24 22 24))
    (.setFont title (Font. ui-font Font/BOLD 22))
    (.setForeground title text-primary)
    (.setFont body (Font. ui-font Font/PLAIN 14))
    (.setForeground body text-secondary)
    (.setOpaque actions false)
    (.setPreferredSize close-btn (Dimension. 100 42))
    (.add actions close-btn)
    (.addActionListener
     close-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (.dispose dialog))))
    (.add root title BorderLayout/NORTH)
    (.add root body BorderLayout/CENTER)
    (.add root actions BorderLayout/SOUTH)
    (.setContentPane dialog root)
    (.setDefaultButton (.getRootPane dialog) close-btn)
    (.pack dialog)
    (.setResizable dialog false)
    (.setLocationRelativeTo dialog frame)
    (.setVisible dialog true)))

(defn show-error! [frame title-text message]
  (show-message! frame title-text message))

(defn show-info! [frame title-text message]
  (show-message! frame title-text message))

(defn system-clipboard []
  (.getSystemClipboard (Toolkit/getDefaultToolkit)))

(defn copy-to-clipboard! [owner text]
  (let [copied? (try
                  (.setContents (system-clipboard)
                                (StringSelection. text) nil)
                  true
                  (catch IllegalStateException _
                    (show-error! owner "Kunde inte kopiera"
                                 "Urklipp är upptaget. Försök igen.")
                    false)
                  (catch SecurityException _
                    (show-error! owner "Kunde inte kopiera"
                                 "Programmet saknar behörighet att använda urklipp.")
                    false))]
    (when copied?
      (show-toast! owner "Sparad till urklipp!"))))
