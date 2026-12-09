plugins {
    alias(libs.plugins.ksp)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "cl.cmq.salud"
    compileSdk { version = release(37) { minorApiLevel = 0 } }
    defaultConfig {
        applicationId = "cl.cmq.salud"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "0.4.0"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
}

// Public client key. User authorization is enforced by Supabase Auth and RLS.
val supabasePublishableKey = providers.gradleProperty("cmqSupabasePublishableKey")
    .orElse("sb_publishable_7W_ADnoy4vFdz_2Yke9_cw_k_bQoEXT").get().trim()
require(supabasePublishableKey.isEmpty() || supabasePublishableKey.matches(Regex("sb_publishable_[A-Za-z0-9_-]+"))) {
    "cmqSupabasePublishableKey debe ser una clave publicable de Supabase (sb_publishable_…)."
}
android.defaultConfig.buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"$supabasePublishableKey\"")
android.defaultConfig.buildConfigField("boolean", "SUPABASE_ESCRITURA_HABILITADA",
    providers.gradleProperty("cmqHabilitarEscrituraNube").orElse("true").get().toBooleanStrict().toString())

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

apply(from = rootProject.file("gradle/windows-test-paths.gradle"))

dependencies {
    implementation(libs.retrofit.gson)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.androidx.core)
    implementation(libs.androidx.exif)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.navigation)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.preview)
    implementation(libs.androidx.compose.material)
    implementation(libs.androidx.compose.icons)
    implementation(libs.coroutines.android)
    debugImplementation(libs.androidx.compose.tooling)
    debugImplementation(libs.androidx.compose.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.androidx.compose.test)
}

tasks.withType<Test>().configureEach {
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED", "--add-opens=java.base/java.util=ALL-UNNAMED")
    systemProperty("cmq.test.pdfReportDir", layout.buildDirectory.dir("reports/documentos-ejemplo").get().asFile.absolutePath)
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }
