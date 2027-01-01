(ns ui-object-dialogs
  (:require [ui-style :refer [background surface text-primary text-secondary border-color
                              blue blue-hover green green-hover red red-hover ui-font
                              rounded-border shadow-panel rounded-button escape-html]])
  (:import [java.awt BorderLayout Color Dialog$ModalityType Dimension FlowLayout Font GridLayout
            Insets Window]
           [java.awt.event KeyEvent WindowAdapter]
           [javax.swing AbstractAction BorderFactory JCheckBox JComponent JDialog JLabel JList JPanel
            JScrollPane JTextArea KeyStroke ListSelectionModel SwingConstants WindowConstants]
           [javax.swing.text PlainDocument]))

(defn create-comment-dialog [^Window frame ^JTextArea comment-field]
  (let [dialog (JDialog. frame "Kommentar" Dialog$ModalityType/APPLICATION_MODAL)
        root (JPanel. (BorderLayout. 0 12))
        heading (JLabel. "Kommentar (max 40 000 tecken)")
        editor (JTextArea.)
        scroll-pane (JScrollPane. editor)
        actions (JPanel. (FlowLayout. FlowLayout/RIGHT 0 0))
        close-btn (rounded-button "Stäng" blue blue-hover)
        close-action (proxy [AbstractAction] []
                       (actionPerformed [_] (.dispose dialog)))]
    (.setDocument editor (.getDocument comment-field))
    (.setFont editor (Font. ui-font Font/PLAIN 16))
    (.setForeground editor text-primary)
    (.setBackground editor surface)
    (.setMargin editor (Insets. 12 14 12 14))
    (.setLineWrap editor true)
    (.setWrapStyleWord editor true)
    (.setCaretPosition editor (.getCaretPosition comment-field))
    (.setHorizontalScrollBarPolicy scroll-pane JScrollPane/HORIZONTAL_SCROLLBAR_NEVER)
    (.setBorder scroll-pane (rounded-border border-color))
    (.setFont heading (Font. ui-font Font/BOLD 16))
    (.setForeground heading text-primary)
    (.setBackground root background)
    (.setBorder root (BorderFactory/createEmptyBorder 20 24 20 24))
    (.setOpaque actions false)
    (.setPreferredSize close-btn (Dimension. 100 42))
    (.addActionListener close-btn close-action)
    (.add actions close-btn)
    (.add root heading BorderLayout/NORTH)
    (.add root scroll-pane BorderLayout/CENTER)
    (.add root actions BorderLayout/SOUTH)
    (.setContentPane dialog root)
    (.setDefaultCloseOperation dialog WindowConstants/DISPOSE_ON_CLOSE)
    (.put (.getInputMap (.getRootPane dialog) JComponent/WHEN_IN_FOCUSED_WINDOW)
          (KeyStroke/getKeyStroke KeyEvent/VK_ESCAPE 0) "close-comment")
    (.put (.getActionMap (.getRootPane dialog)) "close-comment" close-action)
    (.addWindowListener dialog
                        (proxy [WindowAdapter] []
                          (windowOpened [_] (.requestFocusInWindow editor))
                          (windowClosed [_] (.setDocument editor (PlainDocument.)))))
    (.setSize dialog (int (min 760 (* 0.85 (.getWidth frame))))
              (int (min 700 (* 0.85 (.getHeight frame)))))
    (.setMinimumSize dialog (Dimension. 400 300))
    (.setLocationRelativeTo dialog frame)
    dialog))

(defn confirm-delete! [frame object-name]
  (let [confirmed? (atom false)
        dialog (JDialog. frame "Radera sparat objekt" true)
        root (JPanel. (BorderLayout. 0 20))
        heading (JPanel. (GridLayout. 0 1 0 4))
        title (JLabel. "Radera objektet?")
        subtitle (JLabel. "Åtgärden går inte att ångra")
        content (shadow-panel (GridLayout. 0 1 0 8))
        object-label (JLabel. object-name)
        message (JLabel. (str "<html><div style='width:390px'>"
                              "Det sparade objektet och eventuella osparade "
                              "ändringar tas bort permanent."
                              "</div></html>"))
        actions (JPanel. (FlowLayout. FlowLayout/RIGHT 10 0))
        cancel-btn (rounded-button "Avbryt" (Color. 100 116 139)
                                   (Color. 71 85 105))
        delete-btn (rounded-button "Radera" red red-hover)]
    (.setDefaultCloseOperation dialog WindowConstants/DISPOSE_ON_CLOSE)
    (.setBackground root background)
    (.setBorder root (BorderFactory/createEmptyBorder 28 28 24 28))
    (.setOpaque heading false)
    (.setFont title (Font. ui-font Font/BOLD 24))
    (.setForeground title text-primary)
    (.setFont subtitle (Font. ui-font Font/PLAIN 14))
    (.setForeground subtitle red)
    (.add heading title)
    (.add heading subtitle)
    (.setFont object-label (Font. ui-font Font/BOLD 17))
    (.setForeground object-label text-primary)
    (.setFont message (Font. ui-font Font/PLAIN 13))
    (.setForeground message text-secondary)
    (.add content object-label)
    (.add content message)
    (.setOpaque actions false)
    (.setPreferredSize cancel-btn (Dimension. 110 42))
    (.setPreferredSize delete-btn (Dimension. 110 42))
    (.add actions cancel-btn)
    (.add actions delete-btn)
    (.addActionListener
     cancel-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (.dispose dialog))))
    (.addActionListener
     delete-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (reset! confirmed? true)
         (.dispose dialog))))
    (.add root heading BorderLayout/NORTH)
    (.add root content BorderLayout/CENTER)
    (.add root actions BorderLayout/SOUTH)
    (.setContentPane dialog root)
    (.setDefaultButton (.getRootPane dialog) cancel-btn)
    (.pack dialog)
    (.setResizable dialog false)
    (.setLocationRelativeTo dialog frame)
    (.setVisible dialog true)
    @confirmed?))

