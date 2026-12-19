/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

plugins {
	alias(libs.plugins.navic.library)
}

android {
	namespace = "paige.navic.core.local"
}

dependencies {
	api(project(":core:model"))
	api(project(":core:server"))
	implementation(project(":core:common"))
	implementation(project(":core:database"))

	implementation(libs.androidx.core.ktx)
	implementation(libs.androidx.annotation)
	implementation(libs.kotlinx.coroutines.core)
	implementation(libs.ktaglib)
}
