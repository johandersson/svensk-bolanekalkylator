(ns svensk-bolanekalkylator.storage-test
  (:require [clojure.test :refer [deftest is testing]]
            [clojure.java.io :as io]
            [gui :as gui]
            [ui-object-dialogs :as object-dialogs]
            [ui-image :as image-ui]
            [ui-feedback :as feedback]
            [ui-viewing :as viewing]
            [main :as main]
            [object-image :as image]
            [storage :as store])
  (:import [java.awt BorderLayout Color Container GraphicsEnvironment]
           [java.awt.event MouseEvent WindowEvent]
           [java.awt.image BufferedImage]
           [java.io IOException]
           [java.time LocalDateTime ZoneId]
           [java.util Date TimeZone]
           [javax.imageio ImageIO]
           [javax.swing JButton JDialog JList JOptionPane JTextField SwingUtilities Timer WindowConstants]))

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

(deftest current-settings-take-precedence-over-legacy-data
  (with-temp-storage
    (fn []
      (let [legacy {:name "Äldre objekt"}
            current {:objects [{:name "Aktuellt objekt"}]
                     :kalp-settings {:net-income 42000.0}}]
        (spit store/legacy-settings-file (pr-str legacy))
        (.mkdirs (.getParentFile (io/file store/settings-file)))
        (spit store/settings-file (pr-str current))
        (is (= (:objects current) (store/load-objects)))
        (is (= (:kalp-settings current) (store/load-kalp-settings)))
        (let [invalid "{:objects nil}"]
          (spit store/settings-file invalid)
          (is (thrown? IOException (store/load-objects)))
          (is (thrown? IOException (store/save-object! {:name "Nytt"})))
          (is (= invalid (slurp store/settings-file)))
          (is (= (pr-str legacy) (slurp store/legacy-settings-file))))))))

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

(deftest deleting-a-missing-object-preserves-saved-data
  (with-temp-storage
    (fn []
      (let [saved {:name "Bostad" :comment "Oförändrad"}]
        (store/save-object! saved)
        (is (thrown? IOException (store/delete-object! {:name "Saknas"})))
        (is (= [saved] (store/load-objects)))))))

