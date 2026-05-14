import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.plugins.signing.SigningExtension

apply(plugin = "maven-publish")
apply(plugin = "signing")

val projGroup = "io.kortex"
val projVersion = (rootProject.extra["libraryVersion"] as? String ?: rootProject.version.toString())

afterEvaluate {
    extensions.configure<PublishingExtension>("publishing") {
        publications {
            create("release", MavenPublication::class.java) {
                from(components["release"])

                groupId = projGroup
                artifactId = project.name
                version = projVersion

                pom {
                    name.set("Kortex - ${project.name}")
                    description.set(
                        "Kotlin-first LLM orchestration SDK for Android. " +
                            "Core chains, providers, agents, RAG, and Compose UI bindings."
                    )
                    url.set("https://github.com/Mr-Brownn/kortex")
                    inceptionYear.set("2026")

                    licenses {
                        license {
                            name.set("MIT License")
                            url.set("https://opensource.org/licenses/MIT")
                            distribution.set("repo")
                        }
                    }

                    developers {
                        developer {
                            id.set("Mr-Brownn")
                            name.set("Kortex Contributors")
                        }
                    }

                    scm {
                        connection.set("scm:git:https://github.com/Mr-Brownn/kortex.git")
                        developerConnection.set("scm:git:https://github.com/Mr-Brownn/kortex.git")
                        url.set("https://github.com/Mr-Brownn/kortex")
                    }
                }
            }
        }

        repositories {
            maven {
                name = "OSSRH"
                url = uri(
                    if (projVersion.endsWith("-SNAPSHOT"))
                        "https://s01.oss.sonatype.org/content/repositories/snapshots/"
                    else
                        "https://s01.oss.sonatype.org/service/local/staging/deploy/maven2/"
                )
                credentials {
                    username = (findProperty("ossrhUsername") ?: System.getenv("OSSRH_USERNAME"))?.toString()
                    password = (findProperty("ossrhPassword") ?: System.getenv("OSSRH_PASSWORD"))?.toString()
                }
            }
        }
    }

    extensions.configure<SigningExtension>("signing") {
        val signingKey = System.getenv("GPG_SIGNING_KEY")
        val signingPassphrase = System.getenv("GPG_SIGNING_PASSPHRASE")
        val hasSigningKeys = signingKey != null && signingPassphrase != null
        isRequired = hasSigningKeys
        if (hasSigningKeys) {
            useInMemoryPgpKeys(signingKey, signingPassphrase)
            sign(extensions.getByType(PublishingExtension::class.java).publications["release"])
        }
    }
}
