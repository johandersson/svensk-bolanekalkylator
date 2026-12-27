(ns svensk-bolanekalkylator.storage-test
  (:require [clojure.test :refer [deftest is testing]]
            [clojure.java.io :as io]
            [gui :as gui]
            [main :as main]
            [storage :as store])
  (:import [java.awt Container GraphicsEnvironment]
           [java.awt.event WindowEvent]
           [java.awt.image BufferedImage]
           [java.io IOException]
           [javax.imageio ImageIO]
           [javax.swing JButton JDialog JOptionPane SwingUtilities Timer WindowConstants]))

(defn- with-temp-storage [test-fn]
  (let [directory (java.nio.file.Files/createTempDirectory
                   "bolanekalkylator-test"
                   (make-array java.nio.file.attribute.FileAttribute 0))
        file (io/file (.toFile directory) "data" "bolanekalkylator.edn")]
    (try
      (with-redefs [store/settings-file file
                    store/legacy-settings-file
                    (io/file (.toFile directory) "legacy.edn")]
        (test-fn))
      (finally
        (doseq [child (reverse (file-seq (.toFile directory)))]
          (.delete child))))))

(deftest loads-legacy-settings-as-an-object
  (with-temp-storage
    (fn []
      (let [legacy-object {:address "Gamla vägen 1"}
            new-object {:name "Nytt objekt" :address "Nya vägen 2"}]
        (spit store/legacy-settings-file (pr-str legacy-object))
        (is (= [legacy-object] (store/load-objects)))

        (store/save-object! new-object)

        (testing "saving migrates legacy data to stable storage without loss"
          (is (.isFile (io/file store/settings-file)))
          (is (= [legacy-object new-object]
                 (store/load-objects))))))))

(deftest round-trips-complete-objects
  (with-temp-storage
    (fn []
      (let [first-object {:name "Första objektet"
                          :address "Första vägen 1"
                          :comment "Nära stationen"
                          :listing-url "https://example.se/objekt/1"
                          :purchase-price "3231000"
                          :down-payment "500000"
                          :interest-slider-value 63
                          :extra-amortization? false
                          :calculation {:loan 2731000.0
                                        :monthly-payment-after-tax 14567.89}
                          :result-text "Rad 1\nRad 2\n"}
            second-object {:name "Andra objektet"
                           :address "Andra vägen 2"
                           :comment "Balkong"
                           :listing-url "https://example.se/objekt/2"
                           :purchase-price "4100000"
                           :calculation {:loan 3500000.0}
                           :result-text "Sparad kalkyl"}]
        (store/save-object! first-object)
        (store/save-object! second-object)

        (testing "all fields and nested calculations survive disk round trips"
          (is (= [first-object second-object]
                 (store/load-objects))))

        (testing "the stable data directory is created automatically"
          (is (.isFile (io/file store/settings-file))))

        (let [updated (assoc first-object :comment "Uppdaterad kommentar")]
          (store/replace-object! first-object updated)

          (testing "saving an existing name updates only that object"
            (is (= [updated second-object]
                   (store/load-objects))))

          (testing "deleting an object keeps the other saved objects"
            (is (= [second-object]
                   (store/delete-object! updated)))
            (is (= [second-object]
                   (store/load-objects)))))))))

(deftest replaces-only-the-opened-object
  (with-temp-storage
    (fn []
      (let [opened-object {:name "Första objektet" :address "Gammal adress"}
            other-object {:name "Andra objektet" :address "Oförändrad adress"}
            updated-object (assoc opened-object
                                  :name "Nytt namn"
                                  :address "Ny adress")]
        (store/save-object! opened-object)
        (store/save-object! other-object)

        (is (= [updated-object other-object]
               (store/replace-object! opened-object updated-object)))
        (is (= [updated-object other-object]
               (store/load-objects)))))))

(deftest stores-kalp-settings-independently-from-objects
  (with-temp-storage
    (fn []
      (let [object {:name "Bostad" :address "Testgatan 1"}
            kalp-settings {:net-income 40000.0
                           :living-cost 12000.0
                           :transport 2000.0
                           :buffer 1500.0}]
        (store/save-object! object)
        (is (= kalp-settings (store/save-kalp-settings! kalp-settings)))
        (is (= [object] (store/load-objects)))
        (is (= kalp-settings (store/load-kalp-settings)))

        (testing "later object writes preserve the household settings"
          (store/replace-object! object (assoc object :address "Ny adress"))
          (is (= kalp-settings (store/load-kalp-settings))))

        (testing "later household writes preserve apartment objects"
          (store/save-kalp-settings! (assoc kalp-settings :buffer 2000.0))
          (is (= [(assoc object :address "Ny adress")]
                 (store/load-objects))))))))

