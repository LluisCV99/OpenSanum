plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.opensanum.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.opensanum.app"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0-rc1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "connectivity"

    productFlavors {
        create("offline") {
            dimension = "connectivity"
        }
        create("connected") {
            dimension = "connectivity"
            applicationIdSuffix = ".connected"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:application"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:anatomy3d"))

    add("connectedImplementation", libs.nanohttpd)
    implementation(libs.litertlm)
    implementation(libs.mlkit.text)
    implementation(libs.health.connect)
    implementation(libs.coroutines.android)
    implementation(libs.activity.compose)
    implementation(libs.compose.material)
    implementation(libs.compose.material.icons)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.json.jvm)
    add("testConnectedImplementation", libs.nanohttpd)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
