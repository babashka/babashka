#!/usr/bin/env bb

(require '[babashka.process :as p])

(defn grep [input pattern]
  (p/shell {:in input :continue true} "grep" pattern)
  nil)

(grep "hello\nbye\n" "bye")