(deftest invalid-edn-is-reported-and-not-overwritten
  (with-temp-storage
    (fn []
      (store/save-object! {:name "Original"})
      (let [invalid-edn "{:objects ["]
        (spit store/settings-file invalid-edn)
        (is (thrown? IOException (store/load-objects)))
        (is (thrown? IOException (store/save-object! {:name "New"})))
        (is (thrown? IOException (store/save-kalp-settings! {:buffer 1500})))
        (is (= invalid-edn (slurp store/settings-file)))))))

(deftest replacing-a-missing-object-does-not-report-success
  (with-temp-storage
    (fn []
      (let [other-object {:name "Other"}]
        (store/save-object! other-object)
        (is (thrown? IOException
                     (store/replace-object! {:name "Original"} {:name "Edited"})))
        (is (= [other-object] (store/load-objects)))))))

(deftest duplicate-names-do-not-overwrite-objects
  (with-temp-storage
    (fn []
      (let [original {:name "Original"}
            other {:name "Other"}
            renamed (assoc original :name " Other ")]
        (store/save-object! original)
        (store/save-object! other)
        (is (thrown? IOException (store/save-object! renamed)))
        (is (thrown? IOException (store/replace-object! original renamed)))
        (is (= [original other] (store/load-objects)))))))

(deftest expanded-comment-edits-autosave-and-survive-restart
  (when-not (GraphicsEnvironment/isHeadless)
    (with-temp-storage
      (fn []
        (SwingUtilities/invokeAndWait
         (bound-fn []
           (let [create-ui gui/create-ui
                 ui (atom nil)
                 autosave-timer (atom nil)
                 long-comment (apply str (repeat 40000 "x"))
                 close! #(let [frame (:frame @ui)]
                           (.dispatchEvent frame
                                           (WindowEvent. frame WindowEvent/WINDOW_CLOSING)))]
             (with-redefs-fn
               {#'gui/create-ui #(reset! ui (create-ui))
                #'main/create-autosave-timer #(reset! autosave-timer (Timer. 60000 nil))
                #'gui/show-toast! (fn [_ _])}
               (fn []
                 (try
                   (main/init-app)
                   (.setText (:name-f @ui) "Testbostad")
                   (.doClick (:save-btn @ui))
                   (let [dialog (gui/create-comment-dialog (:frame @ui) (:comment-f @ui))
                         editor (first (filter #(instance? javax.swing.JTextArea %)
                                               (tree-seq #(instance? java.awt.Container %)
                                                         #(seq (.getComponents ^java.awt.Container %))
                                                         (.getContentPane ^JDialog dialog))))]
                     (try
                       (.setText ^javax.swing.JTextArea editor long-comment)
                       (doseq [listener (.getActionListeners @autosave-timer)]
                         (.actionPerformed listener nil))
                       (is (= long-comment (:comment (first (store/load-objects)))))
                       (finally (.dispose ^JDialog dialog))))
                   (close!)
                   (main/init-app)
                   (is (= long-comment (.getText (:comment-f @ui))))
                   (finally
                     (when (some-> @ui :frame .isDisplayable)
                       (close!)))))))))))))

