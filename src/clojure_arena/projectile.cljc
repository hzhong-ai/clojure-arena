(ns clojure-arena.projectile)

(def grenade-cooldown 13)
(def grenade-radius 6)
(def grenade-spawn-offset-x 22)
(def grenade-spawn-offset-y -8)
(def grenade-speed-x 320)
(def grenade-speed-y -260)
(def grenade-gravity 600)
(def grenade-lifetime 1.5)
(def lifetime-epsilon 1e-9)

(defn outside-bounds?
  "True only when the whole circle is strictly beyond a configured bound."
  [{:keys [x y radius]} bounds]
  (boolean
    (when-let [{:keys [left right top bottom]} bounds]
      (or (< (+ x radius) left)
          (> (- x radius) right)
          (< (+ y radius) top)
          (> (- y radius) bottom)))))

(defn owner-has-live-grenade? [projectiles owner-id]
  (boolean (some #(and (= :grenade (:kind %))
                       (= owner-id (:owner-id %)))
                 projectiles)))

(defn remove-for-owner [projectiles owner-id]
  (filterv #(not= owner-id (:owner-id %)) projectiles))

(defn make-grenade
  "Spawns a radius-6 grenade ahead of the caster without advancing it on its
  creation tick."
  [id owner-id {:keys [x y facing]}]
  (let [sign (if (= :left facing) -1 1)]
    {:id id
     :kind :grenade
     :owner-id owner-id
     :x (+ x (* sign grenade-spawn-offset-x))
     :y (+ y grenade-spawn-offset-y)
     :vx (* sign grenade-speed-x)
     :vy grenade-speed-y
     :radius grenade-radius
     :lifetime-seconds-left grenade-lifetime}))

(defn- remaining-lifetime [seconds dt]
  (let [remaining (- seconds dt)]
    (if (<= remaining lifetime-epsilon) 0 remaining)))

(defn advance-grenade
  "Applies projectile gravity and advances position and remaining lifetime."
  [grenade dt]
  (let [vy (+ (:vy grenade) (* grenade-gravity dt))
        x (+ (:x grenade) (* (:vx grenade) dt))
        y (+ (:y grenade) (* vy dt))
        lifetime (remaining-lifetime (:lifetime-seconds-left grenade) dt)]
    (assoc grenade :x x :y y :vy vy :lifetime-seconds-left lifetime)))

(defn step-projectiles
  "Advances pre-existing projectiles, removing any whose owner is no longer
  active, whose lifetime expired, or whose whole circle exited blast bounds."
  [projectiles active-owner-ids bounds dt]
  (reduce (fn [surviving projectile]
            (if-not (contains? active-owner-ids (:owner-id projectile))
              surviving
              (let [next-projectile (advance-grenade projectile dt)]
                (if (and (pos? (:lifetime-seconds-left next-projectile))
                         (not (outside-bounds? next-projectile bounds)))
                  (conj surviving next-projectile)
                  surviving))))
          []
          projectiles))
