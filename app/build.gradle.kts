plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.sameerasw.essentials"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.sameerasw.essentials"
        minSdk = 26
        targetSdk = 37
        versionCode = 73
        versionName = "73-minimal"
    }

    sourceSets {
        getByName("debug") {
            java.setSrcDirs(emptyList<String>())
            kotlin.directories.clear()
            res.setSrcDirs(emptyList<String>())
            manifest.srcFile("minimal/debug/AndroidManifest.xml")
        }
        getByName("main") {
            assets.setSrcDirs(emptyList<String>())
            jniLibs.setSrcDirs(emptyList<String>())
            resources.setSrcDirs(emptyList<String>())
            java.setSrcDirs(emptyList<String>())
            kotlin.directories.clear()
            kotlin.directories.add("minimal/src")
            res.setSrcDirs(listOf("minimal/res"))
            manifest.srcFile("minimal/AndroidManifest.xml")
        }
        getByName("test") {
            java.setSrcDirs(emptyList<String>())
            kotlin.directories.clear()
            kotlin.directories.add("minimal/test")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation(libs.junit)
}
