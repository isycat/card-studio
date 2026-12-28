// The editor host's version, and compose-lib's, which is the one that host brings: raise the host and compose-lib follows.
// Applied by the root build and by build-logic, for `extra["editorHost"]`, `extra["compose"]` and `extra["composeLib"]`.
val editorHost = "0.46.0"

// Compose as Linux, Windows and macOS programs use it: isycat's build of the same Compose the host is built with.
val compose = "1.13.0-20"

// The host depends on compose-lib-ditto, which is released together with compose-lib under the same version. Only the
// packages' metadata is read here, no jars.
val frame =
    configurations.detachedConfiguration(dependencies.create("com.isycat:editor-module-frame-jvm:$editorHost")).apply {
        attributes { attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME)) }
    }
val composeLib =
    frame.incoming.resolutionResult.allComponents
        .mapNotNull { it.moduleVersion }
        .firstOrNull { it.group == "com.isycat.compose" && it.name == "compose-lib-ditto" }
        ?.version
        ?: error("com.isycat:editor-module-frame:$editorHost brings no compose-lib-ditto, or repo.isycat.com can't be reached")

extra["editorHost"] = editorHost
extra["compose"] = compose
extra["composeLib"] = composeLib
