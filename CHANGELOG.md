# Changelog

For a list of breaking changes, check [here](#breaking-changes).

A preview of the next release can be installed from
[babashka-dev-builds](https://github.com/babashka/babashka-dev-builds).

[Babashka](https://github.com/babashka/babashka): Native, fast starting Clojure interpreter for scripting

Thanks to all [sponsors](https://github.com/sponsors/borkdude) who make this work possible.

<!-- Dev checklist: -->

<!-- - [ ] check for new releases of the artifacts in script/vendored.edn -->
<!-- - [ ] bump each with bb script/vendor_bundled_sources.clj <lib> <version> -->
<!-- - [ ] check that the MIMA version tools.deps depends on still uses Maven 3.10.3 and resolver 2.0.27 -->
<!-- - [ ] after a GraalVM bump: check if -H:DisableIntrinsics=Math.cbrt in native-image.properties can go (#2334) -->

## Unreleased

- Support `proxy` of `java.net.Socket` and `javax.net.ssl.SSLSocketFactory`
- Fix `instance?` with an imported `clojure.core.async.impl.protocols.ReadPort`, which returned `false` for every channel
- Bump `process` to `0.6.27`
- Fix calling methods on the `JarURLConnection`, `JarFile` and `JarEntry` of a `jar:` URL
- Add `java.security.Key`
- Speed up positional record construction, about 4.9x ([babashka/sci#1182](https://github.com/babashka/sci/pull/1182))
- Speed up entering a `loop`, 2x to 2.5x ([babashka/sci#1183](https://github.com/babashka/sci/pull/1183))
- Release the head of a lazy seq while a `loop` walks it ([babashka/sci#1183](https://github.com/babashka/sci/pull/1183))
- Fix `Shutdown in progress` exception when calling `shell`, or `process` and `pipeline` with `:shutdown`, in a JVM shutdown hook ([babashka/process#202](https://github.com/babashka/process/pull/202))
- Call the `:shutdown` function of a `pipeline` process when the process ends ([babashka/process#202](https://github.com/babashka/process/pull/202))
- A `babashka.ffi` binding with an atom or var as `:library` uses the new library after the value changes ([babashka/ffi#81](https://github.com/babashka/ffi/pull/81))
- [#2334](https://github.com/babashka/babashka/issues/2334): fix `Fatal error: No reference map information found` on amd64 when a GC runs during `clojure.math/cbrt` or jline `Colors`
- Bump GraalVM to `25.6.5.1`. The macOS amd64 binary stays on `25.0.1`, the last version Oracle ships for that platform
- The GraalVM bump removes five root certificates, except on macOS amd64: emSign Root CA G1 and G2, emSign ECC Root CA G3, AAA Certificate Services and LuxTrust Global Root
- Fix a segfault when creating a `babashka.ffi` callback on Linux aarch64 with a recent CPU
- Bump `tools.deps` to `0.33.1664`
- Dep resolution improvements
  - <details>
    <summary>Details:</summary>

    - The POM of a dependency no longer reads environment variables, or system properties outside `java.*`, `os.*` and `maven.*`, except `revision`, `changelist`, `sha1` and the separators
    - Ignore profiles activated by a file in the POM of a dependency
    - Set the system property `maven.model.dependencyInterpolation.full` to `true` to restore both
    - Ignore a repository declared in a POM if its id is already configured
    - Reject a Maven coordinate that is `..` or contains `/`, `\` or `:`, and a group with an empty segment such as `a..b`
    - The error for a missing dependency names every repository that was tried
    - Download a cached dependency again if it came from a repository that is not configured, or that has `:releases` or `:snapshots` disabled for its version
    - Do not use a cached dependency that came from a repository if none is configured, such as with `:root nil` in `create-basis`
    - The bb resolver also retries HTTP 502 and HTTP 504. The system properties are now named `aether.transport.http.retryHandler.*`
    - Support `aliases` of a `server` in `settings.xml`
    - Version ranges and `LATEST` use the less frequent `:update` policy of `:releases` and `:snapshots`. Set the system property `aether.remoteRepositoryManager.natureMergeWeakestUpdatePolicy` to `true` to use the more frequent one
    - Version ranges and `LATEST` use the stricter `:checksum` policy of `:releases` and `:snapshots`. Set the system property `aether.remoteRepositoryManager.natureMergeWeakestChecksumPolicy` to `true` to use the more lenient one
    - A repository no longer weakens the `:checksum` policy of an earlier repository behind the same mirror. Set the system property `aether.remoteRepositoryManager.rawRepositoryChecksumPolicyDowngrade` to `true` to allow it
    - Ignore a `.sha1` or `.md5` file if its first line does not end within 8192 characters
    - Verify a download against the `x-amz-meta-checksum-sha1` and `x-amz-meta-checksum-md5` response headers
    - A sha1 in the `ETag` response header takes precedence over `x-checksum-sha1`
    - Do not send the `httpHeaders` of a `server` in `settings.xml` to another host or port after a redirect. Set the system property `aether.transport.http.originScopedHeaders` to `false` to send them
    - Replace characters such as `:` and `/` of a repository id in the file name of cached version metadata
    - Do not use a cached dependency if its path on disk differs in case from the coordinate. Set the system property `aether.lrm.enhanced.verifyRealPath` to `false` to use it
    - The expressions `${project.build.sourceEncoding}`, `${project.reporting.outputEncoding}` and `${project.build.outputTimestamp}` have a default value in every POM
    - Support the system properties `maven.user.settings` and `maven.user.conf` for the location of `settings.xml`
    - Reject a `:local/root` with a POM that declares a dependency or plugin twice, has a version such as `1SNAPSHOT` or `1:2`, has a parent with a `relativePath` such as `g:a:1`, or has a repository id `local` or one with a character such as `:`
    - Fix HTTP 407 from a proxy with a password when `add-deps` runs after an HTTP request
    - Resolving dependencies through a proxy with a password no longer sets the `jdk.http.auth.tunneling.disabledSchemes` system property
    - Send a wrong proxy password once instead of 16 times when downloading a dependency, and include the HTTP 407 in the error
    - Do not send the proxy password to an `http://` repository that answers HTTP 401

    </details>

### News

- [Instaparse](https://github.com/Engelberg/instaparse) 1.5.2 is now bb-compatible, and with it [compojure](https://github.com/weavejester/compojure) 1.8.0
- The first Clojars release of [babashka.sqlite](https://github.com/babashka/babashka.sqlite): use SQLite from babashka and JVM Clojure through `babashka.ffi`
- The first Clojars release of [babashka/filewatcher](https://github.com/babashka/filewatcher): watch files for changes from babashka and JVM Clojure through `babashka.ffi`
- Exciting new bb-compatible library [ol.vips](https://docs.outskirtslabs.com/ol.vips/next/babashka) for image processing with libvips
- Howard Lewis Ship gave a great testimonial for bb in his [2026 year in review](https://dev.to/hlship/2026-year-in-review-3abi)
- [reitit](https://github.com/metosin/reitit) (`reitit-core` and `reitit-ring` on master) and [dirigo](https://codeberg.org/enqueue/dirigo) are now tested with bb

## 1.13.232 (2026-12-16)

- Add `bb repl --connect [addr] -e <expr>` to evaluate an expression on an nREPL server and exit
- Add [babashka/skills](https://github.com/babashka/skills), an agent skill for babashka
- Speed up the interpreter, up to 2.4x on arithmetic loops, up to 2.3x on building maps and up to 1.4x on fn calls ([babashka/sci#1171](https://github.com/babashka/sci/pull/1171) to [#1181](https://github.com/babashka/sci/pull/1181))
- Include the index and the array length in the message of an out-of-bounds `aget` ([babashka/sci#1174](https://github.com/babashka/sci/pull/1174))
- [#2316](https://github.com/babashka/babashka/issues/2316): on Windows, `*file*` of a namespace required from a directory is `C:\a\b.clj`, not `/C:/a/b.clj`
- [#2318](https://github.com/babashka/babashka/issues/2318): send a settings.xml password as written if it does not decrypt, such as an unset `${env.NAME}`
- Bump `tools.deps` to `0.33.1655`, `tools.deps.edn` to `0.11.67`, `http-kit` to `2.9.0`, `http-client` to `0.4.27` and `fs` to `0.5.35`

## 1.13.231 (2026-12-07)

### Highlights

- Compatibility with [flex](https://github.com/lilactown/flex), a reactive signals library
- Speed up arithmetic on longs (about 1.5x), map literals (about 6x) and `swap!` with extra args (about 3.5x)
- `deftype` can implement `IFn` and `IRef`, and `set!` works on its mutable fields
- Compiler errors that match Clojure for `recur` outside tail position and invalid fn arities
- Upgrades: Clojure `1.12.8`, `jline` `4.7.1`, `http-kit` `2.9.0-RC1`

### Performance

- Speed up arithmetic and comparisons on longs, about 1.5x on arithmetic loops ([babashka/sci#1166](https://github.com/babashka/sci/pull/1166))
- Speed up map literals with non-constant keys or values, about 6x ([babashka/sci#1149](https://github.com/babashka/sci/pull/1149))
- Speed up `swap!` and `swap-vals!` with extra args, about 3.5x ([babashka/sci#1150](https://github.com/babashka/sci/pull/1150))

### deftype, defrecord and reify

- `deftype` can implement `clojure.lang.IFn` ([babashka/sci#1158](https://github.com/babashka/sci/pull/1158))
- `deftype`, `defrecord` and `reify` can implement `clojure.lang.IRef`, for `add-watch` and `set-validator!` ([babashka/sci#1164](https://github.com/babashka/sci/pull/1164))
- `(set! (.-x this) v)` works on a mutable field, and the new value is used afterwards ([babashka/sci#1159](https://github.com/babashka/sci/pull/1159), [babashka/sci#1161](https://github.com/babashka/sci/pull/1161))
- Calling a `deftype` or `defrecord` without `IFn` throws `ClassCastException` ([babashka/sci#1162](https://github.com/babashka/sci/pull/1162))
- `swap!` with 3 or more extra args works on an `IAtom` implementation ([babashka/sci#1160](https://github.com/babashka/sci/issues/1160))
- `recur` in a method takes the parameters after `this` ([babashka/sci#1146](https://github.com/babashka/sci/pull/1146))

### Compiler errors that match Clojure

- `recur` outside tail position throws "Can only recur from tail position" ([babashka/sci#1153](https://github.com/babashka/sci/pull/1153), [babashka/sci#1154](https://github.com/babashka/sci/pull/1154))
- Invalid fn arities throw Clojure's errors, e.g. two overloads with the same arity ([babashka/sci#1155](https://github.com/babashka/sci/pull/1155), [babashka/sci#1156](https://github.com/babashka/sci/pull/1156))

### Interop

- Fall back to the runtime class if the hinted class lacks the member, e.g. `(.getMessage ^Object e)` ([babashka/sci#1165](https://github.com/babashka/sci/pull/1165))
- Allow a type hint such as `^clojure.lang.IDeref` ([babashka/sci#1152](https://github.com/babashka/sci/pull/1152))
- `(.removeIf coll #{1 2})` and similar throw `ClassCastException` if the fn returns a non-boolean ([CLJ-2997](https://clojure.atlassian.net/browse/CLJ-2997))
- [#2304](https://github.com/babashka/babashka/issues/2304): `into-array` throws on mixed element types such as `["a" 1]`

### Other fixes

- Compatibility with [flex](https://github.com/lilactown/flex)
- [#2306](https://github.com/babashka/babashka/issues/2306): a var defined after a reader tag such as `#dbg`, or inside `#?`, gets the line of its form
- `recur` in `lazy-seq` takes no args and reruns the body ([babashka/sci#1145](https://github.com/babashka/sci/issues/1145))
- Fix `lazy-seq` in a recurring `loop` or fn reading the locals of a later iteration

### Dependencies

- Bump `process` to `0.6.26`
- Bump `edamame` to `1.6.45`
- Bump `jline` to `4.7.1`
- Bump `http-kit` to `2.9.0-RC1`
- Bump Clojure to `1.12.8`

## 1.13.230 (2026-11-19)

### Highlights

- [Performance](https://github.com/babashka/babashka/blob/master/CHANGELOG.md#performance): speed up `try` with `catch` (about 4x), calls to multi-arity fns (about 20%) and interpreted fns (about 8%), 0.6 MB off the binary
- [nREPL](https://github.com/babashka/babashka/blob/master/CHANGELOG.md#nrepl): the CIDER ops come from cider-nrepl's own middleware stack, which adds `apropos`, `macroexpand`, `ns-*`, `spec-*` and more ([@bbatsov](https://github.com/bbatsov))
- [Dependencies](https://github.com/babashka/babashka/blob/master/CHANGELOG.md#dependencies): Clojure `1.12.7`, `cider-nrepl` `0.64.0`, `jline` `4.6.0`
- [Enhancements / fixes](https://github.com/babashka/babashka/blob/master/CHANGELOG.md#enhancements--fixes) to printing, namespaces, the REPL and thread bindings

### Performance

- Speed up calls to multi-arity fns (about 20%)
- Speed up `try` with `catch` (about 4x)
- Speed up calls to interpreted fns (about 8%)
- Binary is 0.6 MB smaller

### nREPL

- The CIDER ops come from cider-nrepl's own middleware stack, which adds `apropos`, `macroexpand`, `ns-*`, `resolve-missing`, `resource`, `spec-*`, `toggle-trace-*`, `profile-*`, `undef`, `classify-symbols` and `complete-doc` ([#1851](https://github.com/babashka/babashka/issues/1851), [@bbatsov](https://github.com/bbatsov))
- `cider/apropos` finds special forms and searches their docs ([#2287](https://github.com/babashka/babashka/issues/2287))
- `cider/resolve-missing` offers every class bb has, such as `java.time.Instant` for `Instant/now` ([#2287](https://github.com/babashka/babashka/issues/2287))
- `info` answers for a namespace's name or alias with its doc and file ([#2270](https://github.com/babashka/babashka/issues/2270))
- `info` and `eldoc` without `ns` resolve vars and Java classes in the session's namespace ([#2270](https://github.com/babashka/babashka/issues/2270))
- Test ops send test output under their own message id ([#2265](https://github.com/babashka/babashka/issues/2265))

### Enhancements / fixes

- `print-method`, `print-dup` and `clojure.pprint/write` use print vars such as `*print-length*` and `*print-level*` from `binding`, and `clojure.pprint/pprint` uses `*print-level*` ([#2274](https://github.com/babashka/babashka/issues/2274))
- `ns-refers` and `ns-map` leave out names removed by `ns-unmap` or `:refer-clojure :exclude` ([babashka/sci#1135](https://github.com/babashka/sci/issues/1135), [babashka/sci#1136](https://github.com/babashka/sci/issues/1136))
- An excluded or unmapped `clojure.core` macro such as `fn` throws `Unable to resolve symbol` instead of `No matching clause`
- `clojure.lang.Var/pushThreadBindings`, `popThreadBindings` and `getThreadBindings` work on sci vars
- `defrecord`, `deftype` and `reify` accept `clojure.lang.IBlockingDeref` ([#2277](https://github.com/babashka/babashka/issues/2277))
- The REPL shows `C-x C-d` docs and eldoc again ([#2260](https://github.com/babashka/babashka/issues/2260))
- Fix a 30 MB binary size increase from the REPL tail tip highlighter

### Dependencies

- Bump Clojure to `1.12.7`
- Bump `cider-nrepl` to `0.64.0`
- Bump `orchard` to `0.48.0`
- Bump `jsoup` to `1.24.1`
- Bump `cheshire` to `6.2.1`
- Bump `jline` to `4.6.0`
- Bump `babashka.ffi` to `0.1.3`

## 1.13.229 (2026-10-27)

- Bump `org.babashka/cli` to `0.12.92`
- Bump `org.flatland/ordered` to `1.16.13`
- The bb resolver retries HTTP 429, HTTP 503 and dropped connections, configured by the `aether.connector.http.retryHandler.*` system properties
- The bb resolver no longer fails a version range on Windows when two threads fetch one `maven-metadata.xml` at once

## 1.13.228 (2026-10-25)

- Block the keys of the compromised eMudhra intermediates, so re-encoded certificates are rejected too
- The bb resolver sends proxy credentials on HTTPS `CONNECT` tunnels ([#2253](https://github.com/babashka/babashka/issues/2253))
- Bump `http-client` to `0.4.26`

## 1.13.227 (2026-10-23)

- Block the certificates of the eMudhra intermediate CA compromise ([@stathissideris](https://github.com/stathissideris))
- Bump `nrepl` to `1.8.0` and `orchard` to `0.45.0`
- nREPL: `info` and `eldoc` cover special forms and Java classes and members, and return `added`, `deprecated`, `macro`, `:line` and `:column` ([#2209](https://github.com/babashka/babashka/issues/2209), [#2236](https://github.com/babashka/babashka/issues/2236), [#2238](https://github.com/babashka/babashka/issues/2238))
- nREPL: completion matches by prefix and types its candidates ([#2237](https://github.com/babashka/babashka/issues/2237))
- nREPL: answer the CIDER ops under their `cider/` names, add ClojureDocs examples, `inspect-last-exception` and the cider-nrepl inspector and stacktrace ops ([#2211](https://github.com/babashka/babashka/issues/2211), [#2229](https://github.com/babashka/babashka/issues/2229))
- nREPL: the test ops report progress and `=` diffs, support `test-all`, `:project?` and `:load-project-ns?`, and no longer hang or kill the session on an error ([#2201](https://github.com/babashka/babashka/issues/2201), [#2206](https://github.com/babashka/babashka/issues/2206), [#2207](https://github.com/babashka/babashka/issues/2207))
- nREPL: fix a session after its client disconnects, a message without an op, `with-session-classloader` and a `SocketException` on disconnect ([#2210](https://github.com/babashka/babashka/issues/2210), [#2227](https://github.com/babashka/babashka/issues/2227), [#2230](https://github.com/babashka/babashka/issues/2230), [#2234](https://github.com/babashka/babashka/issues/2234))
- `*input*` exists only while bb runs an expression or a script ([#2235](https://github.com/babashka/babashka/issues/2235))
- `doc` on `&`, `catch` and `finally` prints the docs of `fn` and `try`
- `is` reports the file of the test, and a failing `=` reports the actual value ([#2208](https://github.com/babashka/babashka/issues/2208))
- `with-out-str` and `binding` of `*err*` capture the output of `babashka.cli/dispatch` ([#2193](https://github.com/babashka/babashka/issues/2193))
- `source-fn` warns if resolving bb's dependencies fails, and retries on the next call ([#2220](https://github.com/babashka/babashka/issues/2220))
- Fix loading a `clojure.tools.deps.*` or `clojure.tools.gitlibs.*` namespace that bb does not bundle, such as `clojure.tools.deps.config`
- Add `java.nio.file.FileSystemLoopException`, `java.util.RandomAccess`, `jdk.net.ExtendedSocketOptions`, `org.jline.utils.Status` and `getAddress` on `Inet4Address` and `Inet6Address`, and allow `reify` of `CompletingParsedLine` and `proxy` of `APersistentMap` with `AutoCloseable` ([#2006](https://github.com/babashka/babashka/issues/2006), [#2203](https://github.com/babashka/babashka/issues/2203), [#2218](https://github.com/babashka/babashka/issues/2218), [#2219](https://github.com/babashka/babashka/issues/2219))
- Bump `nextjournal.markdown` to `0.7.232`
- The macOS amd64 binary requires macOS 11.0 or later

## 1.13.226 (2026-10-11)

- Fix `clojure.lang.RT/baseLoader` and the context classloader returning `nil` in nREPL sessions
- Bump jline to `4.4.7`
- Support the `[opts stream]` arity of `read+string`
- Add the CIDER debugger to the nREPL server: `#dbg`, `#break`, `C-u C-M-x` and the step commands
- Add CIDER's track-state to the nREPL server: font-lock of loaded vars and the box around instrumented functions
- Fix the cider-nrepl version mismatch warning on `cider-connect-clj`
- Allow constructing `ThreadDeath`
- SCI: a macro var in call position expands, as in `(eval (list #'when true 1))`
- SCI: fix stack overflow in `clojure.walk/macroexpand-all` on a `reify` form
- SCI: `import` expands to `clojure.core/import*`
- SCI: fix the location of a top-level symbol followed by a newline or the end of input
- SCI: `for`, `if-let`, `when-let`, `if-some`, `when-some`, `when-first` and `condp` name their internal locals with `__`
- SCI: `instance?` on a protocol is `false` for a type the protocol is only extended to, such as `nil`
- SCI: `ns-aliases` keeps the alias of a removed namespace
- SCI: a var created by `intern` has the unqualified symbol
- SCI: `ns-map` is 6x faster and `ns-refers` 60x
- Add `babashka.deps.maven` with `find-versions`, `with-repository-credentials`, `active-proxy` and `model-repos`
- Fix version ranges under a disabled `:releases` or `:snapshots` policy, the order of POM profile repositories and `settings.xml` proxies without a port

## 1.13.225 (2026-09-28)

- [#2170](https://github.com/babashka/babashka/issues/2170): Read the docstring and `:org.babashka/cli` metadata of a var as `:exec-fn` or `:fn` in a task `:cmd` tree
- [#2170](https://github.com/babashka/babashka/issues/2170): A `:doc` in a task handler's `:org.babashka/cli` metadata takes precedence over its docstring
- Run `BABASHKA_PRELOADS` before resolving `bb.edn` dependencies
- Add `org.jline.terminal.Terminal$Signal` and allow `reify` of `org.jline.terminal.Terminal$SignalHandler`
- Add `org.jsoup.nodes.Document$OutputSettings`
- Bump jline to `4.4.6`
- Bump rewrite-clj to `1.3.58`

## 1.13.224 (2026-09-23)

- Bundle `clojure.data.json`
- [#2162](https://github.com/babashka/babashka/issues/2162): Fix `clojure.datafy/datafy` on a namespace
- Bump `babashka.ffi` to `0.1.2`
- Bump jline to `4.4.5`
- Dep resolution improvements
  - <details>
    <summary>Details:</summary>

    - Ignore an empty `<version/>` element in `maven-metadata-local.xml` when listing an artifact's versions
    - Resolve a locally installed `-SNAPSHOT` version when a repository cannot be reached
    - Record metadata update checks in `resolver-status.properties`
    - Read versions from a snapshots-only repository for `LATEST` and for version ranges
    - Verify the checksum of `maven-metadata.xml` under the repository checksum policy
    - Check metadata for updates once per session
    - Merge the policies of repositories behind one mirror
    - Write the published `.sha1` or `.md5` next to a downloaded file in the local repository
    - Download a file once more after a checksum mismatch
    - Verify a download against the `x-checksum-sha1` or `x-checksum-md5` response header if the repository sends one
    - Verify against `.md5` if the request for `.sha1` fails
    - Key the session cache of an artifact's versions by its repositories
    - Fix `IllegalStateException: Recursive update` when listing an artifact's versions

    </details>

## 1.13.223 (2026-09-15)

- [#2151](https://github.com/babashka/babashka/issues/2151): An `:exec-fn` task in the `:depends` of a task with a `:task` body runs, with its own `:exec-args` and spec defaults
- Dep resolution improvements
  - <details>
    <summary>Details:</summary>

    - [#2152](https://github.com/babashka/babashka/issues/2152): Read POMs, `settings.xml` and repository metadata without XML namespaces, as Maven does, so an element such as `<Xlint:-unchecked/>` no longer fails resolution
    - Resolve a timestamped snapshot version, such as `1.0-20240101.123456-3`, to that build instead of the newest one
    - Resolve `${project.name}` and `${parent.artifactId}` in a POM
    - Report a missing artifact with the same message as the Clojure CLI
    - Resolve locally installed `-SNAPSHOT` artifacts and pick the snapshot build with the newest metadata, including the local repository's, as Maven does
    - Write `maven-metadata-local.xml` in the version directory when `install` installs a `-SNAPSHOT` version
    - Download to a unique temp file and lock `_remote.repositories`, so parallel resolves and processes sharing `~/.m2` do not corrupt downloads or lose entries
    - Resolve a POM's parent and BOM imports from `http:` repositories the POM declares, as the Clojure CLI does
    - Reuse a file cached from an unlisted repository only if it is also available from a listed repository
    - Send the HTTP headers configured for a server in `settings.xml`, such as a GitLab `Private-Token`
    - Ignore `<localRepository>` in `settings.xml`, as the Clojure CLI does, and use `:mvn/local-repo` or `~/.m2/repository`
    - Report property, parent or BOM import cycles in POMs with Maven's message and resolve the artifact without its dependencies
    - Report missing `groupId`, `artifactId` or `version` in a POM's parent declaration with Maven's message and resolve the artifact without its dependencies
    - Resolve parent version ranges, such as `<version>[0.3.0,1)</version>`, to the highest matching version listed by the repositories
    - Reject parent POMs selected by a version range if their version is missing or contains an expression such as `${project.version}`, with Maven's `Version must be a constant` message
    - Include versions from the local repository's `maven-metadata-local.xml` when resolving version ranges, `RELEASE` and `LATEST`
    - Parse booleans in POMs, `settings.xml` and repository metadata regardless of case, such as `<optional>TRUE</optional>`
    - Give POM properties precedence over unprefixed model expressions such as `${version}`
    - Read POMs with a byte order mark or HTML character entities
    - Resolve artifacts without their dependencies when their POM is missing or cannot be parsed
    - Include dependencies even when their `dependencyManagement` entry is marked `optional`
    - Resolve local parent POM paths relative to the declaring POM, so `:local/root` projects with more than two POM levels resolve without the JVM

    </details>

## 1.13.222 (2026-09-14)

Read the release blog post [here](https://blog.michielborkent.nl/babashka-1.13.222.html).

- Fix `No :mvn/version specified` when resolving dependencies on Jetty ee9 and ee10 caused by cached POMs sharing dependency management across versions
- `bb nrepl-server` writes `.nrepl-port` on start and removes it on exit, so `bb repl --connect` finds the server without an address
- Bump `org.babashka/cli` to `0.12.91`

## 1.13.221 (2026-09-14)

- Resolve dependencies without a JVM by default. Set `:deps-resolver :jvm` in `bb.edn` or the `add-deps` map, or `BABASHKA_DEPS_RESOLVER=jvm`, to use Java as before
- Make `clojure.tools.deps` and its script namespaces, including `clojure.tools.deps.script.make-classpath2`, available to scripts
- Bundle `clojure.tools.build.api`, with patched `install` and `javac` for babashka. A tools.build dependency on the classpath takes precedence and runs from source
- Add `bb repl --connect [addr]` to connect to an nREPL server with completion, eldoc, documentation lookup and Ctrl-C interruption. Accepts `host:port`, a port or `unix://path`. Reads `.nrepl-port` by default.
- Run nREPL 1.7.0 from bundled source. Make `nrepl.core`, `nrepl.server`, `nrepl.transport`, `nrepl.middleware` and `nrepl.misc` available to scripts
- Bind the nREPL server to `127.0.0.1` by default instead of `0.0.0.0`. Use `bb --nrepl-server 0.0.0.0:1667` in Docker
- Replace the `:xform` option of `babashka.nrepl.server/start-server!` with `:middleware`, accepting middleware vars with nREPL descriptors. See [examples/nrepl_middleware.clj](examples/nrepl_middleware.clj)
- Bundle nREPL ops for the CIDER inspector, test runner (`C-c C-t`) and `cider-version`
- Add the nREPL `interrupt` op. Interruption is cooperative and does not stop tight loops
- Run the nREPL server on a Unix domain socket with the `:socket` option of `babashka.nrepl.server/start-server!`
- [babashka.nrepl#72](https://github.com/babashka/babashka.nrepl/issues/72): Isolate REPL bindings such as `*1`, `*e` and `*ns*` per session and preserve them when reconnecting with the same session id
- Show sci stack frames in CIDER's error buffer via `analyze-last-stacktrace`
- Report the original exception class and source location in nREPL eval errors and preserve sci stack frames on `*e`
- Keep output from realizing lazy values separate from nREPL evaluation results
- [babashka.nrepl#67](https://github.com/babashka/babashka.nrepl/issues/67): Preserve source columns in nREPL evaluations
- Increase the nREPL eval thread stack size to 8 MB to match the main thread and allow deeper recursion
- [#1974](https://github.com/babashka/babashka/issues/1974): Add `clojure.main/ex-triage` with sci error phases and source locations
- [#1518](https://github.com/babashka/babashka/issues/1518): Print sci stack frames in `clojure.test` error reports, both inside and outside `is`
- `babashka.deps/add-deps` returns a sorted vector of added libs, or `nil` if none were added, and preserves versions already on the classpath
- Use tools.build for `bb uberjar`, with the same exclusions as depstar. Duplicate files no longer print warnings
- Fix `bb uberjar` failing on macOS when dependencies contain both `META-INF/LICENSE` and `META-INF/license/`
- A `:depends` task's `:exec-fn` receives all parsed options, the runner-level `:cli` defaults included. With `:restrict` it receives only the options it declares
- [#2103](https://github.com/babashka/babashka/issues/2103): A `:depends` task's `:exec-fn` receives its own `:exec-args` and spec defaults, with command line options taking precedence. These defaults do not apply to the target task
- A `:depends` task's `:restrict` falls back to the runner-level `:restrict`
- [#2040](https://github.com/babashka/babashka/issues/2040): allow bulk `.get` and `.put` with primitive arrays on typed NIO buffers (`IntBuffer`, `FloatBuffer`, `LongBuffer`, `DoubleBuffer`, `ShortBuffer`)
- Fix constructor overload selection for `(Boolean. false)`
- Add `reify` support for `java.io.Flushable`
- Add `clojure.java.process/io-task`
- Add `org.jline.utils.Colors`
- Support `(.-name ns)` on namespaces
- Report `File does not exist` for `bb ""` and `bb " "` instead of `StringIndexOutOfBoundsException` or `FileNotFoundException`
- Smaller binary: the bundled Clojure sources are stored gzipped, and jline's class files are no longer embedded a second time as resources.
- Bump Clojure to `1.12.6`
- Bump `babashka.cli` to `0.12.90`
- Bump `clj-yaml` to `1.0.30`
- Bump `http-client` to `0.4.25`
- Bump `edamame` to `1.6.44`

## 1.13.220 (2026-08-31)

Read the release blog post [here](https://blog.michielborkent.nl/babashka-ffi.html).

### FFI:

- Add experimental [`babashka.ffi`](https://github.com/babashka/ffi): call C functions in shared libraries straight from babashka and JVM Clojure! See the [guide](https://github.com/babashka/ffi/blob/main/doc/guide.md)
- Linux: dynamic binaries require glibc 2.28. The install script selects the static binary on older systems
- On Linux, the install script installs the dynamic binary by default. It installs the static binary on musl systems and on systems with glibc older than 2.17. The `--static` and `--dynamic` options override the automatic selection
- The dynamic binary for Linux amd64 links every library statically except glibc. It no longer needs `libz.so.1` at run time
- On FreeBSD, the install script installs the dynamic binary when the Linuxulator has a linux_base with glibc 2.17 or newer, such as `linux_base-rl9`
- The Linux binaries include zlib 1.2.13. The static binary uses musl 1.2.6. The build pins both versions and compiles them from source

### Tasks:

- `:exec-args` can sit directly on a task, not only under `:cli`, the way `(exec ...)` already reads it. The bare key wins over the one under `:cli`. Before, it was ignored on an `:exec-fn` or `:cmd` task
- A task's `:cli` `:exec-args` merge over the `:tasks` top level `:exec-args`. Before, the task's map replaced the top level's
- A task's `:cli` spec adds to the runner-level `:tasks {:cli {:spec ...}}` instead of replacing it. An option from the runner level keeps its coercion and default, and `--help` lists it under `Inherited options`
- A task with `:exec-fn` runs when another task `:depends` on it. Before, it did nothing
- Options declared by an `:exec-fn` task named in `:depends` also parse for the CLI task that runs, with their coercion and default. `--help` lists them under `Inherited options`
- A `:depends` task's `:exec-fn` receives only the options that task declared, with its defaults, not everything the command line parsed
- A CLI task cannot name a `:cmd` task in `:depends`, unless that task also has a `:task` body: nothing says which of its subcommands to run
- `:cmd` can be a symbol naming a var that holds the command tree, like `:cli`. Its namespace loads on demand
- Shell completion offers inherited options (via `:depends`) too
- `bb tasks` and `--help` still describe a task when a dependency's namespace does not load. Running the task reports the error

### Misc:

- SCI: call site caching for instance and static methods, constructors and fields. Interop calls are up to 5x faster
- [#1321](https://github.com/babashka/babashka/issues/1321): support implementing the `clojure.core/Inst` protocol on records, types and reify, and with `extend-protocol` and `extend-type`
- Fix output of custom `clojure.pprint` dispatch functions
- [#2054](https://github.com/babashka/babashka/issues/2054): a `proxy` of `java.io.Writer` supports the one-argument `write` and `append`, so binding `*out*` to it works. Interop on a proxied `Writer` or `Reader` finds their own methods instead of only the ones on `Closeable`
- [#1728](https://github.com/babashka/babashka/issues/1728): Add `java.util.TreeMap`
- Fix: the `%` parameters of a function literal inside a syntax quote are no longer namespace-resolved, through edamame 1.6.43
- Building babashka from source no longer fails when one upstream host is unreachable. The build fetches the musl and zlib tarballs with retries, from mirrors, and caches them per machine
- Building from source: the `BABASHKA_DYNAMIC` build flag is `BABASHKA_FULLY_DYNAMIC`, because it named a different axis than the install script's `--dynamic`

### Upgrades:

- Bump jline to 4.4.0: security hardening, a rewritten signal path for the FFM terminal, Kitty keyboard protocol. The ambiguous key binding timeout in the REPL drops from 1000 ms to 100 ms
- Bump GraalVM to `25.0.4`. The macOS amd64 binary stays on `25.0.1`, the last version Oracle ships for that platform
- [#2021](https://github.com/babashka/babashka/issues/2021): bump http-kit to 2.9.0-beta4, which fixes four security advisories
- Bump babashka.cli to 0.12.88: help shows the dispatch-level spec under `Inherited options`, `format-command-help` accepts `:spec`, completion no longer offers `:positional` keys as options, the command named on the command line wins over the `:exec-args` of its ancestors, and the fish completion snippet keeps the emitted option order
- babashka.cli 0.12.88 also adds `:cmd-aliases`, alternative names for a command that dispatch like the command itself, and attached short option values: `-J-Dfoo=bar` binds `"-Dfoo=bar"` when `:J` declares a non-boolean `:coerce`. An interior hyphen in a cluster of flags is an error instead of silently ending option parsing
- Bump edamame to 1.6.43, which carries the syntax-quote fix listed above
- Bump jsoup to 1.23.2: W3C namespace fixes, URL validation per RFC 9110, CR and LF escaping in multipart form names
- Bump hiccup to 2.0.0 final, from 2.0.0-RC1
- Bump rewrite-clj to 1.2.57
- Bump selmer to 1.13.5: Twig-style `{% embed %}`, multiline tags. The shipped `deps.edn` said 1.12.70 while the binary carried 1.13.1; both now agree


## 1.13.219 (2026-07-27)

Highlights:

- Tasks get automatic `--help` and shell completions, through the new `:exec-fn` and `:cmd` keys. See [the blog post](https://blog.michielborkent.nl/babashka-tasks-cli.html)! 
  These task keys should be considered experimental and may change in a future version of babashka, depending on feedback from the community
- Clojure 1.13 map destructuring with `:keys!` etc.

Other changes:

- Tasks: `:exec-fn` (a function) or `:cmd` (a command tree) on a task routes it through `babashka.cli/dispatch`, giving it `--help`, shell completion and subcommands. Options, docstring and `:enum` come from the function's `:org.babashka/cli` metadata, like `bb -x`
- Tasks: `:cli` on a task holds babashka.cli options that have no function to live on, such as an `:epilog` on a command group. A map, or a symbol naming a var of one for options that include functions, such as an `:error-fn`. At the `:tasks` level the same entry applies to every CLI task
- Tasks: `:doc` may be a vector of lines
- Tasks: `bb <task> --help` no longer runs the task's `:depends`, except under `bb run --parallel`
- Tasks: `bb tasks` separates names and docs with two spaces, like babashka.cli's help output
- Clojure 1.13 map destructuring: `:keys!`, `:syms!`, `:strs!`, `&` inside a directive, `:select`, `:all` and `:defaults`. Adds `req!` and `some-vals` to `clojure.core`
- Bump JLine to `4.3.1`
- [#2003](https://github.com/babashka/babashka/issues/2003): add `org.jsoup.select.Elements` for `Element.select` ([@christoph-frick](https://github.com/christoph-frick))
- [#1994](https://github.com/babashka/babashka/issues/1994): fix `:eval` and `:print` options of `clojure.main/repl` being ignored in the interactive REPL ([@jeroenvandijk](https://github.com/jeroenvandijk))
- [#1918](https://github.com/babashka/babashka/issues/1918): fall back to `$HOME` when the OS does not supply a home directory, e.g. for LDAP users in the static binary
- fix `*1`, `*2` and `*3` being overwritten by Ctrl+C and `:repl/help` in the interactive REPL
- [#1979](https://github.com/babashka/babashka/issues/1979): fix `with-redefs` on copied vars (e.g. `org.httpkit.client/get`) incorrectly treated as inlined
- nREPL: lock output stream to prevent interleaved bencode frames from concurrent writes
- Add `org.jline.keymap.BindingReader` for reading key bindings in terminal applications
- [#1982](https://github.com/babashka/babashka/issues/1982): Add the following to `:instance-checks` in `babashka.impl.classes/classes` ([@paintparty](https://github.com/paintparty))
  - `clojure.lang.ChunkedCons`
  - `clojure.lang.APersistentVector$SubVector`
  - `clojure.lang.ArraySeq`
  - `clojure.lang.PersistentVector$ChunkedSeq`
  - `java.util.AbstractCollection`
  - `java.util.Queue`
- [#1985](https://github.com/babashka/babashka/issues/1985): Add the following classes to `babashka.impl.classes/classes` ([@weavejester](https://github.com/weavejester))
  - `java.util.concurrent.locks.Condition`
  - `java.util.concurrent.locks.Lock`
  - `java.util.concurrent.locks.LockSupport`
- [#1986](https://github.com/babashka/babashka/issues/1986): Add the following classes to `babashka.impl.classes/classes` ([@weavejester](https://github.com/weavejester))
  - `java.net.StandardSocketOptions`
  - `java.nio.channels.CancelledKeyException`
  - `java.nio.channels.Selector`
  - `java.nio.channels.SelectionKey`
- [#1987](https://github.com/babashka/babashka/issues/1987): Allow the `remove` method to be used on `Iterator` ([@weavejester](https://github.com/weavejester))
- [#1988](https://github.com/babashka/babashka/issues/1988): Allow `java.io.Closeable` and `java.lang.AutoCloseable` to be reified ([@weavejester](https://github.com/weavejester))
- Bump babashka.cli to 0.12.85: `dispatch` auto-help and shell completions, tree format, `:enum`; `*exit-fn*` rebindable from scripts
- Bump http-client to `0.4.24`: `:proxy` accepts a function of the request URI to select a proxy per request ([@jeeger](https://github.com/jeeger))
- Bump fs to `0.5.34`, plus `zip` accepting absolute source paths mapped to relative entries
- Bump edamame to `1.6.42`
- Bump rewrite-clj to `1.2.55`
- Bump insn to `0.5.4`
- Bump Clojure to `1.12.5`
- [#1977](https://github.com/babashka/babashka/issues/1977): update usage link in README to point to the discussion page ([@verberktstan](https://github.com/verberktstan))
- Add FreeBSD installation instructions to the README ([@fraggerfox](https://github.com/fraggerfox))
- Publish macOS aarch64 dev builds from GitHub Actions

## 1.12.218 (2026-04-20)

- [#1948](https://github.com/babashka/babashka/issues/1948): add `java.util.HexFormat` interop support
- [#1403](https://github.com/babashka/babashka/issues/1403): fix uberscript warnings with `:as-alias`
- [sci#1035](https://github.com/babashka/sci/issues/1035): SCI: fix `recur` with 20+ args in `loop`
- SCI: check recur arity and throw when it doesn't match
- SCI: support `IFn` on records
- Support `CharSequence` in `reify`
- Bump JLine to 4.0.12
- SCI: `find-ns` returns `nil` for `nil` argument instead of throwing `AssertionError`
- Bump cheshire to `6.2.0`
- Bump `nextjournal.markdown` to `0.7.255`
- Bump edamame to `1.5.39`
- Bump `data.xml` to `0.2.0-alpha11`
- Bump `jsoup` to `1.22.2`
- [#1967](https://github.com/babashka/babashka/issues/1967): expose `clojure.data.xml.tree/{flatten-elements,event-tree}`, `clojure.data.xml.event` record constructors, and `clojure.data.xml.jvm.parse/string-source`
- [#1969](https://github.com/babashka/babashka/issues/1969): include `java.net.Proxy` and `java.net.Proxy$Type` Java classes ([@jeeger](https://github.com/jeeger))

## 1.12.217 (2026-03-16)

- Document -D in `bb help` [#1903](https://github.com/babashka/babashka/issues/1903)
- [#1955](https://github.com/babashka/babashka/issues/1955): support `-version` as an alias for `--version`
- [#1954](https://github.com/babashka/babashka/issues/1954): add `clojure.lang.EdnReader$ReaderException`
- [#1951](https://github.com/babashka/babashka/issues/1951): fix `--prepare` flag skipping next token
- Performance improvements for math operations
- Performance improvmenets for calling functions on locals
- Bump rewrite-clj to `1.2.54`
- Bump tools.cli to `1.4.256`
- Bump transit-clj to `1.1.357`
- Bump fs to `0.5.32`

## 1.12.216 (2026-03-02)

- Add `clojure.java.javadoc` namespace with `javadoc` available in REPL [#1933](https://github.com/babashka/babashka/issues/1933)
- Fix `(doc var)`, `(doc set!)` and other special forms [#1932](https://github.com/babashka/babashka/issues/1932)
- Support `(source inc)` and `(source babashka.fs/exists?)` for built-in vars [#1935](https://github.com/babashka/babashka/issues/1935)
- Support `BABASHKA_REPL_HISTORY` env var for configurable REPL history location [#1930](https://github.com/babashka/babashka/issues/1930)
- Fix `deftype` and `defrecord` inside non-top-level forms (e.g. `let`, `testing`) [#1936](https://github.com/babashka/babashka/issues/1936)
- Support rebel-readline as external REPL provider
  - Add proxy support for `Completer`, `Highlighter`, `ParsedLine`, `Writer`, `Reader`
  - Add `clojure.repl/special-doc` and `clojure.repl/set-break-handler!`
  - Add `clojure.main/repl-read`
  - Add `org.jline.reader.Buffer` to class allowlist
  - Add `:inherit` mechanism for reflection config to inherit interface methods
  - `start-repl!` bypasses jline when custom `:read` is provided
- Add `java.lang.reflect.Constructor`, `java.lang.reflect.Executable`, `java.util.stream.Collectors`, `java.lang.StackOverflowError`, `clojure.lang.IType`, `java.util.Comparator` (reify)
- Add JLine classes for rebel-readline compatibility: `Highlighter`, `LineReader$Option`, `Attributes$InputFlag`, `Attributes$LocalFlag`
- Hide redundant `(keyword)` description in REPL completions
- SCI: add `proxy-super`, `proxy-call-with-super`, `update-proxy` and `proxy-mappings`
- SCI: fix `.sym` on user-defined vars returning qualified symbol instead of unqualified
- SCI: add `.ns` and `.sym` field access on vars for compliment compatibility
- SCI: `ns-aliases` now returns identical namespace objects as `find-ns`
- SCI: `alias` now accepts namespace objects in addition to symbols
- SCI: `copy-var` and `copy-var*` now preserve `:private` metadata
- SCI: private vars are no longer included in `ns-refers`
- SCI: fix `.sym` on user-defined vars returning qualified symbol instead of unqualified
- SCI: `def` now replaces var metadata instead of merging, matching Clojure semantics
- SCI: `deftype` and `defrecord` no longer create vars for the type name, matching Clojure. `(resolve 'Foo)` returns a `sci.lang.Type`, `#'Foo` throws "Unable to resolve var".
- SCI: `deftype` and `defrecord` now macroexpand to `deftype*`, matching JVM Clojure, enabling code walkers like riddley
- SCI: `case` now macroexpands to JVM-compatible `case*` format, enabling tools like riddley and cloverage
- SCI: fix `.getName` on custom types to return fully qualified name, matching `Class.getName()`
- SCI: fix incorrect type hint causing method resolution failure when hint doesn't match runtime class
- SCI: fix NPE in `resolve` when called at runtime (e.g. inside macro body during code walking)
- SCI: fix `.method` on class objects routing to static instead of instance method path
- SCI: `macroexpand-1` now expands `(ClassName. args)` to `(new ClassName args)` and `(.method ClassName)` wraps class targets in `identity`, matching JVM Clojure
- SCI: store current analysis context during macro invocation, enabling tools like riddley
- Add clerk and cloverage to lib tests
- Add `ref-max-history`, `ref-min-history`, `ref-history-count`
- Add `java.lang.reflect.Member` `getName` and `getDeclaringClass` to reflection config
- Add `java.lang.reflect.Method` `getParameterCount` and `java.lang.reflect.Modifier` `toString` to reflection config
- [#1939](https://github.com/babashka/babashka/issues/1939): Disable JLine backslash escaping/shell history commands ([@bobisageek](https://github.com/bobisageek))
- Fix nREPL server test using `"localhost"` instead of `"127.0.0.1"`
- Bump rewrite-clj

## 1.12.215 (2026-02-17)

Read the blog post for this release [here](https://blog.michielborkent.nl/babashka-1.12.215.html).

- [#1909](https://github.com/babashka/babashka/issues/1909): add [JLine3](https://github.com/jline/jline3) for TUI support
- Console REPL (`bb repl`) improvements: multi-line editing, tab completion, ghost text, eldoc, doc-at-point (`C-x` `C-d`), persistent history
- Add keyword completions to nREPL and console REPL (`:foo`, `:ns/foo`, `::foo`, `::alias/foo`)
- [#1299](https://github.com/babashka/babashka/issues/1299): add new `babashka.terminal` namespace that exposes `tty?` with arguments `:stdin`, `:stdout` or `:stderr`
- Compatibility with [charm.clj](https://github.com/TimoKramer/charm.clj)
- Support `deftype` with map interfaces (e.g. `IPersistentMap`, `ILookup`, `Associative`). Libraries like [core.cache](https://github.com/clojure/core.cache) and [linked](https://github.com/frankiesardo/linked) now work in babashka.
- Compatibility with [riddley](https://github.com/clj-commons/riddley)
- Compatibility with [cloverage](https://github.com/cloverage/cloverage) (pending [upstream PR](https://github.com/cloverage/cloverage/pull/356))
- SCI: `deftype` now macroexpands to `deftype*`, matching JVM Clojure, enabling code walkers like riddley
- SCI: `case` now macroexpands to JVM-compatible `case*` format, enabling tools like riddley and cloverage
- SCI: `macroexpand-1` now accepts an optional env map as first argument, enabling riddley compatibility
- SCI: `macroexpand-1` of `(.method ClassName)` now wraps class targets in `identity`, matching Clojure behavior
- SCI: `macroexpand-1` now expands `(ClassName. args)` to `(new ClassName args)`, matching JVM Clojure
- SCI: support functional interface adaptation for instance targets (e.g. `(let [^Predicate p even?] (.test p 42))`)
- SCI: infer type tags from let binding values to binding names
- SCI: fix `.method` on class objects routing to static instead of instance method path
- SCI: fix `read` with `nil` or `false` as eof-value throwing instead of returning the eof-value
- SCI: fix `letfn` with duplicate function names crashing with ClassCastException
- SCI: fix `ns-map` not reflecting vars that shadow referred vars
- SCI: preserve `:tag` metadata in `copy-var`
- SCI: fix NPE in `resolve` when `:outer-idens` is nil
- Support multiple `catch` i.c.m. `^:sci/error`
- Fix `satisfies?` on protocol on `proxy`
- [#1923](https://github.com/babashka/babashka/issues/1923): support `reify` with `java.time.temporal.TemporalQuery`
- Fix `reify` with methods returning `int`/`short`/`byte`/`float` when Clojure fn returns `long`/`double`
- Fix [babashka.nrepl#71](https://github.com/babashka/babashka.nrepl/issues/71): nREPL server now uses non-daemon threads so the process stays alive without `@(promise)`
- Add `clojure.test.junit` as built-in source namespace
- Add JLine reify support: `Parser`, `Completer`, `Highlighter`, `Widget`, `ParsedLine`
- Add JLine classes for rebel-readline compatibility: `LineReader$Option`, `Attributes$InputFlag`, `Attributes$LocalFlag`
- Add cp437 (IBM437) charset support in native binary via selective GraalVM charset Feature (see [ADR 0006](doc/adr/0006-selective-charset-support/decision.md))
- Add `java.lang.ref.SoftReference`
- Add `java.lang.reflect.Field` methods: `setAccessible`, `get`, `set`
- [#1919](https://github.com/babashka/babashka/issues/1919): add `java.nio.file.attribute.UserPrincipal` and `GroupPrincipal`
- [#1920](https://github.com/babashka/babashka/issues/1920): add `java.nio.file.FileSystemNotFoundException`
- Bump `deps.clj`
- Bump `fs`
- Bump `transit-clj` to `1.1.347`
- Bump `Selmer` to `1.13.1`

## 1.12.214 (2026-01-13)

- [editscript](https://github.com/juji-io/editscript) compatibility!
- `deftype` supports `Object` + `hashCode`
- Bump `process` to `0.6.25`
- Bump `deps.clj`
- Fix [#1901](https://github.com/babashka/babashka/issues/1901): add `java.security.DigestOutputStream`
- Fix [#1727](https://github.com/babashka/babashka/issues/1727): add `alter-meta!` to preserve `babashka.process` function docstrings ([@conao3](https://github.com/conao3))
- Fix [#1754](https://github.com/babashka/babashka/issues/1754): add note for `graalvm/setup-graalvm`
- Fix [#1775](https://github.com/babashka/babashka/issues/1775): add `porter` to doc/projects ([@conao3](https://github.com/conao3))
- Fix [#1691](https://github.com/babashka/babashka/issues/1691): error when `bb.edn` contains more than one form ([@conao3](https://github.com/conao3))

## 1.12.213 (2025-12-06)

- Redefining namespace with `ns` should override metadata
- Bump `nextjournal.markdown` to `0.7.222`
- Bump `edamame` to `1.5.37`
- Fix [#1899](https://github.com/babashka/babashka/issues/1899): `with-meta` followed by `dissoc` on records no longer works

## 1.12.212 (2025-11-25)

- Bump `fs` to `0.5.30`
- Bump `nextjournal.markdown` to `0.7.213`

## 1.12.210 (2025-11-24)

- Fix [#1882](https://github.com/babashka/babashka/issues/1882): support for reifying `java.time.temporal.TemporalField` ([@EvenMoreIrrelevance](https://github.com/EvenMoreIrrelevance))
- Bump Selmer to `1.12.65`
- SCI: `sci.impl.Reflector` was rewritten into Clojure
- `dissoc` on record with non-record field should return map instead of record
- Bump edamame to `1.5.35`
- Bump `core.rrb-vector` to `0.2.0`
- Migrate detecting of executable name for self-executing uberjar executable from `ProcessHandle` to to native image `ProcessInfo` to avoid sandbox errors
- Bump `cli` to `0.8.67`
- Bump `fs` to `0.5.29`
- Bump `nextjournal.markdown` to `0.7.201`

## 1.12.209 (2025-10-02)

- Bump to clojure 1.12.3
- [#1870](https://github.com/babashka/babashka/issues/1870): add `.addMethod` to clojure.lang.MultiFn
- [#1869](https://github.com/babashka/babashka/issues/1869): add `clojure.lang.ITransientCollection` for `instance?` checks
- [#1865](https://github.com/babashka/babashka/issues/1865): support `reify` + `equals` + `hashCode` on `Object`
- Add `java.nio.charset.CharsetDecoder`, `java.nio.charset.CodingErrorAction`, `java.nio.charset.CharacterCodingException` in support of the [sfv](https://github.com/outskirtslabs/sfv) library
- Fix `nrepl-server` completions and lookup op to be compatible with rebel-readline
- Add `clojure.lang.Ref` for `instance?` checks
- Bump SCI: align unresolved symbol error message with Clojure
- Use GraalVM 25
- Bump deps.clj to 1.12.3.1557
- Change unknown or REPL file path to `NO_SOURCE_PATH` instead of `<expr>` since this can cause issues on Windows when checking for absolute file paths
- [#1001](https://github.com/babashka/babashka/issues/1001): fix encoding issues on Windows in Powershell. Also see this [GraalVM](https://github.com/oracle/graal/issues/12249) issue
- Fixes around `java.security` and allowing setting deprecated Cipher suites at runtime. See this [commit](https://github.com/babashka/babashka/commit/ace237832a5844330f5f9c342e1498eb0ca5f7ac).
- Support Windows Git Bash in bash install script

### News

- An [article](https://www.emcken.dk/programming/2025/01/09/simple-clojure-lib-for-aws-presigned-urls-and-requests/) aboug the bb-compatible [aws-simple-sign](https://github.com/jacobemcken/aws-simple-sign) library (recently discovered this one although it's from January)
- [clj-simple-router](https://github.com/tonsky/clj-simple-router) is another routing library that you can use with httpkit, that works with babashka
- [An article about implementing a babashka pod in Ruby... in Japanese!](https://zenn.dev/tkmfujise/articles/7eebdf57ae9fc3)
- [clj-reload](https://github.com/tonsky/clj-reload): now runs with bb
- [lazytest](https://github.com/NoahTheDuke/lazytest/releases/tag/v1.9.1): the watch functionality now works with bb
- [bb-tower-deploy](https://github.com/socksy/bb-tower-deploy): Adapt a babashka project to run on tower.dev

## 1.12.208 (2025-09-04)

- Bump clojure to `1.12.2`
- [#1843](https://github.com/babashka/babashka/issues/1843): BREAKING (potententially): non-daemon thread handling change. Similar
  to JVM clojure, babashka now waits for non-daemon threads to finish. This
  means you don't have to append `@(promise)` anymore when you spawn an
  httpkit server, for example. For futures and agents, bb uses a thread pool
  that spawns daemon threads, so that pool isn't preventing an exit. This
  behavior is similar to `clojure -X`. You can get back the old behavior where
  bb always forced an exit and ignored running non-daemon threads with
  `--force-exit`.
- [#1690](https://github.com/babashka/babashka/issues/1690): bind `clojure.test/*test-out*` to same print-writer as `*out*` in nREPL server
- Add `Compiler/demunge`
- Add `clojure.lang.TaggedLiteral/create`
- Add `java.util.TimeZone/setDefault`
- Add `println-str`
- SCI: Var literal or special form gets confused with local of same name
- [#1852](https://github.com/babashka/babashka/issues/1852): `(.getContextClassLoader (Thread/currentThread))` should be able to return results from babashka classpath
- Bump `deps.clj` to `1.12.2.1565`
- Bind more vars like `*warn-on-reflection*` during `load{string,reader}` (same as JVM Clojure) so can load code in other than than the main thread
- [#1845](https://github.com/babashka/babashka/issues/1845): expose `cheshire.generate/{add-encoder,encode-str}`
- Bump timbre to `6.8.0`
- Bump clojure.tools.logging to `1.3.0`
- Improve interop using type hints on qualified instance methods
- Bump Jsoup to `1.21.2`
- Bump `fs` to `0.5.27`
- Bump `cheshire` to `6.1.0`

### News

From now on I'll share exciting news since last release in the changelog. I used
to collect this news in a different source
[here](https://github.com/babashka/babashka/blob/master/doc/news.md) but forgot
to update it since spring 2023. Hopefully doing this in the changelog will make
me pick up this habit again.

- [@borkdude](https://github.com/borkdude) will be doing a talk related to babashka at the [conj 2025](https://www.2025.clojure-conj.org/schedule)!
- Cognitect Lab's [aws-api](https://github.com/cognitect-labs/aws-api) now runs with babashka!
- DataStar's [Clojure SDK](https://github.com/starfederation/datastar-clojure) now runs with babashka!
- [Lazytest](https://github.com/NoahTheDuke/lazytest) compatibility
- [test.chuck](https://github.com/gfredericks/test.chuck) compatibility
- Article: [Clojure, Babashka, and Web CGI](https://blog.nundrum.net/posts-output/2025-07-09-clojure-cgi/)
- Babashka [DuckDB pod](https://github.com/babashka/babashka-sql-pods)
- [bling](https://github.com/paintparty/bling) works with bb too!
- [lambdaisland/garden](https://github.com/lambdaisland/garden) is a fork of garden, a library to generate CSS from Clojure, that works with bb!
- Video (2024): [Interactive Shell Scripting With Babashka](https://www.youtube.com/watch?v=fa5ig2cIWnU) by Peter Strömberg aka PEZ
- Video (2023): [Babashka: a meta-circular Clojure interpreter for the command line](https://www.youtube.com/watch?v=DHtRfO3Bp90) by Michiel Borkent aka @borkdude

## 1.12.207 (2025-08-02)

- Pods: no exception on destroy when there's still calls in progress

## 1.12.206 (2025-07-16)

- [Clerk](https://github.com/nextjournal/clerk) compatibility fixes
- Bump httpkit to `2.9.0-beta1` for DataStar
- Add `*suppress-read*`
- Add `java.io.Flushable`
- Fix `*loaded-libs*` issue for [clj-reload](https://github.com/tonsky/clj-reload) compatibility
- Add `Compiler/load` static method for [clj-reload](https://github.com/tonsky/clj-reload) compatibility
- Add `load` clojure.core function for [clj-reload](https://github.com/tonsky/clj-reload) compatibility
- Bump `org.babashka/cli` to `0.8.66`
- Add `java.net.JarURLConnection`
- Bump SCI: fixes respecting type hint on instance method callee

## 1.12.205 (2025-07-07)

- Bump edamame (support old-style `#^` metadata)
- Bump SCI: fix `satisfies?` for protocol extended to `nil`
- Bump rewrite-clj to `1.2.50`
- Add `java.text.Normalizer` and `java.text.Normalizer$Form`
- Add `java.util.LinkedList`
- `install` script supports FreeBSD (with linux service enabled)
- Enable `.invoke` on `java.lang.reflect.Method`

## 1.12.204 (2025-06-24)

- Compatibility with [clerk](https://github.com/nextjournal/clerk)'s main branch
- [#1834](https://github.com/babashka/babashka/issues/1834): make `taoensso/trove` work in bb by exposing another `timbre` var
- Bump `timbre` to `6.7.1`
- Protocol method should have `:protocol` meta
- Add `print-simple`
- Make bash install script work on Windows for GHA
- Upgrade Jsoup to `1.21.1`

## 1.12.203 (2025-06-18)

- Support `with-redefs` + `intern` (see SCI issue [#973](https://github.com/babashka/sci/issues/973)
- [#1832](https://github.com/babashka/babashka/issues/1832): support `clojure.lang.Var/intern`
- Re-allow `init` as task name

## 1.12.202 (2025-06-15)

- Support `clojure.lang.Var/{get,clone,reset}ThreadBindingFrame` for JVM Clojure compatibility
- [#1741](https://github.com/babashka/babashka/issues/1741): fix `taoensso.timbre/spy` and include test
- Add `taoensso.timbre/set-ns-min-level!` and `taoensso.timbre/set-ns-min-level`

## 1.12.201 (2025-06-12)

- [#1825](https://github.com/babashka/babashka/issues/1825): Add [Nextjournal Markdown](https://github.com/nextjournal/markdown) as built-in Markdown library
- Promesa compatibility (pending PR [here](https://github.com/funcool/promesa/pull/160))
- Upgrade clojure to `1.12.1`
- [#1818](https://github.com/babashka/babashka/issues/1818): wrong argument order in `clojure.java.io/resource` implementation
- Add `java.text.BreakIterator`
- Add classes for compatibility with [promesa](https://github.com/funcool/promesa):
  - `java.lang.Thread$Builder$OfPlatform`
  - `java.util.concurrent.ForkJoinPool`
  - `java.util.concurrent.ForkJoinPool$ForkJoinWorkerThreadFactory`
  - `java.util.concurrent.ForkJoinWorkerThread`
  - `java.util.concurrent.SynchronousQueue`
- Add `taoensso.timbre/set-min-level!`
- Add `taoensso.timbre/set-config!`
- Bump `fs` to `0.5.26`
- Bump `jsoup` to `1.20.1`
- Bump `edamame` to `1.4.30`
- Bump `taoensso.timbre` to `6.7.0`
- Bump `pods`: more graceful error handling when pod quits unexpectedly
- [#1815](https://github.com/babashka/babashka/issues/1815): Make install-script wget-compatible ([@eval](https://github.com/eval))
- [#1822](https://github.com/babashka/babashka/issues/1822): `type` should prioritize `:type` metadata
- `ns-name` should work on symbols
- `:clojure.core/eval-file` should affect `*file*` during eval
- [#1179](https://github.com/babashka/babashka/issues/1179): run `:init` in tasks only once
- [#1823](https://github.com/babashka/babashka/issues/1823): run `:init` in tasks before task specific requires
- Fix `resolve` when `*ns*` is bound to symbol
- Bump `deps.clj` to `1.12.1.1550`
- Bump `http-client` to `0.4.23`

## 1.12.200 (2025-04-26)

- Improve Java reflection based on provided type hints (read blog post [here](https://blog.michielborkent.nl/babashka-java-reflection-type-hints.html))
- Add compatibility with the [fusebox](https://github.com/potetm/fusebox) library
- Fix virtual `ThreadBuilder` interop
- Add `java.util.concurrent.ThreadLocalRandom`
- Add `java.util.concurrent.locks.ReentrantLock`
- Add classes:
  - `java.time.chrono.ChronoLocalDate`
  - `java.time.temporal.TemporalUnit`
  - `java.time.chrono.ChronoLocalDateTime`
  - `java.time.chrono.ChronoZonedDateTime`
  - `java.time.chrono.Chronology`

## 1.12.199 (2025-04-18)

- [#1806](https://github.com/babashka/babashka/issues/1806): Add `cheshire.factory` namespace ([@lread](https://github.com/lread))

## 1.12.198 (2025-04-17)

- Bump GraalVM to `24`
- Bump SCI to `0.9.45`
- Bump edamame to `1.4.28`
- [#1801](https://github.com/babashka/babashka/issues/1801): Add `java.util.regex.PatternSyntaxException`
- Bump core.async to `1.8.735`
- Bump cheshire to `6.0.0`
- Bump babashka.cli to `0.8.65`

## 1.12.197 (2025-02-28)

- [#1785](https://github.com/babashka/babashka/issues/1785): Allow subclasses of `Throwable` to have instance methods invoked ([@bobisageek](https://github.com/bobisageek))
- [#1791](https://github.com/babashka/babashka/issues/1791): interop problem on Jsoup form element
- [#1793](https://github.com/babashka/babashka/issues/1793): Bump `rewrite-clj` to `1.1.49` (fixes parsing of `foo//` among other things)
- Bump `deps.clj`
- Bump `fs`

## 1.12.196 (2024-12-24)

- [#1771](https://github.com/babashka/babashka/issues/1771): `*e*` in REPL should contain exception thrown by user, not a wrapped one
- [#1777](https://github.com/babashka/babashka/issues/1777) Add `java.nio.file.attribute.UserDefinedFileAttributeView`
- [#1776](https://github.com/babashka/babashka/issues/1776) `Add java.nio.file.attribute.PosixFileAttributes`
- [#1761](https://github.com/babashka/babashka/issues/1761) Support calling `clojure.lang.RT/iter`
- [#1760](https://github.com/babashka/babashka/issues/1760) For compatibility with [Fireworks v0.10.3](https://github.com/paintparty/fireworks), added the following to `:instance-checks` entry in `babashka.impl.classes/classes`([@paintparty](https://github.com/paintparty))
    - `clojure.lang.PersistentArrayMap$TransientArrayMap`
    - `clojure.lang.PersistentHashMap$TransientHashMap`
    - `clojure.lang.PersistentVector$TransientVector`
    - `java.lang.NoSuchFieldException`
    - `java.util.AbstractMap`
    - `java.util.AbstractSet`
    - `java.util.AbstractList`
- [#1760](https://github.com/babashka/babashka/issues/1760) For compatibility with [Fireworks v0.10.3](https://github.com/paintparty/fireworks), added `volatile?` entry to `babashka.impl.clojure.core/core-extras`([@paintparty](https://github.com/paintparty))
- Bump `babashka.cli` to `0.8.61`
- Bump `clj-yaml` to `1.0.29`
- [#1768](https://github.com/babashka/babashka/issues/1768): Add `taoensso.timbre` `color-str` function
- Add classes:
  - `javax.crypto.KeyAgreement`
  - `java.security.KeyPairGenerator`
  - `java.security.KeyPair`
  - `java.security.spec.ECGenParameterSpec`
  - `java.security.spec.PKCS8EncodedKeySpec`
  - `java.security.spec.X509EncodedKeySpec`
  - `java.security.Signature`
- Add `java.util.concurrent.CompletionStage`
- Bump `core.async` to `1.7.701`
- Bump `org.babashka/cli` to `0.8.162`

## 1.12.195 (2024-11-12)

- Include [jsoup](https://jsoup.org/) for HTML parsing. This makes bb compatible with the [hickory](https://github.com/clj-commons/hickory) library (and possibly other libraries?).
- [#1752](https://github.com/babashka/babashka/issues/1752): include `java.lang.SecurityException` for `java.net.http.HttpClient` support ([@grzm](https://github.com/grzm))
- [#1748](https://github.com/babashka/babashka/issues/1748): add `clojure.core/ensure`
- Upgrade `taoensso/timbre`to `v6.6.0`
- Upgrade `babashka.http-client` to `v0.4.22`
- Add `:git/sha` from build to `bb describe` output ([@lispyclouds](https://github.com/lispyclouds))
- Fix NPE with determining if executing from self-contained executable

## 1.12.194 (2024-10-12)

- Upgrade to GraalVM 23
- [#1743](https://github.com/babashka/babashka/issues/1743): fix new fully qualified instance method in call position with GraalVM 23

## 1.12.193 (2024-10-11)

- Clojure 1.12 interop: method thunks, FI coercion, array notation (see below)
- Upgrade SCI reflector based on clojure 1.12 and remove specific workaround for
  `Thread/sleep` interop
- Add `tools.reader.edn/read`
- Fix [#1741](https://github.com/babashka/babashka/issues/1741): `(taoensso.timbre/spy)` now relies on macros from `taoensso.encore` previously not available in bb

Examples of the new Clojure interop:

``` clojure
;; Qualified methods in call position:
(String/.length "123") ;;=> 3
(String/new "123") ;;=> "123"

;; Qualified methods in value position, as functions:
(map Integer/parseInt ["1" "22" "333"]) ;;=> (1 22 333)
(map String/.length ["1" "22" "333"]) ;;=> (1 2 3)
(map String/new ["1" "22" "333"]) ;;=> ("1" "22" "333")

;; Typed multi-dimensional array class notation:
long/1 ;;=> 1-dimensional long array class
String/2 ;;=> 2-dimensional String array class

;; Pass Clojure IFn to Java where `java.util.function.Predicate`, etc. is expected:
(into [] (doto (java.util.ArrayList. [1 2 3]) (.removeIf even?))) ;;=> [1 3]
(.computeIfAbsent (java.util.HashMap.) "abc" #(str % %)) ;;=> "abcabc"
```

## 1.4.192 (2024-09-12)

- Upgrade Clojure to `1.12.0`
- [#1722](https://github.com/babashka/babashka/issues/1722): add new clojure 1.12 vars
- [#1720](https://github.com/babashka/babashka/issues/1720): include new clojure 1.12's `clojure.java.process`
- [#1719](https://github.com/babashka/babashka/issues/1719): add new clojure 1.12 `clojure.repl.deps` namespace. Only calls with explicit versions are supported.
- [#1598](https://github.com/babashka/babashka/issues/1598): use Rosetta on CircleCI to build x64 images
- [#1716](https://github.com/babashka/babashka/issues/1716): expose `babashka.http-client.interceptors` namespace
- [#1707](https://github.com/babashka/babashka/issues/1707): support `aset` on primitive array
- [#1676](https://github.com/babashka/babashka/issues/1676): restore compatibility with newest [at-at](https://github.com/overtone/at-at/) version (1.3.58)
- Bump SCI
- Bump `fs`
- Bump `process`
- Bump `deps.clj`
- Bump `http-client`
- Bump `clj-yaml`
- Bump `edamame`
- Bump `rewrite-clj`
- Add `java.io.LineNumberReader`

## 1.3.191 (2024-06-19)

- Fix [#1688](https://github.com/babashka/babashka/issues/1688): `use-fixtures` should add metadata to `*ns*`
- Fix [#1692](https://github.com/babashka/babashka/issues/1692): Add support for `ITransientSet` and `org.flatland/ordered-set`
- Bump org.flatland/ordered to `1.15.12`.
- Partially Fix [#1695](https://github.com/babashka/babashka/issues/1695): `--repl` arg handling should consume only one arg (itself) ([@bobisageek](https://github.com/bobisageek))
- Partially Fix [#1695](https://github.com/babashka/babashka/issues/1695): make `*command-line-args*` value available in the REPL ([@bobisageek](https://github.com/bobisageek))
- Fix [#1686](https://github.com/babashka/babashka/issues/1686): do not fetch dependencies/invoke java for `version`, `help`, and `describe` options ([@bobisageek](https://github.com/bobisageek))
- [#1696](https://github.com/babashka/babashka/issues/1696): add `clojure.lang.DynamicClassLoader` constructors ([@bobisageek](https://github.com/bobisageek))
- [#1696](https://github.com/babashka/babashka/issues/1696): add `clojure.core/*source-path*` (points to the same sci var as `*file*`) ([@bobisageek](https://github.com/bobisageek))
- [#1696](https://github.com/babashka/babashka/issues/1696): add `clojure.main/with-read-known` ([@bobisageek](https://github.com/bobisageek))
- [#1696](https://github.com/babashka/babashka/issues/1696): add `clojure.core.server/repl-read` ([@bobisageek](https://github.com/bobisageek))
- [#1696](https://github.com/babashka/babashka/issues/1696): make the `cognitect-labs/transcriptor` library work ([@bobisageek](https://github.com/bobisageek))
- [#1700](https://github.com/babashka/babashka/issues/1700): catch exceptions from resolving symbolic links during `bb.edn` lookup ([@bobisageek](https://github.com/bobisageek))
- Support `java.nio.channels.ByteChannel` + several other related interop
- Bump `nrepl/bencode` to `1.2.0`
- Bump `babashka/fs`
- Bump `org.babashka/http-client` to `0.4.18`

## 1.3.190 (2024-04-17)

- Fix [#1679](https://github.com/babashka/babashka/issues/1679): bump timbre and fix wrapping `timbre/log!`
- Add `java.util.concurrent.CountDownLatch`
- Add `java.lang.ThreadLocal`
- Bump `babashka.process`
- Bump httpkit to `2.8.0-RC1`
- Bump clojure to `1.11.2`
- Bump deps.clj
- Bump `babashka.cli`
- Bump `cheshire` to `5.13.0`
- Bump `http-client` to `0.4.17`

## 1.3.189 (2024-02-22)

- [#1660](https://github.com/babashka/babashka/issues/1660): add `:deps-root` as part of hash to avoid caching issue with `deps.clj`
- [#1632](https://github.com/babashka/babashka/issues/1632): fix `(.readPassword (System/console))` by upgrading GraalVM to `21.0.2`
- [#1661](https://github.com/babashka/babashka/issues/1661): follow symlink when reading adjacent bb.edn
- [#1665](https://github.com/babashka/babashka/issues/1665): `read-string` should use non-indexing reader for compatibilty with Clojure
- Bump edamame to 1.4.24
- Bump http-client to 0.4.16
- Bump babashka.cli to 0.8.57
- Uberjar task: support reader conditional in .cljc file
- Support reader conditional in .cljc file when creating uberjar
- Add more `javax.net.ssl` classes
- [#1675](https://github.com/babashka/babashka/issues/1675): add `hash-unordered-coll`

## 1.3.188 (2024-01-12)

- [#1658](https://github.com/babashka/babashka/issues/1658): fix command line parsing for scripts that parse `--version` or `version` etc

## 1.3.187 (2024-01-09)

- Add `clojure.reflect/reflect`
- Add `java.util.ScheduledFuture`, `java.time.temporal.WeekFields`
- Support `Runnable` to be used without import
- Allow `catch` to be used as var name
- [#1646](https://github.com/babashka/babashka/issues/1646): command-line-args are dropped when file exists with same name
- [#1645](https://github.com/babashka/babashka/issues/1645): Support for `clojure.lang.LongRange`
- [#1652](https://github.com/babashka/babashka/issues/1652): allow `bb.edn` to be empty
- [#1586](https://github.com/babashka/babashka/issues/1586): warn when config file doesn't exist and `--debug` is enabled
- [#1410](https://github.com/babashka/babashka/issues/1410): better error message when exec fn doesn't exist
- Bump `babashka.cli` to `0.8.55` which contains subcommand improvements
- Bump `deps.clj` to `1.11.1.1435`
- Bump `babashka.fs` to `0.5.20`
- Compatibility with `plumbing.core`
- Compatibility with `shadow.css` by improving `tools.reader` compatibility
- [#1647](https://github.com/babashka/babashka/issues/1647): Allow capturing env vars at build time (only relevant for building bb)

## 1.3.186 (2023-11-02)

- [Support self-contained binaries as uberjars!](https://github.com/babashka/babashka/wiki/Self-contained-executable#uberjar)
- Add `java.security.KeyFactory`, `java.security.spec.PKCS8EncodedKeySpec`, `java.net.URISyntaxException`, `javax.crypto.spec.IvParameterSpec`
- Fix babashka.process/exec wrt `babashka.process/*defaults*`
- [#1632](https://github.com/babashka/babashka/issues/1632): Partial fix for `(.readPassword (System/console))`
- Enable producing self-contained binaries using [uberjars](https://github.com/babashka/babashka/wiki/Self-contained-executable#uberjar)
- Bump httpkit to `2.8.0-beta3` (fixes GraalVM issue with virtual threads)
- Bump `deps.clj` and `fs`
- Expose `taoensso.timbre.appenders.core`
- nREPL: implement `ns-list` op
- SCI: optimize `swap!`, `deref` and `reset!` for normal atoms (rather than user-created `IAtom`s)
- Add test for [#1639](https://github.com/babashka/babashka/issues/1639)
- Upgrade to GraalVM 21.0.1

## 1.3.185 (2023-09-28)

- [#1624](https://github.com/babashka/babashka/pull/1624): Use Oracle GraalVM 21 ([@lispyclouds](https://github.com/lispyclouds))
- Use PGO to speed up loops (now 2-3x faster for `(time (loop [val 0 cnt 10000000] (if (pos? cnt) (recur (inc val) (dec cnt)) val)))`!)
- Bump babashka.http-client to v0.4.15
- Bump rewrite-clj to v0.1.1.47
- [#1619](https://github.com/babashka/babashka/issues/1619): Fix reflection issue with `Thread/sleep` in `core.async/timeout`
- Support interop on `java.util.stream.IntStream`
- [#1513](https://github.com/babashka/babashka/issues/1513): Fix interop on `Thread/sleep` with numbers that aren't already longs
- Bump babashka.cli to 0.7.53
- Fix [#babashka.nrepl/66](https://github.com/babashka/babashka.nrepl/issues/66)
- Various nREPL server improvements (classpath op, file lookup information for `cider-find-var`)
- Bump cheshire to 5.12.0

## 1.3.184 (2023-08-22)

- Remove leftover debugging output from deps.clj

## 1.3.183 (2023-08-22)

- [#1592](https://github.com/babashka/babashka/issues/1592): expose `sci.core` in babashka
- [#1596](https://github.com/babashka/babashka/issues/1596): Fix `clojure.java.browse/browse-url` truncates URLs with multiple query parameters on Windows
- [#1599](https://github.com/babashka/babashka/issues/1599): propagate error from `run` when task does not exist
- Bump clj-yaml to `1.0.27`
- [#1604](https://github.com/babashka/babashka/issues/1604): throw `FileNotFoundException` when requiring namespace whose file cannot be found (as JVM Clojure does)
- Bump integrant CI tests
- [#1600](https://github.com/babashka/babashka/issues/1600): use pagesize of 64K on linux aarch64, so it works on Asahi linux
- Expose `selmer.parser/resolve-arg`
- [#1610](https://github.com/babashka/babashka/issues/1610): expose `babashka.http-client.websocket` namespace
- Bump `babashka.http-client` to `0.4.14`
- [#1568](https://github.com/babashka/babashka/issues/1568): warn when task overrides built-in command

## 1.3.182 (2023-07-20)

- [#1579](https://github.com/babashka/babashka/issues/1579): add `clojure.tools.reader/resolve-symbol`
- [#1581](https://github.com/babashka/babashka/issues/1581): `bb print-deps`: sort dependencies ([@teodorlu](https://github.com/teodorlu))
- Upgrade `babashka.http-client` to `0.4.12`, fixes `:insecure` option
- Bump [edamame](https://github.com/borkdude/edamame) to `1.3.23`: fixes infinite loop with reader conditional expression
- Bump [Selmer](https://github.com/yogthos/Selmer) to Bumping to `1.12.59`
- Bump [deps.clj](https://github.com/borkdude/deps.clj) with more fixes which should make downloading/installation of tools jar more robust
- Add `javax.net.ssl.X509ExtendedTrustManager` class
- Bump [babashka.process](https://github.com/babashka/process): accept path or file as `:dir` argument
- Bump [hiccup](https://github.com/weavejester/hiccup) to `2.0.0-RC1`

## 1.3.181 (2023-06-13)

- [#1575](https://github.com/babashka/babashka/issues/1575): fix command line parsing problem with `-e` + `*command-line-args*`
- [#1576](https://github.com/babashka/babashka/issues/1576): make downloading/unzipping of deps.clj tools .zip file more robust

## 1.3.180 (2023-05-28)

- [#1524](https://github.com/babashka/babashka/issues/1524): Remove dynamic builds for linux-aarch64 ([@lispyclouds](https://github.com/lispyclouds))
- [#1577](https://github.com/babashka/babashka/issues/1557): Add support for `babashka.process/exec` after namespace reload of `babashka.process` ([@lread](https://github.com/lread))
- [#1548](https://github.com/babashka/babashka/issues/1548): shell and sh should respect `babashka.process/*defaults*`
- [#1524](https://github.com/babashka/babashka/issues/1524): deprecate (remove) linux-aarch64 dynamic binary build
- Expose `org.graalvm.nativeimage.ProcessProperties/exec`
- Bump `babashka.http-client` to `0.3.11`
- Bump `babashka.fs` to `0.4.19`
- Bump `babashka.process` to `0.5.21`

## 1.3.179 (2023-04-26)

- [#1544](https://github.com/babashka/babashka/issues/1544): `:local/root` in script-adjacent bb.edn should resolve relative to script
- [#1545](https://github.com/babashka/babashka/issues/1545): Adjacent `bb.edn` not respected with explicit `-f` option
- [#1546](https://github.com/babashka/babashka/issues/1546): add `.contains` for vector and lazy-seq

## 1.3.178 (2023-04-21)

- Fix regression with [#1541](https://github.com/babashka/babashka/issues/1541)

## 1.3.177 (2023-04-21)

- [#1541](https://github.com/babashka/babashka/issues/1541): respect `bb.edn`
  adjacent to invoked file. This eases writing system-global scripts from
  projects without using bbin. See [docs](https://book.babashka.org/#_script_adjacent_bb_edn).
- [#1523](https://github.com/babashka/babashka/pull/1523): Reduce the size of the Docker images ([@raszi](https://github.com/raszi))
- Upgrade deps.clj to v1.11.1.1273
- Upgrade transit-clj to 1.0.333
- Add `java.security.cert.CertificateFactory`
- Bump clj-yaml to 1.0.26
- Bump edamame to 1.3.21
- Add `UnsupportedOperationException`
- Bump babashka CLI to 0.7.51
- Bump babashka http-client to 0.2.9
- Add `--install-exit-handlers` to native-image build to support shutdown hook + SIGTERM

## 1.3.176 (2023-03-18)

- Upgrade http-client to 0.1.8, fixes binary file uploads (which messed up the previous release)
- Downgrade org.flatland/ordered to 1.5.9 due to this [issue](https://github.com/clj-commons/ordered/issues/71)

## 1.3.175 (2023-03-18)

- [#1507](https://github.com/babashka/babashka/issues/1507): Expose methods on java.lang.VirtualThread ([@lispyclouds](https://github.com/lispyclouds))
- [#1510](https://github.com/babashka/babashka/issues/1510): add virtual thread interop on `Thread`
- [#1511](https://github.com/babashka/babashka/issues/1511): support for domain sockets
- [#1521](https://github.com/babashka/babashka/issues/1521): push images to GHCR ([@lispyclouds](https://github.com/lispyclouds))
- Bump edamame to 1.3.20
- Bump deps.clj to 1.11.1.1257
- Bump org.flatland/ordered to 1.15.10
- Support `clojure.lang.MapEntry/create`
- clojure.core.async `go` macro now uses virtual threads
- Bump babashka.cli to 0.6.50
- Bump http-client to 0.1.7

## 1.2.174 (2023-03-01)

- Use GraalVM 22.3.1 on JDK 19.0.2. This adds virtual thread support. See [demo](https://twitter.com/borkdude/status/1572222344684531717).
- Expose more `jaxax.crypto` classes
- Add more `java.time` and related classes with the goal of supporting [juxt.tick](https://github.com/juxt/tick) ([issue](https://github.com/juxt/tick/issues/86))
- Compatibility with [kaocha](https://github.com/lambdaisland/kaocha) test runner
- [#1000](https://github.com/babashka/babashka/issues/1000): add lib tests for xforms ([@bobisageek](https://github.com/bobisageek))
- [#1482](https://github.com/babashka/babashka/issues/1482): make loading of libs thread safe
- [#1487](https://github.com/babashka/babashka/issues/1487): `babashka.tasks/clojure` should be supported without arguments to start a REPL
- [#1496](https://github.com/babashka/babashka/issues/1496): Add `set-agent-send-executor!` and `set-agent-send-off-executor!`
- [#1489](https://github.com/babashka/babashka/issues/1489): Don't overwrite non-empty, non-jar files when writing uberscript/uberjar ([@bobisageek](https://github.com/bobisageek))
- [#1506](https://github.com/babashka/babashka/issues/1506): `:exec-args` in task should override `:exec-args` on fn metadata
- [#1501](https://github.com/babashka/babashka/issues/1501): equals on deftype
- Add support for `.getWatches` on atoms
- Bump `babashka.fs` to `0.3.17`
- Bump `deps.clj` to `1.11.1.1237`
- Bump `babashka.http-client` to `0.1.5`
- Bump `babashka.cli` to `0.6.46`

## 1.1.173 (2023-02-04)

- [#1473](https://github.com/babashka/babashka/issues/1473): support `--config` in other dir + `:local/root` ([@lispyclouds](https://github.com/lispyclouds))
- Compatibility with `clojure.tools.namespace.repl/refresh` and `clojure.java.classpath`
- `(clojure.lang.RT/baseLoader)` now returns classloader with babashka dependencies on classpath
- Support reading tags from `data_readers.clj` and `data_readers.cljc`
- Don't exit REPL when `babashka.deps/add-deps` fails
- Fix [#1474](https://github.com/babashka/babashka/issues/1474): when `.bb` file is in different artifact, `.clj` file is loaded first if it appears first on classpath
- Support for `*loaded-libs*` and `(loaded-libs)`
- Bump rewrite-clj to `1.1.46`
- Bump http-client to `0.0.3`
- Bump fs to `0.2.15`
- Bump process to `0.4.16`

## 1.1.172 (2023-01-23)

- [#1472](https://github.com/babashka/babashka/issues/1472): fix tokenization of `babashka.tasks/clojure`: command was tokenized twice (regression was introduced in `1.0.168`)
- **BREAKING**: Bump `babashka.process`: change default for `:out :append` to `:out :write`. This default is undocumented so the impact should be small.

## 1.1.171 (2023-01-23)

- [#1467](https://github.com/babashka/babashka/issues/1467): **BREAKING**: avoid printing results, unless `--prn` is enabled (aside from `-e`, `-o` and `-O`).
- Include [http-client](https://github.com/babashka/http-client) as built-in library
- SCI: support `add-watch` on vars
- Compatibility with [eftest](https://github.com/weavejester/eftest) test runner (see [demo](https://twitter.com/borkdude/status/1616886788898885632))
- Add classes:
  - `java.util.concurrent.Callable`
  - `java.util.concurrent.ExecutorService`
- Expose `clojure.main` `main` and `repl-caught`
- Switch `clojure.test/*report-counters*` to ref instead of atom for compatibility with [kaocha](https://github.com/lambdaisland/kaocha)
- Allow `java.io.OutputStream` to be proxied, for [kaocha](https://github.com/lambdaisland/kaocha)
- Support qualified method names in `proxy` and ignore namespace

## 1.0.170 (2023-01-19)

- [#1463](https://github.com/babashka/babashka/issues/1463): Add `java.util.jar.Attributes` class ([@jeroenvandijk](https://github.com/jeroenvandijk))
- [#1456](https://github.com/babashka/babashka/issues/1456): allow `*warn-on-reflection*` and `*unchecked-math*` to be set in socket REPL and nREPL ([@axks](https://github.com/axks))
- SCI: macroexpansion error location improvement
- Add compatibility with [tab](https://github.com/eerohele/tab) and [solenoid](https://github.com/adam-james-v/solenoid)
- Bump babashka.cli and babashka.fs
- New classes:
  - `java.util.jar.Attributes`
  - `java.util.concurrent.ThreadFactory`
  - `java.lang.Thread$UncaughtExceptionHandler`
  - `java.lang.Thread$UncaughtExceptionHandler`
  - `java.util.concurrent.BlockingQueue`
  - `java.util.concurrent.ArrayBlockingQueue`
  - `java.util.concurrent.ThreadFactory`
  - `java.lang.Thread$UncaughtExceptionHandler`
  - `java.util.concurrent.Semaphore`
- Expose more httpkit.server functions: `with-channel`, `on-close`, `close`

## 1.0.169 (2023-01-03)

- Implement `ns`, `lazy-seq` as macro
- Support `--dev-build` flag in installation script
- [#1451](https://github.com/babashka/babashka/issues/1451): Allow passing explicit file and line number to clojure.test ([@matthewdowney](https://github.com/matthewdowney))
- [#1280](https://github.com/babashka/babashka/issues/1280): babashka REPL doesn't quit right after Ctrl-d ([@formerly-a-trickster](https://github.com/formerly-a-trickster) and Alice Margatroid)
- [#1446](https://github.com/babashka/babashka/issues/1446): add `pprint/code-dispatch`
- Update zlib to version `1.2.13` ([@thiagokokada](https://github.com/thiagokokada))
- [#1454](https://github.com/babashka/babashka/issues/1454): Add `babashka.process` to `print-deps` output
- Update `deps.clj` / clojure tools to `1.11.1.1208`
- Add `reader-conditional` function
- Fix pretty printing (with `clojure.pprint`) of vars
- Upgrade built-in `spec.alpha`
- SCI performance improvements: faster JVM interop

## 1.0.168 (2022-12-07)

- `loop*`, `fn*` are now special forms and `loop`, `fn`, `defn`, `defmacro`, `and` and `or` are implemented as macros. This restores compatibility with [rcf](https://github.com/borkdude/hyperfiddle-rcf)
- fs: don't touch dirs in `split-ext`
- Update to babashka process to v0.4.13: support `(process opts? & args)` syntax everywhere
- [#1438](https://github.com/babashka/babashka/issues/1438): expose `query-string` and `url-encode` functions from org.httpkit.client ([@bobisageek](https://github.com/bobisageek))
- Add `java.util.InputMismatchException`

## 1.0.167 (2022-11-30)

- [#1433](https://github.com/babashka/babashka/issues/1433): spec source as built-in fallback. When not including the
  [clojure.spec.alpha](https://github.com/babashka/spec.alpha) fork as a
  library, babashka loads a bundled version, when `clojure.spec.alpha` is required.
- [#1430](https://github.com/babashka/babashka/issues/1430): Fix issue with `bb tasks` throwing on empty display tasks list.
- Add note about BSOD when using WSL1, see [README.md/quickstart](https://github.com/LouDnl/babashka#quickstart)
- SCI: performance improvements
- Better error locations for interop ([@bobisageek](https://github.com/bobisageek))
- Fix [babashka/babashka.nrepl#59](https://github.com/babashka/babashka.nrepl/issues/59): do not output extra new line with cider pprint
- Use `namespace-munge` instead of `munge` for doing ns -> file lookup

## 1.0.166 (2022-11-24)

See the [Testing babashka scripts](https://blog.michielborkent.nl/babashka-test-runner.html) blog post for how to run tests with this release.

- Compatibility with Cognitest [test-runner](https://github.com/cognitect-labs/test-runner) and [tools.namespace](https://github.com/clojure/tools.namespace)
- Add `run-test` and `run-test-var` to `clojure.test`
- Compile distributed uberjar using GraalVM, fixes `babashka.process/exec` for Nix
- [#1414](https://github.com/babashka/babashka/issues/1414): preserve metadata on exec task function argument map
- [#1269](https://github.com/babashka/babashka/issues/1269): add lib tests for sluj ([@bobisageek](https://github.com/bobisageek))
- Update nix app example in docs
- Add `java.lang.Error` and `java.net.URLClassLoader` (only for compatibility with the `clojure.java.classpath` lib)
- Deps.clj `deps.clj: 1.11.1.1200`
- Upgrade timbre to `6.0.1`
- Performance improvements in SCI
- SCI: preserve stack information on `throw` expressions

## 1.0.165 (2022-11-01)

- Fix [#1401](https://github.com/babashka/babashka/issues/1401): mutation of `deftype` field should be visible in protocol method
- Fix [#1405](https://github.com/babashka/babashka/issues/1405): drop name metadata from conditionally defined var
- [#602](https://github.com/babashka/babashka/issues/602): add lib tests for clj-commons/fs ([@bobisageek](https://github.com/bobisageek))
- Add `java.net.URLConnection` class
- Add `java.time.zone.ZoneRules` class
- Copy more docstrings for core macros and vars
- Bump `core.async` to `1.6.673`
- Implement `in-ns` as function, rather than special form ([@SignSpice](https://github.com/SignSpice))
- Bump `deps.clj` to `1.11.1.1182`
- Bump GraalVM to `22.3.0`
- SCI: don't rely on metadata for record implementation

## 1.0.164 (2022-10-17)

- SCI: optimizations for `let`
- Add single argument read method support to PipedInputStream proxy ([@retrogradeorbit](https://github.com/retrogradeorbit))
- feat: Honor `*print-namespace-maps*` in pprint ([@ghoseb](https://github.com/ghoseb))
- [#1369](https://github.com/babashka/babashka/issues/1369): provide `.sha256` files for every released asset
- [#1397](https://github.com/babashka/babashka/issues/1397): Add `clojure.lang.Namespace` as alias for `sci.lang.Namespace`, such that `(instance? clojure.lang.Namespace *ns*)` returns `true` in bb
- [#1384](https://github.com/babashka/babashka/issues/1384): allow `.indexOf` on `LazySeq`
- [#1330](https://github.com/babashka/babashka/issues/1330): allow `(set! *warn-on-reflection*)` in programmatic nREPL
- Better error message when failing to load `bb.edn` ([@lispyclouds](https://github.com/lispyclouds))
- Pods: print and flush to `*out*` and `*err*` instead of using `println` ([@justone](https://github.com/justone))
- deps.clj: support for `CLJ_JVM_OPTS` and `JAVA_OPTS` ([@ikappaki](https://github.com/ikappaki))
- Fix `*print-namespace-maps*` when using `clojure.pprint` ([@ghoseb](https://github.com/ghoseb))
- Process: only slurp `*err*` when inputstream ([@ikappaki](https://github.com/ikappaki))
- Process: add `alive?` API function ([@grzm](https://github.com/grzm))
- Bump libraries: tools.cli, babashka.cli
- [#1391](https://github.com/babashka/babashka/issues/1391): include raw in `hiccup2.core` ns
- [#1391](https://github.com/babashka/babashka/issues/1391): support loading `hiccup.page` when adding hiccup to deps

## 0.10.163 (2022-09-24)

- [#808](https://github.com/babashka/babashka/issues/808): support `-Sdeps` option to support passing extra deps map which will be merged last
- [#1336](https://github.com/babashka/babashka/issues/1336): tasks subcommand doesn't work with global `-Sforce` option ([@bobisageek](https://github.com/bobisageek))
- [#1340](https://github.com/babashka/babashka/issues/1340): `defprotocol` methods are missing `:doc` metadata ([@bobisageek](https://github.com/bobisageek))
- [#1368](https://github.com/babashka/babashka/issues/1368): `-x`: do not pick up on aliases in `user` ns
- [#1367](https://github.com/babashka/babashka/issues/1367): Fix line number in clojure.test output ([@retrogradeorbit](https://github.com/retrogradeorbit))
- [#1370](https://github.com/babashka/babashka/issues/1370): Add `core.async` `to-chan!`, `to-chan!!`, `onto-chan!` ([@cap10morgan](https://github.com/cap10morgan))
- [#1358](https://github.com/babashka/babashka/issues/1358): Expose a subset of `java.lang.ref` to enable hooking into the destruction/GC of objects ([@retrogradeorbit](https://github.com/retrogradeorbit))
- [#1364](https://github.com/babashka/babashka/issues/1364): Be tolerant of unknown tags in `bb.edn`
- Add and expose `babashka.classes/all-classes` to get a list of all available classes (as `java.lang.Class` objects) ([@eerohele](https://github.com/eerohele))
- Add more reflection class methods ([@eerohele](https://github.com/eerohele))
- Bump `clj-yaml`
- Add `-x` help
- Set `TCP_NODELAY` in pods for performance
- Expose `clojure.main/with-bindings`
- Add `ThreadPoolExecutor` rejection policy classes ([@eerohele](https://github.com/eerohele))
- Download but don't run pods when `os.name` / `os.arch` don't match ([@cap10morgan](https://github.com/cap10morgan))
- Add `clojure.core.server/stop-server` ([@eerohele](https://github.com/eerohele))
- Add `ns-unalias`
- Add `AtomicInteger` and `AtomicLong` to full interop
- Add `PrintWriter-on`
- Improve `reify` error messages ([@retrogradeorbit](https://github.com/retrogradeorbit))
- Expose `core.async` `ManyToManyChannel`
- fs: add `write-lines`
- fs: add `write-bytes`
- [#1350](https://github.com/babashka/babashka/issues/1350): map `clojure.lang.Var` to `sci.lang.Var`
- Use temporary fork of `clj-yaml` with new `:load-all`, `:unknown-tag-fn`
  options and preserves strings with numbers that start with zeros as strings
  (this solves a problem when YAML 1.1 output is read as YAML 1.2.). Once
  upstream SnakeYAML 1.33 lands, this will be used again.

## 0.9.162 (2022-09-04)

Check out our new project: [bbin](https://github.com/babashka/bbin): install any Babashka script or project with one command. Thanks [@rads](https://github.com/rads)!

- Throw exception on attempt to reify multiple interfaces ([@retrogradeorbit](https://github.com/retrogradeorbit))
- Allow java.lang.Object reify with empty methods ([@retrogradeorbit](https://github.com/retrogradeorbit))
- [#1343](https://github.com/babashka/babashka/issues/1343): Fix postgres feature
- [#1345](https://github.com/babashka/babashka/issues/1345): add `javax.net.ssl.SSLException` and `java.net.SocketTimeoutException` classes ([@lread](https://github.com/lread))
- Fix `satisfies?` with marker protocol (no methods)
- Update `rewrite-clj`
- Update `deps.clj`
- Update `babashka.cli`
- Update `org.clj-commons/clj-yaml`
- `babashka.fs`: fix `expand-home` on Windows
- `babashka.fs`: expose `:win-exts`
- nREPL: preserve stacktrace on exception
- Fix [#1322](https://github.com/babashka/babashka/issues/1322): improve error location
- Fix [#1338](https://github.com/babashka/babashka/issues/1338): `add-watch` segfault
- Fix [#1339](https://github.com/babashka/babashka/issues/1339): resolve record name ending with dot.

## 0.9.161 (2022-07-31)

- Fix `exec`

## 0.9.160 (2022-07-29)

- Breaking: change `exec`, introduced in `0.9.159` to a function instead.
  You now write `(exec 'mynamespace.function)` instead.

## 0.9.159 (2022-07-29)

Read the introductory blog post about the new babashka CLI integration [here](https://blog.michielborkent.nl/babashka-tasks-meets-babashka-cli.html).

- [#1324](https://github.com/babashka/babashka/issues/1324): `-x` to invoke a function with babashka CLI
- [#1324](https://github.com/babashka/babashka/issues/1324): `babashka.tasks/exec` to invoke a function with babashka CLI in tasks
- SCI: don't eval metatada on defn body
- SCI issue 774: make interpreter stacktrace available to user
- `babashka.process`: improve `tokenize`
- Upgrade to GraalVM 22.2.0 (#1325)

## 0.8.157 (2022-07-01)

- Add compatibility with [`metosin/malli`](https://github.com/metosin/malli#babashka) `{:mvn/version "0.8.9"}`.
- Expose `babashka.nrepl.server/start-server!`- and `stop-server!`-functions to support programmatically starting
  an nrepl-server. `start-server!` is redefined to not require a sci-context as its first argument.
- Fix misspelling in script/uberjar: `BABASHKA_FEATURE_TRANSIT`

## 0.8.156 (2022-06-08)

- macOS aarch64 support. Upgrading via brew or the installer script should
  install the aarch64 version on an M1 system.
- Support for running [prismatic/schema](https://github.com/plumatic/schema)
  from source.  There is an open PR for babashka. Until it is merged you can use
  [this](https://github.com/borkdude/schema/tree/bb-test-suite) fork.
- SCI: many small improvements, especially in `defrecord` (discovered while
  trying to make `schema.core` work)
- Switch version schema to major.minor.release_count.
- babashka.nrepl: fix completions for static Java interop
- `fs/read-all-lines`, support charset
- fs: `strip` and `split-ext` are less reliant on file system and are now just
  string operations
- Bump cheshire
- Add `babashka.process/exec` for exec call (replacing the current process)
- Improve `babashka.process/tokenize`
- [#1264](https://github.com/babashka/babashka/issues/1264): add support for calling `ScheduledExecutorService`
- Add support for `sun.misc.SignalHandler`
- Add `java.net.BindException`, `clojure.lang.AFunction`, `AbstractMethodError`
- Upgrade httpkit to `2.6.0-RC1`
- Add `process/shell`, similar to `babashka.tasks/shell` but in process ns
- pods: fix benign socket closed exception error output

## 0.8.2 (2022-05-06)

- Convey `*print-length*` to pprint and allow `set!`
- `babashka.nrepl`: support pprint length
- SCI: support invoking field, without dash
- Add compatibility with clojure numeric tower
- Update deps.clj to tools jar `1.11.1.1113`
- Compatibility with fipp and puget
- Fix [#1233](https://github.com/babashka/babashka/issues/1233): don't print error to stdout in prepl
- Update process with `:pre-start-fn` option
- Update fs with `cwd` and Windows glob improvements
- Expose edamame, fixes [#549](https://github.com/babashka/babashka/issues/549) and [#1258](https://github.com/babashka/babashka/issues/1258) (#1259)
- Support `BABASBHKA_PODS_DIR` environment variable

## 0.8.1 (2022-04-15)

- Add `prepare` subcommand to download deps & pods and cache pod metadata
- [#1041](https://github.com/babashka/babashka/issues/1041): Improve error message when regex literal in EDN config
- [#1223](https://github.com/babashka/babashka/issues/1223): Ensure that var metadata (specifically `:name`) aligns with the var's symbol (which in turn ensures that `doc` will print the var's name)
- [#556](https://github.com/babashka/babashka/issues/556) Add server-status to org.httpkit.server
- [#1231](https://github.com/babashka/babashka/issues/1231): missing methods in `reify` should fall back to default interface methods
- Fix destructuring in defrecord protocol impls
- Support `*print-dup*`

## 0.8.0 (2022-04-04)

### New

- [#863](https://github.com/babashka/babashka/issues/863): allow pods to be declared in `bb.edn` and load them when required. See [pod library docs](https://github.com/babashka/pods#in-a-babashka-project) and the entry in the [babashka book](https://book.babashka.org/#_pods_in_bb_edn) for details.

### Enhanced

- [#1216](https://github.com/babashka/babashka/issues/1216): support `core.async/alts!` using polyfill
- [#1220](https://github.com/babashka/babashka/issues/1220): add reflection on java.util.concurrent.Future
- [#1211](https://github.com/babashka/babashka/issues/1211): return exit code 130 on sigint
- [#1224](https://github.com/babashka/babashka/issues/1224): add `proxy` support for `java.io.PipedInputStream` and `java.io.PipedOutputStream`. Add reflection for `java.utils.Scanner`.
- [babashka.curl#43](https://github.com/babashka/babashka.curl/issues/43) fix: last set-cookie headers on a page overwrites the ones before
- [#1216](https://github.com/babashka/babashka/issues/1216): fix `core.async` alts example with polyfill
- SCI: support `let*` special form
- Add compatibility with GraalVM 22.1
- Bump timbre
- Bump Clojure to 1.11.0
- Pods: support Rosetta2 fallback
- Process: fix for pprint
- Fs: improvement for which: do not match on local paths
- Proxy support for PipedInputStream and PipedOutputStream
- Expose `java.util.Scanner` for interop
- Bump Selmer
- Add `->Eduction`
- Add `*unchecked-math` for compatibility

## 0.7.8 (2022-03-13)

This release improves compatibility with several libraries: [loom](https://github.com/aysylu/loom), [hugsql.core](https://www.hugsql.org) and [specter](https://github.com/redplanetlabs/specter)!

To use specter in babashka, use the following coordinates:

``` clojure
{:deps {com.rpl/specter {:mvn/version "1.1.4"}}}
```

- Add `clojure.data.priority-map` as built-in library - this makes babashka compatible with [aysylu/loom](https://github.com/aysylu/loom)
- Add part of `clojure.tools.reader.reader-types` to support [hugsql.core](https://www.hugsql.org)
- [#1204](https://github.com/babashka/babashka/issues/1204) add property `babashka.config` to reflect `bb.edn` location ([@mknoszlig](https://github.com/mknoszlig))
- Several fixes and enhancements to run Red Planet Lab's [specter](https://github.com/borkdude/specter/commit/8ba809a2cd35d3b6f8c5287e6bd3b4e06e42f6dc) library in babashka
- [#1199](https://github.com/babashka/babashka/issues/1199): support `print-method` impls on records
- `babashka.fs`: add `windows?` predicate
-  SCI: add `*clojure-version*` and `(clojure-version)`
- Add `java.util.zip.Deflater` and `java.util.zip.DeflaterOutputStream`
- SCI: implement `declare` as macro
- [#938](https://github.com/babashka/babashka/issues/938): drop location metadata from symbols, except top level

## 0.7.7 (2022-03-04)

### New

- [#1187](https://github.com/babashka/babashka/issues/1187) tasks: Add `:result` key to `(current-task)` map that can be used in `:leave` task hook
- [#1192](https://github.com/babashka/babashka/issues/1192): expose `*assert*`
- Add `clojure.instant/parse-timestamp`
- Compatibility with [at-at](https://github.com/overtone/at-at) by adding:
  - `java.text.SimpleDateFormat`
  - `java.util.concurrent.ThreadPoolExecutor`
  - `java.util.concurrent.ScheduledThreadPoolExecutor`
- Add `pprint/get-pretty-writer`

### Enhancements

- [#1190](https://github.com/babashka/babashka/issues/1190) tasks: task dependencies resolve as core.async channels
- Bump tools deps jar to `1.10.3.1087`

## 0.7.6 (2022-02-24)

Please leave some feedback about babashka in the [2022 Q1 Survey](https://forms.gle/ko3NjDg2SwXeEoNQ9)!

- SCI performance improvements
- Bump clj-yaml to 0.7.1.108
- [#1181](https://github.com/babashka/babashka/issues/1181): clojure.test report does not respect *test-out* correctly
- [#1180](https://github.com/babashka/babashka/issues/1180): limit bb tasks output to first line of docstring
- babashka.process: support appending to `:out` file
- babashka.fs: add `create-temp-file`, `read-attributes*`, `zip`

## 0.7.5 (2022-02-16)

Please leave some feedback about babashka in the [2022 Q1 Survey](https://forms.gle/ko3NjDg2SwXeEoNQ9)!

- SCI: Performance improvements for loops and varargs function invocation.
- Fix [#1170](https://github.com/babashka/babashka/issues/1170): `defmacro` with a `defrecord` inside fails to resolve classname in protocol implementation.
- Bump deps.clj to tools jar `1.10.3.1082`.
- Upgrade to GraalVM 22.0.0.2.
- Add `halt-when`.
- Add `java.io.Data` classes
- Add compatibility with [clojure-msgpack](https://github.com/edma2/clojure-msgpack)
- Upgrade to clojure 11 beta1
- Bump transit to 1.0.329

## 0.7.4 (2022-01-25)

Please leave some feedback about babashka [here](https://forms.gle/ko3NjDg2SwXeEoNQ9).

- Add new namespace from clojure 1.11: `clojure.math`
- Add new vars from clojure 1.11: `abs`, `iteration`
- Add compatibility with `org.clojure/algo.monads`
- SCI: support `:as-alias`
- SCI: add `pop!` ([@kbaba1001](https://github.com/kbaba1001))
- `deps.clj`: update to clojure CLI 1.10.3.1058
- Add metabom jar to docker images [#1133](https://github.com/babashka/babashka/issues/1133) ([@kipz](https://github.com/kipz), [@lispyclouds](https://github.com/lispyclouds))
- Add opencontainers annotations to docker image [#1134](https://github.com/babashka/babashka/issues/1134) ([@kipz](https://github.com/kipz), [@lispyclouds](https://github.com/lispyclouds))
- Fix Alpine Linux Docker images in CI script [#1140](https://github.com/babashka/babashka/issues/1140) ([@kipz](https://github.com/kipz), [@lispyclouds](https://github.com/lispyclouds))
- `babashka.fs`: create dirs in `copy-tree` ([@duzunov](https://github.com/duzunov))
- SCI: fix order of metadata evaluation ([@erdos](https://github.com/erdos))
- Fix: cannot take value of macro of `->`
- Fix [#1144](https://github.com/babashka/babashka/issues/1144): cannot create multidimensional arrays
- Fix [#1143](https://github.com/babashka/babashka/issues/1143): allow optional (ignored) `--` when using using `--main` ([@grzm](https://github.com/grzm))
- SCI: throw when `recur` is used from non-tail position
- Add more libraries to CI lib tests ([@cljwalker](https://github.com/cljwalker))
- Upgrade several built-in deps: `org.clojure/clojure`, `cheshire`, `core.async`, `test.check`

## 0.7.3 (2021-12-30)

- Do not require java for bb tasks without deps [#1123](https://github.com/babashka/babashka/issues/1123), [#1124](https://github.com/babashka/babashka/issues/1124)

## 0.7.2 (2021-12-29)

- Add `spy` macro from `taoensso.timbre` [#1087](https://github.com/babashka/babashka/issues/1087)
- Better error for higher order fn arity mismatch
- Check `shasum` / `sha256sum` in `PATH` on install script ([@thiagokokada](https://github.com/thiagokokada))
- Build arm64 docker image in CI [#1099](https://github.com/babashka/babashka/issues/1099) ([@cap10morgan](https://github.com/cap10morgan))
- Upgrade to `edamame` v0.0.19
- Load tasks and deps from other bb.edn file using `--config` and `--deps-root` options [#1110](https://github.com/babashka/babashka/issues/1110)
- Uberscript improvements [#584](https://github.com/babashka/babashka/issues/584), [#1037](https://github.com/babashka/babashka/issues/1037)
- Include native elements in printed stacktrace [#1105](https://github.com/babashka/babashka/issues/1105)
- Missing error message when exception happens in REPL print [#1116](https://github.com/babashka/babashka/issues/1116)
- Undeprecate `$` in babashka.process
- Add lots of library tests to CI ([@cldwalker](https://github.com/cldwalker))
- Release SNAPSHOT builds to
  [babashka-dev-builds](https://github.com/babashka/babashka-dev-builds/releases)
  (use only for testing)

## 0.7.0 (2021-12-10)

- Add compatibility with `clojure.spec.alpha`. See
  [babashka/spec.alpha](https://github.com/babashka/spec.alpha) and this [blog
  post](https://blog.michielborkent.nl/using-clojure-spec-alpha-with-babashka.html).
- Add `to-array-2d`, `aclone`, `areduce` and `amap` ([@MrEbbinghaus](https://github.com/MrEbbinghaus))
- Add `inst-ms`
- Add `java.util.StringTokenizer`
- `clojure.core/read` can read with `PushbackReader` that is not `LineNumberingPushbackReader`
- Allow macroexpand on `for` and `doseq` ([@erdos](https://github.com/erdos))
- Add `clojure.instant/read-instant-date`
- Add `StackTraceElement->vec`
- Add `memfn`
- Implement Java field access (for `clojure.spec.alpha`)
- Warn on requiring `clojure.spec.alpha`, suggesting to use [babashka/spec.alpha](https://github.com/babashka/spec.alpha)
- Warn on requiring `clojure.core.specs.alpha`, suggesting to explicitly add it to deps
- Deprecate `$` in babashka.process (still available, but no longer recommended)

## 0.6.8 (2021-12-02)

- Add `reader-conditional?`, `test`
- Deps.clj: bump to tools jar `1.10.3.1040`
- Babashka.process: support `deref` with timeout ([@SevereOverfl0w](https://github.com/SevereOverfl0w))
- Add new functions from clojure 1.11 alpha 3 except `clojure.java.math`
- nREPL server: catch `Throwable` instead of `Exception`, fixes hanging with `assert`

## 0.6.7 (2021-11-29)

Minor bugfix release:

- `print-deps` included `:local/root` dependency which is not valid outside babashka repo
- `fs/which` edge case improvement on Windows [#1083](https://github.com/babashka/babashka/issues/1083)

## 0.6.6 (2021-11-29)

-  Resolve program in `babashka.process` on Windows using known extensions. This
   means you can now invoke `(shell "yarn")` and it will work on both Unix-like
   systems and Windows.
- Add `babashka.core` namespace with `windows?` predicate.
- Add `fs/with-temp-dir` to `babashka.fs` ([@hugoduncan](https://github.com/hugoduncan))
- Add `fs/home` and `fs/expand-home` to `babashka.fs` ([@Kineolyan](https://github.com/Kineolyan))
- `clojure.core/read` improvements: support `:eof` + `:read-cond`
- Add support `*read-eval*`, `*default-reader-fn*` and `*reader-resolver*` dynamic vars to be used with `clojure.core/read`.
- Add `SQLITE` feature flag ([@nikvdp](https://github.com/nikvdp))
- Add `javax.crypto.Mac` and `javax.crypto.spec.SecretKeySpec` classes to support development of [yaaws-api](https://github.com/grzm/yaaws-api) ([@grzm](https://github.com/grzm))
- Add `java.net.Inet4Address` and `java.net.Inet6Address` classes
- Fix `--version` option, don't read cp file. [#1071](https://github.com/babashka/babashka/issues/1071) ([@bobisageek](https://github.com/bobisageek))
- Add classes to support running the
  [xforms](https://github.com/cgrand/xforms) library from source:
  - `java.util.ArrayDeque`
  - `java.util.ArrayList`
  - `java.util.Collections`
  - `java.util.Comparator`
  - `java.util.NoSuchElementException`
- `babashka.curl`: support `:as :bytes` option to download binary file
- Add compatibility with [hato](https://github.com/gnarroway/hato) and
  [clj-http-lite](https://github.com/clj-commons/clj-http-lite) insecure feature
  by adding classes:
  - `java.net.CookiePolicy`
  - `java.net.http.HttpTimeoutException`
  - `javax.net.ssl.HostnameVerifier`
  - `javax.net.ssl.HttpsURLConnection`
  - `javax.net.ssl.KeyManagerFactory`
  - `javax.net.ssl.SSLSession`
  - `javax.net.ssl.TrustManagerFactory`
  - `java.security.KeyStore`
  - `java.util.zip.Inflater`
  - `java.util.zip.ZipException`

## 0.6.5 (2021-11-13)

- Compatibility with a [fork of
  tools.namespace](https://github.com/babashka/tools.namespace). This allows
  running the Cognitect
  [test-runner](https://github.com/cognitect-labs/test-runner) (Cognitest) from source.
- Add various `tools.build` related classes for running parts of tools.build
  with bb ([@hugoduncan](https://github.com/hugoduncan)). Keep an eye on [this
  repo](https://github.com/babashka/tools.bbuild).
- Deps.clj: upgrade tools jar, support checking manifest staleness (see [TDEPS-83](https://clojure.atlassian.net/browse/TDEPS-83))
- Add `clojure.lang.IPersistentList` ([@FieryCod](https://github.com/FieryCod))
- The [contajners](https://github.com/lispyclouds/contajners) library is now compatible with babashka
- Support `Object` `toString` override on defrecords [#999](https://github.com/babashka/babashka/issues/999).
- Bump to GraalVM 21.3.0 JVM 11
- Bump `core.async` to `1.4.627`
- Bump edamame to `v0.0.14`, fixes parsing of `foo@bar`
- Fix segfault when reifying `FileVisitor` with `visitFileFailed` [#1055](https://github.com/babashka/babashka/issues/1055)
- Add `PGProperty` fields to reflection config (fix for postgres feature flag) [#1046](https://github.com/babashka/babashka/issues/1046) ([@bobisageek](https://github.com/bobisageek))
- Fix for `babashka.fs/unzip` when entry in dir comes before dir in entries
- Calling `.close` on `DirectoryStream` fails [#1061](https://github.com/babashka/babashka/issues/1061)
- Add support for `java.nio.file.attribute.BasicFileAttributes`

## 0.6.4

- Fix for `DEPS_CLJ_TOOLS_VERSION` introduced in deps.clj bundled in 0.6.3

## 0.6.3

- Add `java.security.Provider` and `java.security.Security`. This adds compatibility with [clj-commons/digest](https://github.com/clj-commons/digest).
- Fix mapping for `babashka.fs/unzip` [#1030](https://github.com/babashka/babashka/issues/1030)
- Pods: support metadata in pod vars, like docstrings ([@quoll](https://github.com/quoll))
- babashka.curl: support `:follow-redirects false` ([@sudorock](https://github.com/sudorock))
- Add support for `--init` as a file to be loaded before evaluation actions [#1033](https://github.com/babashka/babashka/issues/1033) ([@bobisageek](https://github.com/bobisageek))
- Bump rewrite-clj to v1.0.699-alpha ([@yannvanhalewyn](https://github.com/yannvanhalewyn))
- Fix `BABASHKA_FEATURE_POSTGRESQL` feature flag, initialize `java.sql.SQLException` build time [#1040](https://github.com/babashka/babashka/issues/1040)
- Deps.clj: upgrade to tools version `1.10.3.998` and include new
  `DEPS_CLJ_TOOLS_VERSION` environment variable to use older or newer tools jar.

## 0.6.2

- Add `java.util.zip.ZipFile`, `java.util.stream.BaseStream`
- Fix data reader for clojure.data.xml and `*input*` [#1004](https://github.com/babashka/babashka/issues/1004) ([@bobisageek](https://github.com/bobisageek))
- Upgrade `deps.clj` (matches clojure CLI `1.10.986`)
- Print locals only when debug option is enabled [#1015](https://github.com/babashka/babashka/issues/1015)

### SCI:

- Fix order of protocol handling wrt/ `extend-type`, `defrecord` and `:extend-via-metadata`

### babashka.curl:

- Support keywords as query and form param keys ([@lispyclouds](https://github.com/lispyclouds))

### babashka.nrepl:

- Fix hanging CIDER [#45](https://github.com/babashka/babashka.nrepl/issues/45)

### babashka.fs:

-  Add `fs/unzip`

## 0.6.1

- Fix for `java-http-clj` `send-async` [#997](https://github.com/babashka/babashka/issues/997)
- Add `PipedInput/OutputStream` [#1001](https://github.com/babashka/babashka/issues/1001)
- `aarch64` static binaries are compiled with `"-H:+StaticExecutableWithDynamicLibC"`

SCI:

- Self-referential function returns wrong binding in presence of laziness
  [#1006](https://github.com/babashka/babashka/issues/1006)

## 0.6.0

- Support for `java.net` HTTP Client. This enables running
  [java-http-clj](https://github.com/schmee/java-http-clj) from source. The raw
  interop is the first part of a multi-stage plan to move all http related
  scripting towards `java.net.http` in favor of the other two solutions
  currently available in `bb`: `babashka.curl` and `org.httpkit.client`. ([@grzm](https://github.com/grzm))
- Add `*print-readably*` and `*flush-on-newline*` [#959](https://github.com/babashka/babashka/issues/959)
- Support `:clojure.core/eval-file metadata` [#960](https://github.com/babashka/babashka/issues/960)
- Add `clojure.data.xml/alias-uri` [#995](https://github.com/babashka/babashka/issues/995)
- Make REPL requires available in expression on command line [#972](https://github.com/babashka/babashka/issues/972) ([@bobisageek](https://github.com/bobisageek))
- Fix docstrings and metadata for large number of vars [#957](https://github.com/babashka/babashka/issues/957) ([@bobisageek](https://github.com/bobisageek))
- Upgrade `deps.clj` / `tools.jar` to match Clojure CLI 1.10.3.967
- Add (limited) support for `java.lang.reflect.Method` (`getName` only) [#969](https://github.com/babashka/babashka/issues/969)
- Use tagged-literal for unknown tags when reading EDN via `*input*` [#975](https://github.com/babashka/babashka/issues/975) ([@bobisageek](https://github.com/bobisageek))
- Logging feature flag and `tools.logging.readable` [#981](https://github.com/babashka/babashka/issues/981) ([@bobisageek](https://github.com/bobisageek))
- Migrate GraalVM config to uberjar [#973](https://github.com/babashka/babashka/issues/973) ([@ericdallo](https://github.com/ericdallo))
- Upgrade to GraalVM 21.2.0

## 0.5.1

- Add new `print-deps` subcommand for printing a `deps.edn` map and classpath
  which includes all built-in deps. This can be used for editor tooling like
  Cursive and clojure-lsp, but also for migrating a babashka project to a Graal
  native-image project.
- Upgrade `clj-yaml` to 0.7.107 which adds two new vars: `generate-stream`, `parse-stream`
- Add `timbre/merge-config!`
- Add `strip-ext` to `babashka.fs` ([@corasaurus-hex](https://github.com/corasaurus-hex))
- Fixed: `with-open` fails on `java.io.PrintWriter` [#953](https://github.com/babashka/babashka/issues/953)
- Upgrade `deps.clj` to match Clojure CLI `1.10.3.933`
- Upgrade several other deps

## 0.5.0

Babashka proper:

- Add `clojure.tools.logging` with `taoensso.timbre` as the default implementation
- Source compatibility with `org.clojure/data.json {:mvn/version "2.4.0"}`
- Support `pprint/formatter-out` [#922](https://github.com/babashka/babashka/issues/922)
- Support `pprint/cl-format` with `with-out-str` [#930](https://github.com/babashka/babashka/issues/930)
- Support passing `GITLIBS` via `:extra-env` in `clojure` to set git lib dir:
  `(clojure {:extra-env {"GITLIBS" ".gitlib"}} ...)` [#934](https://github.com/babashka/babashka/issues/934)
- Add `--force` option to force recomputation of babashka deps classpath.
- Add `java.io.FileInputStream`. This fixes compatibility with [replikativ/hasch](https://github.com/replikativ/hasch).
- Update Selmer to `1.12.44`, include `<<` interpolation macro
- Passing form on Windows with question mark breaks evaluation [#889](https://github.com/babashka/babashka/issues/889)
- Fix `(read-line)` in REPL [#899](https://github.com/babashka/babashka/issues/899)
- `babashka.tasks/clojure` with `:dir` option doesn't resolve deps in `:dir` [#914](https://github.com/babashka/babashka/issues/914)

Deps.clj:

Update to v0.0.16 which corresponds to clojure CLI `1.10.3.855`.

Sci:

- Perf improvements
- `case` expression generated from macro doesn't work correctly
- Fix stacktrace with invalid import [borkdude/sci#589](https://github.com/borkdude/sci/issues/589)

Special thanks to:

- [@bobisageek](https://github.com/bobisageek) for spending time and energy on
getting the majority of tests to work on Windows.
- [@ptaoussanis](https://github.com/ptaoussanis) for creating [timbre](https://github.com/ptaoussanis/timbre).
- [@puredanger](https://github.com/puredanger) for accepting patches to
  [data.json](https://github.com/clojure/data.json) which made it compatible
  with babashka.

## 0.4.6

- Upgrade to GraalVM 21.1, fixes [#884](https://github.com/babashka/babashka/issues/884)

## 0.4.5

Babashka proper:

- Add `java.net.InetSocketAddress`
- Add support for slingshot [#675](https://github.com/babashka/babashka/issues/675)
- Add STM facilities (`dosync`, `ref`, etc.)
- Fix `.wait`, `.notify` interop on arbitrary classes

Deps.clj (used for resolving deps and `clojure` invocations):

- Fix JVM option parsing [#46](https://github.com/borkdude/deps.clj/issues/46)

Sci: various minor performance improvements.

## 0.4.4

Babashka proper:

- Print ex-data in error report [#730](https://github.com/babashka/babashka/issues/730) ([@GreshamDanielStephens](https://github.com/GreshamDanielStephens), [@rng-dynamics](https://github.com/rng-dynamics))
- Tasks: support dynamic vars [#865](https://github.com/babashka/babashka/issues/865)
- Tasks: use stable namespace when using `run` [#865](https://github.com/babashka/babashka/issues/865)
- Add `java.lang.ProcessHandle$Info` [#872](https://github.com/babashka/babashka/issues/872)
- Add `java.util.Optional` [#872](https://github.com/babashka/babashka/issues/872)
- Add `java.lang.StackTraceElement` (to gain compatibility with libraries such as [omniconf](https://github.com/grammarly/omniconf))

Babashka.nrepl:

- Error reporting improvement [#40](https://github.com/babashka/babashka.nrepl/issues/865)

Sci:

- Support trailing metadata in `defn`

## 0.4.3

- Add `cognitect.transit/tagged-value`, needed for sql pods

## 0.4.2

Babashka proper:

- Improve `clojure.java.browse`, add `*open-url-script*` [#846](https://github.com/babashka/babashka/issues/846) ([@thiagokokada](https://github.com/thiagokokada))
- Add `--checksum` option to install script [#842](https://github.com/babashka/babashka/issues/842) ([@thiagokokada](https://github.com/thiagokokada))
- Add more agent functions and fix binding conveyance
- Better error handling for parallel tasks [#847](https://github.com/babashka/babashka/issues/847)
- Use `sequential?` for identifying if the script output needs splitting ([@arichiardi](https://github.com/arichiardi))

Babashka.pods:

- Allow pods to set custom transit read and write handlers

## 0.4.1

- Base static linux build on musl. The binary should now work in most linuxes
  out of the box. ([@lispyclouds](https://github.com/lispyclouds),
  [@thiagokokada](https://github.com/thiagokokada))
- Add `NullPointerException` to default imports
- Add `thread-bound?` function
- Expose escaping functions from `selmer.util` [#835](https://github.com/babashka/babashka/issues/835)
- Fix Windows GraalVM config for httpkit
- Add `:error-fn` option to `shell` [#836](https://github.com/babashka/babashka/issues/836)
- Add `babashka.task` `System` property [#837](https://github.com/babashka/babashka/issues/837)
- Allow thread-first with `shell` like `babashka.process` [#829](https://github.com/babashka/babashka/issues/829)

## 0.4.0 (2021-05-08)

Babashka proper:

- Add [Task runner](https://book.babashka.org/#tasks) feature
- Add `java.util.zip.ZipOutputStream` class
- Add `java.text.ParseException` exception class to support
  [jasentaa](https://github.com/rm-hull/jasentaa) parser combinator library
- Update Selmer to 1.12.40

SCI:

- Better error msg for protocol not found or class

## 0.3.8

- Add [Selmer](https://github.com/yogthos/Selmer) to built-in libraries [#821](https://github.com/babashka/babashka/issues/821)
- Don't throw when `PATH` isn't set during deps resolving ([@ieugen](https://github.com/ieugen))
- Add `with-precision` macro [#662](https://github.com/babashka/babashka/issues/662)
- Task changes and improvements, see [issue](https://github.com/babashka/babashka/issues/778)

## 0.3.7

- Ignore local and global deps.edn when resolving deps for `bb.edn` [#807](https://github.com/babashka/babashka/issues/807)
- Use `IllegalArgumentException` when throwing on duplicate case constants [#809](https://github.com/babashka/babashka/issues/809)
- Fix --classpath when no additional args are passed [#811](https://github.com/babashka/babashka/issues/811)
- Task changes and improvements, see [issue](https://github.com/babashka/babashka/issues/778)

## 0.3.6

Babashka proper:

- Add check for arg count to `for` macro [#767](https://github.com/babashka/babashka/issues/767)
- Ignore empty classpath entries [#780](https://github.com/babashka/babashka/issues/780)
- Fix uberjar CLI parsing and throw when no classpath is provided [#780](https://github.com/babashka/babashka/issues/780)
- Support `:min-bb-version` in `bb.edn` See [docs](https://book.babashka.org/#_bb_edn). [#663](https://github.com/babashka/babashka/issues/663)
- Tasks improvements. See [issue](https://github.com/babashka/babashka/issues/778).

Deps.clj:

- Windows fixes

Babashka.fs:

- Allow dir as dest in `copy` [#24](https://github.com/babashka/fs/issues/24)
- Allow dir as dest in `move` [#25](https://github.com/babashka/fs/issues/25)

## 0.3.5

- Support [binf.cljc](https://github.com/helins/binf.cljc) library by adding `ByteBuffer` and `Charset`-related classes [#784](https://github.com/babashka/babashka/issues/784)
- Tasks improvements. See [issue](https://github.com/babashka/babashka/issues/778).
- Add `java.security.SecureRandom` [#790](https://github.com/babashka/babashka/issues/790)

Sci:

- Add `aset-byte`, `aset-boolean`, `aset-short`, etc.
- Add `bit-clear`
- Add `bound-fn` and `bound-fn*`

## v0.3.4

Babashka:

- Tasks improvements. See [issue](https://github.com/babashka/babashka/issues/778).

Deps.clj:

- Fix arg parsing when invoking from Powershell [#42](https://github.com/borkdude/deps.clj/issues/42)

## v0.3.3

Babashka:

- Fix building uberjar with classpath from `bb.edn` [#776](https://github.com/babashka/babashka/issues/776)
- Provide linux arm64 static binaries [#782](https://github.com/babashka/babashka/issues/782)
- Upgrade to Clojure `1.11.0-alpha1` to get full map passing to kwargs function support
- First cut of bb tasks [#778](https://github.com/babashka/babashka/issues/778). This is a preview version which is expected to
  change. Please try it out but use with caution.

Deps.clj:

- Bump tools jar to to 1.10.3.822

Fs:

- `delete-tree` should not throw when dir does not exist [#22](https://github.com/babashka/fs/issues/22)

Sci:

- Bug with protocol methods in record where later arg overrides "this" [#557](https://github.com/borkdude/sci/issues/557)
- Support `:rename` in `:refer-clojure` [#558](https://github.com/borkdude/sci/issues/558)

## 0.3.2

- Include [rewrite-clj](https://github.com/clj-commons/rewrite-clj) into babashka [#769](https://github.com/babashka/babashka/issues/769) .

## 0.3.1

Babashka proper:

- Support `bb.edn` project config with `:paths` and `:deps`. See [docs](https://book.babashka.org/index.html#_bb_edn).
- Rewrite CLI arg parsing to to subcommand style invocations: `bb --uberjar` becomes `bb uberjar`
- Support fully qualified symbol in `--main` option [#758](https://github.com/babashka/babashka/issues/758). See [docs](https://book.babashka.org/index.html#_invoking_a_main_function ).
- Support new `doc` option to retrieve a docstring from the command line

Babashka.fs:

- Create target dir automatically in `copy-tree`

Babashka.nrepl:

- Implement `cider-nrepl` `info` / `lookup` op [#30](https://github.com/babashka/babashka.nrepl/issues/30) ([@brdloush](https://github.com/brdloush))

Babashka.process:

- Support tokenizing single string [#39](https://github.com/babashka/process/issues/39)
- Support `:extra-env` option [#40](https://github.com/babashka/process/issues/40)

Deps.clj:

- Catch up with Clojure CLI 1.10.3.814 [#40](https://github.com/borkdude/deps.clj/issues/40)

Sci:

- Support new kwargs handling from 1.11.0 [#553](https://github.com/borkdude/sci/issues/553)
- Allow dynamic `:doc` on `def`/`defn` [#554](https://github.com/borkdude/sci/issues/554)

## 0.3.0

### New

- Linux support for AArch64 [#241](https://github.com/babashka/babashka/issues/241). This means you can now run babashka on Raspberry Pi 64bit and Chromebooks with ARM 64-bit processors!

A major thanks to [CircleCI](https://circleci.com/) for enabling AArch64 support
in the babashka organization and [GraalVM](http://graalvm.org/) for supporting this platform.

### Enhancements / fixes

- Fix `print-method` when writing to stdout [#667](https://github.com/babashka/babashka/issues/667)
- Fix interop with `System/out` [#754](https://github.com/babashka/babashka/issues/754)
- Support [version-clj](https://github.com/xsc/version-clj) v2.0.1 by adding `java.util.regex.Matcher` to the reflection config
- Distribute linux and macOS archives as `tar.gz`. The reason is that `unzip` is
  not pre-installed on most unix-y systems. ([@grazfather](https://github.com/grazfather))

Babashka.fs:

- Fix globbing on Windows
- Fix Windows tests
- Fix issue with `copy-tree` when dest dir doesn't exist yet

Thanks [@lread](https://github.com/lread) for his help on fixing issues with Windows.

Sci:

- Support `:reload-all` [#552](https://github.com/borkdude/sci/issues/552)
- Narrow `reify` to just one class. See discussion in
  [sci#549](https://github.com/borkdude/sci/issues/549).
- Add preliminary support for `proxy` (mainly to support pathom3 smart maps)
  [sci#550](https://github.com/borkdude/sci/issues/550).

Thanks to [@wilkerlucio](https://github.com/wilkerlucio) and
  [@GreshamDanielStephens](https://github.com/GreshamDanielStephens) for their
  help and discussions.

## v0.2.13

### Enhancements / fixes

- Add more interfaces to be used with `reify` ([@wilkerlucio](https://github.com/wilkerlucio)) (mostly to support smart maps with [pathom3](https://github.com/wilkerlucio/pathom3))

Babashka.curl:

- Use `--data-binary` when sending files or streams [#35](https://github.com/babashka/babashka.curl/issues/35)

Babashka.fs:

- Add `create-link` and `split-paths` ([@eamonnsullivan](https://github.com/eamonnsullivan))
- Add `split-ext` and `extension` ([@kiramclean](https://github.com/kiramclean))
- Add `regular-file?`([@tekacs](https://github.com/tekacs))
- Globbing is always recursive but should not be [#18](https://github.com/babashka/fs/issues/18)

Sci:

- Allow combinations of interfaces and protocols in `reify` [#540](https://github.com/borkdude/sci/issues/540)
  ([@GreshamDanielStephens](https://github.com/GreshamDanielStephens))
- Fix metadata on non-constant map literal expression [#546](https://github.com/borkdude/sci/issues/546)

## 0.2.12

### Enhancements / fixes

- Fix false positive cyclic dep problem with doric lib [#741](https://github.com/babashka/babashka/issues/741)

## 0.2.11

### Enhancements / fixes

- Use default `*print-right-margin*` value from `clojure.pprint`
- Upgrade httpkit to 2.5.3 [#738](https://github.com/babashka/babashka/issues/738)
- Upgrade tools.cli to 1.0.206
- Add several classes to be used with `defprotocol` (`PersistentVector`, `PersistentHashSet`, ...)
- Support reifying `clojure.lang.IFn` and `clojure.lang.ILookup`

Sci:

- Detect cyclic load dependencies [#531](https://github.com/borkdude/sci/issues/531)
- Pick fn arity independent of written order [#532](https://github.com/borkdude/sci/issues/532) ([@GreshamDanielStephens](https://github.com/GreshamDanielStephens))
- `(instance? clojure.lang.IAtom 1)` returns `true` [#537](https://github.com/borkdude/sci/issues/537)
- Add `dissoc!`([@wilkerlucio](https://github.com/wilkerlucio))
- Add `force`
- Fix `ns-unmap` on referred var [#539](https://github.com/borkdude/sci/issues/539)

Babashka.nrepl:

- Fix printing in lazy value [#36](https://github.com/babashka/babashka.nrepl/issues/36)
- Update link in nREPL server message [#37](https://github.com/babashka/babashka.nrepl/issues/37)

## 0.2.10

Sci:

- Priorize referred vars over vars in current ns [#527](https://github.com/borkdude/sci/issues/527)
- If with falsy literal returns nil [#529](https://github.com/borkdude/sci/issues/529)

## 0.2.9

### New

- Include [babashka.fs](https://github.com/babashka/fs)

### Enhancements / fixes

- Upgrade to GraalVM 21.0.0 [#712](https://github.com/babashka/babashka/issues/712)

Babashka.nrepl:

- Implement pprint support [#18](https://github.com/babashka/babashka.nrepl/issues/18) ([@kolharsam](https://github.com/kolharsam), [@grazfather](https://github.com/grazfather), [@bbatsov](https://github.com/bbatsov))

Sci:

- Fix error reporting in case of arity error [#518](https://github.com/borkdude/sci/issues/518)
- Shadowing record field names in protocol functions [#513](https://github.com/borkdude/sci/issues/513)
- Fix destructuring in protocol method for record [#512](https://github.com/borkdude/sci/issues/512)
- Faster processing of maps, sets and vectors [#482](https://github.com/borkdude/sci/issues/482)
- Prioritize current namespace vars in syntax quote [#509](https://github.com/borkdude/sci/issues/509)
- Fix ns-publics to not include refers [#520](https://github.com/borkdude/sci/issues/520)
- Add `refer-clojure` macro [#519](https://github.com/borkdude/sci/issues/519)

## v0.2.8

### New

- Include [clojure.core.match](https://github.com/clojure/core.match) [#594](https://github.com/babashka/babashka/issues/594)
- Include [hiccup](https://github.com/weavejester/hiccup) [#646](https://github.com/babashka/babashka/issues/646)
- Include [clojure.test.check](https://github.com/clojure/test.check) [#487](https://github.com/babashka/babashka/issues/487). Included namespaces:
  - clojure.test.check
  - clojure.test.check.generators
  - clojure.test.check.properties

### Fixed / enhanced

- Fix symbol resolution in syntax quote when overwriting core var
- Performance enhancements

## v0.2.7

### New

- Add Alpine [Docker images](https://hub.docker.com/repository/registry-1.docker.io/babashka/babashka/tags?page=1&ordering=last_updated) [#699](https://github.com/babashka/babashka/issues/699) ([@lispyclouds](https://github.com/lispyclouds))
- Add `pp` from `clojure.pprint` [#707](https://github.com/babashka/babashka/issues/707)

### Fixed / enhanced

- Fix issue with unzipping nested directory [babashka/pod-registry#4](https://github.com/babashka/pod-registry/issues/4)
- Test cannot be defined conditionally [#705](https://github.com/babashka/babashka/issues/705)
- Add `--download-dir` option to install script [#688](https://github.com/babashka/babashka/issues/688)
- `(instance? clojure.lang.Fn x)` now works
- (.keySet {:a 1}) returns nil [#711](https://github.com/babashka/babashka/issues/711)
- Various performance enhancements
- Babashka.curl: allow keywords as header names [#32](https://github.com/babashka/babashka.curl/pull/32) ([@xificurC](https://github.com/xificurC))

## v0.2.6

### New

- Implement [pod registry](https://github.com/babashka/pod-registry) to
  automatically obtain pods when used in
  script. [#690](https://github.com/babashka/babashka/issues/690)
- [Buddy pod](https://github.com/babashka/pod-babashka-buddy) [#656](https://github.com/babashka/babashka/issues/656)
- [Etaoin pod 0.0.1 release](https://github.com/babashka/pod-babashka-etaoin)
- [Filewatcher pod 0.0.1 release](https://github.com/babashka/pod-babashka-filewatcher)
- [Fswatcher pod](https://github.com/babashka/pod-babashka-fswatcher) ([@lispyclouds](https://github.com/lispyclouds))

### Fixed / enhanced

- Auto-resolved map fix [#684](https://github.com/babashka/babashka/issues/684)
- Handle whitespace after read-cond splice
- Several performance improvements

### Thanks

Special thanks to [@lispyclouds](https://github.com/lispyclouds) for hammocking
on the pod registry and working on the new fswatcher pod.

## v0.2.5

This release adds a new `babashka.deps` namespace which offers [tools.deps
integration](https://clojure.org/guides/deps_and_cli). See
[docs](https://book.babashka.org/#babashkadeps).

### New

- Add `get-classpath` and `split-classpath` to `babashka.classpath`
  namespace. [#670](https://github.com/babashka/babashka/issues/670). See
  [docs](https://book.babashka.org/#babashka_classpath).
- Expose `add-deps` in `babashka.deps`
  [#677](https://github.com/babashka/babashka/issues/677). See
  [docs](https://book.babashka.org/#_add_deps).
- Expose `clojure` in `babashka.deps`
  [#678](https://github.com/babashka/babashka/issues/678). See
  [docs](https://book.babashka.org/#_clojure).
- Implement `--clojure` option to invoke a JVM clojure process similar to the
  official Clojure CLI. See [docs](https://book.babashka.org/#_invoking_clojure).

### Fixed / enhanced

- Add syntax checks to `binding` macro [#666](https://github.com/babashka/babashka/issues/666)
- Upgrade to GraalVM 20.3.0 [#653](https://github.com/babashka/babashka/issues/653)

## v0.2.4

Thanks to [Nextjournal](https://nextjournal.com/) for funding work on
prepl. Thanks to the community for taking the time to create issues, discussions
and code contributions. Thanks to sponsors on
[OpenCollective](https://opencollective.com/babashka) and
[Github](https://github.com/sponsors/borkdude) for continued financial support.

### New

- pREPL implementation
  [#664](https://github.com/babashka/babashka/issues/664). See
  [docs](https://github.com/babashka/babashka/blob/master/doc/repl.md#prepl).
  The pREPL is used by NextJournal to expose a babashka [notebook
  environment](http://nextjournal.com/try/babashka?cm6=1).
- [News page](doc/news.md) where you can follow the latest developments around babashka.
- Expose `pprint/simple-dispatch` [#627](https://github.com/babashka/babashka/issues/627)
- Support nested libspecs [borkdude/sci#399](https://github.com/borkdude/sci/issues/399)
- Add OracleDB feature flag [#638](https://github.com/babashka/babashka/issues/638) ([@holyjak](https://github.com/holyjak))
- Docker build documentation improvements [#643](https://github.com/babashka/babashka/issues/643) ([@holyjak](https://github.com/holyjak))
- Implement `get-thread-bindings`, `var-get` and `var-set`
- Print used port when starting nREPL server ([@plexus](https://github.com/plexus))

### Fixed / enhanced

- Can't call symbol literal as function [#622](https://github.com/babashka/babashka/issues/622)
- `:or` in destructuring broken for `false` case
- Support aliases in protocol fns [borkdude/sci#440](https://github.com/borkdude/sci/issues/440)
- Reader metadata preservation and evaluation fixes [#654](https://github.com/babashka/babashka/issues/654), [borkdude/sci#447](https://github.com/borkdude/sci/issues/447), [borkdude/sci#448](https://github.com/borkdude/sci/issues/448)
- Optimization for constant colls [borkdude/sci#452](https://github.com/borkdude/sci/issues/452)
- `ns-unmap` doesn't work for imported classes [borkdude/sci#432](https://github.com/borkdude/sci/issues/432)
- Fix parsing of trailing uneval in reader conditional
  [borkdude/edamame#65](https://github.com/borkdude/edamame/issues/65)
- `symbol` works on sci var [borkdude/sci#453](https://github.com/borkdude/sci/issues/453)

### Changed

- Remove cheshire smile functions [#658](https://github.com/babashka/babashka/issues/658)
- `babashka.curl` now calls curl with `--compressed` by default [babashka/babashka.curl#28](https://github.com/babashka/babashka.curl)

## v0.2.3 (2020-10-21)

Thanks to [@tzzh](https://github.com/tzzh), [@Heliosmaster](https://github.com/Heliosmaster), [@lispyclouds](https://github.com/lispyclouds) and [@kwrooijen](https://github.com/kwrooijen) for contributing to this release. Thanks to [Clojurists Together](https://www.clojuriststogether.org/) for sponsoring this release. Thanks to [Adgoji](https://github.com/AdGoji) and other sponsors on [OpenCollective](https://opencollective.com/babashka) and [Github](https://github.com/sponsors/borkdude) for their ongoing support.

### New

- [babashka/process](https://github.com/babashka/process): a Clojure library for working with `java.lang.Process`
- [pod-tzzh-mail](https://github.com/tzzh/pod-tzzh-mail): a pod for sending mail by [@tzzh](https://github.com/tzzh)
- [pod-babashka-lanterna](https://github.com/babashka/pod-babashka-lanterna): a pod for creating TUI apps
- [pod.xledger.sql-server](https://github.com/xledger/pod_sql_server): a pod for interacting with SQL Server
- Add `lazy-cat` [#605](https://github.com/babashka/babashka/issues/605)
- Support error output in babashka.nrepl
  [babashka.nrepl#28](https://github.com/babashka/babashka.nrepl/issues/28)
  ([@tzzh](https://github.com/tzzh))
- Add lanterna [feature flag](https://github.com/babashka/babashka/commit/13f65f05aeff891678e88965d9fbd146bfa87f4e) ([@kwrooijen](https://github.com/kwrooijen))
- Add socket support to pods [babashka/pods#2](https://github.com/babashka/pods/issues/2)
- Add `curl` to babashka/babashka Docker image to support `babashka.curl` ([@hansbugge](https://github.com/hansbugge))
- Add `transit+json` format support to pods [babashka/pods#21](https://github.com/babashka/pods/issues/21)
- Add `bound?` [borkdude/sci#430](https://github.com/borkdude/sci/issues/430)
- Add [portal](https://github.com/babashka/babashka/tree/master/examples#portal) example
- Add `*print-namespace-maps*` [borkdude/sci#428](https://github.com/borkdude/sci/issues/428)
- Support `clojure.java.io/Coercions` protocol [#601](https://github.com/babashka/babashka/issues/601)
- Add `clojure.pprint/write` [#607](https://github.com/babashka/babashka/issues/607)
- Add pretty-printer vars from `cheshire.core` [#619](https://github.com/babashka/babashka/issues/619)

### Fixed

- `pprint/print-table` should write to `sci/out` [#611](https://github.com/babashka/babashka/issues/611)
- `System/exit` doesn't work in REPL [#605](https://github.com/babashka/babashka/issues/606)
- Fix pod destroy function [#615](https://github.com/babashka/babashka/issues/615)
- Bind `*file*` in nREPL server [babashka/babashka.nrepl#31](https://github.com/babashka/babashka.nrepl/issues/31)
- Support `map->` constructor on defrecords [borkdude/sci#431](https://github.com/borkdude/sci/issues/431)
- Import should return class [#610](https://github.com/babashka/babashka/issues/610)

### Changed

- The [Docker image](https://hub.docker.com/r/babashka/babashka/) is now based
  on Ubuntu instead of Alpine.

## v0.2.2 (2020-09-30)

This is a patch release for
[babashka/babashka.pods#20](https://github.com/babashka/babashka.pods/issues/20),
but it also introduces new support around `reify`.

### New

- Support `java.nio.file.FileVisitor` and `java.io.FilenameFilter` with `reify` [#600](https://github.com/babashka/babashka/issues/600). Nice side effect: this makes babashka compatible with the [fs](https://github.com/clj-commons/fs) library:
    ``` clojure
    $ export BABASHKA_CLASSPATH=$(clojure -Spath -Sdeps '{:deps {clj-commons/fs {:mvn/version "1.5.2"}}}')
    $ bb -e '(ns foo (:require [me.raynes.fs :as fs])) (map str (fs/glob "*.md"))'
    ("/Users/borkdude/Dropbox/dev/clojure/glam/README.md")
    ```
- Add classes `java.util.zip.ZipInputStream` and `java.util.zip.ZipEntry`. This makes babashka compatible with [glam](https://github.com/borkdude/glam), a work in progress package manager.

### Fixed

- Ensure ns map exists for namespaces used only "code" vars [babashka/babashka.pods#20](https://github.com/babashka/babashka.pods/issues/20). This fixes compatibility with [bootleg](https://github.com/retrogradeorbit/bootleg).

## v0.2.1 (2020-09-25)

Thanks to [@RickMoynihan](https://github.com/RickMoynihan), [@joinr](https://github.com/joinr), [@djblue](https://github.com/djblue), [@lread](https://github.com/lread), [@teodorlu](https://github.com/teodorlu), [@tzzh](https://github.com/tzzh) and [@zoren](https://github.com/zoren) for contributing to this release. Thanks to [Clojurists Together](https://www.clojuriststogether.org/) for sponsoring this release.

### New

- Include `org.httpkit.client`, a high performance async http client [#561](https://github.com/babashka/babashka/issues/561)
- Include `org.httpkit.server`, an HTTP server
  [#556](https://github.com/babashka/babashka/issues/556). This namespace should
  be considered experimental and may stay or be removed in a future version of
  babashka, depending on feedback from the community. See [example](examples/httpkit_server.clj)
- Add `java.io.FileNotFoundException`, `java.security.DigestInputStream`, `java.nio.file.FileVisitOption` classes
- Support implementing `IDeref`, `IAtom` and `IAtom2` on records [sci#401](https://github.com/borkdude/sci/issues/401)
- Support compatibility with [version-clj](https://github.com/xsc/version-clj) [#565](https://github.com/babashka/babashka/issues/565) [@lread](https://github.com/lread) and [@borkdude](https://github.com/borkdude)
- Support YAML roundtrip through `*input*` [#583](https://github.com/babashka/babashka/issues/583)
- Support `clojure.core/find-var` [sci#420](https://github.com/borkdude/sci/issues/420) [@RickMoynihan](https://github.com/RickMoynihan)
- Support `clojure.pprint/cl-format` [#571](https://github.com/babashka/babashka/issues/571)
- [AWS pod](https://github.com/tzzh/pod-tzzh-aws)

### Fixed / enhanced

- Fix location printing in REPL (`--repl`) [#598](https://github.com/babashka/babashka/issues/589)
- Babashka.curl sends form params incorrectly as multipart [babashka.curl#25](https://github.com/babashka/babashka.curl/issues/25)
- Update Windows build instructions [#574](https://github.com/babashka/babashka/issues/574)
- Set minimum macOS version in build explicitly [#588](https://github.com/babashka/babashka/pull/588)
- Fix NPE in error handling logic [#587](https://github.com/babashka/babashka/issues/587)
- Fix namespace switch in REPL (`--repl`) [#564](https://github.com/babashka/babashka/issues/564)
- Fix location of errors in REPL (`--repl`) [#589](https://github.com/babashka/babashka/issues/589)
- Support multi-arity methods in `defprotocol` [sci#406](https://github.com/borkdude/sci/issues/406)
- Constructor call not recognized in protocol impl [sci#419](https://github.com/borkdude/sci/issues/419)
- Improve handling of top-level do in macro expansion [sci#421](https://github.com/borkdude/sci/issues/421)
- Performance improvements suggested by [@joinr](https://github.com/joinr) [sci#415](https://github.com/borkdude/sci/issues/415)
- Throw when trying to redefine referred var [sci#398](https://github.com/borkdude/sci/issues/398)
- `pprint` is now backed by `clojure.pprint/pprint` instead of fipp [#571](https://github.com/babashka/babashka/issues/571)

## v0.2.0 (2020-08-28)

Thanks to [@cldwalker](https://github.com/cldwalker), [@dehli](https://github.com/dehli), [@djblue](https://github.com/djblue), [@GomoSDG](https://github.com/GomoSDG), [@grahamcarlyle](https://github.com/grahamcarlyle), [@j-cr](https://github.com/j-cr),
[@jeroenvandijk](https://github.com/jeroenvandijk), [@justone](https://github.com/justone), [@kwrooijen](https://github.com/kwrooijen), [@lread](https://github.com/lread), [@patrick-galvin](https://github.com/patrick-galvin) and [@wodin](https://github.com/wodin) for
contributing to this release. Thanks to [Clojurists Together](https://www.clojuriststogether.org/) for sponsoring this release.

### New

- Add support for `clojure.datafy`, `Datafiable` and `Navigable` [#468](https://github.com/babashka/babashka/issues/468). To play with the new `clojure.datafy` support, you can use [portal](https://github.com/djblue/portal):
  ``` clojure
  $ bb -cp `clj -Spath -Sdeps '{:deps {djblue/portal {:mvn/version "0.4.0"}}}'`
  ```
- Add support for building and running uberjars [#536](https://github.com/babashka/babashka/issues/536). See [docs](https://github.com/babashka/babashka#uberjar).
- Print context, locals and stack trace on exception [#543](https://github.com/babashka/babashka/issues/543).
- Expose more transit vars [#525](https://github.com/babashka/babashka/issues/525) ([@djblue](https://github.com/djblue))
- Add `add-tap`,`tap>`, `remove-tap`, `class?`, `iterator-seq`, `remove-watch`, `realized?`
- Add `clojure.walk/macroexpand-all`
- Add `java.lang.ProcessHandle` and better support for killing subprocesses via
  Java interop. See [test script](https://github.com/babashka/babashka/blob/7049b1b0bd582b717094703bcf299fb6363bb142/test/babashka/scripts/kill_child_processes.bb).
- Add `clojure.lang.ArityException` and tests to support the [circleci/bond](https://github.com/circleci/bond) library [#524](https://github.com/babashka/babashka/issues/524) ([@cldwalker](https://github.com/cldwalker)).
- Add `java.time.format.DateTimeParseException`

### Fixed

- Fix order of namespaces in uberscript [#535](https://github.com/babashka/babashka/issues/535)
- Fix reading resources from jar files [#528](https://github.com/babashka/babashka/issues/528)
- Switch from canonical to absolute paths in `:file` field on var metadata
  [#532](https://github.com/babashka/babashka/issues/532)
- Babashka shows wrong filename when error is from required ns [#508](https://github.com/babashka/babashka/issues/508)
- Eval metadata on var created with `defn` [borkdude/sci#36](https://github.com/borkdude/sci/issues/36)
- Metadata fn on var fails if calling the var itself [borkdude/sci#363](https://github.com/borkdude/sci/issues/363)
- Allow re-binding of core vars in with-redefs [borkdude/sci#375](https://github.com/borkdude/sci/issues/375)
- Fix `false` dynamic binding value (which was read as `nil`) [borkdude/sci#379](https://github.com/borkdude/sci/issues/379)
- Fix setting of `*warn-on-reflection*` in nREPL session [babashka/babashka.nrepl#25](https://github.com/babashka/babashka.nrepl/issues/25)
- Fix protocols with multiple methods on defrecords [borkdude/sci#367](https://github.com/borkdude/sci/issues/367) ([@patrick-galvin](https://github.com/patrick-galvin))

## v0.1.3 (2020-06-27)

Thanks [@llacom](https://github.com/llacom), [@AndreTheHunter](https://github.com/AndreTheHunter)and [@xingzheone](https://github.com/xingzheone) for contributing to this release.

### New

- Add eldoc support in babashka.nrepl ([@borkdude](https://github.com/borkdude) and [@llacom](https://github.com/llacom))
- Add `java.time.temporal.{TemportalAdjuster, TemporalAmount}` classes
- Add `clojure.java.browse/browse-url` [#495](https://github.com/babashka/babashka/issues/495)
- Add classes for cli-matic library ([@AndreTheHunter](https://github.com/AndreTheHunter))
- Add `babashka.version` system property [#479](https://github.com/babashka/babashka/issues/479)
- Add `java.net.ConnectException` class
- Add `babashka.file` system property to support `__name__ = "__main__"` pattern (see [docs](https://github.com/babashka/babashka#__name__--__main__-pattern)) [#478](https://github.com/babashka/babashka/issues/478).

### Fixed

- Make `clojure.test/report` a dynamic var [#482](https://github.com/babashka/babashka/issues/482), [#491](https://github.com/babashka/babashka/issues/491)
- Make `clojure.test/test-var` a dynamic var
- Allow arbitrary Clojure code in tagged literals (previously only EDN was allowed)
- Fix http-server example ([@xingzheone](https://github.com/xingzheone))
- Fix bug in `alter-var-root`: it used thread-local binding in updating root value
- Fix for invoking `bb -f file.clj` when `file.clj` was empty

## v0.1.2 (2020-06-14)

Thanks [@jeroenvandijk](https://github.com/jeroenvandijk) for contributing to this release.

- Support `:extend-via-metadata` option in protocols
- Fix classpath issue for Windows [#496](https://github.com/babashka/babashka/issues/496)
- Add `double-array`, `short-array` and `clojure.lang.BigInt` for compatibility with
  [clojure.data.generators](https://github.com/clojure/data.generators)
- Add support for `*print-level*`
- Add version info in `:describe` message of babashka.nrepl [#471](https://github.com/babashka/babashka/issues/471)
- Add compatibility for [honeysql](https://github.com/seancorfield/honeysql)
  (most notable change: support `import` for records)

## v0.1.1 (2020-06-10)

Thanks [@Chowlz](https://github.com/Chowlz) and
[@mharju](https://github.com/mharju) for contributing to this release.

This release brings compatibility with the
[camel-snake-kebab](https://github.com/clj-commons/camel-snake-kebab) and
[aero](https://github.com/juxt/aero/) libraries due to the introduction of
`defprotocol`, `defrecord` and other enhancements.

### New

- Add `java.io.Console`. This is useful for letting users type in passwords.
- Add initial support for `defprotocol` and `defrecord`
- Add `default-data-readers`

### Enhancements / fixes

- Fix interop with result of `.environment` method on `ProcessBuilder` [#460](https://github.com/babashka/babashka/issues/460)
- Disable signal handlers via environment variable for AWS Lambda [#462](https://github.com/babashka/babashka/issues/462) ([@Chowlz](https://github.com/Chowlz)). See [README.md](https://github.com/babashka/babashka#package-babashka-script-as-a-aws-lambda).
- babashka.curl: fix double quote escaping issue on Windows
- Fix resolving var in syntax-quote from other namespace brought in via `:refer`
- `io/resource` should return `nil` for non-relative paths instead of throwing
- Fix field access interop when wrapped in parens: `(Integer/SIZE)`

## v0.1.0 (2020-06-01)

Thanks [@martinklepsch](https://github.com/martinklepsch) and [@cldwalker](https://github.com/cldwalker) for contributing to this release.

- Add more `java.time` classes. This makes babashka fully compatible with the
  [cljc.java-time](https://github.com/henryw374/cljc.java-time) library.
- Add `java.lang.Float` class
- Add `java.nio.file.PathMatcher` class. This allows one to implement a
  [glob](test-resources/babashka/glob.clj) function.
- Support alternative interop form: `(. Integer -SIZE) ;;=> 32`
- [#454](https://github.com/babashka/babashka/issues/454): syntax check on amount of arguments to `def`
- [#458](https://github.com/babashka/babashka/issues/458): add `clojure.data` namespace

## Prior to v0.1.0

Details about releases prior to v0.1.0 can be found
[here](https://github.com/babashka/babashka/releases).

## Breaking changes

### v1.1.172

- Bump `babashka.process`: change default for `:out :append` to `:out :write`. This default is undocumented so the impact should be small.

### v1.1.171

- [#1467](https://github.com/babashka/babashka/issues/1467): avoid printing results, unless `--prn` is enabled (aside from `-e`, `-o` and `-O`).

### v0.2.4

- Remove cheshire smile functions [#658](https://github.com/babashka/babashka/issues/658)

### v0.2.3

- The [Docker image](https://hub.docker.com/r/babashka/babashka/) is now based on Ubuntu instead of Alpine.

### v0.0.90

- The `next.jdbc` namespace and PostgresQL driver, introduced in `v0.0.89`, are
  no longer part of the standardly distributed `bb` binary. This is now
  available behind a feature flag. See [feature flag
  documentation](https://github.com/babashka/babashka/blob/master/doc/build.md#feature-flags).
- [babashka/babashka.curl#16](https://github.com/babashka/babashka.curl/issues/16):
  Exceptional status codes or nonzero `curl` exit codes will throw exceptions by
  default. You can opt out with `:throw false`.

### v0.0.79
- [babashka.curl#9](https://github.com/babashka/babashka.curl/issues/9):
  Functions in `babashka.curl` like `get`, `post`, etc. now always return a map
  with `:status`, `:body`, and `:headers`.

### v0.0.71
- [#267](https://github.com/babashka/babashka/issues/267) Change behavior of
  reader conditionals: the `:clj` branch is taken when it occurs before a `:bb`
  branch.

### v0.0.44 - 0.0.45
- [#173](https://github.com/babashka/babashka/issues/173): Rename `*in*` to
  `*input*` (in the `user` namespace). The reason for this is that it shadowed
  `clojure.core/*in*` when used unqualified.

### v0.0.43
- [#160](https://github.com/babashka/babashka/issues/160): Add support for
  `java.lang.ProcessBuilder`. See docs. This replaces the `conch` namespace.
