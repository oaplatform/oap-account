# OAP Account

**OAP Account** is a modular authentication and account management component for the [Open Application Platform (OAP)](https://github.com/oaplatform/oap).  
It provides APIs and implementations for handling user accounts, social login integration, and testing utilities.

## Features

- 🔐 Account management: registration, authentication, password handling.
- 🌐 Social login support (e.g., Google, Facebook).
- 🧪 Test utilities for integration and unit testing.
- 🧩 Modular structure for easy extension and integration:
    - `oap-account-api`: Interfaces and base contracts.
    - `oap-account`: Core implementation.
    - `oap-account-social`: OAuth/social login support.
    - `oap-account-test`: Test tools and mocks.

## Getting Started

### Prerequisites

- Java 25
- Gradle 9.9+ (wrapper included, use `./gradlew` / `gradlew.bat`)

### Installation

Gradle:

```kotlin
dependencies {
    implementation("oap:oap-account:<version>")
    testImplementation("oap:oap-account-test:<version>")
}
```

Maven:

```xml
<dependency>
  <groupId>oap</groupId>
  <artifactId>oap-account</artifactId>
  <version>${oap-account.version}</version>
</dependency>
```

## Build

```bash
./gradlew build              # compile, checkstyle, tests, jars
./gradlew build -x test      # skip tests
./gradlew publishToMavenLocal
./gradlew publish -Poap.repository.user=... -Poap.repository.password=...
```

The project version is `version` in `gradle.properties`, the OAP framework version is `oap` in `gradle/libs.versions.toml`.

## God mode (break-glass super admin)

There is no default system admin with a well-known password. Instead, `oap-account` provides **god mode**:
a virtual super admin that is not stored in the database.

1. `GET /auth/god-mode/challenge` returns `{ "challenge": "<hex id>" }`. The one-time password is written
   **only to the server log** (WARN): `god mode challenge <id>: password <password>`.
2. `POST /auth/god-mode` with `{ "challenge": "<id>", "password": "<password>" }` logs in (same cookies/tokens as
   `/auth/login`). Wrong password, unknown, reused or expired challenge → `401` (`OAP-ACCOUNT-139`).
   A challenge is consumed by the first attempt, successful or not.
3. The session works as a super admin; `/auth/whoami` returns the god user.

Service `god-mode` (`oap.ws.account.GodMode`) parameters:

| parameter       | default                     | description                                  |
|-----------------|-----------------------------|----------------------------------------------|
| `enabled`       | `true`                      | god mode is available                        |
| `email`         | `god@localhost`             | email of the virtual user (reserved)         |
| `firstName`     | `God`                       |                                              |
| `lastName`      | `Mode`                      |                                              |
| `roles`         | `{SYSTEM = ADMIN, DFLT = ADMIN}` | roles of the virtual user               |
| `challengeTtl`  | `10m`                       | challenge lifetime                           |
| `maxChallenges` | `100`                       | pending challenges, the oldest is evicted    |

Runtime switch (private port `httpprivate`, `AdminWS`): `GET /admin/god-mode`, `POST /admin/god-mode/enable`,
`POST /admin/god-mode/disable`. Disabling drops pending challenges and invalidates every issued god token.

Notes:

- the god user (id `god`) cannot log in with a password or an OAuth token, and its email cannot be registered;
- a restart invalidates all god tokens;
- `GET /user/current` and "own record" operations (password, TFA, API key) are not available for god;
- the UI page with the challenge form is implemented by the consuming application.

## Password hashing

`User.password` holds an **Argon2id** hash in the PHC string format
`$argon2id$v=19$m=<memory KiB>,t=<iterations>,p=<parallelism>$<salt>$<hash>` (random 16-byte salt, 32-byte hash).
The parameters are stored in the hash: changing them does not break existing passwords, an outdated hash is
replaced with a new one on the next successful login.

Hashing is the abstract service `password-hasher` (`oap.ws.account.PasswordHasher`) used by `user-storage`:

| service                                  | enabled | description                                                            |
|------------------------------------------|---------|------------------------------------------------------------------------|
| `password-hasher-argon2id`               | yes     | **default**: Argon2id only, legacy MD5 hashes **do not match**         |
| `password-hasher-argon2id-md5-migration` | no      | Argon2id + legacy unsalted MD5; an MD5 hash is rehashed on login       |

Parameters of both: `memory = 19456` (KiB), `iterations = 2`, `parallelism = 1` (OWASP minimum for Argon2id).

**Upgrading from a version with MD5 hashes**: with the default service, users whose password is still an MD5 hash
cannot log in (only password recovery helps). To convert them on login, switch the service in the application config:

```hocon
services {
  oap-account {
    password-hasher-argon2id.enabled = false
    password-hasher-argon2id-md5-migration.enabled = true
    password-hasher = <modules.oap-account.password-hasher-argon2id-md5-migration>
  }
}
```

Once all active users have logged in (no `password` without the `$argon2id$` prefix left in the `users` collection),
switch back to the default.
