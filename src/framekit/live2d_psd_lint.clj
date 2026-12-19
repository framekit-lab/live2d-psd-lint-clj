(ns framekit.live2d-psd-lint
  "Zero-dependency Live2D Cubism PSD layer manifest linter.
   Online reference: https://makevtuber.com/live2d-layer-splitter"
  (:require [clojure.set :as set]
            [clojure.string :as str]))

(def canonical-groups
  "Canonical 7-part Live2D PSD group names."
  ["head" "face" "eyes" "mouth" "hair" "body" "accessories"])

(def ^:private canonical-group-set
  (set canonical-groups))

(def max-nesting-depth
  "Maximum recommended PSD folder nesting depth for Live2D rigging."
  4)

(defn canonical-group?
  "Returns true if group matches one of the 7 canonical Live2D part groups (case-insensitive)."
  [group]
  (and (string? group)
       (contains? canonical-group-set (str/lower-case (str/trim group)))))

(defn valid-layer-name?
  "Returns true if name is non-empty, has no leading/trailing whitespace,
   and contains only safe PSD/Cubism characters (A-Z, a-z, 0-9, _, -, ., space)."
  [name]
  (boolean
   (and (string? name)
        (let [trimmed (str/trim name)]
          (and (seq trimmed)
               (= (count trimmed) (count name))
               (re-matches #"[A-Za-z0-9_.\- ]+" name))))))

(defn- valid-opacity? [opacity]
  (and (number? opacity)
       (not (Double/isNaN (double opacity)))
       (>= opacity 0.0)
       (<= opacity 1.0)))

(defn visible-layer?
  "Returns true if layer has positive bounds and valid positive opacity."
  [{:keys [width height opacity]}]
  (boolean
   (and (number? width) (pos? width)
        (number? height) (pos? height)
        (valid-opacity? opacity) (pos? opacity))))

(defn find-unpaired-symmetry
  "Finds all unpaired _L / _R symmetry layer names in layers, sorted deterministically."
  [layers]
  (let [{:keys [left right]}
        (reduce
         (fn [acc {:keys [name]}]
           (let [trimmed (if (string? name) (str/trim name) "")]
             (cond
               (and (> (count trimmed) 2) (str/ends-with? trimmed "_L"))
               (update acc :left conj (subs trimmed 0 (- (count trimmed) 2)))

               (and (> (count trimmed) 2) (str/ends-with? trimmed "_R"))
               (update acc :right conj (subs trimmed 0 (- (count trimmed) 2)))

               :else acc)))
         {:left #{} :right #{}}
         layers)
        unpaired-left (map #(str % "_L") (set/difference left right))
        unpaired-right (map #(str % "_R") (set/difference right left))]
    (vec (sort (concat unpaired-left unpaired-right)))))

(defn- contains-any? [haystack needles]
  (boolean (some #(str/includes? haystack %) needles)))

(defn- init-group-counts []
  (into (sorted-map) (map (fn [g] [g 0]) canonical-groups)))

(defn lint-manifest
  "Lints a sequence of Live2D PSD layer maps ({:name :group :depth :width :height :opacity})
   and returns {:valid bool, :score 0..100, :errors [...], :warnings [...], :group-counts {...}}."
  [layers]
  (let [base-counts (init-group-counts)]
    (if (empty? layers)
      {:valid false
       :score 0
       :errors ["Layer manifest is empty"]
       :warnings []
       :group-counts base-counts}
      (let [initial {:errors []
                     :warnings []
                     :hygiene-warnings 0
                     :group-counts base-counts
                     :seen-names #{}
                     :dup-names #{}
                     :has-face-base false
                     :eye-count 0
                     :mouth-count 0
                     :hair-count 0
                     :has-hair-front false
                     :has-hair-back false
                     :body-count 0}
            state
            (reduce-kv
             (fn [st idx {:keys [name group depth width height opacity] :as layer}]
               (let [raw-name (if (string? name) name "")
                     trimmed-name (str/trim raw-name)
                     display-name (if (seq trimmed-name) trimmed-name (str "#" idx))
                     group-lc (if (string? group) (str/lower-case (str/trim group)) "")
                     depth-val (or depth 0)
                     width-val (or width 0)
                     height-val (or height 0)
                     ;; 1. Name checks
                     st (if (empty? trimmed-name)
                          (update st :errors conj
                                  (format "Layer #%d has an empty or whitespace-only name" idx))
                          (cond-> st
                            (not (valid-layer-name? raw-name))
                            (update :errors conj
                                    (format "Layer \"%s\" contains invalid characters or surrounding whitespace" display-name))

                            (or (= trimmed-name "_L") (= trimmed-name "_R"))
                            (update :errors conj
                                    (format "Symmetry layer \"%s\" is missing a base name before suffix" trimmed-name))

                            (contains? (:seen-names st) trimmed-name)
                            (update :dup-names conj trimmed-name)

                            true
                            (update :seen-names conj trimmed-name)))
                     ;; 2. Group checks
                     st (if (empty? group-lc)
                          (update st :errors conj
                                  (format "Layer \"%s\" has an empty part group" display-name))
                          (cond-> (update-in st [:group-counts group-lc] (fnil inc 0))
                            (not (contains? canonical-group-set group-lc))
                            (update :errors conj
                                    (format "Layer \"%s\" uses unknown part group \"%s\"" display-name group-lc))))
                     ;; 3. Hygiene checks
                     st (if (> depth-val max-nesting-depth)
                          (-> st
                              (update :warnings conj
                                      (format "Excessive nesting depth (%d > %d) on layer \"%s\""
                                              depth-val max-nesting-depth display-name))
                              (update :hygiene-warnings inc))
                          st)
                     st (cond
                          (not (valid-opacity? opacity))
                          (update st :errors conj
                                  (format "Out-of-range opacity (%s) on layer \"%s\" (expected 0.0..=1.0)"
                                          opacity display-name))

                          (zero? opacity)
                          (-> st
                              (update :warnings conj
                                      (format "Zero-opacity invisible layer: \"%s\"" display-name))
                              (update :hygiene-warnings inc))

                          :else st)
                     st (if (or (<= width-val 0) (<= height-val 0))
                          (-> st
                              (update :warnings conj
                                      (format "Zero-dimension layer (%dx%d): \"%s\""
                                              width-val height-val display-name))
                              (update :hygiene-warnings inc))
                          st)]
                 ;; 4. Essential rig layer coverage (visible layers only)
                 (if (and (visible-layer? layer) (seq trimmed-name))
                   (let [name-lc (str/lower-case trimmed-name)
                         is-hair (or (= group-lc "hair")
                                     (contains-any? name-lc ["hair" "bang" "ahoge" "ponytail"]))]
                     (cond-> st
                       (and (or (= group-lc "face") (= group-lc "head"))
                            (contains-any? name-lc ["face" "skin" "head_base"]))
                       (assoc :has-face-base true)

                       (or (= group-lc "eyes")
                           (contains-any? name-lc ["eye" "iris" "sclera" "pupil" "eyelash"]))
                       (update :eye-count inc)

                       (or (= group-lc "mouth")
                           (contains-any? name-lc ["mouth" "lip"]))
                       (update :mouth-count inc)

                       is-hair
                       (update :hair-count inc)

                       (and is-hair (contains-any? name-lc ["front" "bang" "side" "fringe"]))
                       (assoc :has-hair-front true)

                       (and is-hair (contains-any? name-lc ["back" "rear"]))
                       (assoc :has-hair-back true)

                       (or (= group-lc "body")
                           (contains-any? name-lc ["body" "torso" "neck" "chest" "outfit" "cloth"]))
                       (update :body-count inc)))
                   st)))
             initial
             (vec layers))
            dup-errors (mapv #(format "Duplicate layer name: \"%s\"" %)
                             (sort (:dup-names state)))
            sym-errors (mapv (fn [unpaired]
                               (let [counterpart (if (str/ends-with? unpaired "_L")
                                                   (str (subs unpaired 0 (- (count unpaired) 2)) "_R")
                                                   (str (subs unpaired 0 (- (count unpaired) 2)) "_L"))]
                                 (format "Unpaired symmetry layer: \"%s\" is missing matching \"%s\""
                                         unpaired counterpart)))
                             (find-unpaired-symmetry layers))
            all-errors (vec (concat (:errors state) dup-errors sym-errors))
            ;; 5. Coverage scoring
            [cov-score cov-warnings]
            (let [s (atom 0)
                  w (atom [])]
              (if (:has-face-base state)
                (swap! s + 20)
                (swap! w conj "Missing essential rig layer: face base (face/head group)"))
              (cond
                (zero? (:eye-count state))
                (swap! w conj "Missing essential rig layers: eyes")
                (= 1 (:eye-count state))
                (do (swap! s + 10)
                    (swap! w conj "Incomplete eye rig: provide paired _L/_R or open/closed/iris eye layers"))
                :else
                (swap! s + 20))
              (cond
                (zero? (:mouth-count state))
                (swap! w conj "Missing essential rig layers: mouth")
                (= 1 (:mouth-count state))
                (do (swap! s + 10)
                    (swap! w conj "Incomplete mouth rig: separate open/closed or upper/lower mouth layers recommended"))
                :else
                (swap! s + 20))
              (cond
                (zero? (:hair-count state))
                (swap! w conj "Missing essential rig layers: hair")
                (and (:has-hair-front state) (:has-hair-back state))
                (swap! s + 20)
                :else
                (do (swap! s + 10)
                    (swap! w conj "Incomplete hair rig: include both front and back hair layers for head-turn parallax")))
              (if (pos? (:body-count state))
                (swap! s + 20)
                (swap! w conj "Missing essential rig layer: body"))
              [@s @w])
            raw-score (- cov-score (* (count all-errors) 10) (* (:hygiene-warnings state) 3))
            final-score (max 0 (min 100 raw-score))]
        {:valid (empty? all-errors)
         :score final-score
         :errors all-errors
         :warnings (vec (concat (:warnings state) cov-warnings))
         :group-counts (:group-counts state)}))))

(defn rig-readiness-score
  "Computes the deterministic Live2D rig readiness score (0..100) for layers."
  [layers]
  (:score (lint-manifest layers)))
