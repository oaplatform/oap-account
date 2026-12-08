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
