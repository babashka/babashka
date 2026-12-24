# Dep resolution changes

## tools.deps 0.33.1664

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
