// `pluginManagement` comes first, as Gradle documents for the settings file: the block governs how
// the plugins of the build script are resolved, so nothing may precede it.
pluginManagement {
  repositories {
    gradlePluginPortal()
    mavenCentral()
  }
}

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    // mavenLocal() carries the usual caveats -- no checksums, and a stale artifact silently
    // shadows the published one -- but it is how a change is tested across the Keypop modules
    // before being published: a module reads the Keypop APIs it depends on from there while they
    // are being changed alongside.
    mavenLocal()
    mavenCentral()
    // The Keypop APIs are consumed as snapshots until their first release. Declared in every
    // module, whether or not it depends on one, so that these settings files differ only by
    // `rootProject.name` -- and never consulted for a dependency Maven Central already resolves.
    maven {
      name = "centralSnapshots"
      url = uri("https://central.sonatype.com/repository/maven-snapshots/")
      mavenContent { snapshotsOnly() }
    }
  }
}

rootProject.name = "keypop-reader-definitions-kmp-api"
