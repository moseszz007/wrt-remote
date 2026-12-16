import java.io.FileInputStream
import java.util.Properties

plugins {
	id("com.android.application")
	id("org.jetbrains.kotlin.android")
	id("org.jetbrains.kotlin.plugin.compose")
	id("org.jetbrains.kotlin.plugin.serialization")
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
	if (keystorePropsFile.exists()) {
		FileInputStream(keystorePropsFile).use { load(it) }
	}
}

fun signingValue(prop: String, env: String): String? =
	keystoreProps.getProperty(prop)?.takeIf { it.isNotBlank() }
		?: System.getenv(env)?.takeIf { it.isNotBlank() }

val releaseStoreFile = signingValue("storeFile", "KEYSTORE_FILE")?.let { file(it) }
val releaseStorePassword = signingValue("storePassword", "KEYSTORE_PASSWORD")
val releaseKeyAlias = signingValue("keyAlias", "KEY_ALIAS")
val releaseKeyPassword = signingValue("keyPassword", "KEY_PASSWORD")
val hasReleaseSigning = releaseStoreFile?.exists() == true &&
	releaseStorePassword != null && releaseKeyAlias != null && releaseKeyPassword != null

android {
	namespace = "io.github.moseszz007.kokaremote"
	compileSdk = 35

	defaultConfig {
		applicationId = "io.github.moseszz007.wrtremote"
		minSdk = 26
		targetSdk = 35
		versionCode = 30
		versionName = "0.24.0"

		resourceConfigurations += listOf("ru", "en")
	}

	signingConfigs {
		if (hasReleaseSigning) {
			create("release") {
				storeFile = releaseStoreFile
				storePassword = releaseStorePassword
				keyAlias = releaseKeyAlias
				keyPassword = releaseKeyPassword
			}
		}
	}

	buildTypes {
		release {
			isMinifyEnabled = false
			signingConfig = if (hasReleaseSigning) signingConfigs.getByName("release") else null
			proguardFiles(
				getDefaultProguardFile("proguard-android-optimize.txt"),
				"proguard-rules.pro"
			)
		}
	}

	compileOptions {
		sourceCompatibility = JavaVersion.VERSION_17
		targetCompatibility = JavaVersion.VERSION_17
	}

	kotlinOptions {
		jvmTarget = "17"
	}

	buildFeatures {
		compose = true
		buildConfig = true
	}

	packaging {
		resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
	}
}

dependencies {
	val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
	implementation(composeBom)
	androidTestImplementation(composeBom)

	implementation("androidx.core:core-ktx:1.15.0")
	implementation("androidx.appcompat:appcompat:1.7.0")
	implementation("com.google.android.material:material:1.12.0")

	implementation("androidx.activity:activity-compose:1.9.3")
	implementation("androidx.activity:activity-ktx:1.9.3")
	implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
	implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
	implementation("androidx.navigation:navigation-compose:2.8.5")

	implementation("androidx.compose.ui:ui")
	implementation("androidx.compose.ui:ui-tooling-preview")
	implementation("androidx.compose.foundation:foundation")
	implementation("androidx.compose.material3:material3")
	implementation("androidx.compose.material:material-icons-extended")

	implementation("androidx.security:security-crypto:1.1.0-alpha06")
	implementation("androidx.biometric:biometric:1.1.0")
	implementation("androidx.work:work-runtime-ktx:2.10.0")

	implementation("com.squareup.okhttp3:okhttp:4.12.0")
	implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

	testImplementation("junit:junit:4.13.2")

	debugImplementation("androidx.compose.ui:ui-tooling")
}
