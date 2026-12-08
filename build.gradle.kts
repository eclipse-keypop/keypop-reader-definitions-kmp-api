///////////////////////////////////////////////////////////////////////////////
//  GRADLE CONFIGURATION
///////////////////////////////////////////////////////////////////////////////

import java.io.DataInputStream
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
  alias(libs.plugins.kotlinMultiplatform)
  alias(libs.plugins.dokka)
  alias(libs.plugins.spotless)
  signing
  `maven-publish`
}

// Gradle properties are read through `providers.gradleProperty`: the `by project` delegate is
// deprecated and scheduled for removal in Gradle 10.
fun gradleProperty(name: String): String = providers.gradleProperty(name).get()

val title = gradleProperty("title")
val javaTargetLevel = gradleProperty("javaTargetLevel")
val specApiVersion = gradleProperty("spec.apiVersion")
val specSegment = gradleProperty("spec.segment")
val specDocBaseUrl = gradleProperty("spec.docBaseUrl")

/** Entry point of the specification revision this API transcribes, always its latest patch. */
val specDocUrl = "$specDocBaseUrl/$specSegment/latest-$specApiVersion/"

// The project, SCM and CI URLs are derived from the name of the repository rather than declared:
// they are the five values a module created from this one would silently inherit from it.
val repoUrl = "${gradleProperty("organization.repoBaseUrl")}/${rootProject.name}"
val scmConnection = "scm:git:git://${repoUrl.removePrefix("https://")}.git"
val scmDeveloperConnection = "scm:git:$repoUrl.git"
val ciUrl = "$repoUrl/actions"

val releaseTag: Provider<String> = providers.gradleProperty("releaseTag")

if (releaseTag.isPresent) {
  project.version = releaseTag.get()
  println("Release mode: version set to ${project.version}")
} else {
  println("Development mode: version is ${project.version}")
}

///////////////////////////////////////////////////////////////////////////////
//  KOTLIN MULTIPLATFORM CONFIGURATION
///////////////////////////////////////////////////////////////////////////////

kotlin {
  explicitApi()

  // No toolchain is pinned: Gradle 9 already requires a JDK 17 or later to run, so pinning one
  // would not raise a floor, it would force that exact version -- and Gradle 10 will require 21,
  // which would make a second JDK necessary. What guarantees the Java 8 output is the pair of
  // compiler options below, which `checkJvmBytecode` verifies on every build.

  // No androidTarget: this API carries no resource, manifest nor platform code, so the JVM jar is
  // what an Android consumer resolves, and no AAR has to be published.
  jvm()

  // Apple klibs are cross-compiled from any host since Kotlin 2.2.20, so these targets need no
  // macOS runner: the library has no cinterop dependency, no CocoaPods integration and no final
  // Apple binary to build or test.
  iosArm64()
  iosSimulatorArm64()
  iosX64()

  sourceSets { commonTest.dependencies { implementation(kotlin("test")) } }
}

// Java 8 bytecode, so that the library can be integrated on legacy platforms. `-Xjdk-release`
// closes the newer JDK API to the compiler, which `jvmTarget` alone does not do: together they make
// the output independent of the JDK that runs the build.
tasks.withType<KotlinJvmCompile>().configureEach {
  compilerOptions {
    jvmTarget.set(JvmTarget.JVM_1_8)
    freeCompilerArgs.add("-Xjdk-release=$javaTargetLevel")
  }
}

///////////////////////////////////////////////////////////////////////////////
//  VERIFICATION TASKS
///////////////////////////////////////////////////////////////////////////////

/**
 * Verifies that the emitted JVM bytecode really targets Java 8, rather than trusting the
 * configuration: a class file of major version 52 is Java 8.
 */
