plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val embeddedAdb = tasks.register<Sync>("prepareEmbeddedAdb") {
    from("src/main/assets/native-tools/arm64-v8a/adb")
    into(layout.buildDirectory.dir("generated/embeddedShizukuJni/arm64-v8a"))
    rename { "libtoolkit_adb.so" }
}

android {
    namespace = "dev.aurora.toolkit"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.aurora.toolkit"
        minSdk = 26
        targetSdk = 35
        versionCode = 16
        versionName = "v2.4-beta.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlinOptions {
        jvmTarget = "21"
    }

    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("generated/embeddedShizukuJni").get().asFile)
    packaging {
        jniLibs.keepDebugSymbols.add("**/libtoolkit_adb.so")
        jniLibs.useLegacyPackaging = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation(project(":api"))
    implementation(project(":provider"))
    implementation(project(":server"))
}

tasks.named("preBuild").configure { dependsOn(embeddedAdb) }
