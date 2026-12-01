# Module Keypop Reader Definitions KMP API

Kotlin Multiplatform transcription of the **Terminal Reader Definitions API** specification proposed by the
[Calypso Networks Association](https://calypsonet.org/), part of the [Keypop](https://keypop.org/) open-source
project hosted by the [Eclipse Foundation](https://www.eclipse.org/).

This API is a foundation one: it defines the RF technologies a contactless reader can activate during polling, and
the card types a reader reports after detection. It declares no behaviour and carries no platform-specific code —
everything lives in the common source set.

The [UML class diagram of the specification](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/#sec_class_diagram) gives the overall picture; the
signatures below give the Kotlin one.

## Reading this documentation

Each type carries a link to its **normative definition** in the specification, and nothing more. The descriptions
are deliberately not duplicated here: the specification is the reference, and a copy would age silently as the
specification is corrected.

Those links target the `latest-1.0` alias of the published specification, which always resolves to the latest patch
of that minor version: this library and the specification share their major and minor version, each advancing its
own patch level.

- [Specification of the Terminal Reader Definitions API](https://docs.terminal-api.calypsonet.org/reader-definitions/latest-1.0/)
- [All Terminal API specifications](https://docs.terminal-api.calypsonet.org/)

## Structure

A single package, `reader.definitions`, matching the single logical namespace of the specification. It holds
the two enumerations the rest of the family refers to — the RF technologies a reader can activate and the card
types it reports — alongside the constant that states the version of the specification transcribed here.

This module extends nothing and depends on no other Keypop API. The Terminal Reader API depends on it and names
both enumerations in its own public signatures, so it carries this module on to its consumers as an `api`
dependency.

## Platforms

Published for the **JVM** — which also serves Android, the artifact being a Java 8 jar — and for **iOS**
(`iosArm64`, `iosSimulatorArm64`, `iosX64`).