(deftest search-opens-archived-objects-and-respects-unsaved-changes
  (when-not (GraphicsEnvironment/isHeadless)
    (with-temp-storage
      (fn []
        (let [first-object {:name "Första" :address "Gammal adress"}
              archived-object {:name "Arkivbostad" :archived? true
                               :comment "Hittas på unikt sökord"}]
          (store/save-object! first-object)
          (store/save-object! archived-object)
          (SwingUtilities/invokeAndWait
           (bound-fn []
             (let [create-ui gui/create-ui
                   ui (atom nil)
                   autosave (atom nil)
                   answer (atom JOptionPane/CANCEL_OPTION)
                   confirmations (atom [])
                   failures (atom [])
                   errors (atom [])
                   close! #(let [frame (:frame @ui)]
                             (.dispatchEvent frame
                                             (WindowEvent. frame WindowEvent/WINDOW_CLOSING)))
                   run-search!
                   (fn [action]
                     (let [timer (Timer.
                                  50
                                  (reify java.awt.event.ActionListener
                                    (actionPerformed [_ _]
                                      (let [dialog (first
                                                    (filter #(and (instance? JDialog %)
                                                                  (.isShowing ^JDialog %))
                                                            (.getOwnedWindows (:frame @ui))))]
                                        (try
                                          (let [all (tree-seq #(instance? Container %)
                                                              #(seq (.getComponents ^Container %))
                                                              (.getContentPane ^JDialog dialog))
                                                field (first (filter #(instance? JTextField %) all))
                                                results (first (filter #(instance? JList %) all))]
                                            (action dialog field results))
                                          (catch Throwable e (swap! failures conj e))
                                          (finally (.dispose ^JDialog dialog)))))))]
                       (.setRepeats timer false)
                       (.start timer)
                       (.doClick (:search-object-item @ui))))
                   click-result!
                   (fn [^JList results]
                     (let [bounds (.getCellBounds results 0 0)]
                       (.dispatchEvent
                        results
                        (MouseEvent. results MouseEvent/MOUSE_CLICKED
                                     (System/currentTimeMillis) 0
                                     (+ (.x bounds) 5) (+ (.y bounds) 5) 1 false))))]
               (with-redefs-fn
                 {#'gui/create-ui #(reset! ui (create-ui))
                  #'main/create-autosave-timer #(reset! autosave (Timer. 60000 nil))
                  #'object-dialogs/choose-object! (fn [_ _] 0)
                  #'feedback/show-toast! (fn [_ _])
                  #'feedback/show-error! (fn [owner title message] (swap! errors conj [owner title message]))
                  #'main/confirm-save! (fn [owner] (swap! confirmations conj owner) @answer)}
                 (fn []
                   (try
                     (main/init-app)
                     (.setText (:name-f @ui) "Osparat namn")
                     (run-search!
                      (fn [dialog field results]
                        (.setText ^JTextField field "unikt sökord")
                        (is (= 1 (.getSize (.getModel ^JList results))))
                        (click-result! results)
                        (is (.isShowing ^JDialog dialog))
                        (is (= "Osparat namn" (.getText (:name-f @ui))))
                        (is (identical? dialog (first @confirmations)))
                        (reset! answer JOptionPane/YES_OPTION)
                        (with-redefs [store/replace-object!
                                      (fn [_ _] (throw (IOException. "Skrivfel")))]
                          (click-result! results))
                        (is (.isShowing ^JDialog dialog))
                        (is (= "Osparat namn" (.getText (:name-f @ui))))
                        (is (identical? dialog (ffirst @errors)))
                        (is (= "Kunde inte spara objektet" (second (first @errors))))
                        (reset! answer JOptionPane/NO_OPTION)
                        (click-result! results)))
                     (is (= "Arkivbostad" (.getText (:name-f @ui))))
                     (is (.isSelected (:archived-cb @ui)))
                     (is (= first-object (first (store/load-objects))))
                     (.setText (:address-f @ui) "Autosparad adress")
                     (run-search!
                      (fn [_ field results]
                        (.setText ^JTextField field "Arkivbostad")
                        (doseq [listener (.getActionListeners @autosave)]
                          (.actionPerformed listener nil))
                        (click-result! results)))
                     (is (= "Autosparad adress" (.getText (:address-f @ui))))
                     (is (= "Autosparad adress" (:address (second (store/load-objects)))))
                     (is (= 3 (count @confirmations)))
                     (is (= 1 (count @errors)))
                     (is (empty? @failures) (str @failures))
                     (finally
                       (when (some-> @ui :frame .isDisplayable)
                         (reset! answer JOptionPane/NO_OPTION)
                         (close!))))))))))))))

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

(deftest viewing-and-archive-autosave-and-survive-restart
  (when-not (GraphicsEnvironment/isHeadless)
    (with-temp-storage
      (fn []
        (SwingUtilities/invokeAndWait
         (bound-fn []
           (let [create-ui gui/create-ui
                 ui (atom nil)
                 timer (atom nil)
                 choices (atom [])
                 close! #(let [frame (:frame @ui)]
                           (.dispatchEvent frame
                                           (WindowEvent. frame WindowEvent/WINDOW_CLOSING)))]
             (with-redefs-fn
               {#'gui/create-ui #(reset! ui (create-ui))
                #'main/create-autosave-timer #(reset! timer (Timer. 60000 nil))
                #'feedback/show-toast! (fn [_ _])
                #'object-dialogs/choose-object! (fn [_ entries]
                                                  (swap! choices conj entries)
                                                  0)}
               (fn []
                 (try
                   (main/init-app)
                   (.setText (:name-f @ui) "Visningsobjekt")
                   (.doClick (:save-btn @ui))
                   (.doClick (:visited-cb @ui))
                   (.doClick (:archived-cb @ui))
                   (viewing/restore-viewing! (:viewing @ui) "2030-05-12T15:30")
                   (doseq [listener (.getActionListeners @timer)]
                     (.actionPerformed listener nil))
                   (is (= {:visited? true :archived? true :viewing-at "2030-05-12T15:30"}
                          (select-keys (first (store/load-objects))
                                       [:visited? :archived? :viewing-at])))
                   (is (= "Inga synliga objekt"
                          (.getText (.getItem (:objects-menu @ui) 0))))
                   (.doClick (:show-archived-item @ui))
                   (is (.contains (.getText (.getItem (:objects-menu @ui) 0))
                                  "Visningsobjekt"))
                   (close!)
                   (main/init-app)
                   (is (= 1 (count @choices)))
                   (is (.isSelected (:visited-cb @ui)))
                   (is (.isSelected (:archived-cb @ui)))
                   (is (= "2030-05-12T15:30" (viewing/viewing-value (:viewing @ui))))
                   (.doClick (:new-object-item @ui))
                   (is (not (.isSelected (:visited-cb @ui))))
                   (is (not (.isSelected (:archived-cb @ui))))
                   (is (nil? (viewing/viewing-value (:viewing @ui))))
                   (finally
                     (when (some-> @ui :frame .isDisplayable)
                       (close!)))))))))))))

(deftest invalid-viewing-time-is-not-saved
  (when-not (GraphicsEnvironment/isHeadless)
    (let [original-zone (TimeZone/getDefault)]
      (try
        (TimeZone/setDefault (TimeZone/getTimeZone "Europe/Stockholm"))
        (with-temp-storage
          (fn []
            (SwingUtilities/invokeAndWait
             (bound-fn []
               (let [create-ui gui/create-ui
                     ui (atom nil)
                     timer (atom nil)
                     errors (atom [])
                     close! #(let [frame (:frame @ui)]
                               (.dispatchEvent frame
                                               (WindowEvent. frame WindowEvent/WINDOW_CLOSING)))]
                 (with-redefs-fn
                   {#'gui/create-ui #(reset! ui (create-ui))
                    #'main/create-autosave-timer #(reset! timer (Timer. 60000 nil))
                    #'feedback/show-toast! (fn [_ _])
                    #'feedback/show-error! (fn [_ title message] (swap! errors conj [title message]))
                    #'main/confirm-save! (constantly JOptionPane/NO_OPTION)}
                   (fn []
                     (try
                       (main/init-app)
                       (.setText (:name-f @ui) "Test")
                       (.doClick (:save-btn @ui))
                       (viewing/restore-viewing! (:viewing @ui) "2030-03-30T02:30")
                       (.setValue (get-in @ui [:viewing :date])
                                  (Date/from (.toInstant (.atZone
                                                          (LocalDateTime/parse "2030-03-31T12:00")
                                                          (ZoneId/systemDefault)))))
                       (is (= "2030-03-31T02:30" (viewing/viewing-value (:viewing @ui))))
                       (dotimes [_ 2]
                         (doseq [listener (.getActionListeners @timer)]
                           (.actionPerformed listener nil)))
                       (is (= 1 (count @errors)))
                       (is (= "Ogiltig visningstid" (ffirst @errors)))
                       (is (nil? (:viewing-at (first (store/load-objects)))))
                       (finally
                         (when (some-> @ui :frame .isDisplayable)
                           (close!)))))))))))
        (finally (TimeZone/setDefault original-zone))))))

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
                #'feedback/show-toast! (fn [_ _])}
               (fn []
                 (try
                   (main/init-app)
                   (.setText (:name-f @ui) "Testbostad")
                   (.doClick (:save-btn @ui))
                   (let [dialog (object-dialogs/create-comment-dialog (:frame @ui) (:comment-f @ui))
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
                   selected-files (atom [file])
                   errors (atom [])
                   close! (fn []
                            (let [frame (:frame @current-ui)]
                              (.dispatchEvent frame
                                              (WindowEvent. frame WindowEvent/WINDOW_CLOSING))))]
               (with-redefs-fn
                 {#'gui/create-ui #(reset! current-ui (create-ui))
                  #'main/create-autosave-timer #(reset! timer (Timer. 60000 nil))
                  #'image-ui/choose-images! (fn [_] @selected-files)
                  #'feedback/show-toast! (fn [_ _])
                  #'feedback/show-error! (fn [_ title message]
                                           (swap! errors conj [title message]))
                  #'object-dialogs/choose-object! (fn [_ _] 0)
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
                       (reset! selected-files [invalid-file])
                       (.doClick (:select-btn image-ui))
                       (is (= 1 (count @errors)))
                       (is (some? @(:picture image-ui)))
                       (.doClick (:save-btn @current-ui))
                       (is (= @(:data image-ui)
                              (:images (first (store/load-objects)))))
                       (.doClick (:remove-btn image-ui))
                       (doseq [listener (.getActionListeners @timer)]
                         (.actionPerformed listener nil))
                       (reset! selected-files [file])
                       (.doClick (:select-btn image-ui))
                       (doseq [listener (.getActionListeners @timer)]
                         (.actionPerformed listener nil))
                       (is (= @(:data image-ui)
                              (:images (first (store/load-objects))))))
                     (close!)
                     (.delete file)
                     (main/init-app)
                     (.doClick (:new-object-item @current-ui))
                     (is (empty? @(get-in @current-ui [:image :data])))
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
                       (is (empty? (:images (first (store/load-objects)))))
                       (is (not (.isEnabled (:preview-btn image-ui)))))
                     (close!)
                     (main/init-app)
                     (is (empty? @(get-in @current-ui [:image :data])))
                     (finally
                       (when (some-> @current-ui :frame .isDisplayable)
                         (close!))))))))))))))

