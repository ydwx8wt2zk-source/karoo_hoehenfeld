/*
 * Datei: build.gradle.kts
 * Version: 1.81.0
 * Geändert: 31.12.2026 15:55
 */
plugins {
	id("com.android.application")
	id("org.jetbrains.kotlin.android")
}

val buildNumber = (System.getenv("BUILD_NUMBER") ?: "1").toInt()

android {
	namespace = "de.feldermaus.karooapp"
	compileSdk = 34

	defaultConfig {
		applicationId = "de.feldermaus.karooapp"
		minSdk = 23
		// Nur bis 28 darf die App das WLAN schalten
		targetSdk = 28
		versionCode = buildNumber
		versionName = "1.83.$buildNumber"
	}

	// Fester Schlüssel, damit Updates über die installierte App passen
	signingConfigs {
		create("release") {
			storeFile = file("hoehenfeld.keystore")
			storePassword = "hoehenfeld"
			keyAlias = "hoehenfeld"
			keyPassword = "hoehenfeld"
		}
	}

	buildTypes {
		release {
			signingConfig = signingConfigs.getByName("release")
			isMinifyEnabled = false
		}
	}

	compileOptions {
		sourceCompatibility = JavaVersion.VERSION_1_8
		targetCompatibility = JavaVersion.VERSION_1_8
	}

	lint {
		disable += "ExpiredTargetSdkVersion"
	}

	testOptions {
		unitTests.isIncludeAndroidResources = true
		unitTests.all { it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
	}

	kotlinOptions {
		jvmTarget = "1.8"
	}
}

dependencies {
	implementation("io.hammerhead:karoo-ext:1.1.9")
	// ANT-Bibliothek von Dynastream für die direkte Verbindung zum Varia
	implementation(files("libs/android_antlib_4-16-0.aar"))
	implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
	implementation("com.jakewharton.timber:timber:5.0.1")

	testImplementation("junit:junit:4.13.2")
	testImplementation("org.robolectric:robolectric:4.14.1")
}
