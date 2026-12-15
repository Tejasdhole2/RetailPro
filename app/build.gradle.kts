import java.io.FileInputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URI
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

android {
    namespace = "com.example.myapplication"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.retailpro.pos"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = Properties()
    if (keystorePropsFile.exists()) {
        FileInputStream(keystorePropsFile).use { keystoreProps.load(it) }
    }
    val ksPath = (keystoreProps.getProperty("storeFile")
        ?: project.findProperty("KEYSTORE_FILE") as String?
        ?: System.getenv("KEYSTORE_FILE"))?.trim()
    val ksPass = (keystoreProps.getProperty("storePassword")
        ?: project.findProperty("KEYSTORE_PASSWORD") as String?
        ?: System.getenv("KEYSTORE_PASSWORD"))?.trim()
    val ksAlias = (keystoreProps.getProperty("keyAlias")
        ?: project.findProperty("KEY_ALIAS") as String?
        ?: System.getenv("KEY_ALIAS"))?.trim()
    val ksKeyPass = (keystoreProps.getProperty("keyPassword")
        ?: project.findProperty("KEY_PASSWORD") as String?
        ?: System.getenv("KEY_PASSWORD"))?.trim()
    val hasReleaseSigning = !ksPath.isNullOrEmpty() && !ksPass.isNullOrEmpty()
            && !ksAlias.isNullOrEmpty() && !ksKeyPass.isNullOrEmpty() && rootProject.file(ksPath).exists()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(ksPath!!)
                storePassword = ksPass
                keyAlias = ksAlias
                keyPassword = ksKeyPass
            }
        }
    }

    buildTypes {
        debug {
            val devEmulatorUrl = (project.findProperty("DEV_EMULATOR_API_URL") as String?)
                ?: (project.findProperty("RETAILPRO_API_URL") as String?)
                ?: "http://10.0.2.2:5000/api/"
            val devDeviceUrl = (project.findProperty("DEV_DEVICE_API_URL") as String?)
                ?: "http://127.0.0.1:5000/api/"
            val detectedLanIp = try {
                NetworkInterface.getNetworkInterfaces().toList()
                    .filter { !it.isLoopback && it.isUp && !it.displayName.contains("Virtual", true) && !it.displayName.contains("Hyper-V", true) }
                    .flatMap { it.inetAddresses.toList() }
                    .firstOrNull { addr ->
                        addr is Inet4Address && !addr.isLoopbackAddress && addr.hostAddress?.startsWith("169.254.") == false
                    }
                    ?.hostAddress
            } catch (_: Exception) {
                null
            }
            val devLanUrl = (project.findProperty("DEV_LAN_API_URL") as String?)
                ?: (if (!detectedLanIp.isNullOrBlank()) "http://$detectedLanIp:5000/api/" else "")
            val normEmu = if (devEmulatorUrl.endsWith("/")) devEmulatorUrl else "$devEmulatorUrl/"
            val normDev = if (devDeviceUrl.endsWith("/")) devDeviceUrl else "$devDeviceUrl/"
            val normLan = if (devLanUrl.isBlank()) "" else if (devLanUrl.endsWith("/")) devLanUrl else "$devLanUrl/"
            buildConfigField("String", "API_BASE_URL", "\"$normEmu\"")
            buildConfigField("String", "DEV_DEVICE_API_URL", "\"$normDev\"")
            buildConfigField("String", "DEV_LAN_API_URL", "\"$normLan\"")
            buildConfigField("boolean", "IS_PRODUCTION_URL_CONFIGURED", "true")
        }

        release {
            val rawProdUrl = (project.findProperty("PRODUCTION_API_URL") as String?)
                ?: (project.findProperty("RELEASE_API_URL") as String?)
                ?: System.getenv("PRODUCTION_API_URL")
            val isConfigured = !rawProdUrl.isNullOrBlank()
            val prodUrl = if (isConfigured) {
                val trimmed = rawProdUrl!!.trim()
                val lower = trimmed.lowercase()
                if (!lower.startsWith("https://")) {
                    throw GradleException("PRODUCTION_API_URL must use HTTPS (received: $trimmed)")
                }
                if (lower.contains("localhost") || lower.contains("127.0.0.1") || lower.contains("10.0.2.2") || lower.endsWith(".local")) {
                    throw GradleException("PRODUCTION_API_URL cannot reference localhost/development hosts")
                }
                val parsedHost = try { URI(trimmed).host?.lowercase() ?: "" } catch (_: Exception) { "" }
                if (parsedHost.startsWith("192.168.") || parsedHost.startsWith("10.")
                    || Regex("^172\\.(1[6-9]|2[0-9]|3[0-1])\\.").containsMatchIn(parsedHost)
                    || parsedHost.endsWith(".local")
                ) {
                    throw GradleException("PRODUCTION_API_URL cannot reference private LAN host: $parsedHost")
                }
                if (trimmed.endsWith("/")) trimmed else "$trimmed/"
            } else {
                ""
            }
            buildConfigField("String", "API_BASE_URL", "\"$prodUrl\"")
            buildConfigField("String", "DEV_DEVICE_API_URL", "\"\"")
            buildConfigField("String", "DEV_LAN_API_URL", "\"\"")
            buildConfigField("boolean", "IS_PRODUCTION_URL_CONFIGURED", isConfigured.toString())
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "src/main/keepRules/rules.keep"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

val isProdApiUrlConfigured = !(
    (project.findProperty("PRODUCTION_API_URL") as String?)
        ?: (project.findProperty("RELEASE_API_URL") as String?)
        ?: System.getenv("PRODUCTION_API_URL")
).isNullOrBlank()

tasks.configureEach {
    if (name == "preReleaseBuild" || name == "generateReleaseBuildConfig") {
        val prodUrlConfigured = isProdApiUrlConfigured
        doFirst {
            if (!prodUrlConfigured) {
                throw GradleException(
                    "PRODUCTION_API_URL is required for release builds. " +
                        "Pass -PPRODUCTION_API_URL=\"https://your-api-domain/api/\" or set the PRODUCTION_API_URL environment variable."
                )
            }
        }
    }
}

dependencies {
    implementation(libs.activity)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    implementation(libs.recyclerview)
    implementation(libs.swiperefreshlayout)
    implementation(libs.navigation.fragment)
    implementation(libs.navigation.ui)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.livedata)

    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    debugImplementation(libs.okhttp.logging)
    implementation(libs.gson)

    implementation(libs.room.runtime)
    annotationProcessor(libs.room.compiler)
    implementation(libs.work.runtime)

    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.barcode)
    implementation(libs.zxing.core)
    implementation(libs.mpandroidchart)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)

    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}
