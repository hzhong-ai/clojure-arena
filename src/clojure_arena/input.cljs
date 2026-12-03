(ns clojure-arena.input
  (:require [clojure-arena.protocol :as protocol]
            [clojure-arena.transport :as transport]))

(defonce pressed-keys (atom #{}))
(defonce pending-jump (atom false))
(defonce pending-drop (atom false))
(defonce pending-attack (atom false))
(defonce pending-abilities (atom #{}))
(def jump-key-code "KeyW")
(def drop-key-code "KeyS")
(def movement-key-codes #{"KeyA" "KeyD"})
(def ability-key-actions
  {"ShiftLeft" :dash? "ShiftRight" :dash?
   "KeyQ" :antiknockback? "KeyE" :recover? "KeyR" :grenade? "KeyF" :nova?})

(defn clear-pending-actions! []
  (reset! pending-jump false)
  (reset! pending-drop false)
  (reset! pending-attack false)
  (reset! pending-abilities #{}))

(defn horizontal-input []
  (- (if (contains? @pressed-keys "KeyD") 1 0)
     (if (contains? @pressed-keys "KeyA") 1 0)))

(defn read-inputs []
  (merge protocol/neutral-input
         {:horizontal (horizontal-input) :jump? @pending-jump :drop? @pending-drop :attack? @pending-attack}
         (zipmap @pending-abilities (repeat true))))

(defn consume-inputs! []
  (let [inputs (read-inputs)]
    (clear-pending-actions!)
    inputs))

(defn- control-key? [code]
  (or (contains? movement-key-codes code)
      (= code jump-key-code)
      (= code drop-key-code)
      (contains? ability-key-actions code)))

(defn- browser-shortcut? [event]
  (or (.-ctrlKey event) (.-metaKey event) (.-altKey event)))

(defn- action-held? [action]
  (some #(= action (ability-key-actions %)) @pressed-keys))

(defn- handle-ability-key-down!
  "Requests an ability once per fresh press; both Shift keys share one Dash lifetime."
  [event code]
  (when-not (browser-shortcut? event)
    (.preventDefault event)
    (when (and (not (.-repeat event))
               (not (contains? @pressed-keys code)))
      (let [action (ability-key-actions code)
            fresh? (not (action-held? action))]
        (swap! pressed-keys conj code)
        (when fresh?
          (when-not (transport/connected?) (swap! pending-abilities conj action))
          (transport/send-input! (assoc protocol/neutral-input
                                        :horizontal (horizontal-input) action true)))))))

(defn handle-key-down! [event]
  (let [code (.-code event)]
    (cond
      (contains? ability-key-actions code)
      (handle-ability-key-down! event code)

      (control-key? code)
      (do
        (.preventDefault event)
        (when (and (not (.-repeat event))
                   (not (contains? @pressed-keys code)))
          (cond
            (and (not (transport/connected?)) (= code jump-key-code)) (reset! pending-jump true)
            (and (not (transport/connected?)) (= code drop-key-code)) (reset! pending-drop true))
          (swap! pressed-keys conj code)
          (transport/send-input! (assoc protocol/neutral-input
                                        :horizontal (horizontal-input)
                                        :jump? (= code jump-key-code)
                                        :drop? (= code drop-key-code))))))))

(defn handle-key-up! [event]
  (let [code (.-code event)]
    (when (control-key? code)
      (.preventDefault event)
      (when (contains? @pressed-keys code)
        (swap! pressed-keys disj code)
        (transport/send-input! (assoc protocol/neutral-input :horizontal (horizontal-input)))))))

(defn handle-pointer-down! [event]
  (when (zero? (.-button event))
    (.preventDefault event)
    (when-not (transport/connected?) (reset! pending-attack true))
    (transport/send-input! (assoc protocol/neutral-input
                                :horizontal (horizontal-input) :attack? true))))

(defn handle-blur! [_event]
  (reset! pressed-keys #{})
  (clear-pending-actions!)
  (transport/send-input! protocol/neutral-input))
