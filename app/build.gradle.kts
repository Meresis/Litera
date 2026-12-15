import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

val driveFolderId: String = localProps.getProperty("litera.driveFolderId", "1BtKQyuKXY66yQ7wLlNcNlMl9c9D6Zf9v")
val googleWebClientId: String = localProps.getProperty("litera.googleWebClientId", "")

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val signingSha1: String = keystoreProps.getProperty(
    "signingSha1",
    "F2:9A:28:E5:4A:A7:09:83:A1:71:1F:94:61:A7:5D:F0:81:26:EA:FA"
)

android {
    namespace = "com.litera.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.litera.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 67
        versionName = "5.9"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "DRIVE_FOLDER_ID", "\"$driveFolderId\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")
        buildConfigField("String", "SIGNING_SHA1", "\"$signingSha1\"")
    }

    signingConfigs {
        create("release") {
            val storeFilePath = keystoreProps.getProperty("storeFile", "keystore/litera_release.jks")
            storeFile = file(storeFilePath)
            storePassword = keystoreProps.getProperty("storePassword", "")
            keyAlias = keystoreProps.getProperty("keyAlias", "")
            keyPassword = keystoreProps.getProperty("keyPassword", "")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            val relFile = signingConfigs.getByName("release").storeFile
            signingConfig = if (relFile != null && relFile.exists() && keystoreProps.isNotEmpty()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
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
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.ui.text.google.fonts)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.paging)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.retrofit.converter.scalars)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.gson)
    implementation(libs.coil.compose)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.mlkit.text.recognition)

    implementation(libs.play.services.auth)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)

    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}

tasks.register("exportVersionedApk") {
    group = "litera"
    description = "Copie l'APK généré sous dist/Litera_v<versionName>.apk"
    mustRunAfter("assembleRelease", "assembleDebug")
    doLast {
        val vName = android.defaultConfig.versionName ?: "1.0"
        val releaseApk = file("${layout.buildDirectory.get().asFile}/outputs/apk/release/app-release.apk")
        val debugApk = file("${layout.buildDirectory.get().asFile}/outputs/apk/debug/app-debug.apk")
        val sourceApk = when {
            releaseApk.exists() -> releaseApk
            debugApk.exists() -> debugApk
            else -> throw GradleException("Aucun APK trouvé. Lancez assembleRelease ou assembleDebug d'abord.")
        }
        val distDir = rootProject.file("dist")
        distDir.mkdirs()
        val destApk = File(distDir, "Litera_v${vName}.apk")
        sourceApk.copyTo(destApk, overwrite = true)
        println("APK exporté : ${destApk.absolutePath} (${destApk.length()} octets)")
    }
}

tasks.register("uploadApkToDrive") {
    group = "litera"
    description = "Upload Litera_v<versionName>.apk vers le dossier Google Drive configuré"
    dependsOn("exportVersionedApk")
    doLast {
        val vName = android.defaultConfig.versionName ?: "1.0"
        val apkFile = rootProject.file("dist/Litera_v${vName}.apk")
        if (!apkFile.exists()) {
            throw GradleException("APK introuvable : ${apkFile.absolutePath}")
        }
        val targetName = apkFile.name
        val listProc = ProcessBuilder("gdrive", "readonly", "ls", driveFolderId, "--json")
            .redirectErrorStream(true)
            .start()
        val listOut = listProc.inputStream.bufferedReader().readText()
        if (listProc.waitFor() != 0) {
            throw GradleException("Échec listing Google Drive : $listOut")
        }
        val existingMatch = Regex("""\"id\"\s*:\s*\"([^\"]+)\"[^}]*\"name\"\s*:\s*\"${Regex.escape(targetName)}\"""")
            .find(listOut)
            ?: Regex("""\"name\"\s*:\s*\"${Regex.escape(targetName)}\"[^}]*\"id\"\s*:\s*\"([^\"]+)\"""")
                .find(listOut)

        val cmd = if (existingMatch != null) {
            val fileId = existingMatch.groupValues[1]
            listOf("gdrive", "mutate", "update", fileId, apkFile.absolutePath)
        } else {
            listOf("gdrive", "mutate", "upload", apkFile.absolutePath, "--parent", driveFolderId)
        }
        val upProc = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val upOut = upProc.inputStream.bufferedReader().readText()
        if (upProc.waitFor() != 0) {
            throw GradleException("Échec upload Google Drive : $upOut")
        }
        println("Upload Google Drive réussi : $upOut")

        // Suppression automatique des anciens APK (Litera_v*.apk) dans le dossier Drive
        val oldApkPattern = Regex("""\"id\"\s*:\s*\"([^\"]+)\"[^}]*\"name\"\s*:\s*\"(Litera_v[^\"]+\.apk)\"""")
        val oldApkPatternAlt = Regex("""\"name\"\s*:\s*\"(Litera_v[^\"]+\.apk)\"[^}]*\"id\"\s*:\s*\"([^\"]+)\"""")
        val oldIds = mutableListOf<Pair<String, String>>()
        oldApkPattern.findAll(listOut).forEach { m ->
            if (m.groupValues[2] != targetName) oldIds.add(m.groupValues[1] to m.groupValues[2])
        }
        oldApkPatternAlt.findAll(listOut).forEach { m ->
            if (m.groupValues[1] != targetName) oldIds.add(m.groupValues[2] to m.groupValues[1])
        }
        oldIds.distinctBy { it.first }.forEach { (oldId, oldName) ->
            val trashProc = ProcessBuilder("gdrive", "mutate", "trash", oldId)
                .redirectErrorStream(true)
                .start()
            val trashOut = trashProc.inputStream.bufferedReader().readText()
            if (trashProc.waitFor() == 0) {
                println("Ancien APK supprimé sur Drive : $oldName ($oldId)")
            } else {
                println("Avertissement suppression $oldName : $trashOut")
            }
        }
    }
}
