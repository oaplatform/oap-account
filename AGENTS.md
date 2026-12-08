# AGENTS.md

This file provides guidance to AI coding agents when working with code in this repository.

## Project overview

OAP Account is a modular authentication/account-management component for the Open Application Platform (OAP), an IoC/DI framework (`oap-kernel`). It is a library (published as Maven artifacts `oap:<module>`, no standalone `main`), meant to be `dependsOn`-ed by an OAP application module that boots the kernel.

## Build & test

Gradle multi-module build (Kotlin DSL, wrapper included — Gradle 9.9.3, Java 25 toolchain). On Windows use `gradlew.bat`.

```bash
./gradlew build                                   # compile, checkstyle, tests, jars
./gradlew build -x test                           # skip tests
./gradlew build -Poap.test.failOnError=true       # red tests fail the build (default: failures are ignored, like Maven testFailureIgnore)
./gradlew :oap-account-test:test                  # tests of one module
./gradlew :oap-account-test:test --tests UserWSTest                 # single test class
./gradlew :oap-account-test:test --tests 'UserWSTest.methodName'    # single test method
./gradlew publishToMavenLocal                     # install into ~/.m2
./gradlew publish -Poap.repository.user=... -Poap.repository.password=...   # publish (or CODEARTIFACT_AUTH_TOKEN)
./gradlew teamcityVersion -Pbuild.counter=%build.counter%                  # TeamCity build number / version parameters
```

Build logic lives in the included build `build-logic/` (convention plugin `oap.java-convention`, copied from oap): Java 25 (`release = 25` for all modules), lombok + Interp4j annotation processors and `-Xplugin:interp4j`, TestNG with the former surefire settings (tests of different modules run one at a time), checkstyle, `maven-publish` to the oap repo. Modules only apply `id("oap.java-convention")` and declare dependencies.

Tests use TestNG (not JUnit), via OAP's `Fixtures` test base class. Most integration tests live in `oap-account-test/src/test` because they need the full kernel + a real Mongo instance (`MongoFixture` spins up an embedded/test Mongo). Module-local unit tests (e.g. `UserStorageTest`, `OrganizationDataTest`) live alongside the module they test.

Artifacts resolve from and publish to a private repo (`https://maven.xenoss.net/repository/oap-maven/`) — see **Versions** below for where the OAP framework version is pinned.

Outbound HTTP calls use Jetty's `HttpClient` (e.g. `GoogleProvider` in `oap-account-social`, `AuthWSTest`) — okhttp was removed project-wide; don't reintroduce it. Some code (e.g. `UserWSTest`) uses Interp4j (`dev.khbd.interp4j.core.Interpolations.s`) for string interpolation; `interp4j-core` and its processor come from the `oap.java-convention` plugin, not from the module build files.

OAP uses Jackson 3: databind classes are `tools.jackson.databind.*`; the annotations stay `com.fasterxml.jackson.annotation.*`.

No OpenAPI spec is generated at build time (`oap-ws-openapi-maven-plugin` no longer exists); `oap-ws-openapi-ws` serves it at runtime.

## Versions

- **Project version** — `version` in `gradle.properties` (published as `oap:<module>:<version>`).
  **Every MR/PR must increment it**: patch (`25.6.0` → `25.6.1`) for fixes and dependency bumps,
  minor (`25.6.x` → `25.7.0`) for new features, API or build changes. The `version-check`
  GitHub workflow fails a PR whose `gradle.properties` version is not higher than on `master`.
- **OAP framework version** — `oap` in `gradle/libs.versions.toml`; all `oap:*` dependencies use it
  (`"oap:<artifactId>:${libs.versions.oap.get()}"` in the module build files).
  Bumping oap = change this one value (and bump the project version, see above).
- **Third-party versions** — explicit entries in `gradle/libs.versions.toml`
  (restfb, google-api-client, google-oauth-client, auth0, java-jwt, awssdk, gson, flamingock, bouncycastle, lombok, interp4j, checkstyle).
- **No `oap-dependencies` BOM / platform** — do not add `platform(...)`/`enforcedPlatform(...)` or strict
  constraints from it. Transitive versions come from the published oap POMs (they carry resolved versions).
  A library used directly in this repo gets its own explicit version in the catalog.
- Published POMs carry resolved versions (`versionMapping` in `build-logic`), no parent, no BOM.

## Module structure

Four Gradle modules, each a thin layer around the previous:

