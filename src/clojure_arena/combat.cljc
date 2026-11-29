(ns clojure-arena.combat)

(def melee-hit-percentage 10)
(def melee-knockback-config
  {:base-impulse 200 :percentage-scale 3})
(def offensive-priority [:nova :grenade :melee])

(defn select-offensive-action
  "Returns at most one eligible offensive action keyword using Nova > grenade >
  melee priority, or nil when offensive actions are blocked."
  [blocked? eligible]
  (when-not blocked?
    (first (filter eligible offensive-priority))))

(defn active-target? [player]
  (and (map? player) (= :active (:lifecycle player :active))))

(defn immune-target?
  "Spawn protection and an active dash both block percentage and impulse."
  [player]
  (and (active-target? player)
       (or (pos? (:protection-seconds-left player 0))
           (pos? (:dash-ticks-left player 0)))))

(defn antiknockback-active?
  "Q suppresses new hit impulses while still allowing percentage gains."
  [player]
  (and (active-target? player)
       (pos? (:antiknockback-seconds-left player 0))))

(defn melee-impulse-spec
  "Builds an impulse descriptor for one melee facing."
  ([facing]
   (melee-impulse-spec facing melee-knockback-config))
  ([facing {:keys [base-impulse percentage-scale]}]
   (case facing
     :right {:base-impulse base-impulse :percentage-scale percentage-scale
             :dir-x 0.8 :dir-y -0.6 :falloff 1}
     :left {:base-impulse base-impulse :percentage-scale percentage-scale
            :dir-x -0.8 :dir-y -0.6 :falloff 1}
     {:base-impulse 0 :percentage-scale 0 :dir-x 0 :dir-y 0 :falloff 1})))

(defn hit-impulse
  "Computes {:dvx :dvy} for one impulse spec using the target's final tick
  percentage."
  [{:keys [base-impulse percentage-scale dir-x dir-y falloff]
    :or {base-impulse 0 percentage-scale 0 dir-x 0 dir-y 0 falloff 1}}
   post-hit-percentage]
  (let [magnitude (* (+ base-impulse (* percentage-scale post-hit-percentage))
                     falloff)]
    {:dvx (* dir-x magnitude)
     :dvy (* dir-y magnitude)}))

(defn melee-knockback-impulse
  ([facings post-hit-percentage]
   (melee-knockback-impulse facings post-hit-percentage melee-knockback-config))
  ([facings post-hit-percentage {:keys [base-impulse percentage-scale]}]
   ;; Count directions before scaling so hit order cannot change the sum.
   (let [directions (frequencies facings)
         right (get directions :right 0)
         left (get directions :left 0)
         magnitude (+ base-impulse (* percentage-scale post-hit-percentage))]
     {:dvx (* (- right left) 0.8 magnitude)
      :dvy (* (+ right left) -0.6 magnitude)})))

(defn melee-hit-event
  "Creates one source event for an attacker's pending melee strike."
  ([attacker-id attacker]
   (melee-hit-event attacker-id attacker melee-knockback-config))
  ([attacker-id attacker knockback-config]
   (let [spec (melee-impulse-spec (:facing attacker) knockback-config)]
     {:source-id [:melee attacker-id (:melee-strike-id attacker 0)]
      :source-kind :melee
      :owner-id attacker-id
      :hits (mapv (fn [target-id]
                    {:target-id target-id
                     :percentage melee-hit-percentage
                     :impulse spec})
                  (sort-by pr-str (:melee-target-ids attacker)))})))

(defn pending-melee-events
  "Builds pending melee hit events from active attackers whose current strike has
  not been resolved."
  [players]
  (->> players
       (filter (fn [[_ attacker]]
                 (and (active-target? attacker)
                      (> (:melee-strike-id attacker 0)
                         (:melee-resolved-strike-id attacker 0)))))
       (sort-by (comp pr-str key))
       (mapv (fn [[attacker-id attacker]]
               (melee-hit-event attacker-id attacker)))))

(defn- unique-fresh-events [events resolved-source-ids]
  (let [resolved (set resolved-source-ids)]
    (->> events
         (remove #(contains? resolved (:source-id %)))
         (sort-by (comp pr-str :source-id))
         (reduce (fn [{:keys [seen result] :as state} event]
                   (let [source-id (:source-id event)]
                     (if (contains? seen source-id)
                       state
                       {:seen (conj seen source-id)
                        :result (conj result event)})))
                 {:seen #{} :result []})
         :result)))

(defn- eligible-target? [players owner-id target-id]
  (let [target (get players target-id)]
    (and (some? target-id)
         (not= target-id owner-id)
         (active-target? target)
         (not (immune-target? target)))))

(defn- collect-target-hits [players fresh-events]
  (reduce
    (fn [hits-by-target {:keys [source-id source-kind owner-id hits]}]
      (let [unique-hits
            (reduce (fn [acc {:keys [target-id] :as hit}]
                      (if (or (contains? acc target-id)
                              (not (eligible-target? players owner-id target-id)))
                        acc
                        (assoc acc target-id
                               (assoc hit
                                      :source-id source-id
                                      :source-kind source-kind
                                      :owner-id owner-id))))
                    {}
                    (sort-by (comp pr-str :target-id) hits))]
        (reduce-kv (fn [acc target-id hit]
                     (update acc target-id (fnil conj []) hit))
                   hits-by-target
                   unique-hits)))
    {}
    fresh-events))

(defn- sum-impulses [hits final-percentage]
  (reduce (fn [[acc-vx acc-vy] hit]
            (let [{:keys [dvx dvy]} (hit-impulse (:impulse hit) final-percentage)]
              [(+ acc-vx dvx) (+ acc-vy dvy)]))
          [0 0]
          hits))

(defn- apply-target-hits [target hits]
  (let [final-percentage (reduce + (:accumulated-percentage target 0)
                                 (map #(:percentage % 0) hits))]
    (if (antiknockback-active? target)
      (assoc target :accumulated-percentage final-percentage)
      (let [[dvx dvy] (sum-impulses hits final-percentage)]
        (-> target
            (assoc :accumulated-percentage final-percentage)
            (update :vx (fnil + 0) dvx)
            (update :vy (fnil + 0) dvy)
            (update :knockback-vx (fnil + 0) dvx)
            (update :knockback-vy (fnil + 0) dvy))))))

(defn resolve-hits
  "Resolves heterogeneous post-movement hit events over one shared snapshot.
  Adds all eligible percentages first, computes each hit's impulse at the
  target's final tick percentage, sums impulses by axis, and marks every fresh
  source event resolved."
  ([players events]
   (resolve-hits players events #{}))
  ([players events resolved-source-ids]
   (let [fresh-events (unique-fresh-events events resolved-source-ids)
         hits-by-target (collect-target-hits players fresh-events)
         updated-players (reduce-kv (fn [result target-id hits]
                                      (update result target-id apply-target-hits hits))
                                    players
                                    hits-by-target)]
     {:players updated-players
      :resolved-source-ids (into (set resolved-source-ids)
                                 (map :source-id fresh-events))})))
