(ns storage
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str])
  (:import [java.io IOException PushbackReader]
           [java.nio.file AtomicMoveNotSupportedException CopyOption Files
            StandardCopyOption]))

(defn- application-data-directory []
  (io/file (or (System/getenv "APPDATA")
               (System/getProperty "user.home"))
           "Bolanekalkylator"))

(def settings-file
  (io/file (application-data-directory) "bolanekalkylator.edn"))

(def legacy-settings-file
  (io/file "bolanekalkylator.edn"))

(defn- existing-settings-file []
  (let [current (io/file settings-file)]
    (cond
      (.isFile current) current
      (.isFile legacy-settings-file) legacy-settings-file)))

(defn- read-data [file]
  (try
    (with-open [reader (PushbackReader. (io/reader file))]
      (edn/read {:eof nil} reader))
    (catch RuntimeException e
      (throw (IOException. (str "Kunde inte läsa " file) e)))))

(defn- load-settings []
  (if-let [file (existing-settings-file)]
    (let [data (read-data file)]
      (cond
        (vector? (:objects data)) data
        (and (map? data) (not (contains? data :objects))) {:objects [data]}

        :else (throw (IOException. (str "Ogiltigt innehåll i " file)))))
    {:objects []}))

(defn load-objects []
  (:objects (load-settings)))

(defn load-kalp-settings []
  (let [settings (:kalp-settings (load-settings))]
    (if (map? settings) settings {})))

(defn- replace-file! [temporary target]
  (try
    (Files/move (.toPath temporary)
                (.toPath target)
                (into-array CopyOption
                            [StandardCopyOption/ATOMIC_MOVE
                             StandardCopyOption/REPLACE_EXISTING]))
    (catch AtomicMoveNotSupportedException _
      (Files/move (.toPath temporary)
                  (.toPath target)
                  (into-array CopyOption
                              [StandardCopyOption/REPLACE_EXISTING])))))

(defn- write-settings! [settings]
  (let [target (io/file settings-file)
        parent (.getParentFile target)]
    (when parent
      (.mkdirs parent))
    (let [temporary (java.io.File/createTempFile
                     "bolanekalkylator-" ".tmp" parent)]
      (try
        (spit temporary (str (pr-str settings) "\n"))
        (replace-file! temporary target)
        (finally
          (.delete temporary))))))

(defn save-kalp-settings! [settings]
  (write-settings! (assoc (load-settings) :kalp-settings settings))
  settings)

(defn- ensure-unique-name! [objects object]
  (let [object-name (str/trim (or (:name object) ""))]
    (when (and (not (str/blank? object-name))
               (some #(= object-name (str/trim (or (:name %) ""))) objects))
      (throw (IOException. "Det finns redan ett objekt med det namnet.")))))

(defn save-object! [object]
  (let [{:keys [objects] :as settings} (load-settings)]
    (ensure-unique-name! objects object)
    (let [updated-objects (conj objects object)]
      (write-settings! (assoc settings :objects updated-objects))
      updated-objects)))

(defn replace-object! [opened-object updated-object]
  (let [{:keys [objects] :as settings} (load-settings)
        index (first (keep-indexed #(when (= opened-object %2) %1) objects))]
    (when (nil? index)
      (throw (IOException. "Det öppna objektet finns inte längre i sparfilen.")))
    (ensure-unique-name! (keep-indexed #(when (not= %1 index) %2) objects)
                         updated-object)
    (let [updated-objects (assoc objects index updated-object)]
      (write-settings! (assoc settings :objects updated-objects))
      updated-objects)))

(defn delete-object! [object]
  (let [{:keys [objects] :as settings} (load-settings)]
    (when-not (some #(= object %) objects)
      (throw (IOException. "Det öppna objektet finns inte längre i sparfilen.")))
    (let [remaining-objects (filterv #(not= object %) objects)]
      (write-settings! (assoc settings :objects remaining-objects))
      remaining-objects)))
