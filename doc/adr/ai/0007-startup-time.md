# ADR 0007: where bb's startup time goes

## Status

Recorded 2026-12-12. Measurements and one open change. PR #2313 drops two
`--future-defaults` options from the build and is undecided.

## Context

`bb -e nil` takes about 7.5 ms on macOS aarch64. The question was what that
time consists of and which part bb controls.

All numbers are from an Apple M4 Max, macOS 15.7.8, master `af40ec5b`, with
`hyperfine -N --warmup 50 --runs 500`, three rounds, unless stated otherwise.

## Floors

| program | ms |
|---|---|
| `/usr/bin/true` | 0.8 |
| C hello world | 0.9 |
| C hello world linking CoreFoundation | 1.4 |
| native image, empty `main`, GraalVM 25.0.4 | 2.7 |
| same, with `--future-defaults=all` | 5.1 |
| `bb --version`, by build | 6.1 to 7.7 |
| `bb -e nil`, by build | 7.4 to 9.1 |

Every native image links CoreFoundation, Foundation and libobjc. The three
frameworks bb adds, CoreServices, SystemConfiguration and CFNetwork, cost
nothing measurable.

`--gc=epsilon` and `--install-exit-handlers` make no difference on the empty
image.

## The file system option

`script/compile` passes `--future-defaults=all` since the GraalVM 25 bump
(`8401ff3f`). `script/compile.bat` never did. Of the four options in `all`,
`run-time-initialize-file-system-providers` costs startup time on macOS.
`run-time-initialize-jdk` gives the same image and the same cost.
`run-time-initialize-security-providers` and `complete-reflection-types` cost
nothing.

| build | `--version` ms | `-e nil` ms |
|---|---|---|
| 25.0.4, `all` | 7.7 | 9.1 |
| 25.0.4, security and reflection only | 6.1 | 7.4 |
| 25.1.3, `all` | | 8.4 |
| 25.1.3, security and reflection only | | 6.4 |

The cause, found with breakpoints in a build with symbols:

```
DefaultFileSystemHolder.<clinit>
  UnixFileSystem.<clinit>
    UnixFileSystem.<init>, which calls System.getProperties()
      SystemPropertiesSupport.initializeAllProperties
```

GraalVM computes system properties on first read. `System.getProperties()`
computes all of them. First read of each, in an image without the option:

| property | microseconds |
|---|---|
| `os.version` | 2000 |
| `java.io.tmpdir` | 400 |
| `user.dir` | 30 |
| all others | under 20 each |

A script that reads `os.version` or `java.io.tmpdir` pays this in any build.

On Linux the two builds do not differ measurably. CircleCI tarballs,
`linux-aarch64-static`, in a Debian container on the same machine:

| command | master ms | PR ms |
|---|---|---|
| `bb --version` | 4.9 | 4.7 |
| `bb -e nil` | 5.8 | 5.6 |

The standard deviation is 0.3 ms and there is one build per side.

The binary without the option is 99 KB smaller on macOS and 65 KB smaller on
Linux. The empty image grows from 6.2 MB to 14.2 MB with the option. bb
already ships the JDK code that the option adds there.

A smoke test of cwd, zip file systems, `jar:` URIs, glob, temp dirs, watch
service, classpath jars and unicode file names gave the same output on both
builds. All CI jobs of PR #2313 passed.

The option exists so that a custom `FileSystemProvider` is found at run time
(oracle/graal PR 11205, GR-55885). GraalVM plans to make it the default. The
gain lasts until then.

## Warm and cold

`BABASHKA_DEV='{:n 4000}'` runs `main` that many times in one process.

| invocation | ms per extra `main` call | ms per process |
|---|---|---|
| `--version` | 0.009 | 6.1 |
| `-e nil` | 0.22 | 7.4 |
| `-e '(+ 1 2 3)'` | 0.23 | 7.6 |

bb's own CPU work is at most 3% of a start. The rest is the first touch of
code and heap pages.

| first touch of a 16 KB page of the binary | microseconds |
|---|---|
| read | 0.45 |
| execute | 2.2 |
| write, which copies the page | 2.4 |

| program | page faults per run |
|---|---|
| empty native image | 620 |
| `bb --version` | 1300 |
| `bb -e nil` | 1700 |

An empty image with a 40 MB image heap starts 0.6 ms slower. Reading all of
that heap adds 1.0 ms. A smaller heap gains less than 1 ms.

Without the file system option, `bb -e nil` runs six class initializers at run
time, starts two threads and reads 14 cheap properties.

## What bb does on the cold path

Split by command, one set of rounds, taken on a machine under load:

| step | ms |
|---|---|
| `bb --version` to `bb prepare`, the sci context | 1.0 |
| `bb prepare` to `bb -e nil`, the path to evaluation | 0.6 |
| `-e nil` to `-e '(+ 1 2 3)'` | 0.2 |

Re-measure on a quiet machine before relying on these sizes.

`sci.impl.opts/init` builds large maps on every start from values that are
fixed at build time:

- `(merge default-classes classes)` copies bb's class map
- `normalize-classes` walks it and builds a second map
- `init-env!` merges bb's namespaces into sci's and builds the
  `*loaded-libs*` sorted set

A `sample` of the warm loop shows hash map iteration and `assoc` at the top.
The walk is cheap warm and touches every node cold.

`exec` evaluates `(apply require repl-requires)` before each `-e` expression
and each script.

`binary-invoked-as-jar` opens the binary as a zip file when its name is not
`bb`. A copy named `bb-copy` ran 0.3 ms slower than `bb`. Name the binary `bb`
when timing.

## Method notes

- A 7 ms process is too short for `sample`. Loop `main` with `BABASHKA_DEV`
  and sample that. It shows warm cost only.
- `sample` and `lldb` get leaf frames only. The image is built without frame
  pointers.
- To see what runs at startup, build with
  `-H:+UnlockExperimentalVMOptions -H:-DeleteLocalSymbols` and run
  `lldb -b -o 'breakpoint set -r "<clinit>" -G true' -o 'run -e nil' -o 'breakpoint list'`.
  The hit counts list the class initializers that ran.
- `image lookup -a $lr` at a breakpoint names the caller.
- A breakpoint on all 75,000 functions does not finish in useful time.
- A freshly written binary runs slower for its first few hundred starts.
- `time -l` and `DYLD_PRINT_STATISTICS` give nothing here. Use `getrusage`
  from a parent process for fault counts.

## Decision

Not pursued:

- Building the sci context at build time. It needs a sci API for
  pre-normalized values, for about 1 ms.
- Putting the `repl-requires` refers into `user` at build time.
- A cheaper zip check for renamed binaries.
- An upstream issue for the file system option.
- Profile-guided layout of code and heap, see ADR 0006.

Open: PR #2313. Merging it gains 1.7 ms on macOS until GraalVM makes the
option the default. Closing it keeps `--future-defaults=all`.

Revisit when a change adds work to `main` or to `sci.impl.opts/init`, and
compare `bb -e nil` with the previous release on every GraalVM bump.
