(ns clojure-arena.match
  (:require [clojure-arena.game :as game]
            [clojure-arena.projectile :as projectile]))

(def countdown-duration 3)
(def duration 180)
(def intermission-duration 5)
(def attribution-window-ticks 320)

(def initial-match
  {:id 0
   :phase :waiting
   :countdown-seconds-left 0
   :time-seconds-left 0
   :intermission-seconds-left 0
   :simulation-tick 0
   :result nil
   :contenders {}})

(defn contender? [world player-id]
  (let [contender (get-in world [:match :contenders player-id])]
    (and (some? contender) (not (:forfeited? contender)))))

(defn playing? [world player-id]
  (and (= :running (get-in world [:match :phase]))
       (contender? world player-id)
       (game/active-player? (get-in world [:players player-id]))))

(defn- reconcile-entrants [world]
  (let [phase (get-in world [:match :phase])
        enough? (<= 2 (count (:players world)))]
    (cond
      (and (= :waiting phase) enough?)
      (update world :match assoc
              :phase :countdown :countdown-seconds-left countdown-duration)

      (and (= :countdown phase) (not enough?))
      (update world :match assoc :phase :waiting :countdown-seconds-left 0)

      :else world)))

(defn add-player [world player-id player]
  (-> world
      (assoc-in [:players player-id]
                (assoc player :lifecycle :waiting :stocks 0
                       :respawn-seconds-left 0 :protection-seconds-left 0))
      reconcile-entrants))

(defn- capture-contender [contender player]
  (merge contender (select-keys player [:color :stocks :accumulated-percentage])))

(defn ranked-standings [contenders]
  (->> contenders
       (map (fn [[player-id contender]] (assoc contender :player-id player-id)))
       (sort-by (juxt :forfeited? (comp - :stocks) :accumulated-percentage
                      (comp str :player-id)))
       vec))

