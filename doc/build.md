# Building babashka

## Prerequisites

- Install [lein](https://leiningen.org/) for producing uberjars
- Download [GraalVM](https://www.graalvm.org/downloads/). Currently we use *Oracle GraalVM 25.6.5.1*.
- For Windows, installing Visual Studio 2019 with the "Desktop development
with C++" workload is recommended.
- A C compiler and `make`. `script/setup-libffi` builds a static libffi.
  On Windows, `script\setup-libffi.bat` installs libffi through vcpkg. Set
  `VCPKG_ROOT` to the vcpkg directory.
- Set `$GRAALVM_HOME` to the GraalVM distribution directory. On macOS this can look like:

  ``` shell
  export GRAALVM_HOME=~/Downloads/graalvm-jdk-21.0.0.1/Contents/Home
  ```

  On linux:

  ``` shell
  export GRAALVM_HOME=~/Downloads/graalvm-jdk-21.0.0.1
  ```

  On Windows, from the [Visual Studio 2019 x64 Native Tools Command Prompt](https://github.com/oracle/graal/issues/2116#issuecomment-590470806) or `cmd.exe` (not Powershell):
  ```
  set GRAALVM_HOME=%USERPROFILE%\Downloads\graalvm-ce-jdk-21.0.0.1
  ```
  If you are not running from the x64 Native Tools Command Prompt, you will need to set additional environment variables using:
  ```
  call "C:\Program Files (x86)\Microsoft Visual Studio\2019\Community\VC\Auxiliary\Build\vcvars64.bat"
  ```

## Clone repository

NOTE: the babashka repository contains submodules. You need to use the
`--recursive` flag to clone these submodules along with the main repo.

``` shellsession
$ git clone https://github.com/babashka/babashka --recursive
```

To update later on:

``` shellsession
$ git submodule update --init --recursive
```

## Build

Run the `uberjar` and `compile` script:

``` shell
$ script/uberjar
$ script/compile
```

To configure max heap size you can use:

```
$ export BABASHKA_XMX="-J-Xmx6500m"
```

Note: setting the max heap size to a low value can cause the build to crash or
take long to complete.

Builds link libffi for calls outside the fixed set of native call shapes.
`script/setup-libffi` builds the library and stores it under `.libffi/`.
You can override this behavior:

```
$ export BABASHKA_LIBFFI=/path/to/libffi.a   # link this archive instead
$ export BABASHKA_LIBFFI=none                # leave libffi out
```

The first setting supports system libraries and builds without network access.
The static musl build does not link libffi because it cannot load shared
libraries.

If libffi setup fails, a local build prints a warning and continues without
libffi. A CI build fails. `bb describe` shows the linked version under
`:libffi/version`. The value is `nil` if the build has no libffi.

A distribution package usually builds in a sandbox without network access, so
`script/setup-libffi` cannot fetch the source. Set `BABASHKA_LIBFFI` to the
static archive the distribution ships, or to `none` to build without libffi on
purpose. A binary without libffi still has `babashka.ffi`, but a call shape
outside the compiled set throws instead of going through libffi.

### Alternative: Build inside Docker

To build a Linux version of babashka, you can use `docker build`, enabling the
desired features via `--build-arg` like this:

```shell
docker build --build-arg BABASHKA_FEATURE_JDBC=true --target BASE -t bb-builder .
container_id=$(docker create bb-builder)
docker cp $container_id:/opt/bb bb # copy to ./bb on the host file system
docker rm $container_id
```

NOTE: If you get _Error: Image build request failed with exit status 137_ then
check whether Docker is allowed to use enough memory (e.g. in Docker Desktop
preferences). If it is, then increase the memory GraalVM can use, for example
by adding `--build-arg BABASHKA_XMX="-J-Xmx8g"`
(or whatever Docker has available, bigger than the default).

## Windows

Run `script\uberjar.bat` followed by `script\compile.bat`.

## Link modes on Linux

A Linux build links its libraries in one of three ways. Set the environment
variables before `script/compile`.

| Link mode | Build | Runtime dependency |
|---|---|---|
| mostly static | the default | glibc |
| fully static, musl | `BABASHKA_STATIC=true` and `BABASHKA_MUSL=true` | none |
| fully dynamic | `BABASHKA_FULLY_DYNAMIC=true` | glibc, and the system libraries |

The default links everything statically except glibc, so a build on your own
machine matches the released binary. `BABASHKA_STATIC=true` without
`BABASHKA_MUSL=true` builds the default.

A fully static binary runs anywhere, but it cannot load a shared library, so
`babashka.ffi` is not supported in it.

Three versions are pinned. `script/glibc_floor.sh` holds the glibc floor,
2.28, which the install script mirrors in `min_glibc_version`. musl is 1.2.6
and zlib is 1.2.13.

`script/compile` gets libffi itself: it runs `script/setup-libffi`, which
fetches the pinned source and builds a static archive. zlib is not automatic.
Run `sudo script/setup-zlib` before a mostly static build, or
`sudo script/setup-musl` before a musl build, which builds both. Without
that step the binary links whatever zlib the system has, which CI rejects.

`script/verify_link` runs after each Linux build in CI. It fails the build
when the binary links a shared library that the mode does not allow, carries
another zlib than the pinned one, uses a glibc symbol above the floor, or
when the floor and `min_glibc_version` have drifted apart.

### Musl and zlib

Static compilation requires musl and zlib. Since pre-built musl distributions
are no longer available on musl.cc, both libraries need to be built from source.

When using [graalvm/setup-graalvm](https://github.com/graalvm/setup-graalvm)
GitHub Action with `native-image-musl: 'true'`, musl 1.2.4 and zlib 1.2.13 are
automatically built from source. This adds approximately 30 seconds to the build
time. See [setup-graalvm#114](https://github.com/graalvm/setup-graalvm/pull/114)
for details.

## Feature flags

Babashka supports the following feature flags:

| Name   |  Description                                 | Default  |
|--------|----------------------------------------------|----------|
| `BABASHKA_FEATURE_CSV` | Includes the [clojure.data.csv](https://github.com/clojure/data.csv) library | `true` |
| `BABASHKA_FEATURE_JAVA_NET_HTTP` | Includes commonly used classes from the `java.net.http` package | `true` |
| `BABASHKA_FEATURE_JAVA_NIO` | Includes commonly used classes from the `java.nio` package | `true` |
| `BABASHKA_FEATURE_JAVA_TIME` | Includes commonly used classes from the `java.time` package | `true` |
| `BABASHKA_FEATURE_TRANSIT` | Includes the [transit-clj](https://github.com/cognitect/transit-clj) library | `true` |
| `BABASHKA_FEATURE_XML` | Includes the [clojure.data.xml](https://github.com/clojure/data.xml) library | `true` |
| `BABASHKA_FEATURE_YAML` | Includes the [clj-yaml](https://github.com/clj-commons/clj-yaml) library | `true` |
| `BABASHKA_FEATURE_HTTPKIT_CLIENT` | Includes the [http-kit](https://github.com/http-kit/http-kit) client library | `true` |
| `BABASHKA_FEATURE_HTTPKIT_SERVER` | Includes the [http-kit](https://github.com/http-kit/http-kit) server library | `true` |
| `BABASHKA_FEATURE_CORE_MATCH` | Includes the [clojure.core.match](https://github.com/clojure/core.match) library | `true` |
| `BABASHKA_FEATURE_HICCUP` | Includes the [hiccup](https://github.com/weavejester/hiccup) library | `true` |
| `BABASHKA_FEATURE_TEST_CHECK` | Includes the [clojure.test.check](https://github.com/clojure/test.check) library | `true` |
| `BABASHKA_FEATURE_SPEC_ALPHA` | Includes the [clojure.spec.alpha](https://github.com/clojure/spec.alpha) library (WIP) | `false` |
| `BABASHKA_FEATURE_JDBC` | Includes the [next.jdbc](https://github.com/seancorfield/next-jdbc) library | `false`    |
| `BABASHKA_FEATURE_SQLITE` | Includes the [sqlite-jdbc](https://github.com/xerial/sqlite-jdbc) library | `false`    |
| `BABASHKA_FEATURE_POSTGRESQL` | Includes the [PostgresSQL](https://jdbc.postgresql.org/) JDBC driver |  `false` |
| `BABASHKA_FEATURE_HSQLDB` | Includes the [HSQLDB](http://www.hsqldb.org/) JDBC driver | `false` |
| `BABASHKA_FEATURE_ORACLEDB` | Includes the [Oracle](https://www.oracle.com/database/technologies/appdev/jdbc.html) JDBC driver | `false` |
| `BABASHKA_FEATURE_DATASCRIPT` | Includes [datascript](https://github.com/tonsky/datascript) | `false` |
| `BABASHKA_FEATURE_LOGGING` | Includes [clojure.tools.logging](https://github.com/clojure/tools.logging) with [taoensso.timbre](https://github.com/ptaoussanis/timbre) as the default implementation| `true` |
| `BABASHKA_FEATURE_PRIORITY_MAP` | Includes [clojure.data.priority-map](https://github.com/clojure/data.priority-map) | `true` |

Note that httpkit server is currently experimental, the feature flag could be toggled to `false` in a future release.

To disable all of the above features, you can set `BABASHKA_LEAN` to `true`.

Here is an [example
commit](https://github.com/babashka/babashka/commit/13f65f05aeff891678e88965d9fbd146bfa87f4e)
that can be used as a checklist when you want to create a new feature flag.

### HyperSQL

To compile babashka with the `next.jdbc` library and the embedded HyperSQL
database:

``` shell
$ export BABASHKA_FEATURE_JDBC=true
$ export BABASHKA_FEATURE_HSQLDB=true
$ script/uberjar
$ script/compile
```

Note: there is now a [pod](https://github.com/babashka/babashka-sql-pods) for working with HyperSQL.

### PostgresQL

To compile babashka with the `next.jdbc` library and a PostgresQL driver:

``` shell
$ export BABASHKA_FEATURE_JDBC=true
$ export BABASHKA_FEATURE_POSTGRESQL=true
$ script/uberjar
$ script/compile
```

Note: there is now a [pod](https://github.com/babashka/babashka-sql-pods) for working with PostgreSQL.
