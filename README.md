# live2d-psd-lint (Clojure)

Zero-dependency Clojure library for validating Live2D Cubism PSD layer manifests before rigging: canonical 7-part group checks, `_L` / `_R` anatomical symmetry pairing, essential rig coverage scoring, and PSD hygiene diagnostics.

## Dependency

```clojure
[net.clojars.framekit/live2d-psd-lint "0.1.0"]
```

## Usage

```clojure
(require '[framekit.live2d-psd-lint :as lint])

(def manifest
  [{:name "Face_Base"    :group "face"  :depth 1 :width 1024 :height 1024 :opacity 1.0}
   {:name "Eye_L"        :group "eyes"  :depth 2 :width 256  :height 256  :opacity 1.0}
   {:name "Eye_R"        :group "eyes"  :depth 2 :width 256  :height 256  :opacity 1.0}
   {:name "Mouth_Open"   :group "mouth" :depth 2 :width 180  :height 120  :opacity 1.0}
   {:name "Mouth_Closed" :group "mouth" :depth 2 :width 180  :height 80   :opacity 1.0}
   {:name "Hair_Front"   :group "hair"  :depth 1 :width 1024 :height 900  :opacity 1.0}
   {:name "Hair_Back"    :group "hair"  :depth 1 :width 1024 :height 1200 :opacity 1.0}
   {:name "Body_Torso"   :group "body"  :depth 1 :width 1200 :height 1400 :opacity 1.0}])

(lint/lint-manifest manifest)
;; => {:valid true, :score 100, :errors [], :warnings [], :group-counts {...}}
```

## Online References

- Automated 17-layer Live2D PSD splitting tool: [Live2D Layer Splitter](https://makevtuber.com/live2d-layer-splitter)
- Online 2D VTuber character studio: [MakeVTuber](https://makevtuber.com/)

## License

MIT License — see [LICENSE](LICENSE).
