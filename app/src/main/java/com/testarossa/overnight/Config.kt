package com.testarossa.overnight

/**
 * The one place the backend lives.
 *
 * DEPLOY STEP (single edit): when the production backend is deployed, set
 * [PRODUCTION_BASE_URL] and [IDENTITY_URL] to that HTTPS domain — the same
 * domain serves the API routes, the wallet identity page, favicon.ico and
 * /.well-known/assetlinks.json (see server/API.md). Nothing else in the app
 * knows a URL.
 *
 * The `ci` build type overrides the base URL through BuildConfig to the
 * dated-fixture server on the CI runner. Release and debug builds carry an
 * empty override, so there is no fixture or demo path in an installable APK.
 */
object Config {
    const val PRODUCTION_BASE_URL = "https://overnight-backend.invalid"
    const val IDENTITY_URL = "https://github.com/testarossawhite/overnight"

    val baseUrl: String = BuildConfig.OVERNIGHT_BASE_URL.ifEmpty { PRODUCTION_BASE_URL }
    val isCiFixtureBuild: Boolean = BuildConfig.OVERNIGHT_BASE_URL.isNotEmpty()
}
