(ns clojure-arena.client
  (:require [clojure-arena.game :as game]
            [clojure-arena.ledge :as ledge]
            [clojure-arena.protocol :as protocol]
            [clojure-arena.transport :as transport]))

(def local-player-id :player-1)
(def tick-ms 25)
(def max-frame-ms 100)
(defonce world (atom game/initial-world))
(defonce ^:private offline-world (atom game/initial-world))
(defonce frame-id (atom nil))
(defonce pressed-keys (atom #{}))
(defonce pending-jump (atom false))
(defonce pending-drop (atom false))
(defonce pending-attack (atom false))
(defonce pending-abilities (atom #{}))
(defonce input-canvas (atom nil))
(def jump-key-code "KeyW")
(def drop-key-code "KeyS")
(def movement-key-codes #{"KeyA" "KeyD"})
(def ability-key-actions
  {"ShiftLeft" :dash? "ShiftRight" :dash?
   "KeyQ" :antiknockback? "KeyE" :recover? "KeyR" :grenade? "KeyF" :nova?})

(defonce ^:private reset-frame-time? (atom false))
(defonce ^:private player-panel-cache (atom nil))
(defonce ^:private result-panel-cache (atom nil))

(defn- clear-pending-actions! []
  (reset! pending-jump false)
  (reset! pending-drop false)
  (reset! pending-attack false)
  (reset! pending-abilities #{}))

(add-watch transport/connection-state ::clear-local-actions-on-admission
           (fn [_ _ old-state new-state]
             (when (and (not= (:admission old-state) (:admission new-state))
                        (or (= :accepted (:admission old-state))
                            (= :accepted (:admission new-state))))
               (reset! reset-frame-time? true))
             (when (transport/connected?)
               (clear-pending-actions!))
             (when (and (transport/connected?)
                        (not= (:snapshot old-state) (:snapshot new-state))
                        (get-in new-state [:snapshot :world]))
               (reset! world (get-in new-state [:snapshot :world])))
             (when (and (= :accepted (:admission old-state))
                        (not= :accepted (:admission new-state)))
               (reset! world @offline-world))))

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

(defn- controlled-player-id []
  (if (transport/connected?)
    (when (:snapshot @transport/connection-state)
      (get-in @transport/connection-state [:identity :player-id]))
    local-player-id))

(defn draw-background [canvas]
  (let [context (.getContext canvas "2d")]
    (set! (.-fillStyle context) "#101010")
    (.fillRect context 0 0 (.-width canvas) (.-height canvas))))

(defn draw-platform [canvas {:keys [x y width height color type]}]
  (let [context (.getContext canvas "2d")]
    (if (= type :semisolid)
      (do
        (set! (.-strokeStyle context) color)
        (set! (.-lineWidth context) 2)
        (.strokeRect context x y width height))
      (do
        (set! (.-fillStyle context) color)
        (.fillRect context x y width height)))))

(defn draw-player [canvas {:keys [x y radius color facing] :as player}]
  (let [context (.getContext canvas "2d")
        previous-fill (.-fillStyle context)
        previous-stroke (.-strokeStyle context)
        previous-width (.-lineWidth context)]
    (try
      (set! (.-fillStyle context) color)
      (.beginPath context)
      (.arc context x y radius 0 (* 2 js/Math.PI))
      (.fill context)
      (set! (.-fillStyle context) "#f2f2f2")
      (.beginPath context)
      (.arc context (+ x (* radius (if (= facing :left) -0.5 0.5)))
            y 3 0 (* 2 js/Math.PI))
      (.fill context)
      (when (game/protected-player? player)
        (set! (.-strokeStyle context) "#f2f2f2")
        (set! (.-lineWidth context) 2)
        (.beginPath context)
        (.arc context x y (+ radius 5) 0 (* 2 js/Math.PI))
        (.stroke context))
      (finally
        (set! (.-fillStyle context) previous-fill)
        (set! (.-strokeStyle context) previous-stroke)
        (set! (.-lineWidth context) previous-width)))))

(defn draw-dash-cue
  "Draws neutral trailing streaks while dash immunity is active."
  [canvas {:keys [x y radius facing] :as player}]
  (when (game/dashing? player)
    (let [context (.getContext canvas "2d")
          previous-stroke (.-strokeStyle context)
          previous-width (.-lineWidth context)
          behind (if (= facing :left) 1 -1)
          start-x (+ x (* behind (+ radius 4)))
          end-x (+ x (* behind (+ radius 16)))]
      (try
        (set! (.-strokeStyle context) "#b3b3b3")
        (set! (.-lineWidth context) 2)
        (.beginPath context)
        (doseq [offset [-6 6]]
          (.moveTo context start-x (+ y offset))
          (.lineTo context end-x (+ y offset)))
        (.stroke context)
        (finally
          (set! (.-strokeStyle context) previous-stroke)
          (set! (.-lineWidth context) previous-width))))))

(defn draw-antiknockback-cue
  "Draws a neutral dashed ring while Q suppresses new impulses."
  [canvas {:keys [x y radius] :as player}]
  (when (game/antiknockback-active? player)
    (let [context (.getContext canvas "2d")
          previous-stroke (.-strokeStyle context)
          previous-width (.-lineWidth context)
          previous-dash (.getLineDash context)]
      (try
        (set! (.-strokeStyle context) "#f2f2f2")
        (set! (.-lineWidth context) 2)
        (.setLineDash context #js [4 4])
        (.beginPath context)
        (.arc context x y (+ radius 10) 0 (* 2 js/Math.PI))
        (.stroke context)
        (finally
          (set! (.-strokeStyle context) previous-stroke)
          (set! (.-lineWidth context) previous-width)
          (.setLineDash context previous-dash))))))

(defn- drawable-player? [match player-id player]
  (and (game/active-player? player)
       (or (nil? match)
           (and (contains? #{:running :finished} (:phase match))
                (contains? (:contenders match) player-id)
                (not (get-in match [:contenders player-id :forfeited?]))))))

(defn- draw-controlled-player-label [canvas {:keys [x y radius]}]
  (let [context (.getContext canvas "2d")
        previous-fill (.-fillStyle context)
        previous-font (.-font context)
        previous-align (.-textAlign context)
        previous-baseline (.-textBaseline context)]
    (try
      (set! (.-fillStyle context) "#f2f2f2")
      (set! (.-font context) "600 12px system-ui")
      (set! (.-textAlign context) "center")
      (set! (.-textBaseline context) "bottom")
      (.fillText context "Tú" x (- y radius 8))
      (finally
        (set! (.-fillStyle context) previous-fill)
        (set! (.-font context) previous-font)
        (set! (.-textAlign context) previous-align)
        (set! (.-textBaseline context) previous-baseline)))))

(defn draw-projectile
  "Draws a neutral projectile circle without altering surrounding Canvas state."
  [canvas {:keys [x y radius]}]
  (let [context (.getContext canvas "2d")
        previous-fill (.-fillStyle context)
        previous-stroke (.-strokeStyle context)
        previous-width (.-lineWidth context)]
    (try
      (set! (.-fillStyle context) "#f2f2f2")
      (set! (.-strokeStyle context) "#9c9c9c")
      (set! (.-lineWidth context) 1.5)
      (.beginPath context)
      (.arc context x y radius 0 (* 2 js/Math.PI))
      (.fill context)
      (.stroke context)
      (finally
        (set! (.-fillStyle context) previous-fill)
        (set! (.-strokeStyle context) previous-stroke)
        (set! (.-lineWidth context) previous-width)))))

(defn draw-nova-windup-cue
  "Draws an expanding neutral outline toward 125 px while Nova winds up."
  [canvas {:keys [x y radius nova-windup-ticks-left]}]
  (let [ticks-left (or nova-windup-ticks-left 0)]
    (when (pos? ticks-left)
      (let [context (.getContext canvas "2d")
            previous-stroke (.-strokeStyle context)
            previous-width (.-lineWidth context)
            progress (max 0 (min 1 (/ (- (inc game/nova-windup-ticks) ticks-left)
                                      game/nova-windup-ticks)))
            start-radius (or radius 16)
            outline-radius (+ start-radius (* (- game/nova-blast-radius start-radius) progress))]
        (try
          (set! (.-strokeStyle context) "#f2f2f2")
          (set! (.-lineWidth context) 2)
          (.beginPath context)
          (.arc context x y outline-radius 0 (* 2 js/Math.PI))
          (.stroke context)
          (finally
            (set! (.-strokeStyle context) previous-stroke)
            (set! (.-lineWidth context) previous-width)))))))

(defn draw-ledge-cue
  "Draws a neutral monochrome hang or climb indicator on the main-platform corner and body edge."
  [canvas platforms {:keys [x y radius ledge-side] :as player}]
  (when (ledge/on-ledge? player)
    (let [context (.getContext canvas "2d")
          previous-stroke (.-strokeStyle context)
          previous-width (.-lineWidth context)
          side-sign (if (= ledge-side :left) 1 -1)
          body-radius (or radius 16)
          edge-x (+ x (* side-sign body-radius))
          main (ledge/main-platform platforms)
          corner (ledge/corner-position main ledge-side)
          dest (when (ledge/climbing? player)
                 (ledge/climb-destination main ledge-side body-radius))]
      (try
        (set! (.-strokeStyle context) "#f2f2f2")
        (set! (.-lineWidth context) 2)
        (.beginPath context)
        (if corner
          (do
            (if dest
              (do
                (.moveTo context x y)
                (.lineTo context (:x dest) (:y dest)))
              (do
                (.moveTo context edge-x y)
                (.lineTo context (:x corner) (:y corner))))
            (.moveTo context (:x corner) (+ (:y corner) 8))
            (.lineTo context (:x corner) (:y corner))
            (.lineTo context (+ (:x corner) (* side-sign 8)) (:y corner)))
          (do
            (.moveTo context edge-x (- y 6))
            (.lineTo context edge-x (+ y 6))))
        (.stroke context)
        (finally
          (set! (.-strokeStyle context) previous-stroke)
          (set! (.-lineWidth context) previous-width))))))

(defn draw-world [canvas {:keys [platforms players projectiles match]}]
  (let [controlled-id (controlled-player-id)]
    (draw-background canvas)
    (doseq [platform platforms] (draw-platform canvas platform))
    (doseq [[player-id player] players
            :when (drawable-player? match player-id player)]
      (draw-dash-cue canvas player)
      (draw-nova-windup-cue canvas player)
      (draw-player canvas player)
      (draw-ledge-cue canvas platforms player)
      (draw-antiknockback-cue canvas player)
      (when (= player-id controlled-id)
        (draw-controlled-player-label canvas player)))
    (doseq [projectile projectiles]
      (draw-projectile canvas projectile))))

(defn player-state-label [player]
  (case (:lifecycle player :active)
    :active (str (cond
                   (ledge/climbing? player) "Escalando"
                   (ledge/hanging? player) "Colgado"
                   :else "Activo")
                 (when (pos? (:nova-windup-ticks-left player 0))
                   " · Cargando Nova")
                 (when (game/protected-player? player)
                   (str " · Protegido "
                        (js/Math.ceil (:protection-seconds-left player)) " s")))
    :respawning (str "Reapareciendo en " (js/Math.ceil (:respawn-seconds-left player 0)) " s")
    :eliminated "Eliminado"
    :waiting "Esperando próxima partida"
    "Sin estado"))

(defn dash-label [player]
  (cond
    (game/dashing? player) "Dash activo"
    (pos? (:dash-cooldown-left player 0))
    (str "Dash en " (js/Math.ceil (:dash-cooldown-left player)) " s")
    :else "Dash listo"))

(defn antiknockback-label [player]
  (cond
    (game/antiknockback-active? player)
    (str "Q activa " (js/Math.ceil (:antiknockback-seconds-left player)) " s")
    (:antiknockback-buffered? player) "Q tras el Dash"
    (pos? (:antiknockback-cooldown-left player 0))
    (str "Q en " (js/Math.ceil (:antiknockback-cooldown-left player)) " s")
    :else "Q lista"))

(defn recover-label [player]
  (cond
    (:recover-buffered? player) "E tras el Dash"
    (pos? (:recover-cooldown-left player 0))
    (str "E en " (js/Math.ceil (:recover-cooldown-left player)) " s")
    :else "E lista"))

(defn grenade-label [player]
  (if (pos? (:grenade-cooldown-left player 0))
    (str "R en " (js/Math.ceil (:grenade-cooldown-left player)) " s")
    "R lista"))

(defn attribution-label
  "Compact Spanish eliminations and self-falls label for a contender record."
  [{:keys [eliminations self-falls]}]
  (str "Eliminaciones: " (or eliminations 0)
       " · Autocaídas: " (or self-falls 0)))

(defn- row-attribution-label [player-id match]
  (if-let [contender (get-in match [:contenders player-id])]
    (attribution-label contender)
    ""))

(defn- format-number-1dp [value]
  (let [tenths (js/Math.round (* (or value 0) 10))]
    (if (zero? (mod tenths 10))
      (str (quot tenths 10))
      (.toFixed (/ tenths 10) 1))))

(defn nova-charge-label [player]
  (str "Nova " (format-number-1dp (max 0 (min 100 (or (:nova-charge player) 0)))) "/100"))

(defn format-percentage
  "Shows at most one decimal and drops a trailing .0; the stored value keeps full precision."
  [percentage]
  (str (format-number-1dp percentage) " %"))

(defn- panel-state-label [player-id player match]
  (case (:phase match)
    :waiting "Esperando jugadores"
    :countdown "Esperando inicio"
    (:running :finished) (if (contains? (:contenders match) player-id)
                           (player-state-label player)
                           "Observador · próxima partida")
    (player-state-label player)))

(defn- set-text! [element text]
  (when-not (= text (.-textContent element))
    (set! (.-textContent element) text)))

(defn- create-player-row! [player-id]
  (let [row (.createElement js/document "li")
        swatch (.createElement js/document "span")
        label (.createElement js/document "span")
        percentage (.createElement js/document "span")
        stocks (.createElement js/document "span")
        state (.createElement js/document "span")
        dash (.createElement js/document "span")
        antiknockback (.createElement js/document "span")
        recover (.createElement js/document "span")
        grenade (.createElement js/document "span")
        attribution (.createElement js/document "span")
        nova (.createElement js/document "span")
        nova-bar (.createElement js/document "span")
        nova-fill (.createElement js/document "span")]
    (set! (.-className row) "player-row")
    (set! (.-className swatch) "player-swatch")
    (.setAttribute swatch "aria-hidden" "true")
    (set! (.-className nova-bar) "nova-bar")
    (.setAttribute nova-bar "role" "progressbar")
    (.setAttribute nova-bar "aria-valuemin" "0")
    (.setAttribute nova-bar "aria-valuemax" "100")
    (.setAttribute nova-bar "aria-label" "Carga de Nova")
    (set! (.-className nova-fill) "nova-bar-fill")
    (.appendChild nova-bar nova-fill)
    (set-text! label (name player-id))
    (doseq [element [swatch label percentage stocks state dash antiknockback recover grenade attribution nova nova-bar]]
      (.appendChild row element))
    {:row row :swatch swatch :label label :percentage percentage
     :stocks stocks :state state :dash dash :antiknockback antiknockback :recover recover
     :grenade grenade :attribution attribution :nova nova :nova-bar nova-bar :nova-fill nova-fill}))

(defn- update-player-row! [entry player-id player match controlled-id]
  (let [{:keys [row swatch percentage stocks state dash antiknockback recover grenade
                attribution nova nova-bar nova-fill]} entry
        color (:color player)
        controlled? (= player-id controlled-id)
        row-class (str "player-row" (when controlled? " player-row-local"))
        current (if controlled? "true" "false")
        charge (max 0 (min 100 (or (:nova-charge player) 0)))
        charge-text (format-number-1dp charge)
        bar-width (str charge-text "%")]
    (when-not (= row-class (.-className row))
      (set! (.-className row) row-class))
    (when-not (= current (.getAttribute row "aria-current"))
      (.setAttribute row "aria-current" current))
    ;; Native CSS reads normalize colors; retain the original assigned value.
    (when-not (= color (:color entry))
      (set! (.-backgroundColor (.-style swatch)) color))
    (set-text! percentage (format-percentage (:accumulated-percentage player 0)))
    (set-text! stocks (str (:stocks player)
                          (if (= 1 (:stocks player)) " oportunidad" " oportunidades")))
    (set-text! state (panel-state-label player-id player match))
    (set-text! dash (dash-label player))
    (set-text! antiknockback (antiknockback-label player))
    (set-text! recover (recover-label player))
    (set-text! grenade (grenade-label player))
    (set-text! attribution (row-attribution-label player-id match))
    (set-text! nova (str "Nova " charge-text "/100"))
    (when-not (= charge-text (.getAttribute nova-bar "aria-valuenow"))
      (.setAttribute nova-bar "aria-valuenow" charge-text))
    (when-not (= bar-width (:nova-width entry))
      (set! (.-width (.-style nova-fill)) bar-width))
    (assoc entry :color color :nova-width bar-width)))

(defn render-players! [{:keys [players match]}]
  (when-let [panel (.getElementById js/document "players")]
    (let [cached @player-panel-cache
          previous (when (identical? panel (:container cached)) cached)
          controlled-id (controlled-player-id)
          ordered (sort-by (comp str key) players)
          order (mapv key ordered)
          rows (into {}
                     (map (fn [[player-id player]]
                            [player-id (update-player-row!
                                        (or (get-in previous [:rows player-id])
                                            (create-player-row! player-id))
                                        player-id player match controlled-id)]))
                     ordered)]
      (when-not (= order (:order previous))
        (.replaceChildren panel)
        (doseq [player-id order]
          (.appendChild panel (:row (get rows player-id)))))
      (reset! player-panel-cache {:container panel :order order :rows rows})))
  nil)

(defn format-clock [seconds]
  (let [seconds (max 0 (js/Math.ceil (or seconds 0)))
        minutes (js/Math.floor (/ seconds 60))
        remaining (mod seconds 60)]
    (str (.padStart (str minutes) 2 "0") ":" (.padStart (str remaining) 2 "0"))))

(defn match-status-text [match]
  (case (:phase match)
    :waiting "Esperando jugadores (mínimo 2)."
    :countdown (str "La partida comienza en " (js/Math.ceil (:countdown-seconds-left match)) " s")
    :running (str "Partida " (:id match) " en curso · " (format-clock (:time-seconds-left match)))
    :finished (str "Partida finalizada · " (format-clock (:time-seconds-left match))
                   " · Reinicio en " (js/Math.ceil (:intermission-seconds-left match)) " s")
    "Práctica local"))

(defn- result-reason-label [reason]
  (case reason
    :last-contender "Último contendiente"
    :no-contenders "Sin contendientes"
    :time-limit "Límite de tiempo"
    "Partida finalizada"))

(defn- render-match-result! [result]
  (let [summary (.getElementById js/document "match-result")
        container (.getElementById js/document "match-standings")
        cached @result-panel-cache]
    (when summary
      (set-text! summary
                 (if result
                   (str (if-let [winner-id (:winner-id result)]
                          (str "Ganador: " (name winner-id)) "Empate")
                        " · " (result-reason-label (:reason result))) "")))
    (when (and container
               (or (not (identical? container (:container cached)))
                   (not= result (:result cached))))
      (.replaceChildren container)
      (doseq [{:keys [player-id color stocks accumulated-percentage
                      eliminations self-falls forfeited?]} (:standings result)]
        (let [row (.createElement js/document "li")
              swatch (.createElement js/document "span")]
          (set! (.-className row) "player-row")
          (set! (.-className swatch) "player-swatch")
          (set! (.-backgroundColor (.-style swatch)) color)
          (.setAttribute swatch "aria-hidden" "true")
          (.appendChild row swatch)
          (doseq [text [(name player-id) (str stocks " oportunidades")
                       (format-percentage accumulated-percentage)
                       (attribution-label {:eliminations eliminations
                                           :self-falls self-falls})
                       (if forfeited? "Abandonó" "Contendiente")]]
            (let [label (.createElement js/document "span")]
              (set-text! label text)
              (.appendChild row label)))
          (.appendChild container row))))
    (reset! result-panel-cache {:container container :result result})))

(defn render-match! [world]
  (when-let [status (.getElementById js/document "match-status")]
    (set-text! status (match-status-text (:match world))))
  (render-match-result! (get-in world [:match :result]))
  (render-players! world))

(defn advance-world! [elapsed-ms]
  (if (transport/connected?)
    (do (clear-pending-actions!) 0)
    (do
      (when (= :accepted (:admission @transport/connection-state))
        (reset! world @offline-world))
      (loop [remaining-ms elapsed-ms]
        (if (>= remaining-ms tick-ms)
          (do
            (swap! offline-world game/step
                   {local-player-id (consume-inputs!)} (/ tick-ms 1000))
            (reset! world @offline-world)
            (recur (- remaining-ms tick-ms)))
          remaining-ms)))))

(defn frame [canvas previous-time accumulated-ms timestamp]
  (let [reset-time? (compare-and-set! reset-frame-time? true false)
        elapsed-ms (if (and (not reset-time?) (some? previous-time))
                     (min max-frame-ms (max 0 (- timestamp previous-time)))
                     0)
        remainder (advance-world! (if reset-time? 0 (+ accumulated-ms elapsed-ms)))
        world-snapshot @world]
    (draw-world canvas world-snapshot)
    (render-match! world-snapshot)
    (reset! frame-id
            (js/requestAnimationFrame (partial frame canvas timestamp remainder)))))

(defn stop! []
  (transport/stop!)
  (reset! player-panel-cache nil)
  (reset! result-panel-cache nil)
  (reset! reset-frame-time? false)
  (when-let [canvas @input-canvas]
    (.removeEventListener canvas "pointerdown" handle-pointer-down!))
  (reset! input-canvas nil)
  (.removeEventListener js/window "keydown" handle-key-down!)
  (.removeEventListener js/window "keyup" handle-key-up!)
  (.removeEventListener js/window "blur" handle-blur!)
  (handle-blur! nil)
  (when-some [id @frame-id]
    (js/cancelAnimationFrame id))
  (reset! frame-id nil))

(defn init []
  (stop!)
  (reset! offline-world @world)
  (.addEventListener js/window "keydown" handle-key-down!)
  (.addEventListener js/window "keyup" handle-key-up!)
  (.addEventListener js/window "blur" handle-blur!)
  (set! (.-textContent (.getElementById js/document "status")) "Arena lista.")
  (let [canvas (.getElementById js/document "arena")
        world-snapshot @world]
    (.addEventListener canvas "pointerdown" handle-pointer-down!)
    (reset! input-canvas canvas)
    (draw-world canvas world-snapshot)
    (render-match! world-snapshot)
    (reset! frame-id (js/requestAnimationFrame (partial frame canvas nil 0))))
  (when-let [location (.-location js/window)]
    (transport/start! (.-href location))))
