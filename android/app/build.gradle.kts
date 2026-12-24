plugins { id("com.android.application") }

// The owner's signing details live outside the project: <home>/yellowroom-signing/signing.properties
// (or -Pyellowroom.signing=<file>). Lines are read as plain text, so a password may hold any character.
val signingFile = file(providers.gradleProperty("yellowroom.signing").getOrElse(System.getProperty("user.home") + "/yellowroom-signing/signing.properties"))
val signing: Map<String, String> = if (!signingFile.isFile) emptyMap() else signingFile.readText().removePrefix("\uFEFF").lines()
    .filter { '=' in it && !it.trimStart().startsWith("#") }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
val signingMissing = listOf("storeFile", "storePassword", "keyAlias", "keyPassword").filter { signing[it].isNullOrEmpty() }

android {
    namespace = "net.mypapit.yellowroom"
    compileSdk = 37
    defaultConfig {
        applicationId = "net.mypapit.yellowroom"
        minSdk = 29
        targetSdk = 37
        versionCode = 7
        versionName = "1.2.4"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    signingConfigs {
        if (signingMissing.isEmpty()) create("owner") {
            storeFile = file(signing.getValue("storeFile"))
            storePassword = signing.getValue("storePassword")
            keyAlias = signing.getValue("keyAlias")
            keyPassword = signing.getValue("keyPassword")
        }
    }
    // Without the owner's key the APK gets this computer's debug key: fine for installing by hand, not for a store.
    buildTypes { release { signingConfig = signingConfigs.findByName("owner") ?: signingConfigs.getByName("debug"); isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { buildConfig = true }
    androidResources { noCompress += listOf("glb", "ktx", "png", "jpg", "ogg", "wav") }
}

dependencies {
    implementation("com.google.android.filament:filament-android:1.82.0")
    implementation("com.google.android.filament:gltfio-android:1.82.0")
    testImplementation("junit:junit:4.13.2")
}

// A store bundle must never go out with the debug key.
gradle.taskGraph.whenReady {
    if (signingMissing.isNotEmpty() && allTasks.any { it.path == ":app:bundleRelease" })
        throw GradleException("Fill in ${signingMissing.joinToString()} in $signingFile before building the store bundle.")
}
