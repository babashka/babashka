[<img src="logo/babashka.svg" alt="Babashka" width="425px">](https://babashka.org)

[![CircleCI](https://circleci.com/gh/babashka/babashka/tree/master.svg?style=shield)](https://circleci.com/gh/babashka/babashka/tree/master)
[![project chat](https://img.shields.io/badge/slack-join_chat-brightgreen.svg)](https://app.slack.com/client/T03RZGPFR/CLX41ASCS)
[![Financial Contributors on Open Collective](https://opencollective.com/babashka/all/badge.svg?label=financial+contributors)](https://opencollective.com/babashka) [![Clojars Project](https://img.shields.io/clojars/v/babashka/babashka.svg)](https://clojars.org/babashka/babashka)
[![twitter](https://img.shields.io/badge/twitter-%23babashka-blue)](https://twitter.com/search?q=%23babashka&src=typed_query&f=live)
[![docs](https://img.shields.io/badge/website-docs-blue)](https://book.babashka.org)

> Life's too short to remember how to write Bash code. I feel liberated.
>
> -- [@laheadle](https://github.com/laheadle) on Clojurians Slack

## Introduction

Babashka is a native Clojure interpreter for scripting with fast startup. Its
main goal is to leverage Clojure in places where you would be using bash
otherwise.

As one user described it:

> I'm quite at home in Bash most of the time, but there's a substantial grey area of things that are too complicated to be simple in bash, but too simple to be worth writing a clj/s script for. Babashka really seems to hit the sweet spot for those cases.

### Goals

* **Fast starting** Clojure scripting alternative for JVM Clojure
* **Easy installation:** grab the self-contained binary and run. No JVM needed.
* **Familiar:** targeted at JVM Clojure users
* **Cross-platform:** supports Linux, macOS and Windows
* **Interop** with commonly used classes (`System`, `File`, `java.time.*`, `java.nio.*`)
* **Multi-threading** support (`pmap`, `future`)
* **Batteries included** (babashka.fs, babashka.process, babashka.cli, ...)

### Non-goals

* Provide a mixed Clojure/Bash DSL.
* Replace existing shells. Babashka is a tool you can use inside existing shells like bash and it is designed to play well with them. It does not aim to replace them.

## Quickstart

Install with the installer script:

``` shell
bash < <(curl -s https://raw.githubusercontent.com/babashka/babashka/master/install)
```

See [Installation](#installation) for other options.

Evaluate an expression:

``` shell
$ bb -e '(->> (fs/list-dir ".") (filter fs/directory?) (map str) sort)'
("./src" "./target")
```

Write a script:

``` clojure
#!/usr/bin/env bb

(require '[babashka.cli :as cli]
         '[babashka.fs :as fs])

(let [{:keys [ext]} (cli/parse-opts *command-line-args* {:spec {:ext {:default "clj"}}})]
  (doseq [f (fs/glob "." (str "**." ext))]
    (println (str f))))
```

``` shell
$ chmod +x find.clj
$ ./find.clj --ext md
README.md
src/b.md
```

Add dependencies and tasks in a `bb.edn` next to your scripts:

``` clojure
{:deps {medley/medley {:mvn/version "1.4.0"}}
 :tasks {:requires ([babashka.fs :as fs]
                    [medley.core :as m])
         clean {:doc "Remove build output"
                :task (fs/delete-tree "target")}
         ids {:doc "Index maps by id"
              :task (prn (m/index-by :id [{:id 1} {:id 2}]))}}}
```

``` shell
$ bb tasks
The following tasks are available:

clean  Remove build output
ids    Index maps by id
$ bb ids
{1 {:id 1}, 2 {:id 2}}
```

See [tasks](https://book.babashka.org/#tasks) in the babashka book for more.

## Installation

macOS and Linux with Homebrew:

``` shell
brew install borkdude/brew/babashka
```

Windows with [scoop](https://scoop.sh/):

``` shell
scoop bucket add scoop-clojure https://github.com/littleli/scoop-clojure
scoop bucket add extras
scoop install babashka
```

Any Linux or macOS system with the installer script:

``` shell
bash < <(curl -s https://raw.githubusercontent.com/babashka/babashka/master/install)
```

Binaries for all platforms are on [Github releases](https://github.com/babashka/babashka/releases).
See [doc/install.md](doc/install.md) for Nix, Arch, FreeBSD, asdf, mise, Docker, CI and the installer script options.

## Built-in libraries

Use these libraries without adding dependencies:

- Files and directories: `babashka.fs`
- Processes and shell commands: `babashka.process`
- Command line arguments: `babashka.cli`
- HTTP: `babashka.http-client`, `org.httpkit.server`
- Data formats: JSON, EDN, YAML, CSV, XML, Transit
- HTML: Jsoup, hiccup, selmer
- C libraries: `babashka.ffi`
- Builds and dependencies: `clojure.tools.build.api`, `clojure.tools.deps`
- Also: `clojure.core.async`, `clojure.test`, `clojure.spec.alpha`, rewrite-clj, timbre

See [built-in namespaces](https://book.babashka.org/#built-in-namespaces) for the full list.
Add other libraries to `:deps` in `bb.edn`. See [Compatible projects](doc/projects.md) for libraries known to work with babashka.

## Setting expectations

Babashka uses [SCI](https://github.com/borkdude/sci) for interpreting
Clojure. SCI implements a substantial subset of Clojure. Interpreting code is in
general not as performant as executing compiled code. If your script takes more
than a few seconds to run or has lots of loops, Clojure on the JVM may be a
better fit as the performance on JVM is going to outweigh its startup time
penalty.

### Status

Functionality regarding `clojure.core` and `java.lang` can be considered stable
and is unlikely to change. Changes may happen in other parts of babashka,
although we will try our best to prevent them. Always check the release notes or
[CHANGELOG.md](CHANGELOG.md) before upgrading.

### Differences with Clojure

Babashka is implemented using the [Small Clojure
Interpreter](https://github.com/borkdude/sci). This means that a snippet or
script is not compiled to JVM bytecode, but executed form by form by a runtime
which implements a substantial subset of Clojure. Babashka is compiled to
a native binary using [GraalVM](https://github.com/oracle/graal). It comes with
a selection of built-in namespaces and functions from Clojure and other useful
libraries. The data types (numbers, strings, persistent collections) are the
same. Multi-threading is supported (`pmap`, `future`).

Differences with Clojure:

- A pre-selected set of Java classes are supported. You cannot add Java classes
  at runtime.

- Interpretation comes with overhead. Therefore loops are slower than in Clojure
  on the JVM. In general interpretation yields slower programs than compiled
  programs.

- No `definterface` and unboxed math.

- `deftype` and `defrecord` implement protocols, `Object` and a few Clojure
  interfaces such as `IDeref`, but not arbitrary Java interfaces.

- `defprotocol` and `defrecord` are implemented using multimethods and regular
  maps. Ostensibly they work the same, but under the hood there are no Java
  classes that correspond to them.

- Currently `reify` works only for one class at a time

- The `clojure.core.async/go` macro runs its body on a virtual thread. More info
  [here](https://book.babashka.org/#core_async).

## Learn more

- The [babashka book](https://book.babashka.org) contains detailed information
  about how to get the most out of babashka scripting.
- [Babashka Babooka](https://www.braveclojure.com/quests/babooka/) by Daniel
  Higginbotham.
- [Examples](examples/README.md) of scripts.
- [Pods](https://github.com/babashka/pods) are programs that can be used as a
  Clojure library by babashka. See the [pod
  registry](https://github.com/babashka/pod-registry).
- [News](doc/news.md) and [articles, podcasts and videos](doc/articles.md).
- Try babashka online with Nextjournal's [notebook
  environment](http://nextjournal.com/try/babashka?cm6=1).

To get an overview of babashka, you can watch this talk ([slides](https://speakerdeck.com/borkdude/babashka-and-the-small-clojure-interpreter-at-clojured-2020)):

[![Babashka at ClojureD 2020](https://img.youtube.com/vi/Nw8aN-nrdEk/0.jpg)](https://www.youtube.com/watch?v=Nw8aN-nrdEk)

### Agent skills

Install the [babashka skill](https://github.com/babashka/skills) to tell coding
agents what babashka includes. In Claude Code:

```text
/plugin marketplace add babashka/skills
/plugin install babashka@babashka
```

## Environment variables

- `BABASHKA_REPL_HISTORY`: location of the REPL history, `~/.bb_repl_history`
  by default. It accepts a file path or a directory, in which case
  `bb_repl_history` is written inside it.
- `BABASHKA_DISABLE_SIGNAL_HANDLERS`: set to `true` to disable handling of
  SIGINT and SIGPIPE, for example on AWS Lambda, which does not support signals.

## Badges

[![bb compatible](/logo/badge.svg)](https://book.babashka.org#badges)
The babashka compatible badge indicates that a library can be used as babashka dependency.

[![bb built-in](/logo/built-in-badge.svg)](https://book.babashka.org#badges)
The babashka built-in badge means that a library has been built directly into babashka and requires no extra dependencies to use it.

See [the babashka book for details](https://book.babashka.org#badges).

## Babashka users

See [companies](doc/companies.md) for a list of companies using babashka.

Are you using babashka in your company or personal projects? Let us know
[here](https://github.com/babashka/babashka/discussions/1026).

## Support :heart:

You can support this project via [Github
Sponsors](https://github.com/sponsors/borkdude),
[OpenCollective](https://opencollective.com/babashka),
[Ko-fi](https://ko-fi.com/borkdude) or indirectly via [Clojurists
Together](https://www.clojuriststogether.org/).

<details>

<summary>Top sponsors</summary>

- [Roam Research](https://roamresearch.com/)
- [Nextjournal](https://nextjournal.com/)
- [Clojurists Together](https://www.clojuriststogether.org/)
- [Nubank](https://nubank.com.br/)
- [Health Samurai](https://www.health-samurai.io/)
- [Metabase](https://www.metabase.com/)
- [Singlewire Software](https://www.singlewire.com/)
- [Biotz](https://www.biotz.io/)
- [Multiply](https://multiply.co/)

</details>

## Swag

- [t-shirt](https://www.etsy.com/listing/1241766068/babashka-clj-kondo-nbb-shirt)

## [Building babashka](doc/build.md)

## [Developing Babashka](doc/dev.md)

## Including new libraries or classes

Before new libraries or classes go into the standardly distributed babashka
binary, these evaluation criteria are considered:

- The library or class is useful for general purpose scripting.
- Adding the library or class would make babashka more compatible with Clojure
  libraries relevant to scripting.
- The library cannot be interpreted by with babashka using `--classpath`.
- The functionality can't be met by shelling out to another CLI or can't be
  written as a small layer over an existing CLI (like `babashka.curl`) instead.
- The library cannot be implemented as a
  [pod](https://github.com/babashka/babashka.pods).

If not all of the criteria are met, but adding a feature is still useful to a
particular company or niche, adding it behind a feature flag is still a
possibility. This is currently the case for `next.jdbc` and the `PostgresQL` and
`HSQLDB` database drivers. Companies interested in these features can compile an
instance of babashka for their internal use. Companies are also free to make
forks of babashka and include their own internal libraries. If their customized
babashka is interesting to share with the world, they are free to distribute it
using a different binary name (like `bb-sql`, `bb-docker`, `bb-yourcompany`,
etc.). See the [feature flag documentation](doc/build.md#feature-flags) and the
implementation of the existing feature flags ([example
commit](https://github.com/babashka/babashka/commit/02c7c51ad4b2b1ab9aa95c26a74448b138fe6659)).

## Related projects

- [nbb](https://github.com/babashka/nbb): babashka for Node.js
- [scittle](https://github.com/babashka/scittle): SCI in the browser
- [joyride](https://github.com/BetterThanTomorrow/joyride): scripting VS Code with Clojure
- [planck](https://planck-repl.org/)
- [joker](https://github.com/candid82/joker)

## Contributors

Thanks to all the people that contributed to babashka:

- [CircleCI](https://circleci.com/) for CI and additional support
- [Nikita Prokopov](https://github.com/tonsky) for the logo
- [Contributors](https://github.com/babashka/babashka/graphs/contributors) and
  other users posting issues with bug reports and ideas

## License

Copyright (c) 2019-2026 Michiel Borkent

Distributed under the EPL License. See LICENSE.

This project contains code from:
- Clojure, which is licensed under the same EPL License.
