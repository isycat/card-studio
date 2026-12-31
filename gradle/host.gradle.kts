// The editor host's version, and those of the Compose and compose-lib it was built with, as its version catalog
// (com.isycat:ditto-versions) lists them. The three change together. dittoPRINT names the same host.
// Applied by the root build and by build-logic, for `extra["editorHost"]`, `extra["compose"]` and `extra["composeLib"]`.
val editorHost = "0.68.0"
val compose = "1.13.0-35"
val composeLib = "1.0.69"

extra["editorHost"] = editorHost
extra["compose"] = compose
extra["composeLib"] = composeLib
