plugins {
    id("com.android.application")
}

android {
    namespace = "local.hermes.mobile"
    compileSdk = 36

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        applicationId = "local.hermes.mobile"
        minSdk = 26
        targetSdk = 36
        versionCode = 21
        versionName = "0.2.0"
        val defaultHermesUrl = providers.environmentVariable("HERMES_DEFAULT_URL").orElse("").get()
        val defaultHermesToken = providers.environmentVariable("HERMES_DEFAULT_TOKEN").orElse("").get()
        buildConfigField("String", "DEFAULT_HERMES_URL", "\"${defaultHermesUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        buildConfigField("String", "DEFAULT_HERMES_TOKEN", "\"${defaultHermesToken.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
    }
}
