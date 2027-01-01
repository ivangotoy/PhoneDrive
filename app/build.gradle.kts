import java.util.Properties

// AGP 9 has built-in Kotlin support, so the org.jetbrains.kotlin.android plugin is not applied.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release signing is read from keystore.properties in the project root (never committed).
// Keys: storeFile, storePassword, keyAlias, keyPassword
// Alternatively the same values can come from Gradle properties (sign_path, store_password,
// key_alias, key_password), e.g. ORG_GRADLE_PROJECT_* environment variables set by build.sh,
// so the passwords never have to be written to a file.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
    mapOf(
        "storeFile" to "sign_path",
        "storePassword" to "store_password",
        "keyAlias" to "key_alias",
        "keyPassword" to "key_password",
    ).forEach { (key, gradleProp) ->
        if (getProperty(key) == null) {
            providers.gradleProperty(gradleProp).orNull?.let { setProperty(key, it) }
        }
    }
}

android {
    namespace = "com.nikakvo.phonedrive"
    // Compose 1.13 (BOM 2026.11.01) needs compileSdk 37.1 or newer; 37.2 is the newest stable platform.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.nikakvo.phonedrive"
        minSdk = 29
        targetSdk = 37
        versionCode = 5
        versionName = "1.3.0"
    }

    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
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

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // The commons libraries each bring the same license and notice files (their licenses are listed in About).
        resources.excludes += listOf("/META-INF/LICENSE*", "/META-INF/NOTICE*", "/META-INF/DEPENDENCIES")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.libsu.core)
    // Unpacking ZIP / bzip2 (commons-compress), xz (XZ for Java) and zstd (zstd-jni, Android AAR with native code)
    implementation(libs.commons.compress)
    implementation(libs.xz)
    implementation("com.github.luben:zstd-jni:${libs.versions.zstdJni.get()}@aar")
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