- **oap-account-api** — public contracts only: `User`, `Account`, `Organization`, `UserData`, `OrganizationData`, `*View` DTOs, `UserService`/`OrganizationService` interfaces, `Roles`/`Permissions` constants, and `AbstractWS` (shared authorization helpers for web services). Depends only on `oap-stdlib` + `oap-ws-sso-api`. Other OAP modules that just need to *reference* a user/org (e.g. `AccountAware`, `OrganizationAware`) should depend on this module alone, not on the full implementation.
- **oap-account-social** — OAuth/social login providers (`GoogleProvider`, `FacebookProvider`, `Auth0Provider`, `CognitoAWSProvider`) behind the `OauthProvider`/`OauthService` abstraction.
- **oap-account** — the real implementation: `UserStorage`/`OrganizationStorage` (persistence + business logic), the web services (`AuthWS`, `UserWS`, `OrganizationWS`, `AdminWS`, `RefreshWS`, `ExportDictionaryWS`), JWT auth (`JwtUserAuthenticator`, `DefaultUserProvider`), and mail notifications (`AccountMailman`). Depends on both modules above.
- **oap-account-test** — reusable test fixtures (`AccountFixture`/`AbstractAccountFixture`) and helpers (`SecureWSHelper`, `FacebookMockClient`) for *other* OAP projects' integration tests, plus this project's own end-to-end WS tests.
  - Mongo test data is seeded by a [Flamingock](https://docs.flamingock.io) change (`oap.ws.account.testing.migration._0001__DefaultOrgAdminUnit`, stage `oap-account-test` in `AccountTestMigrations`) applied by `mongo-client` with `migrations = true`. Changes are discovered at compile time (`flamingock-processor` annotation processor); the order is the `_<order>__` class-name prefix. Mongock and `migrationPackage` are gone — `AbstractAccountFixture.withMigration(...)` is a deprecated no-op.

## Domain model

- **User / UserData**: `User` is the plain data record (email, password hash, tfa, apiKey, etc.); `UserData` wraps it with runtime state — `roles` (`Map<organizationId, role>`), `accounts` (`Map<organizationId, List<accountId>>`), ban status, last login. `UserData` implements `oap.ws.sso.User` — this is the identity contract the SSO framework authenticates and authorizes against.
- **Organization / OrganizationData**: `Organization` is the plain record; `OrganizationData` wraps it with an `AssocList` of `Account`s belonging to that org.
- A user's relationship to the system is **organization-scoped**: role and account access are both keyed by `organizationId`, not global (except the special `SYSTEM` realm/role, which bypasses org checks entirely — see `AbstractWS.isSystem`).
- Roles (`Roles.java`) are coarse (`ADMIN`, `ORGANIZATION_ADMIN`, `USER`); the role → permission mapping lives in `oap-account-api/src/main/resources/META-INF/oap-ws-roles.yaml`, not in Java. Fine-grained permission checks (`Permissions.java`) are enforced via `@WsSecurity(permissions = {...})` on WS methods.
- `UserStorage`/`OrganizationStorage` extend OAP's `MemoryStorage` — in-memory, identifier-indexed collections that are asynchronously persisted via `MongoPersistence` (wired in `oap-module.oap`, not in Java). Never construct these storages directly in application code; always go through the kernel-wired singleton (`<modules.this.user-storage>` / `<modules.this.organization-storage>`).

## OAP kernel wiring (`*/src/main/resources/META-INF/oap-module.oap`)

Services, their constructor parameters, and cross-service references are declared in HOCON-like `.oap` files, not in Java (`AuthWS`, `UserWS`, etc. are plain classes with constructor-injected dependencies — the kernel instantiates and wires them per this config). Key points when adding or changing a service:
- `<modules.this.X>` references another service defined in the same module; `<modules.oap-other-module.X>` reaches into a dependency module.
- `ws-service { path = ... }` exposes a class as an HTTP endpoint at that path; `port = httpprivate` restricts it to the internal/admin port (see `AdminWS`, `ExportDictionaryWS`).
- `interceptors` order matters — auth/session interceptors (`oap-ws-sso-jwt-security-interceptor`, `oap-ws-sso-api-key-interceptor`, `oap-ws-sso-throttle-login-interceptor`) are composed per-endpoint here.
- Values like JWT secrets, mail sender, Mongo crash-dump path are placeholder `"change me"` in this repo — real deployments override them; don't treat the placeholders as bugs.
- The default organization (`DFLT`) is seeded on `OrganizationStorage.start()` and kept in sync on every boot when `defaultOrganizationReadOnly` is true.
- There is **no default system admin** in the database. The super admin is **god mode** (`GodMode`, service `god-mode`, enabled by default): a virtual user (id `god`, email `god@localhost`, roles `{SYSTEM=ADMIN, DFLT=ADMIN}`) that is never stored. `GET /auth/god-mode/challenge` returns a one-time challenge id, its password is written to the server log only (WARN); `POST /auth/god-mode` `{challenge, password}` logs in. `DefaultUserProvider`/`JwtUserAuthenticator`/`AuthWS` resolve god through `GodMode` before `UserStorage`; `UserStorage` rejects the god id/email. Runtime switch: `AdminWS` `GET /admin/god-mode`, `POST /admin/god-mode/enable|disable` (disable drops challenges and invalidates god tokens).
- Passwords: `User.password` is an Argon2id PHC hash (`$argon2id$v=19$m=..,t=..,p=..$salt$hash`, bouncycastle). Hashing goes only through the abstract service `password-hasher` (`PasswordHasher`, injected into `UserStorage`: `hashPassword`, `authenticate`, `passwd`, `createUser`) — there is no static hash helper on `User`/`UserData`. Default implementation `password-hasher-argon2id` rejects legacy MD5 hashes; `password-hasher-argon2id-md5-migration` (disabled by default) accepts them and `UserStorage.authenticate` rehashes on login (`needsRehash`). See README "Password hashing".
- Tests: the admin `xenoss@xenoss.io` / `Xenoss123` (`AbstractAccountFixture.DEFAULT_ADMIN_EMAIL`) is test data seeded by the `_0001__DefaultOrgAdminUnit` Flamingock change; `AbstractAccountFixture.assertGodModeLogin()` logs in as god, `withGodMode(false)` disables it.

## Web service (WS) layer conventions

- WS classes (`UserWS`, `OrganizationWS`, `AuthWS`, ...) extend `AbstractSecureWS` (SSO-aware) or `oap.ws.account.ws.AbstractWS` (adds org/account-scoped authorization helpers: `validateOrganizationAccess`, `validateAccountAccess`, `canAccessOrganization`, `isSystem`, `isOrganizationAdmin`).
- Authorization is layered: `@WsSecurity(realm=..., permissions={...})` gates by role/permission first, then `@WsValidate` methods (e.g. `validateOrganizationAccess`) enforce that the logged-in user's org/account actually matches the path parameters. Adding a new endpoint touching a user or account almost always needs both.
- `@WsParam(from = SESSION)` injects the authenticated `UserData`/`User`; `from = PATH`/`BODY`/`QUERY`/`COOKIE` map to the corresponding HTTP parts — this is how OAP does controller-style parameter binding without a servlet API.
- Schemas for request bodies live as JSON-schema-like `.conf` files under `src/main/resources/oap/ws/account/*.schema.conf`, referenced from validation annotations, not hand-written Java validators.

## Auth flow

`AuthWS` (`/auth/login`, `/auth/oauth/login`, `/auth/switch/{organizationId}`, `/auth/logout`) issues JWT access+refresh tokens via `Authenticator` (`JwtUserAuthenticator`); `RefreshWS` (`/refresh`) exchanges a refresh-token cookie for a new access token, optionally switching active organization. Social login goes through `OauthService.getOauthProvider(source)` to resolve an email from a third-party token before delegating to the same `authenticator.authenticate(...)` path as password login. TFA is enforced inline in `authenticator.authenticate` — callers must handle the `TFA_REQUIRED`/`WRONG_TFA_CODE` `AuthenticationFailure` cases, not treat auth as a boolean.

## checkstyle
- https://raw.githubusercontent.com/oaplatform/oap-maven/master/.idea/checkstyle.xml (applied by `./gradlew build`, violations fail the build)


## IDE Integration
Always use the `intellij-index` MCP server when applicable for:
- **Finding references** — Use `ide_find_references` instead of grep/search
- **Go to definition** — Use `ide_find_definition` for accurate navigation
- **Renaming symbols** — Use `ide_refactor_rename` for safe, project-wide renames
- **Type hierarchy** — Use `ide_type_hierarchy` to understand class relationships
- **Finding implementations** — Use `ide_find_implementations` for interfaces/abstract classes
- **Diagnostics** — Use `ide_diagnostics` to check for code problems The IDE's semantic understanding is far more accurate than text-based search. Prefer IDE tools over grep, ripgrep, or manual file searching when working with code symbols.

Always use the `intellij` MCP server when applicable for:
- **Glob** - Use `search_file` (glob pattern match) for fast file pattern matching to locate files within the project.
- **Grep** - Use `search_text` for fast content search within the project.
- **Diagnostics** - Use `get_file_problems` / `lint_files` for inspection-based errors/warnings on specific files.
- After edit file always use Formatting tool `reformat_file`, exclude *.oap files

Tool names on this server vary by IntelliJ/plugin version — if a named tool isn't found, search the deferred-tool list for the closest equivalent rather than assuming it's missing.
