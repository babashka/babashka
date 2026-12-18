# Installation

## Brew

Linux and macOS binaries are provided via brew.

Install:

    brew install borkdude/brew/babashka

Upgrade:

    brew upgrade babashka

If you installed babashka before Homebrew introduced [tap
trust](https://docs.brew.sh/Tap-Trust), you may see a warning like `Skipping
babashka: tap formula is not trusted`. To fix this, run:

    brew trust borkdude/brew

## Nix

Linux and macOS (including ARM Macs) binaries are provided via nix (see the installation instructions for nix [here](https://nixos.org/download.html)).

Install:

    # Adding `nixpkgs-unstable` channel for more up-to-date binaries, skip this if you already have `nixpkgs-unstable` in your channel list
    nix-channel --add https://nixos.org/channels/nixpkgs-unstable nixpkgs-unstable
    nix-channel --update
    nix-env -iA nixpkgs-unstable.babashka

Upgrade:

    nix-channel --update
    nix-env -iA nixpkgs-unstable.babashka

You can find more documentation on how to use babashka with nix [here](./doc/nix.md).

## Alpine

On Alpine it's recommended to download the binary manually from [Github
Releases](https://github.com/babashka/babashka/releases) and use the static
linux binary.

## Arch (Linux)

`babashka` is [available](https://aur.archlinux.org/packages/babashka-bin/) in the [Arch User Repository](https://aur.archlinux.org). It can be installed using your favorite [AUR](https://aur.archlinux.org) helper such as
[yay](https://github.com/Jguer/yay), [yaourt](https://github.com/archlinuxfr/yaourt), [apacman](https://github.com/oshazard/apacman) and [pacaur](https://github.com/rmarquis/pacaur). Here is an example using `yay`:

    yay -S babashka-bin

## FreeBSD

`babashka` is [available](https://www.freshports.org/lang/babashka) in the [FreeBSD Ports Collection](https://github.com/freebsd/freebsd-ports) and
can be installed via [pkg(8)](https://man.freebsd.org/cgi/man.cgi?query=pkg).

Install:

``` shell
pkg install babashka
```
    
Upgrade:

``` shell
pkg upgrade babashka
```

To install without `pkg`, see the [FreeBSD wiki page](https://github.com/babashka/babashka/wiki/FreeBSD).

The `lang/babashka` port makes use of the FreeBSD Linux emulation layer aka [Linuxulator](https://docs.freebsd.org/en/books/handbook/linuxemu/) to run the dynamic linux-amd64 binary from [Github Releases](https://github.com/babashka/babashka/releases). In order for this package to work in FreeBSD it is therefore necessary to have the Linux ABI enabled at boot time and the service to be started.

This can be done by the following commands in the shell

``` shell
sysrc linux_enable="YES"
service linux start
```


## asdf

[asdf](https://github.com/asdf-vm/asdf) is an extendable version manager for linux and macOS. Note that asdf will add significant startup time to any babashka script, consider using [mise](#mise) instead.

Babashka can be installed using a plugin as follows:

    asdf plugin add babashka https://github.com/pitch-io/asdf-babashka
    asdf install babashka latest

## mise

[mise](https://mise.jdx.dev/) is a development environment setup tool for linux and macOS.

Install:

    mise use --global babashka@latest

Upgrade:

    mise upgrade babashka

## Windows

### Scoop

On Windows you can install using [scoop](https://scoop.sh/) and the
[scoop-clojure](https://github.com/littleli/scoop-clojure) bucket.

Or just follow these concrete steps:
``` powershell
# Note: if you get an error you might need to change the execution policy (i.e. enable Powershell) with
# Set-ExecutionPolicy RemoteSigned -scope CurrentUser
Invoke-Expression (New-Object System.Net.WebClient).DownloadString('https://get.scoop.sh')

scoop bucket add scoop-clojure https://github.com/littleli/scoop-clojure
scoop bucket add extras
scoop install babashka
```

### Manual

If scoop does not work for you, then you can also just download the `bb.exe`
binary from [Github releases](https://github.com/babashka/babashka/releases) and
place it on your path manually.

### WSL1
> Note: WSL1 users might experience a BSOD, please use the --static install option when installing
``` shell
$ curl -sLO https://raw.githubusercontent.com/babashka/babashka/master/install
$ chmod +x install
$ ./install --static
```

## Installer script

Install via the installer script for linux and macOS:

``` shell
$ curl -sLO https://raw.githubusercontent.com/babashka/babashka/master/install
# or
$ wget -qO install https://raw.githubusercontent.com/babashka/babashka/master/install
$ chmod +x install
$ ./install
```

By default this will install into `/usr/local/bin` (you may need `sudo` for
this). To change this, provide the directory name:

``` shell
$ ./install --dir .
```

To install a specific version, the script also supports `--version`:

``` shell
$ ./install --dir . --version 0.4.1
```

To force the download of the zip archive to a different directory than `/tmp`
use the `--download-dir` argument:

``` shell
$ ./install --dir . --version 0.4.1 --download-dir .
```

On Linux the script installs the dynamic binary when the system glibc is 2.28
or newer. On musl systems like Alpine and on older glibc versions it falls
back to the static binary. On FreeBSD the dynamic binary is picked when the
Linuxulator is enabled with a linux_base providing glibc 2.28 or newer, such
as `linux_base-rl9`. Use `--static` or `--dynamic` to override:

``` shell
$ ./install --dir . --version 0.4.1 --download-dir . --static
```

In case you want to check the download, you can use the `--checksum` option.
This maybe useful for unattended installations:

``` shell
$ sha256sum babashka-0.4.1-linux-amd64-static.tar.gz
ab70fb39fdbb5206c0a2faab178ffb54dd9597991a4bc13c65df2564e8f174f6  babashka-0.4.1-linux-amd64-static.tar.g
$ ./install --dir /tmp --checksum ab70fb39fdbb5206c0a2faab178ffb54dd9597991a4bc13c65df2564e8f174f6 --static --version 0.4.1
```

Note that the `--checksum` option only works when `--version` option is also
provided. This is to avoid breakage when a new version of Babashka is released.

## Github releases

You may also download a binary from
[Github](https://github.com/babashka/babashka/releases). For linux there is a
static binary available which can be used on Alpine.

## CI

- On Github Actions it's recommended to use [setup-clojure](https://github.com/DeLaGuardo/setup-clojure) with `bb: latest`.
- You can use the [installer script](#installer-script) on any non-Windows CI system. CircleCI requires `sudo`.
- On Appveyor + Windows you can use a bit of [Powershell](https://github.com/clj-kondo/clj-kondo/blob/39b5cb2b0d3d004c005e8975b6fafe0e314eec68/appveyor.yml#L60-L64).

## Docker

Check out the image on [Docker hub](https://hub.docker.com/r/babashka/babashka/).
