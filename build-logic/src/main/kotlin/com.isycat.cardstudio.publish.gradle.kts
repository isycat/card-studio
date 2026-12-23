// Publishes a module to repo.isycat.com: `gradlew publishAllPublicationsToIsycatRepository -Pbrowser` to the public
// area, `...ToIsycatPrivateRepository` to the private one, with the token in ISYCAT_REPO_MASTER_TOKEN. -Pbrowser adds the
// browser targets. The version is -Pversion=, or the snapshot below, which must be the kit version the card plugins name
// (CARD_STUDIO). cardSTUDIO's own build applies this file as a script (its root build.gradle.kts), as build-logic's own does, so it
// uses only what Gradle itself has.
apply(plugin = "maven-publish")

if (group.toString().startsWith("com.isycat").not()) group = "com.isycat.cardstudio"
version = providers.gradleProperty("version").getOrElse("1.0.0-SNAPSHOT")

extensions.configure<PublishingExtension> {
    repositories {
        fun isycat(id: String, address: String) = maven {
            name = id
            url = uri(address)
            credentials(HttpHeaderCredentials::class) {
                name = "Authorization"
                value = "Bearer " + providers.environmentVariable("ISYCAT_REPO_MASTER_TOKEN").getOrElse("")
            }
            authentication { create<HttpHeaderAuthentication>("header") }
        }
        isycat("Isycat", "https://repo.isycat.com")
        isycat("IsycatPrivate", "https://repo.isycat.com/private")
    }
    // A multiplatform module makes its own publications, one a target, and so does a build of Gradle plugins; a desktop
    // module needs one made.
    if (plugins.hasPlugin("org.jetbrains.kotlin.jvm") && !plugins.hasPlugin("java-gradle-plugin")) {
        publications.create<MavenPublication>("maven") { from(components["java"]) }
    }
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("${rootProject.name} ${project.name}")
            url.set("https://github.com/isycat/${rootProject.name}")
            licenses {
                license {
                    name.set("AGPL-3.0")
                    url.set("https://www.gnu.org/licenses/agpl-3.0.html")
                }
            }
            scm { url.set("https://github.com/isycat/${rootProject.name}") }
        }
    }
}
