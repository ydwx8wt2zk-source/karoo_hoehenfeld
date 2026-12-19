/*
 * Datei: settings.gradle.kts
 * Version: 1.0.0
 * Geändert: 19.12.2026 06:35
 */
pluginManagement {
	repositories {
		google()
		mavenCentral()
		gradlePluginPortal()
	}
}

dependencyResolutionManagement {
	repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
	repositories {
		google()
		mavenCentral()
		maven {
			url = uri("https://maven.pkg.github.com/hammerheadnav/karoo-ext")
			credentials {
				username = System.getenv("GPR_USER") ?: ""
				password = System.getenv("GPR_KEY") ?: ""
			}
		}
	}
}

rootProject.name = "karoo-hoehenfeld"
include(":app")
