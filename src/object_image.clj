(ns object-image
  (:require [clojure.java.io :as io])
  (:import [java.io ByteArrayInputStream IOException]
           [java.util Base64]
           [javax.imageio ImageIO]))

(def max-bytes (* 8 1024 1024))
(def max-pixels 20000000)

(defn- decode-bytes [encoded]
  (when (or (not (string? encoded))
            (> (count encoded) (* 4 (quot (+ max-bytes 2) 3))))
    (throw (IOException. "Bilden är ogiltig eller större än 8 MB.")))
  (try
    (.decode (Base64/getDecoder) ^String encoded)
    (catch IllegalArgumentException e
      (throw (IOException. "Bilden innehåller ogiltiga bilddata." e)))))

(defn decode-image [encoded]
  (let [bytes (decode-bytes encoded)]
    (when (> (alength bytes) max-bytes)
      (throw (IOException. "Bilden får vara högst 8 MB.")))
    (with-open [stream (ImageIO/createImageInputStream (ByteArrayInputStream. bytes))]
      (when-not stream
        (throw (IOException. "Kunde inte läsa bilden.")))
      (let [readers (ImageIO/getImageReaders stream)]
        (when-not (.hasNext readers)
          (throw (IOException. "Välj en JPEG- eller PNG-bild.")))
        (let [reader (.next readers)]
          (try
            (.setInput reader stream true true)
            (when-not (#{"JPEG" "PNG"} (.toUpperCase (.getFormatName reader) java.util.Locale/ROOT))
              (throw (IOException. "Välj en JPEG- eller PNG-bild.")))
            (let [width (.getWidth reader 0)
                  height (.getHeight reader 0)]
              (when (> (* (long width) (long height)) max-pixels)
                (throw (IOException. "Bilden får vara högst 20 megapixlar.")))
              (or (.read reader 0)
                  (throw (IOException. "Kunde inte läsa bilden."))))
            (finally
              (.dispose reader))))))))

(defn read-image-file [file]
  (with-open [input (io/input-stream file)]
    (let [bytes (.readNBytes input (inc max-bytes))]
      (when (> (alength bytes) max-bytes)
        (throw (IOException. "Bilden får vara högst 8 MB.")))
      (let [encoded (.encodeToString (Base64/getEncoder) bytes)]
        (decode-image encoded)
        encoded))))
