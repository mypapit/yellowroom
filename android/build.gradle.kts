buildscript {
    // AGP 9 has built-in Kotlin; this pins it to a compiler that can read Filament's Kotlin 2.4 metadata.
    dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21") }
}
plugins { id("com.android.application") version "9.5.3" apply false }