val checkJvmBytecode: TaskProvider<Task> =
    tasks.register("checkJvmBytecode") {
      description = "Checks that the JVM class files target Java 8."
      group = LifecycleBasePlugin.VERIFICATION_GROUP
      dependsOn("compileKotlinJvm")
      val classesDir: Provider<Directory> = layout.buildDirectory.dir("classes/kotlin/jvm/main")
      val targetLevel = javaTargetLevel
      val expected = JavaVersion.toVersion(targetLevel).majorVersion.toInt() + 44
      val report: Provider<RegularFile> =
          layout.buildDirectory.file("reports/verification/jvm-bytecode.txt")
      val eol: String = System.lineSeparator()
      inputs.dir(classesDir).withPropertyName("classes").skipWhenEmpty()
      outputs.file(report).withPropertyName("report")
      doLast {
        val offenders = mutableListOf<String>()
        var examined = 0
        classesDir
            .get()
            .asFile
            .walkTopDown()
            .filter { it.extension == "class" }
            .forEach { file ->
              DataInputStream(file.inputStream().buffered()).use { input ->
                input.skipBytes(4) // 0xCAFEBABE
                input.readUnsignedShort() // minor version
                val major = input.readUnsignedShort()
                examined++
                if (major != expected) offenders += "${file.name}: major version $major"
              }
            }
        if (offenders.isNotEmpty()) {
          throw GradleException(
              "Expected Java $targetLevel bytecode (major version $expected), found:\n" +
                  offenders.joinToString("\n") { "  - $it" })
        }
        report.get().asFile.apply {
          parentFile.mkdirs()
          writeText(
              "Java $targetLevel bytecode (major version $expected): " +
                  "$examined class files examined, none in violation." +
                  eol)
        }
      }
    }

/**
 * Files whose mentions of the specification version are *derived* from `spec.apiVersion`, and may
 * therefore be rewritten mechanically by `updateSpecVersion`.
 *
 * `CHANGELOG.md` is deliberately absent: its entries state what a past release did, and stay true
 * when the specification moves on. Rewriting them would rewrite history.
 */
val specVersionedFiles: FileCollection =
    files(
        fileTree("src/commonMain/kotlin") { include("**/*.kt") },
        "docs/Module.md",
        "README.md",
        "CONTRIBUTING.md")

/**
 * The three shapes a derived mention of the specification version takes. Each captures the version
 * in its first group, and each is anchored on its context so that no unrelated `1.0` is caught: the
 * alias of a documentation URL, a human-readable mention of the API, and the declaration of the
 * `VERSION` constant -- in the Kotlin source and in the class diagram alike.
 */