(defn object-list-label [{:keys [label visited? upcoming archived?]}]
  (str "<html>"
       (when visited? "<span style='color:#059669;font-size:18px'>&#9745;</span> ")
       (escape-html label)
       (when upcoming (str " &nbsp; · &nbsp; Visning: " (escape-html upcoming)))
       (when archived? " &nbsp; · &nbsp; Arkiverad")
       "</html>"))

(defn choose-object! [frame entries]
  (let [selected-index (atom nil)
        dialog (JDialog. frame "Öppna objekt" true)
        root (JPanel. (BorderLayout. 0 18))
        heading (JPanel. (GridLayout. 0 1 0 4))
        title (JLabel. "Välj objekt")
        subtitle (JLabel. "Markera ett sparat objekt att öppna")
        show-archived (JCheckBox. "Visa arkiverade")
        visible-entries (atom [])
        object-list (JList.)
        scroll-pane (JScrollPane. object-list)
        actions (JPanel. (FlowLayout. FlowLayout/RIGHT 10 0))
        create-btn (rounded-button "Skapa nytt objekt" green green-hover)
        cancel-btn (rounded-button "Avbryt" (Color. 100 116 139)
                                   (Color. 71 85 105))
        open-btn (rounded-button "Öppna objekt" blue blue-hover)
        refresh-list! (fn []
                        (let [visible (filterv #(or (.isSelected show-archived)
                                                    (not (:archived? %)))
                                               entries)]
                          (reset! visible-entries visible)
                          (.setListData object-list
                                        (into-array String (map object-list-label visible)))
                          (when (seq visible)
                            (.setSelectedIndex object-list 0))))
        open-selected! (fn []
                         (when (<= 0 (.getSelectedIndex object-list))
                           (reset! selected-index
                                   (:index (nth @visible-entries (.getSelectedIndex object-list))))
                           (.dispose dialog)))]
    (.setDefaultCloseOperation dialog WindowConstants/DISPOSE_ON_CLOSE)
    (.setBackground root background)
    (.setBorder root (BorderFactory/createEmptyBorder 24 24 22 24))
    (.setOpaque heading false)
    (.setFont title (Font. ui-font Font/BOLD 24))
    (.setForeground title text-primary)
    (.setFont subtitle (Font. ui-font Font/PLAIN 14))
    (.setForeground subtitle text-secondary)
    (.add heading title)
    (.add heading subtitle)
    (.setOpaque show-archived false)
    (.add heading show-archived)
    (.addActionListener show-archived
                        (reify java.awt.event.ActionListener
                          (actionPerformed [_ _] (refresh-list!))))

    (.setSelectionMode object-list ListSelectionModel/SINGLE_SELECTION)
    (refresh-list!)
    (.setVisibleRowCount object-list 7)
    (.setFixedCellHeight object-list 42)
    (.setFont object-list (Font. ui-font Font/PLAIN 15))
    (.setForeground object-list text-primary)
    (.setBackground object-list surface)
    (.setSelectionBackground object-list (Color. 219 234 254))
    (.setSelectionForeground object-list (Color. 30 64 175))
    (.setBorder object-list (BorderFactory/createEmptyBorder 6 10 6 10))
    (.setBorder scroll-pane (rounded-border border-color))
    (.setPreferredSize scroll-pane (Dimension. 440 300))
    (.setBackground (.getViewport scroll-pane) surface)

    (.setOpaque actions false)
    (.setPreferredSize create-btn (Dimension. 170 42))
    (.setPreferredSize cancel-btn (Dimension. 110 42))
    (.setPreferredSize open-btn (Dimension. 150 42))
    (.add actions create-btn)
    (.add actions cancel-btn)
    (.add actions open-btn)
    (.addActionListener
     create-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (reset! selected-index :new-object)
         (.dispose dialog))))
    (.addActionListener
     cancel-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (.dispose dialog))))
    (.addActionListener
     open-btn
     (reify java.awt.event.ActionListener
       (actionPerformed [_ _]
         (open-selected!))))
    (.addMouseListener
     object-list
     (proxy [java.awt.event.MouseAdapter] []
       (mouseClicked [event]
         (when (= 2 (.getClickCount event))
           (open-selected!)))))

    (.add root heading BorderLayout/NORTH)
    (.add root scroll-pane BorderLayout/CENTER)
    (.add root actions BorderLayout/SOUTH)
    (.setContentPane dialog root)
    (.getRootPane dialog)
    (.setDefaultButton (.getRootPane dialog) open-btn)
    (.pack dialog)
    (.setResizable dialog false)
    (.setLocationRelativeTo dialog frame)
    (.setVisible dialog true)
    @selected-index))
