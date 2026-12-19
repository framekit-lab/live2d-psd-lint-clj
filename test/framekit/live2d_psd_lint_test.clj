(ns framekit.live2d-psd-lint-test
  (:require [clojure.test :refer [deftest is testing]]
            [framekit.live2d-psd-lint :as lint]))

(def complete-manifest
  [{:name "Face_Base"    :group "face"        :depth 1 :width 1024 :height 1024 :opacity 1.0}
   {:name "Eye_White_L"  :group "eyes"        :depth 2 :width 240  :height 180  :opacity 1.0}
   {:name "Eye_White_R"  :group "eyes"        :depth 2 :width 240  :height 180  :opacity 1.0}
   {:name "Brow_L"       :group "face"        :depth 2 :width 160  :height 48   :opacity 1.0}
   {:name "Brow_R"       :group "face"        :depth 2 :width 160  :height 48   :opacity 1.0}
   {:name "Mouth_Open"   :group "mouth"       :depth 2 :width 180  :height 110  :opacity 1.0}
   {:name "Mouth_Closed" :group "mouth"       :depth 2 :width 180  :height 60   :opacity 1.0}
   {:name "Hair_Front"   :group "hair"        :depth 1 :width 1024 :height 900  :opacity 1.0}
   {:name "Hair_Back"    :group "hair"        :depth 1 :width 1024 :height 1280 :opacity 1.0}
   {:name "Body_Torso"   :group "body"        :depth 1 :width 1200 :height 1400 :opacity 1.0}
   {:name "Ribbon_Pin"   :group "accessories" :depth 2 :width 200  :height 150  :opacity 0.95}])

(deftest complete-manifest-test
  (testing "complete clean manifest is valid and scores 100"
    (let [report (lint/lint-manifest complete-manifest)]
      (is (true? (:valid report)))
      (is (= 100 (:score report)))
      (is (empty? (:errors report)))
      (is (empty? (:warnings report)))
      (is (= 2 (get-in report [:group-counts "eyes"]))))))

(deftest symmetry-and-hygiene-test
  (testing "unpaired symmetry, unknown group, duplicates, and hygiene warnings"
    (let [broken [{:name "Face_Base" :group "face"        :depth 1 :width 1024 :height 1024 :opacity 1.0}
                  {:name "Face_Base" :group "face"        :depth 1 :width 1024 :height 1024 :opacity 1.0}
                  {:name "Eye_L"     :group "eyes"        :depth 5 :width 240  :height 180  :opacity 1.0}
                  {:name "Bad/Name"  :group "unknown_grp" :depth 1 :width 0    :height 100  :opacity 0.0}]
          report (lint/lint-manifest broken)]
      (is (false? (:valid report)))
      (is (= ["Eye_L"] (lint/find-unpaired-symmetry broken)))
      (is (< (:score report) 50))
      (is (not (empty? (:errors report))))
      (is (not (empty? (:warnings report)))))))

(deftest empty-manifest-test
  (testing "empty manifest is invalid with score 0"
    (let [report (lint/lint-manifest [])]
      (is (false? (:valid report)))
      (is (= 0 (:score report))))))