(deftest object-images-save-preview-and-remove
  (when-not (GraphicsEnvironment/isHeadless)
    (with-temp-storage
      (fn []
        (let [file (io/file (.getParentFile (.getParentFile store/settings-file)) "image.png")
              invalid-file (io/file (.getParentFile (.getParentFile store/settings-file)) "invalid.png")
              picture (BufferedImage. 80 40 BufferedImage/TYPE_INT_RGB)]
          (ImageIO/write picture "png" file)
          (spit invalid-file "not an image")
          (SwingUtilities/invokeAndWait
           (bound-fn []
             (let [create-ui gui/create-ui
                   current-ui (atom nil)
                   timer (atom nil)
                   selected-file (atom file)
                   errors (atom [])
                   close! (fn []
                            (let [frame (:frame @current-ui)]
                              (.dispatchEvent frame
                                              (WindowEvent. frame WindowEvent/WINDOW_CLOSING))))]
               (with-redefs-fn
                 {#'gui/create-ui #(reset! current-ui (create-ui))
                  #'main/create-autosave-timer #(reset! timer (Timer. 60000 nil))
                  #'gui/choose-image! (fn [_] @selected-file)
                  #'gui/show-toast! (fn [_ _])
                  #'gui/show-error! (fn [_ title message]
                                      (swap! errors conj [title message]))
                  #'gui/choose-object! (fn [_ _] 0)
                  #'main/confirm-save! (constantly JOptionPane/YES_OPTION)}
                 (fn []
                   (try
                     (main/init-app)
                     (.setText (:name-f @current-ui) "Bildobjekt")
                     (let [image-ui (:image @current-ui)]
                       (is (not (.isEnabled (:preview-btn image-ui))))
                       (.doClick (:select-btn image-ui))
                       (is (some? @(:data image-ui)))
                       (is (.isEnabled (:preview-btn image-ui)))
                       (let [view (:view image-ui)
                             rendered (BufferedImage. (.getWidth view) (.getHeight view)
                                                      BufferedImage/TYPE_INT_RGB)
                             graphics (.createGraphics rendered)]
                         (try
                           (.paint view graphics)
                           (is (zero? (bit-and 0xffffff
                                               (.getRGB rendered
                                                        (quot (.getWidth view) 2)
                                                        (quot (.getHeight view) 2)))))
                           (finally (.dispose graphics))))
                       (reset! selected-file invalid-file)
                       (.doClick (:select-btn image-ui))
                       (is (= 1 (count @errors)))
                       (is (some? @(:picture image-ui)))
                       (.doClick (:save-btn @current-ui))
                       (is (= @(:data image-ui)
                              (:image-data (first (store/load-objects)))))
                       (.doClick (:remove-btn image-ui))
                       (doseq [listener (.getActionListeners @timer)]
                         (.actionPerformed listener nil))
                       (reset! selected-file file)
                       (.doClick (:select-btn image-ui))
                       (doseq [listener (.getActionListeners @timer)]
                         (.actionPerformed listener nil))
                       (is (= @(:data image-ui)
                              (:image-data (first (store/load-objects))))))
                     (close!)
                     (.delete file)
                     (main/init-app)
                     (.doClick (:new-object-item @current-ui))
                     (is (nil? @(get-in @current-ui [:image :data])))
                     (.setText (:name-f @current-ui) "Andra objektet")
                     (.doClick (:save-btn @current-ui))
                     (.doClick (.getItem (:objects-menu @current-ui) 0))
                     (let [frame (:frame @current-ui)
                           image-ui (:image @current-ui)
                           closer (Timer.
                                   50
                                   (reify java.awt.event.ActionListener
                                     (actionPerformed [_ _]
                                       (when-let [dialog
                                                  (first
                                                   (filter #(and (instance? JDialog %)
                                                                 (.isShowing ^JDialog %))
                                                           (.getOwnedWindows frame)))]
                                         (is (= "Bildförhandsvisning"
                                                (.getTitle ^JDialog dialog)))
                                         (let [button (first
                                                       (filter #(and (instance? JButton %)
                                                                     (= "Stäng" (.getText ^JButton %)))
                                                               (tree-seq #(instance? Container %)
                                                                         #(seq (.getComponents ^Container %))
                                                                         (.getContentPane ^JDialog dialog))))]
                                           (.doClick ^JButton button))))))]
                       (is (= 80 (.getWidth ^BufferedImage @(:picture image-ui))))
                       (.setRepeats closer false)
                       (.start closer)
                       (.doClick (:preview-btn image-ui))
                       (.doClick (:remove-btn image-ui))
                       (doseq [listener (.getActionListeners @timer)]
                         (.actionPerformed listener nil))
                       (is (nil? (:image-data (first (store/load-objects)))))
                       (is (not (.isEnabled (:preview-btn image-ui)))))
                     (close!)
                     (main/init-app)
                     (is (nil? @(get-in @current-ui [:image :data])))
                     (finally
                       (when (some-> @current-ui :frame .isDisplayable)
                         (close!))))))))))))))

