package com.isycat.cardstudio.gradle

import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.credentials.HttpHeaderCredentials
import org.gradle.api.provider.ProviderFactory
import org.gradle.authentication.http.HttpHeaderAuthentication
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.credentials

/** Whether a build takes cardSTUDIO and compose-lib as published packages, not from the checkouts beside it: `fromPackages=true`. */
fun ProviderFactory.fromPackages(): Boolean = gradleProperty("fromPackages").orNull == "true"

/**
 * repo.isycat.com, for `com.isycat` packages: the public ones, and the private ones too when ISYCAT_REPO_MASTER_TOKEN has
 * the token. `-PpackagesUrl=` names another, as a directory published to for a test.
 */
fun RepositoryHandler.isycatPackages(providers: ProviderFactory) {
    val address = providers.gradleProperty("packagesUrl").getOrElse("https://repo.isycat.com")
    val token = providers.environmentVariable("ISYCAT_REPO_MASTER_TOKEN").orNull
    maven {
        setUrl(address)
        content { includeGroupAndSubgroups("com.isycat") }
        if (token != null && address.startsWith("https:")) {
            credentials(HttpHeaderCredentials::class) {
                name = "Authorization"
                value = "Bearer $token"
            }
            authentication { create<HttpHeaderAuthentication>("header") }
        }
    }
}
