import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.google.services)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")

val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.isFile) {
        keystorePropertiesFile.inputStream().use {
            load(it)
        }
    }
}

android {
    namespace = "lat.pam.muslimculture"

    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "app.project.appkelompokbktbkr"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val functionsEmulatorHost = (project.findProperty("functionsEmulatorHost") as String?)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: "10.0.2.2"

    signingConfigs {
        if (keystorePropertiesFile.isFile) {
            create("release") {
                val requiredKeys = listOf(
                    "storeFile",
                    "storePassword",
                    "keyAlias",
                    "keyPassword"
                )

                requiredKeys.forEach { key ->
                    require(!keystoreProperties.getProperty(key).isNullOrBlank()) {
                        "Missing signing property: $key"
                    }
                }

                storeFile = rootProject.file(
                    keystoreProperties.getProperty("storeFile")
                )

                storePassword =
                    keystoreProperties.getProperty("storePassword")

                keyAlias =
                    keystoreProperties.getProperty("keyAlias")

                keyPassword =
                    keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "USE_FUNCTIONS_EMULATOR", "true")
            buildConfigField("String", "FUNCTIONS_EMULATOR_HOST", "\"$functionsEmulatorHost\"")
            buildConfigField("int", "FUNCTIONS_EMULATOR_PORT", "5001")
        }
        release {
            if (keystorePropertiesFile.isFile) {
                signingConfig = signingConfigs.getByName("release")
            }

            buildConfigField(
                "boolean",
                "USE_FUNCTIONS_EMULATOR",
                "false"
            )

            buildConfigField(
                "String",
                "FUNCTIONS_EMULATOR_HOST",
                "\"\""
            )

            buildConfigField(
                "int",
                "FUNCTIONS_EMULATOR_PORT",
                "0"
            )

            optimization {
                enable = false
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)

    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    androidTestImplementation(libs.androidx.room.testing)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.adhan)

    // WorkManager
    implementation(libs.androidx.work.runtime.ktx)

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.work.testing)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

room {
    schemaDirectory("$projectDir/schemas")
}