val specVersionPatterns =
    listOf(
        Regex("""latest-(\d+\.\d+)"""),
        Regex("""API (\d+\.\d+)"""),
        Regex("""VERSION: String = "(\d+\.\d+)""""))

/** Replaces the captured version of a match by [version], leaving the rest of the match intact. */
fun swapVersion(match: MatchResult, version: String): String {
  val group = match.groups[1]!!.range
  val from = group.first - match.range.first
  val to = group.last - match.range.first + 1
  return match.value.replaceRange(from, to, version)
}

/**
 * Keeps every statement of the specification version consistent, so that the synchronisation rule
 * -- the API and the specification share MAJOR.MINOR, each advancing its own patch -- is a build
 * failure rather than a convention. Three things are verified:
 * 1. every derived mention in [specVersionedFiles] states `spec.apiVersion`,
 * 2. the `VERSION` of the `*ApiProperties` object states it too,
 * 3. every public type links to its own normative definition, the anchor being derivable from its
 *    name,
 * 4. the version of the library shares that major and minor.
 *
 * It only reports; `updateSpecVersion` is the task that rewrites.
 */
val checkSpecConsistency: TaskProvider<Task> =
    tasks.register("checkSpecConsistency") {
      description = "Checks every statement of the specification version against spec.apiVersion."
      group = LifecycleBasePlugin.VERIFICATION_GROUP
      val sources = specVersionedFiles
      val kotlinSources: FileCollection =
          files(fileTree("src/commonMain/kotlin") { include("**/*.kt") })
      val patterns = specVersionPatterns
      val libraryVersion = project.version.toString()
      val expected = specApiVersion
      val expectedUrl = specDocUrl
      val projectDir = layout.projectDirectory.asFile
      val report: Provider<RegularFile> =
          layout.buildDirectory.file("reports/verification/spec-consistency.txt")
      val eol: String = System.lineSeparator()
      inputs.files(sources).withPropertyName("sources")
      inputs.files(kotlinSources).withPropertyName("kotlinSources")
      inputs.property("libraryVersion", libraryVersion)
      inputs.property("specApiVersion", expected)
      outputs.file(report).withPropertyName("report")
      doLast {
        val errors = mutableListOf<String>()
        var mentions = 0

        sources.files
            .filter { it.isFile }
            .sortedBy { it.path }
            .forEach { file ->
              val text = file.readText()
              val name = file.toRelativeString(projectDir).replace('\\', '/')
              patterns.forEach { pattern ->
                pattern.findAll(text).forEach { match ->
                  mentions++
                  val found = match.groupValues[1]
                  if (found != expected) {
                    val line = text.take(match.range.first).count { it == '\n' } + 1
                    errors += "$name:$line states \"${match.value}\", expected version $expected"
                  }
                }
              }
            }

        // Every public type must carry the link to its own normative definition. Checking the
        // version of a link that is there does not catch a type declared without one, nor an
        // anchor copied from a sibling: both pass unnoticed, and both are what transcribing by
        // copy misses. The anchor is derivable -- the specification anchors a type as
        // `[[type_<Name>]]` -- so the expectation is exact.
        var types = 0
        var operations = 0
        var booleans = 0
        var constructors = 0
        val operation = Regex("""public fun (\w+)""")
        val booleanProperty = Regex("""val (\w+): Boolean\b""")
        val isPredicate = Regex("""^is[^a-z]""")
        val classDeclaration =
            Regex(
                """(?m)^public\s+(?:(?:data|sealed|value|abstract|open|inline|fun)\s+)*class\s+\w+""")
        val primaryConstructor = Regex("""\s*(?:@JvmOverloads\s*)?(?:constructor\s*)?""")
        val declaration =
            Regex(
                """(?m)^public\s+(?:(?:data|sealed|value|abstract|open|inline|fun|enum|annotation)\s+)*(?:class|interface|object)\s+(\w+)""")
        kotlinSources.files
            .filter { it.isFile }
            .sortedBy { it.path }
            .forEach { file ->
              val text = file.readText()
              val name = file.toRelativeString(projectDir).replace('\\', '/')
              declaration.findAll(text).forEach { match ->
                types++
                val type = match.groupValues[1]
                // The specification names an error without a suffix -- `CardCommunication`
                // -- where Kotlin expects `CardCommunicationException`. The anchor is
                // therefore derived from the name stripped of that suffix.
                val anchor = type.removeSuffix("Exception")
                val link = "$expectedUrl#type_$anchor"
                if (!text.contains(link)) {
                  val line = text.take(match.range.first).count { it == '\n' } + 1
                  val other = Regex("""#type_(\w+)""").find(text)?.groupValues?.get(1)
                  errors +=
                      if (other != null && other != type) {
                        "$name:$line declares `$type` but links to the definition of `$other`"
                      } else {
                        "$name:$line declares `$type` without a link to $link"
                      }
                }
              }

              // Every public operation carries the link to its own definition too: the
              // specification anchors one as `[[op_<Type>_<name>]]`, and each file of this
              // module declares a single public type, so the anchor is derivable. `override`
              // members are left out -- equals, hashCode and toString answer to Kotlin, not
              // to the specification. The check is file-scoped, like the one above, which is
              // what catches an anchor copied from a sibling: three near-identical selection
              // managers, with homonymous operations, invite exactly that mistake.
              val owner = declaration.find(text)?.groupValues?.get(1)
              if (owner != null) {
                operation.findAll(text).forEach { match ->
                  operations++
                  val fn = match.groupValues[1]
                  val link = "$expectedUrl#op_${owner}_$fn"
                  if (!text.contains(link)) {
                    val line = text.take(match.range.first).count { it == '\n' } + 1
                    errors += "$name:$line declares `$fn` without a link to $link"
                  }
                }
                // A Boolean property whose name is not a predicate of the `is...` form -- the
                // specification also uses `has...` for the presence of something and
                // `should...` for an instruction given to the implementation -- projects onto
                // the JVM as `getHasX()`, a name no document defines. `@get:JvmName` restores
                // the name of the specification, and it is applicable here because such a
                // property is declared by a data class, an enumeration or an error, all final.
                // On a member of an interface the compiler rejects it -- INAPPLICABLE_JVM_NAME,
                // an override has to keep the JVM name of what it overrides -- so there the
                // transcription has to be settled member by member, and this check says so
                // instead of letting `getHasX()` through unnoticed. The Kotlin mapping also
                // needs `is` followed by something other than a lower-case letter: `isle`
                // reads `getIsle()`.
                val ownerIsInterface = declaration.find(text)!!.value.contains(" interface ")
                booleanProperty.findAll(text).forEach { match ->
                  booleans++
                  val prop = match.groupValues[1]
                  if (!isPredicate.containsMatchIn(prop)) {
                    val line = text.take(match.range.first).count { it == '\n' } + 1
                    val getter = "get" + prop.replaceFirstChar { it.uppercaseChar() } + "()"
                    val annotation = """@get:JvmName("$prop")"""
                    if (ownerIsInterface) {
                      errors +=
                          "$name:$line declares the Boolean property `$prop`, which the JVM " +
                              "exposes as `$getter`; `@get:JvmName` is inapplicable to an " +
                              "abstract member, so this property needs another transcription"
                    } else if (!text.contains(annotation)) {
                      errors += "$name:$line declares `$prop` without $annotation"
                    }
                  }
                }
              }
              // The `Default` column of a property table says the application may leave the
              // property unset. A Kotlin default argument does not cross to Java: without
              // `@JvmOverloads` the only constructor Java is offered is the complete one --
              // plus the parameterless one Kotlin adds when every parameter carries a default
              // -- so a Java caller has to restate the defaults, which freezes in its own code
              // values that belong to the API and will not follow it. The annotation generates
              // the chain of overloads that lets it inherit them instead. It is required on
              // every primary constructor carrying a default, including the few where it
              // generates nothing today: the rule then has no exception to remember, and a
              // parameter added later brings its overload along by itself. Enumerations and
              // interfaces stay out of scope -- their constructors are not called from outside.
              val head = classDeclaration.find(text)
              val paren = if (head == null) -1 else text.indexOf('(', head.range.last)
              if (paren > 0 &&
                  primaryConstructor.matches(text.substring(head!!.range.last + 1, paren))) {
                var depth = 0
                var end = paren
                while (end < text.length) {
                  if (text[end] == '(') depth++
                  if (text[end] == ')' && --depth == 0) break
                  end++
                }
                var level = 0
                var hasDefault = false
                text
                    .substring(paren + 1, end)
                    .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
                    .replace("->", "")
                    .forEach { ch ->
                      when (ch) {
                        '(',
                        '<',
                        '[' -> level++
                        ')',
                        '>',
                        ']' -> level--
                        '=' -> if (level == 0) hasDefault = true
                      }
                    }
                if (hasDefault) {
                  constructors++
                  if (!text.contains("@JvmOverloads")) {
                    val line = text.take(paren).count { it == '\n' } + 1
                    errors +=
                        "$name:$line declares a primary constructor with a default parameter " +
                            "without @JvmOverloads"
                  }
                }
              }
            }

        if (!libraryVersion.startsWith("$expected.")) {
          errors +=
              "the version of the library ($libraryVersion) does not share the minor version " +
                  "$expected of the specification"
        }

        if (errors.isNotEmpty()) {
          throw GradleException(
              "Specification consistency check failed:" +
                  eol +
                  errors.joinToString(eol) { "  - $it" } +
                  eol +
                  "  Run `gradlew updateSpecVersion` to rewrite the derived mentions.")
        }
        report.get().asFile.apply {
          parentFile.mkdirs()
          writeText(
              "Specification version $expected, library version $libraryVersion, " +
                  "$mentions derived mentions, $types type links and $operations " +
                  "operation links, $booleans Boolean projections and $constructors " +
                  "optional constructors verified against " +
                  "$expectedUrl" +
                  eol)
        }
      }
    }

/**
 * Rewrites every derived mention of the specification version to the value of `spec.apiVersion`,
 * and brings the version of the library onto that minor. Counterpart of `checkSpecConsistency`, in
 * the same way that `spotlessApply` answers `spotlessCheck`: the check is the gate, so this task
 * does not have to be exhaustive -- whatever it cannot reach, the check names.
 *
 * It does not touch the prose quoted from the specification: see CONTRIBUTING.md.
 */
tasks.register("updateSpecVersion") {
  description = "Rewrites the derived mentions of the specification version to spec.apiVersion."
  group = "documentation"
  notCompatibleWithConfigurationCache("rewrites files of the project")
  val sources = specVersionedFiles
  val patterns = specVersionPatterns
  val expected = specApiVersion
  val libraryVersion = project.version.toString()
  val projectDir = layout.projectDirectory.asFile
  val propertiesFile = layout.projectDirectory.file("gradle.properties").asFile
  doLast {
    var changed = 0

    sources.files
        .filter { it.isFile }
        .sortedBy { it.path }
        .forEach { file ->
          val before = file.readText()
          var after = before
          patterns.forEach { pattern ->
            after = pattern.replace(after) { match -> swapVersion(match, expected) }
          }
          if (after != before) {
            file.writeText(after)
            changed++
            logger.lifecycle("  updated ${file.toRelativeString(projectDir).replace('\\', '/')}")
          }
        }

    if (!libraryVersion.startsWith("$expected.")) {
      val target = "$expected.0-SNAPSHOT"
      val text = propertiesFile.readText()
      val updated = text.replace(Regex("""(?m)^version = .*$"""), "version = $target")
      if (updated != text) {
        propertiesFile.writeText(updated)
        changed++
        logger.lifecycle("  updated gradle.properties: version = $target")
      }
    }

    if (changed == 0) {
      logger.lifecycle("Everything already states version $expected.")
    } else {
      logger.lifecycle(
          "$changed file(s) updated. The prose quoted from the specification is NOT rewritten: " +
              "re-read it in the new revision.")
    }
  }
}

tasks.named("check") { dependsOn(checkJvmBytecode, checkSpecConsistency) }

///////////////////////////////////////////////////////////////////////////////
//  DOCUMENTATION
///////////////////////////////////////////////////////////////////////////////

dokka {
  moduleName.set(title)
  dokkaSourceSets.configureEach { includes.from("docs/Module.md") }
  dokkaPublications.html { outputDirectory.set(layout.buildDirectory.dir("dokka/html")) }
  pluginsConfiguration.html {
    footerMessage.set(gradleProperty("docs.copyright"))
    homepageLink.set(gradleProperty("docs.homepageLink"))
    // Dokka replaces its own logo with the asset named `logo-icon.svg`. The file is versioned here
    // rather than fetched from keypop.org, so that generating the documentation needs no network.
    customAssets.from(layout.projectDirectory.file("docs/assets/logo-icon.svg"))
    // The logo is a banner, not a square icon: this sheet restates the box Dokka reserves for it.
    customStyleSheets.from(layout.projectDirectory.file("docs/assets/keypop-logo.css"))
  }
}

/**
 * Makes every absolute link of the generated documentation open in a new tab.
 *
 * The documentation of each type *is* a link to its normative definition, so following one must not
 * take the reader out of the API documentation they were reading. Dokka exposes no setting for
 * this: `customAssets` are copied into `images/` and never referenced, so a script cannot be
 * injected that way, and overriding the page template would tie us to the internals of a Dokka
 * release. Rewriting the generated HTML keeps the whole thing to one task, works with JavaScript
 * disabled, and is idempotent -- an anchor that already carries a target is left alone.
 */
val openExternalLinksInNewTab: TaskProvider<Task> =
    tasks.register("openExternalLinksInNewTab") {
      description = "Makes the external links of the generated documentation open in a new tab."
      dependsOn("dokkaGeneratePublicationHtml")
      val htmlDir = layout.buildDirectory.dir("dokka/html")
      val externalAnchor = Regex("""<a (?![^>]*target=)([^>]*href="https?://[^"]*")""")
      doLast {
        var links = 0
        var files = 0
        htmlDir
            .get()
            .asFile
            .walkTopDown()
            .filter { it.isFile && it.extension == "html" }
            .forEach { file ->
              var found = 0
              val rewritten =
                  externalAnchor.replace(file.readText()) { match ->
                    found++
                    """<a target="_blank" rel="noopener noreferrer" """ + match.groupValues[1]
                  }
              if (found > 0) {
                file.writeText(rewritten)
                files++
                links += found
              }
            }
        logger.lifecycle("$links external link(s) in $files file(s) now open in a new tab.")
      }
    }

tasks.named("dokkaGeneratePublicationHtml") { finalizedBy(openExternalLinksInNewTab) }

val dokkaHtmlJar =
    tasks.register<Jar>("dokkaHtmlJar") {
      dependsOn(openExternalLinksInNewTab)
      description = "Assembles the KDoc of the public API."
      archiveClassifier.set("javadoc")
      from(layout.buildDirectory.dir("dokka/html"))
    }

///////////////////////////////////////////////////////////////////////////////
//  FORMATTING
///////////////////////////////////////////////////////////////////////////////

spotless {
  kotlin {
    target("src/**/*.kt")
    licenseHeaderFile(layout.projectDirectory.file("LICENSE_HEADER"))
    ktfmt()
  }
  kotlinGradle {
    target("**/*.kts")
    ktfmt()
  }
}

///////////////////////////////////////////////////////////////////////////////
//  PACKAGING AND PUBLISHING
///////////////////////////////////////////////////////////////////////////////

/**
 * Stages the license files that every archive carries under `META-INF`. A task rather than a script
 * function, so that the archives stay compatible with the configuration cache.
 */
val stageLicenseFiles =
    tasks.register<Sync>("stageLicenseFiles") {
      description = "Stages LICENSE and NOTICE.md for inclusion in the archives."
      from(layout.projectDirectory.file("LICENSE"))
      from(layout.projectDirectory.file("NOTICE.md"))
      into(layout.buildDirectory.dir("licenses/META-INF"))
    }

tasks.withType<Jar>().configureEach {
  from(stageLicenseFiles) { into("META-INF") }
  manifest {
    attributes(
        mapOf(
            "Implementation-Title" to title,
            "Implementation-Version" to project.version,
            "Implementation-Vendor" to gradleProperty("organization.name"),
            "Implementation-URL" to repoUrl,
            "Specification-Title" to title,
            "Specification-Version" to specApiVersion,
            "Specification-Vendor" to gradleProperty("organization.name")))
  }
}

publishing {
  publications.withType<MavenPublication>().configureEach {
    artifact(dokkaHtmlJar)
    pom {
      name.set(title)
      description.set(gradleProperty("description"))
      url.set(repoUrl)
      licenses {
        license {
          name.set(gradleProperty("license.name"))
          url.set(gradleProperty("license.url"))
          distribution.set(gradleProperty("license.distribution"))
        }
      }
      developers {
        developer {
          name.set(gradleProperty("developer.name"))
          email.set(gradleProperty("developer.email"))
        }
      }
      organization {
        name.set(gradleProperty("organization.name"))
        url.set(gradleProperty("organization.url"))
      }
      scm {
        connection.set(scmConnection)
        developerConnection.set(scmDeveloperConnection)
        url.set(repoUrl)
      }
      ciManagement {
        system.set(gradleProperty("ci.system"))
        url.set(ciUrl)
      }
      properties.set(
          mapOf(
              "project.build.sourceEncoding" to "UTF-8",
              "maven.compiler.target" to javaTargetLevel,
              "specification.version" to specApiVersion,
              "specification.url" to specDocUrl))
    }
  }
  repositories {
    maven {
      val sonatypeUrl: Provider<String> = providers.gradleProperty("sonatypeURL")
      if (sonatypeUrl.isPresent) {
        url = uri(sonatypeUrl.get())
        credentials {
          username = gradleProperty("sonatypeUsername")
          password = gradleProperty("sonatypePassword")
        }
      }
    }
  }
}

signing {
  if (releaseTag.isPresent) {
    useGpgCmd()
    sign(publishing.publications)
  }
}
