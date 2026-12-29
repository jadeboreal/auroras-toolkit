plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val embeddedAdb = tasks.register<Sync>("prepareEmbeddedAdb") {
    into(layout.buildDirectory.dir("generated/embeddedShizukuJni"))
    for (abi in listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")) {
        from("src/main/assets/native-tools/$abi/adb") {
            into(abi)
            rename { "libtoolkit_adb.so" }
        }
    }
}

val changelogAssetsDir = layout.buildDirectory.dir("generated/changelogAssets")
val changelogAssets = tasks.register<Sync>("prepareChangelogAssets") {
    from(rootProject.files("CHANGELOG.md", "CHANGELOG-BETA.md"))
    into(changelogAssetsDir)
}

val remoteIconAssets = layout.buildDirectory.dir("generated/remoteIconAssets")
val remoteIconClasses = layout.buildDirectory.dir("intermediates/remoteIconClasses")
val compileRemoteIcons = tasks.register<JavaCompile>("compileRemoteIcons") {
    source("src/remoteIcons/java")
    classpath = files(provider { android.bootClasspath })
    destinationDirectory.set(remoteIconClasses)
    options.release.set(8)
}
val dexRemoteIcons = tasks.register<JavaExec>("dexRemoteIcons") {
    dependsOn(compileRemoteIcons)
    val buildTools = androidComponents.sdkComponents.sdkDirectory.map { it.dir("build-tools/36.0.0") }
    val classes = remoteIconClasses.map { it.file("dev/aurora/toolkit/remote/PackageIcons.class") }
    val archive = remoteIconAssets.map { it.file("remote-icons.jar") }
    classpath = files(buildTools.map { it.file("lib/d8.jar") })
    mainClass.set("com.android.tools.r8.D8")
    inputs.file(classes)
    outputs.file(archive)
    doFirst {
        archive.get().asFile.parentFile.mkdirs()
        setArgs(listOf("--min-api", "26", "--output", archive.get().asFile.absolutePath, classes.get().asFile.absolutePath))
    }
}

android {
    namespace = "dev.aurora.toolkit"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.aurora.toolkit"
        minSdk = 26
        targetSdk = 35
        versionCode = 35
        versionName = "v2.7-beta.7"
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

    sourceSets.getByName("main").assets.srcDir(changelogAssetsDir.get().asFile)
    sourceSets.getByName("main").assets.srcDir(remoteIconAssets.get().asFile)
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
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.81")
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
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")
    implementation(project(":api"))
    implementation(project(":provider"))
    implementation(project(":server"))
}

tasks.named("preBuild").configure { dependsOn(embeddedAdb, changelogAssets, dexRemoteIcons) }
