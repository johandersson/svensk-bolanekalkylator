(ns ui-style
  (:require [clojure.string :as str])
  (:import [java.awt Color Cursor Dimension Font Graphics2D Insets RenderingHints]
           [javax.swing BorderFactory JButton JLabel JPanel]
           [javax.swing.border AbstractBorder]))

(def background (Color. 246 248 252))
(def surface Color/WHITE)
(def text-primary (Color. 24 34 48))
(def text-secondary (Color. 91 103 120))
(def border-color (Color. 218 225 234))
(def blue (Color. 37 99 235))
(def blue-hover (Color. 29 78 216))
(def green (Color. 5 150 105))
(def green-hover (Color. 4 120 87))
(def red (Color. 220 38 38))
(def red-hover (Color. 185 28 28))
(def ui-font "Segoe UI")

(defn enable-antialiasing! [graphics]
  (.setRenderingHint graphics RenderingHints/KEY_ANTIALIASING
                     RenderingHints/VALUE_ANTIALIAS_ON))

(defn rounded-border [color]
  (proxy [AbstractBorder] []
    (paintBorder [_ graphics x y width height]
      (let [graphics-2d (.create ^Graphics2D graphics)]
        (enable-antialiasing! graphics-2d)
        (.setColor graphics-2d color)
        (.drawRoundRect graphics-2d x y (dec width) (dec height) 12 12)
        (.dispose graphics-2d)))
    (getBorderInsets [_]
      (Insets. 9 12 9 12))))

(defn shadow-panel [layout]
  (doto
   (proxy [JPanel] [layout]
     (paintComponent [graphics]
       (let [graphics-2d (.create ^Graphics2D graphics)
             width (.getWidth this)
             height (.getHeight this)]
         (enable-antialiasing! graphics-2d)
         (.setColor graphics-2d (Color. 15 23 42 22))
         (.fillRoundRect graphics-2d 4 6 (- width 8) (- height 10) 18 18)
         (.setColor graphics-2d surface)
         (.fillRoundRect graphics-2d 0 0 (- width 8) (- height 10) 18 18)
         (.dispose graphics-2d))))
    (.setOpaque false)
    (.setBorder (BorderFactory/createEmptyBorder 18 18 22 22))))

(defn rounded-button [text color hover-color]
  (doto
   (proxy [JButton] [text]
     (paintComponent [graphics]
       (let [graphics-2d (.create ^Graphics2D graphics)
             model (.getModel this)
             fill-color (cond
                          (not (.isEnabled this)) (Color. 148 163 184)
                          (or (.isPressed model) (.isRollover model)) hover-color
                          :else color)]
         (.setFont graphics-2d (.getFont this))
         (let [metrics (.getFontMetrics graphics-2d)
               text-x (/ (- (.getWidth this) (.stringWidth metrics text)) 2)
               text-y (+ (/ (- (.getHeight this) (.getHeight metrics)) 2)
                         (.getAscent metrics))]
           (enable-antialiasing! graphics-2d)
           (.setColor graphics-2d fill-color)
           (.fillRoundRect graphics-2d 0 0 (.getWidth this) (.getHeight this) 14 14)
           (.setColor graphics-2d Color/WHITE)
           (.drawString graphics-2d text (int text-x) (int text-y)))
         (.dispose graphics-2d))))
    (.setFont (Font. ui-font Font/BOLD 14))
    (.setPreferredSize (Dimension. 160 42))
    (.setContentAreaFilled false)
    (.setBorderPainted false)
    (.setFocusPainted false)
    (.setCursor (Cursor/getPredefinedCursor Cursor/HAND_CURSOR))))

(defn style-field! [field]
  (.setFont field (Font. ui-font Font/PLAIN 14))
  (.setForeground field text-primary)
  (.setBackground field surface)
  (.setBorder field (rounded-border border-color)))

(defn result-label [text size bold? color]
  (doto (JLabel. text)
    (.setFont (Font. ui-font (if bold? Font/BOLD Font/PLAIN) size))
    (.setForeground color)))

(defn escape-html [value]
  (str/escape value {\& "&amp;" \< "&lt;" \> "&gt;" \" "&quot;"}))
