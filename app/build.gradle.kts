import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// 버전 단일 기준: 루트 version.properties
val versionFile = rootProject.file("version.properties")
val versionProps = Properties().apply {
    if (versionFile.isFile) versionFile.inputStream().use { load(it) }
}
val appVersionCode = (versionProps.getProperty("versionCode") ?: "1").trim().toInt()
val appVersionName = (versionProps.getProperty("versionName") ?: "0.1.0").trim()

// ---------------------------------------------------------------------------
// Release 서명 키 — keystore.properties 지원
//
// 우선순위: Gradle 프로퍼티(-P...) > 환경변수 > keystore.properties
// 파일 위치: <root>/keystore.properties 또는 <root>/keystore/keystore.properties (.gitignore)
// 키스토어 파일이 없거나 값이 비면 release 도 debug 서명으로 폴백해 로컬 빌드가 깨지지 않는다.
// ---------------------------------------------------------------------------
val keystorePropsFile = listOf(
    rootProject.file("keystore.properties"),
    rootProject.file("keystore/keystore.properties")
).firstOrNull { it.isFile }
val keystoreProps = Properties().apply {
    keystorePropsFile?.inputStream()?.use { load(it) }
}

fun signingValue(gradleProperty: String, envName: String, keystoreKey: String): String? =
    (providers.gradleProperty(gradleProperty).orNull
        ?: System.getenv(envName)
        ?: keystoreProps.getProperty(keystoreKey))
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

val storeFileRaw = signingValue("workcamStoreFile", "WORKCAM_KEYSTORE_PATH", "storeFile")
val storePasswordValue = signingValue("workcamStorePassword", "WORKCAM_KEYSTORE_PASSWORD", "storePassword")
val keyAliasValue = signingValue("workcamKeyAlias", "WORKCAM_KEY_ALIAS", "keyAlias")
val keyPasswordValue = signingValue("workcamKeyPassword", "WORKCAM_KEY_PASSWORD", "keyPassword")

val resolvedStoreFile: File? = storeFileRaw?.let { raw ->
    val direct = File(raw)
    when {
        direct.isAbsolute -> direct
        direct.isFile -> direct
        keystorePropsFile != null -> File(keystorePropsFile.parentFile, raw)
        else -> rootProject.file(raw)
    }
}

val hasFixedSigning = resolvedStoreFile?.isFile == true &&
    !storePasswordValue.isNullOrEmpty() &&
    !keyAliasValue.isNullOrEmpty()

android {
    namespace = "com.kkabi.workcam"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.kkabi.workcam"
        minSdk = 26
        targetSdk = 35
        // 16KB 페이지 크기 기기(Android 15+) 지원: 64비트 ARM(arm64-v8a) 전용으로 빌드한다.
        // ML Kit이 함께 배포하는 32비트(armeabi-v7a·x86) 기본 라이브러리는 LOAD 정렬이 4KB(0x1000)라
        // 16KB 정렬을 통과하지 못한다. 제외하면 모든 .so가 0x4000(16KB) 정렬이고 APK 용량도 크게 줄어든다.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasFixedSigning) {
            create("workcam") {
                storeFile = resolvedStoreFile
                storePassword = storePasswordValue
                keyAlias = keyAliasValue
                keyPassword = keyPasswordValue ?: storePasswordValue
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            // 로컬 개발은 기본 debug 키.
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasFixedSigning) {
                signingConfigs.getByName("workcam")
            } else {
                logger.warn("keystore.properties/키스토어가 없어 release 빌드를 debug 키로 서명합니다.")
                signingConfigs.getByName("debug")
            }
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

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = false
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // CameraX — 앱 내부 filesDir 로 바로 저장되는 ImageCapture
    val camerax = "1.4.1"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // Room — 촬영 메타데이터(촬영 시각·만료 시각·상태·해상도)
    val room = "2.6.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")

    // WorkManager — 일일 만료 정리
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // EXIF 회전 보정
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    // 온디바이스 한국어 OCR — 한글+라틴 모델 내장(Play Services·인터넷 불필요), 위험 권한 추가 없음.
    // 한국어 패키지에 라틴 모델도 포함돼 있어 기존 text-recognition(라틴)은 이 의존성으로 대체한다.
    // (둘을 함께 넣으면 같은 에셋 경로가 겹쳐 APK 패키징이 충돌한다.)
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")

    // 온디바이스 바코드 스캐너 — 오프라인 번들 모델(DataMatrix·EAN-13·UPC-A·Code128).
    // `com.google.mlkit:barcode-scanning` 번들 아티팩트라 Play Services 다운로드·인터넷이 필요 없다.
    // 매니페스트에서 합쳐 들어오는 INTERNET 권한은 tools:node="remove" 로 제거한다.
    implementation("com.google.mlkit:barcode-scanning:17.3.0")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    // Room v2→v3 마이그레이션을 실제 SQLite 로 검증하기 위한 테스트 전용 JDBC 드라이버
    testImplementation("org.xerial:sqlite-jdbc:3.41.2.2")
}
