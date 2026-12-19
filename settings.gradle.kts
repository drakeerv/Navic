/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

@file:Suppress("UnstableApiUsage")


rootProject.name = "Navic"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
	includeBuild("build-logic")
	repositories {
		google {
			mavenContent {
				includeGroupAndSubgroups("androidx")
				includeGroupAndSubgroups("com.android")
				includeGroupAndSubgroups("com.google")
				includeGroupAndSubgroups("org.chromium.net")
			}
		}
		mavenCentral()
		gradlePluginPortal()
	}
}

dependencyResolutionManagement {
	repositories {
		maven {
			name = "Codeberg Packages"
			url = uri("https://codeberg.org/api/packages/navic/maven")
			content {
				includeGroup("androidx.media3")
			}
		}
		google {
			mavenContent {
				includeGroupAndSubgroups("androidx")
				includeGroupAndSubgroups("com.android")
				includeGroupAndSubgroups("com.google")
				includeGroupAndSubgroups("org.chromium.net")
			}
		}
		maven {
			name = "Central Portal Snapshots"
			url = uri("https://central.sonatype.com/repository/maven-snapshots/")
			content {
				includeGroupAndSubgroups("dev.zt64.subsonic")
			}
		}
		maven {
			name = "Jitpack"
			url = uri("https://jitpack.io")
			content {
				includeGroupAndSubgroups("com.github.Nightdavisao")
			}
		}
		mavenCentral()
	}
}

include(
	":app",

	// Core
	":core:cast",
	":core:common",
	":core:data",
	":core:database",
	":core:designsystem",
	":core:icons",
	":core:json-tape",
	":core:local",
	":core:metadata",
	":core:model",
	":core:navigation",
	":core:playback",
	":core:preferences",
	":core:server",
	":core:stream-cache",
	":core:ui",
	":core:widgets",

	// Feature
	":feature:imagemanip"
)

includeBuild("vendor/subsonic-kotlin")
