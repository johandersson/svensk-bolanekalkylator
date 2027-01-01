(ns ui-viewing
  (:import [java.awt FlowLayout]
           [java.text SimpleDateFormat]
           [java.time DateTimeException LocalDateTime ZoneId]
           [java.time.format DateTimeFormatter ResolverStyle]
           [java.util Date]
           [javax.swing JCheckBox JPanel JSpinner JSpinner$DateEditor SpinnerDateModel]))

(def viewing-format
  (.withResolverStyle (DateTimeFormatter/ofPattern "uuuu-MM-dd'T'HH:mm")
                      ResolverStyle/STRICT))

(defn create-viewing-ui []
  (let [enabled (JCheckBox. "Ange datum och tid")
        date (JSpinner. (SpinnerDateModel.))
        time (JSpinner. (SpinnerDateModel.))
        panel (JPanel. (FlowLayout. FlowLayout/LEFT 6 0))
        update-enabled! (fn []
                          (.setEnabled date (.isSelected enabled))
                          (.setEnabled time (.isSelected enabled)))]
    (doseq [[spinner pattern] [[date "yyyy-MM-dd"] [time "HH:mm"]]]
      (let [editor (JSpinner$DateEditor. spinner pattern)]
        (.setLenient ^SimpleDateFormat (.getFormat editor) false)
        (.setEditable (.getTextField editor) false)
        (.setEditor spinner editor)))
    (.setOpaque panel false)
    (.setOpaque enabled false)
    (.add panel enabled)
    (.add panel date)
    (.add panel time)
    (.addActionListener enabled
                        (reify java.awt.event.ActionListener
                          (actionPerformed [_ _] (update-enabled!))))
    (update-enabled!)
    {:panel panel :enabled enabled :date date :time time}))

(defn viewing-value [viewing]
  (when (.isSelected (:enabled viewing))
    (let [date-format (SimpleDateFormat. "yyyy-MM-dd")
          time-format (SimpleDateFormat. "HH:mm")]
      (str (.format date-format ^Date (.getValue (:date viewing)))
           "T" (.format time-format ^Date (.getValue (:time viewing)))))))

(defn valid-viewing-value? [value]
  (or (nil? value)
      (and (string? value)
           (try
             (let [date-time (LocalDateTime/parse value viewing-format)]
               (not (.isEmpty (.getValidOffsets (.getRules (ZoneId/systemDefault)) date-time))))
             (catch DateTimeException _ false)))))

(defn restore-viewing! [viewing value]
  (let [enabled (:enabled viewing)]
    (if value
      (let [date-time (LocalDateTime/parse value viewing-format)
            date (Date/from (.toInstant (.atZone date-time (ZoneId/systemDefault))))]
        (.setValue (:date viewing) date)
        (.setValue (:time viewing) date)
        (.setSelected enabled true))
      (.setSelected enabled false))
    (.setEnabled (:date viewing) (.isSelected enabled))
    (.setEnabled (:time viewing) (.isSelected enabled))))