(deftest save-button-and-close-confirmation-persist-across-restarts
  (if (GraphicsEnvironment/isHeadless)
    (println "Skipping save window test in a headless environment.")
    (with-temp-storage
      (fn []
        (SwingUtilities/invokeAndWait
         (bound-fn []
           (let [create-ui gui/create-ui
                 current-ui (atom nil)
                 current-timer (atom nil)
                 errors (atom [])
                 updated-url "https://example.se/objekt/456"
                 autosave! (fn []
                             (doseq [listener (.getActionListeners @current-timer)]
                               (.actionPerformed listener nil)))
                 close! (fn []
                          (let [frame (:frame @current-ui)]
                            (when-not (is (= WindowConstants/DO_NOTHING_ON_CLOSE
                                             (.getDefaultCloseOperation frame)))
                              (.setDefaultCloseOperation frame WindowConstants/DISPOSE_ON_CLOSE))
                            (.dispatchEvent frame
                                            (WindowEvent. frame WindowEvent/WINDOW_CLOSING))))]
             (with-redefs-fn
               {#'gui/create-ui #(reset! current-ui (create-ui))
                #'main/create-autosave-timer #(reset! current-timer (Timer. 60000 nil))
                #'gui/show-toast! (fn [_ _])
                #'gui/show-error! (fn [_ _ message] (swap! errors conj message))
                #'main/confirm-save! (constantly JOptionPane/YES_OPTION)}
               (fn []
                 (try
                   (main/init-app)
                   (let [{:keys [name-f save-btn]} @current-ui]
                     (.setText name-f "   ")
                     (.doClick save-btn)
                     (is (= ["Ange ett namn för objektet innan du sparar det."] @errors))
                     (is (empty? (store/load-objects)))
                     (reset! errors [])
                     (.setText name-f "Testbostad")
                     (.doClick save-btn)
                     (is (empty? @errors))
                     (let [[draft] (store/load-objects)]
                       (is (= "Testbostad" (:name draft)))
                       (is (= "" (:listing-url draft)))
                       (is (nil? (:calculation draft)))
                       (is (= "" (:result-text draft)))))
                   (close!)
                   (main/init-app)
                   (let [{:keys [frame name-f listing-url-f p-price-f results]} @current-ui]
                     (is (= "Testbostad" (.getText name-f)))
                     (is (= "" (.getText listing-url-f)))
                     (is (= "" (.getText p-price-f)))
                     (is (= "" (.getText results)))
                     (.setText listing-url-f updated-url)
                     (with-redefs [store/replace-object!
                                   (fn [_ _] (throw (IOException. "Write failed")))]
                       (close!))
                     (is (.isDisplayable frame))
                     (is (= "Write failed" (last @errors)))
                     (is (= "" (:listing-url (first (store/load-objects)))))
                     (close!)
                     (is (not (.isDisplayable frame))))
                   (main/init-app)
                   (is (= updated-url (.getText (:listing-url-f @current-ui))))
                   (let [{:keys [name-f p-price-f d-pay-f fee-f op-cost-f
                                 objects-menu]} @current-ui]
                     (.setText p-price-f "3000000")
                     (.setText d-pay-f "500000")
                     (.setText fee-f "4000")
                     (.setText op-cost-f "1000")
                     (autosave!)
                     (is (= 2500000.0 (get-in (first (store/load-objects)) [:calculation :loan])))
                     (.setText p-price-f "")
                     (autosave!)
                     (let [[draft] (store/load-objects)]
                       (is (= "" (:purchase-price draft)))
                       (is (nil? (:calculation draft)))
                       (is (= "" (:result-text draft))))
                     (.setText p-price-f "3500000")
                     (.setText name-f "Renamed")
                     (let [error-count (count @errors)
                           previous (store/load-objects)]
                       (with-redefs [store/replace-object!
                                     (fn [_ _] (throw (IOException. "Autosave failed")))]
                         (autosave!)
                         (autosave!))
                       (is (= (inc error-count) (count @errors)))
                       (is (= previous (store/load-objects))))
                     (.setText p-price-f "3600000")
                     (autosave!)
                     (let [[saved :as objects] (store/load-objects)]
                       (is (= 1 (count objects)))
                       (is (= "Renamed" (:name saved)))
                       (is (= 3100000.0 (get-in saved [:calculation :loan])))
                       (is (seq (:result-text saved))))
                     (.setText p-price-f "3700000")
                     (.doClick (.getItem objects-menu 0))
                     (is (= "3700000" (.getText p-price-f)))
                     (close!))
                   (main/init-app)
                   (is (= "Renamed" (.getText (:name-f @current-ui))))
                   (is (= "3700000" (.getText (:p-price-f @current-ui))))
                   (finally
                     (when (some-> @current-ui :frame .isDisplayable)
                       (with-redefs-fn
                         {#'main/confirm-save! (constantly JOptionPane/NO_OPTION)}
                         close!)))))))))))))