(defn result-for [contenders time-seconds-left]
  (let [standings (ranked-standings contenders)
        eligible (filterv #(and (not (:forfeited? %)) (pos? (:stocks %))) standings)
        remaining (count eligible)
        reason (cond
                 (zero? remaining) :no-contenders
                 (= 1 remaining) :last-contender
                 (zero? time-seconds-left) :time-limit)
        [best runner-up] eligible
        tied? (and runner-up
                   (== (:stocks best) (:stocks runner-up))
                   (== (:accumulated-percentage best)
                       (:accumulated-percentage runner-up)))
        winner (when (or (= :last-contender reason)
                         (and (= :time-limit reason) (not tied?)))
                 best)]
    (when reason
      {:reason reason
       :winner-id (:player-id winner)
       :winner-color (:color winner)
       :standings standings})))

(defn- finish-if-decided [world]
  (if (= :running (get-in world [:match :phase]))
    (if-let [result (result-for (get-in world [:match :contenders])
                               (get-in world [:match :time-seconds-left]))]
      (-> world
          (assoc :projectiles [])
          (update :match assoc :phase :finished :result result
                  :intermission-seconds-left intermission-duration))
      world)
    world))

(defn remove-player [world player-id]
  (let [player (get-in world [:players player-id])
        world (if (and player (get-in world [:match :contenders player-id]))
                (update-in world [:match :contenders player-id]
                           #(assoc (capture-contender % player) :forfeited? true))
                world)]
    (-> world
        (update :players dissoc player-id)
        (update :projectiles projectile/remove-for-owner player-id)
        reconcile-entrants
        finish-if-decided)))

(defn- start-match [world]
  (let [players (into {}
                      (map (fn [[player-id player]]
                             [player-id (-> (game/make-player (:color player)
                                                             (:spawn-x player)
                                                             (:spawn-y player))
                                            game/grant-spawn-protection)]))
                      (:players world))
        contenders (into {}
                         (map (fn [[player-id player]]
                                [player-id (capture-contender {:forfeited? false
                                                               :eliminations 0
                                                               :self-falls 0}
                                                              player)]))
                         players)]
    (assoc world
           :players players
           :projectiles []
           :match {:id (inc (get-in world [:match :id]))
                   :phase :running
                   :countdown-seconds-left 0
                   :time-seconds-left duration
                   :intermission-seconds-left 0
                   :simulation-tick 0
                   :result nil
                   :contenders contenders})))

(defn- nonforfeited-contender? [contenders player-id]
  (let [contender (get contenders player-id)]
    (and (some? contender) (not (:forfeited? contender)))))

(defn- attribute-ring-outs
  "Credits one elimination or self-fall per contender ring-out this tick using
  the common pre-loss roster, leaving victory ranking untouched."
  [pre-loss-contenders before-players after-players simulation-tick]
  (reduce-kv
    (fn [contenders victim-id before-player]
      (if (and (nonforfeited-contender? pre-loss-contenders victim-id)
               (game/active-player? before-player)
               (not (game/active-player? (get after-players victim-id))))
        (let [{:keys [last-hit-by last-hit-tick]} before-player
              age (when (some? last-hit-tick) (- simulation-tick last-hit-tick))
              credited? (and (some? last-hit-by)
                             (some? age)
                             (not= last-hit-by victim-id)
                             (<= 0 age attribution-window-ticks)
                             (nonforfeited-contender? pre-loss-contenders last-hit-by))]
          (if credited?
            (update-in contenders [last-hit-by :eliminations] (fnil inc 0))
            (update-in contenders [victim-id :self-falls] (fnil inc 0))))
        contenders))
    pre-loss-contenders
    before-players))

(defn- step-running [world inputs-by-player dt]
  (let [player-ids (filter #(contender? world %) (keys (:players world)))
        players (:players world)
        pre-loss-contenders (get-in world [:match :contenders])
        current-tick (inc (get-in world [:match :simulation-tick] 0))
        simulation-world (if (= (count player-ids) (count players))
                           world
                           (assoc world :players (select-keys players player-ids)))
        advanced (game/step simulation-world inputs-by-player dt current-tick)
        attributed-contenders (attribute-ring-outs pre-loss-contenders
                                                   (:players simulation-world)
                                                   (:players advanced)
                                                   current-tick)
        next-world (assoc advanced :players (merge players (:players advanced)))]
    (-> next-world
        (assoc-in [:match :simulation-tick] current-tick)
        (assoc-in [:match :contenders]
                  (reduce-kv
                    (fn [result player-id contender]
                      (if-let [player (when-not (:forfeited? contender)
                                        (get-in next-world [:players player-id]))]
                        (assoc result player-id (capture-contender contender player))
                        result))
                    attributed-contenders attributed-contenders))
        (update-in [:match :time-seconds-left]
                   (fn [seconds]
                     (let [remaining (- seconds dt)]
                       (if (<= remaining game/cooldown-epsilon) 0 remaining))))
        finish-if-decided)))

(defn- reset-match [world]
  (-> world
      (update :players
              (fn [players]
                (into {}
                      (map (fn [[player-id player]]
                             [player-id (assoc (game/make-player (:color player)
                                                                (:spawn-x player)
                                                                (:spawn-y player))
                                               :lifecycle :waiting :stocks 0)]))
                      players)))
      (assoc :projectiles []
             :match (assoc initial-match :id (get-in world [:match :id])))
      reconcile-entrants))

(defn- step-finished [world dt]
  (let [remaining (- (get-in world [:match :intermission-seconds-left]) dt)]
    (if (<= remaining game/cooldown-epsilon)
      (reset-match world)
      (assoc-in world [:match :intermission-seconds-left] remaining))))

(defn step [world inputs-by-player dt]
  (case (get-in world [:match :phase])
    :countdown
    (let [world (reconcile-entrants world)]
      (if (= :countdown (get-in world [:match :phase]))
        (let [remaining (- (get-in world [:match :countdown-seconds-left]) dt)]
          (if (<= remaining game/cooldown-epsilon)
            (start-match world)
            (assoc-in world [:match :countdown-seconds-left] remaining)))
        world))

    :running (step-running world inputs-by-player dt)
    :finished (step-finished world dt)
    world))
