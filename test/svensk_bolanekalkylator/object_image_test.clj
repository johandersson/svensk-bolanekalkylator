(ns svensk-bolanekalkylator.object-image-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [object-image :as image])
  (:import [java.awt.image BufferedImage]
           [java.io IOException]
           [javax.imageio ImageIO]))

(deftest image-file-validation
  (let [file (java.io.File/createTempFile "object-image-test-" ".png")
        picture (BufferedImage. 32 24 BufferedImage/TYPE_INT_RGB)]
    (try
      (.setRGB picture 0 0 0x123456)
      (is (ImageIO/write picture "png" file))
      (let [encoded (image/read-image-file file)
            decoded (image/decode-image encoded)]
        (is (= 32 (.getWidth decoded)))
        (is (= 24 (.getHeight decoded)))
        (is (= (.getRGB picture 0 0) (.getRGB decoded 0 0)))
        (with-redefs [image/max-pixels 100]
          (is (thrown? IOException (image/decode-image encoded))))
        (with-redefs [image/max-bytes 8]
          (is (thrown? IOException (image/read-image-file file)))
          (is (thrown? IOException (image/decode-image encoded))))
        (is (thrown? IOException (image/decode-image "invalid!"))))
      (is (ImageIO/write picture "jpg" file))
      (is (= 32 (.getWidth (image/decode-image (image/read-image-file file)))))
      (is (ImageIO/write picture "gif" file))
      (is (thrown-with-msg? IOException #"JPEG- eller PNG"
                            (image/read-image-file file)))
      (spit file "Not an image")
      (is (thrown? IOException (image/read-image-file file)))
      (finally (.delete (io/file file))))))
