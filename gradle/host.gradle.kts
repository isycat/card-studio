// The editor host's version, and compose-lib's.
// Applied by the root build and by build-logic, for `extra["editorHost"]`, `extra["compose"]` and `extra["composeLib"]`.
val editorHost = "0.51.0"

// Compose as Linux, Windows and macOS programs use it: isycat's build of the same Compose the host is built with.
val compose = "1.13.0-25"

// compose-lib and compose-lib-ditto, which are released together under one version. The host brings its own compose-lib,
// 1.0.22. It is named here only because the kit needs parts that are newer. This line goes with the host that brings
// 1.0.25. dittoPRINT names the same version in its gradle/libs.versions.toml.
val composeLib = "1.0.25"

extra["editorHost"] = editorHost
extra["compose"] = compose
extra["composeLib"] = composeLib
