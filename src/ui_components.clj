(ns ui-components
  (:require [ui-style :refer [text-primary text-secondary ui-font shadow-panel result-label]])
  (:import [java.awt BorderLayout Font GridLayout Rectangle]
           [javax.swing JLabel JPanel Scrollable SwingConstants]))

(defn scrollable-panel [layout]
  (proxy [JPanel Scrollable] [layout]
    (getPreferredScrollableViewportSize []
      (.getPreferredSize this))
    (getScrollableUnitIncrement [_visible-rect _orientation _direction]
      24)
    (getScrollableBlockIncrement [^Rectangle visible-rect orientation _direction]
      (if (= orientation SwingConstants/VERTICAL)
        (- (.height visible-rect) 24)
        (- (.width visible-rect) 24)))
    (getScrollableTracksViewportWidth [] true)
    (getScrollableTracksViewportHeight [] false)))

(defn add-row! [panel label component]
  (let [label-component (JLabel. label SwingConstants/LEFT)]
    (.setFont label-component (Font. ui-font Font/PLAIN 13))
    (.setForeground label-component text-secondary)
    (.add panel label-component))
  (.add panel component))

(defn result-section [title-text rows]
  (let [panel (shadow-panel (BorderLayout. 0 12))
        fields (JPanel. (GridLayout. 0 2 16 10))]
    (.setOpaque fields false)
    (.add panel (result-label title-text 17 true text-primary)
          BorderLayout/NORTH)
    (doseq [[label value] rows]
      (.add fields (result-label label 14 false text-secondary))
      (.add fields (doto (result-label value 14 true text-primary)
                     (.setHorizontalAlignment SwingConstants/RIGHT))))
    (.add panel fields BorderLayout/CENTER)
    panel))