(deftest multiple-images-migrate-browse-remove-and-survive-restart
  (when-not (GraphicsEnvironment/isHeadless)
    (with-temp-storage
      (fn []
        (let [directory (.getParentFile (.getParentFile store/settings-file))
              files (mapv #(io/file directory (str "gallery-" % ".png")) (range 3))
              colors [Color/RED Color/GREEN Color/BLUE]
              invalid (io/file directory "gallery-invalid.png")]
          (doseq [[file color] (map vector files colors)]
            (let [picture (BufferedImage. 30 30 BufferedImage/TYPE_INT_RGB)
                  graphics (.createGraphics picture)]
              (try
                (.setColor graphics color)
                (.fillRect graphics 0 0 30 30)
                (finally (.dispose graphics)))
              (ImageIO/write picture "png" file)))
          (spit invalid "invalid image")
          (let [encoded (mapv image/read-image-file files)]
            (store/save-object! {:name "Äldre objekt" :image-data (first encoded)})
            (SwingUtilities/invokeAndWait
             (bound-fn []
               (let [create-ui gui/create-ui
                     ui (atom nil)
                     timer (atom nil)
                     selected (atom nil)
                     errors (atom [])
                     close! #(let [frame (:frame @ui)]
                               (.dispatchEvent frame
                                               (WindowEvent. frame WindowEvent/WINDOW_CLOSING)))
                     autosave! #(doseq [listener (.getActionListeners @timer)]
                                  (.actionPerformed listener nil))]
                 (with-redefs-fn
                   {#'gui/create-ui #(reset! ui (create-ui))
                    #'main/create-autosave-timer #(reset! timer (Timer. 60000 nil))
                    #'image-ui/choose-images! (fn [_] @selected)
                    #'feedback/show-toast! (fn [_ _])
                    #'feedback/show-error! (fn [_ title message] (swap! errors conj [title message]))
                    #'main/confirm-save! (constantly JOptionPane/YES_OPTION)}
                   (fn []
                     (try
                       (main/init-app)
                       (let [gallery (:image @ui)]
                         (is (= [(first encoded)] @(:data gallery)))
                         (is (= 0xff0000 (bit-and 0xffffff (.getRGB ^BufferedImage @(:picture gallery) 0 0))))
                         (.setText (:address-f @ui) "Ny adress")
                         (autosave!)
                         (is (= [(first encoded)] (:images (first (store/load-objects)))))
                         (is (not (contains? (first (store/load-objects)) :image-data)))
                         (reset! selected [(second files) invalid (last files)])
                         (.doClick (:select-btn gallery))
                         (is (= [(first encoded)] @(:data gallery)))
                         (is (= 1 (count @errors)))
                         (is (.contains (second (first @errors)) "gallery-invalid.png"))
                         (reset! selected [(second files) (last files)])
                         (.doClick (:select-btn gallery))
                         (is (= encoded @(:data gallery)))
                         (is (.contains (.getText (:count-label gallery)) "3 bilder"))
                         (autosave!)
                         (is (= encoded (:images (first (store/load-objects)))))
                         (let [failure (atom nil)
                               closer
                               (Timer.
                                50
                                (reify java.awt.event.ActionListener
                                  (actionPerformed [_ _]
                                    (let [dialog (first
                                                  (filter #(and (instance? JDialog %)
                                                                (.isShowing ^JDialog %))
                                                          (.getOwnedWindows (:frame @ui))))]
                                      (try
                                        (let [content (.getContentPane ^JDialog dialog)
                                              all (tree-seq #(instance? Container %)
                                                            #(seq (.getComponents ^Container %))
                                                            content)
                                              button (fn [text]
                                                       (first (filter #(and (instance? JButton %)
                                                                            (= text (.getText ^JButton %)))
                                                                      all)))
                                              labels #(set (map (fn [^javax.swing.JLabel label]
                                                                  (.getText label))
                                                                (filter (fn [x] (instance? javax.swing.JLabel x))
                                                                        all)))
                                              view (.getLayoutComponent ^BorderLayout (.getLayout content)
                                                                        BorderLayout/CENTER)
                                              rendered-color
                                              (fn []
                                                (let [rendered (BufferedImage. (.getWidth view) (.getHeight view)
                                                                               BufferedImage/TYPE_INT_RGB)
                                                      graphics (.createGraphics rendered)]
                                                  (try (.paint view graphics)
                                                       (finally (.dispose graphics)))
                                                  (bit-and 0xffffff
                                                           (.getRGB rendered
                                                                    (quot (.getWidth view) 2)
                                                                    (quot (.getHeight view) 2)))))]
                                          (is (contains? (labels) "Bild 1 av 3"))
                                          (is (not (.isEnabled ^JButton (button "Föregående"))))
                                          (is (= 0xff0000 (rendered-color)))
                                          (.doClick ^JButton (button "Nästa"))
                                          (is (contains? (labels) "Bild 2 av 3"))
                                          (is (= 0x00ff00 (rendered-color)))
                                          (.actionPerformed
                                           (.get (.getActionMap (.getRootPane ^JDialog dialog))
                                                 "next-image")
                                           (java.awt.event.ActionEvent.
                                            dialog java.awt.event.ActionEvent/ACTION_PERFORMED "next-image"))
                                          (is (= 0x0000ff (rendered-color)))
                                          (.doClick ^JButton (button "Föregående"))
                                          (.doClick ^JButton (button "Ta bort bilden"))
                                          (is (= [(first encoded) (last encoded)] @(:data gallery)))
                                          (is (contains? (labels) "Bild 2 av 2"))
                                          (is (= 0x0000ff (rendered-color)))
                                          (.doClick ^JButton (button "Stäng")))
                                        (catch Throwable e (reset! failure e))
                                        (finally (.dispose ^JDialog dialog)))))))]
                           (.setRepeats closer false)
                           (.start closer)
                           (.doClick (:preview-btn gallery))
                           (is (nil? @failure) (str @failure)))
                         (is (= 0xff0000 (bit-and 0xffffff (.getRGB ^BufferedImage @(:picture gallery) 0 0))))
                         (.doClick (:remove-btn gallery))
                         (is (= [(last encoded)] @(:data gallery)))
                         (is (= 0x0000ff (bit-and 0xffffff (.getRGB ^BufferedImage @(:picture gallery) 0 0))))
                         (let [failure (atom nil)
                               remove-last
                               (Timer.
                                50
                                (reify java.awt.event.ActionListener
                                  (actionPerformed [_ _]
                                    (let [dialog (first
                                                  (filter #(and (instance? JDialog %)
                                                                (.isShowing ^JDialog %))
                                                          (.getOwnedWindows (:frame @ui))))]
                                      (try
                                        (let [button (first
                                                      (filter #(and (instance? JButton %)
                                                                    (= "Ta bort bilden" (.getText ^JButton %)))
                                                              (tree-seq #(instance? Container %)
                                                                        #(seq (.getComponents ^Container %))
                                                                        (.getContentPane ^JDialog dialog))))]
                                          (.doClick ^JButton button)
                                          (is (not (.isDisplayable ^JDialog dialog))))
                                        (catch Throwable e (reset! failure e))
                                        (finally (.dispose ^JDialog dialog)))))))]
                           (.setRepeats remove-last false)
                           (.start remove-last)
                           (.doClick (:preview-btn gallery))
                           (is (nil? @failure) (str @failure)))
                         (is (empty? @(:data gallery)))
                         (is (not (.isEnabled (:preview-btn gallery))))
                         (reset! selected (vec (repeat 17 (last files))))
                         (.doClick (:select-btn gallery))
                         (is (= 17 (count @(:data gallery))))
                         (is (.contains (.getText (:count-label gallery)) "17 bilder"))
                         (autosave!)
                         (is (= (vec (repeat 17 (last encoded)))
                                (:images (first (store/load-objects))))))
                       (close!)
                       (doseq [file files] (.delete file))
                       (main/init-app)
                       (is (= (vec (repeat 17 (last encoded))) @(get-in @ui [:image :data])))
                       (is (= 0x0000ff
                              (bit-and 0xffffff
                                       (.getRGB ^BufferedImage @(get-in @ui [:image :picture]) 0 0))))
                       (finally
                         (when (some-> @ui :frame .isDisplayable)
                           (close!)))))))))))))))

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
                #'feedback/show-toast! (fn [_ _])
                #'feedback/show-error! (fn [_ _ message] (swap! errors conj message))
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