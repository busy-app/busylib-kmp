import net.flipper.Config.requireProjectInfo
import net.flipper.Config.requirePublishInfo

plugins {
    id("com.vanniktech.maven.publish")
}

private val projectInfo = project.requireProjectInfo
private val publishInfo = project.requirePublishInfo

mavenPublishing {
    excludeSignatureChecksums(exclude = true)

    // What
    coordinates(
        groupId = publishInfo.publishGroupId,
        artifactId = project.name,
        version = projectInfo.versionString
    )
    if (signPublications) {
        signAllPublications()
    }
    pom {
        this.name.set(publishInfo.libraryName)
        this.description.set(projectInfo.description)
        this.url.set(publishInfo.gitHubUrl)
        licenses {
            license {
                this.name.set(publishInfo.license)
                this.distribution.set("repo")
                this.url.set("${publishInfo.gitHubUrl}/blob/master/LICENSE.md")
            }
        }

        developers {
            projectInfo.developersList.forEach { dev ->
                developer {
                    id.set(dev.id)
                    name.set(dev.name)
                    email.set(dev.email)
                }
            }
        }

        scm {
            this.connection.set(publishInfo.sshUrl)
            this.developerConnection.set(publishInfo.sshUrl)
            this.url.set(publishInfo.gitHubUrl)
        }
    }

    // Where

    publishToMavenCentral(automaticRelease = false)
}

/**
 * Internal Maven repository: the `maven-artifacts-mobile` Cloudflare R2 bucket.
 * Gradle talks to it over its S3 transport; the R2 endpoint is set by
 * `systemProp.org.gradle.s3.endpoint` in `gradle.properties`.
 * Consumers download from the public URL `https://pub-46b05c2af8cf48c4845091be3e5527a8.r2.dev`.
 */
@Suppress("VariableNaming")
private val FLIPPER_MAVEN_URL = "s3://maven-artifacts-mobile"

publishing {
    repositories {
        maven {
            name = "flipperMaven"
            val version = projectInfo.versionString
            url = if (version.endsWith("debug") || version.startsWith("pr") || version == "local") {
                uri("${FLIPPER_MAVEN_URL}/snapshots")
            } else {
                uri("${FLIPPER_MAVEN_URL}/releases")
            }
            // Reads the flipperMavenAccessKey / flipperMavenSecretKey Gradle properties
            credentials(AwsCredentials::class)
        }
    }
}
