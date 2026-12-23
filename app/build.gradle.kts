import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.services)
    alias(libs.plugins.maps.secrets)
    alias(libs.plugins.firebase.crashlytics)
    alias(libs.plugins.ktlint)
}
android {
    namespace = "vn.udn.ute.tripmate"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "vn.udn.ute.tripmate"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Server SQL phụ (sql-server/): đổi bằng SQL_API_BASE_URL trong local.properties.
        val localProperties = Properties()
        val localFile = rootProject.file("local.properties")
        if (localFile.isFile) localFile.inputStream().use { localProperties.load(it) }
        val sqlApiBaseUrl = localProperties.getProperty("SQL_API_BASE_URL")?.trim() ?: "http://10.0.2.2:3000/"
        buildConfigField("String", "SQL_API_BASE_URL", "\"$sqlApiBaseUrl\"")
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true // Secrets Gradle Plugin đưa MAPS_API_KEY vào BuildConfig cho RoutesApi
    }
    // Khóa ký bản release: đọc từ local.properties (không commit).
    // Thiếu KEYSTORE_FILE thì release không được ký, giống hành vi hiện tại.
    signingConfigs {
        create("release") {
            val props = Properties().apply {
                val f = rootProject.file("local.properties")
                if (f.isFile) f.inputStream().use { load(it) }
            }
            val ksPath = props.getProperty("KEYSTORE_FILE")
            if (ksPath != null) {
                storeFile = file(ksPath)
                storePassword = props.getProperty("KEYSTORE_PASSWORD")
                keyAlias = props.getProperty("KEY_ALIAS")
                keyPassword = props.getProperty("KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        debug {
            // Chỉ bản debug được trỏ vào Firebase Emulator qua 10.0.2.2 (DAC_TA_V7 Mục 8.2 bước 8).
            // Bật bằng: ./gradlew installDebug -Ptripmate.useEmulator=true
            val useEmulator = (project.findProperty("tripmate.useEmulator") as String?)?.toBoolean() ?: false
            buildConfigField("boolean", "USE_FIREBASE_EMULATOR", useEmulator.toString())
        }
        release {
            signingConfig = signingConfigs.getByName("release")
            buildConfigField("boolean", "USE_FIREBASE_EMULATOR", "false")
            optimization {
                enable = true // R8 đọc src/main/keepRules/rules.keep
            }
        }
        // Bản để module :benchmark đo (K-10): giống release nhưng ký bằng khóa debug để cài được lên máy.
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            optimization {
                enable = true
            }
            // Không tải tệp mapping của bản đo lên Crashlytics.
            configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> {
                mappingFileUploadEnabled = false
            }
        }
    }
    sourceSets {
        // initWith không chép mã nguồn: dùng lại BuildTypeSetup của release.
        getByName("benchmark") {
            kotlin.directories.add("src/release/java")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Khóa Maps: MAPS_API_KEY trong local.properties (không commit);
// local.defaults.properties chỉ chứa giá trị giả để build được khi thiếu khóa.
secrets {
    propertiesFileName = "local.properties"
    defaultPropertiesFileName = "local.defaults.properties"
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.cardview:cardview:1.0.0")
    ksp(libs.androidx.room.compiler)

    // V7 (BAO_CAO Mục 4.1; DAC_TA_V7 Mục 1.1, 8.1)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.viewpager2)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services) // Task<T>.await() chỉ cho thao tác ĐỌC
    implementation(libs.androidx.work.runtime)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.functions)
    // App Check (Mục 12.6): Play Integrity cho release, debug provider cho máy phát triển và Emulator
    implementation(libs.firebase.appcheck.playintegrity)
    debugImplementation(libs.firebase.appcheck.debug)
    implementation(libs.firebase.crashlytics)

    // Google Sign-In qua Credential Manager (DAC_TA_V7 Mục 1.2)
    implementation(libs.credentials)
    implementation(libs.credentials.play.services.auth)
    implementation(libs.googleid)

    implementation(libs.play.services.maps)
    implementation(libs.maps.utils)
    implementation(libs.coil)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)

    // Quét QR tham gia chuyến (Hiền, H-05; DAC_TA_V7 Mục 1.2): phiên bản lấy từ catalog
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    implementation(libs.mlkit.barcode.scanning)

    debugImplementation(libs.leakcanary.android) // Mục 12.8: chỉ bản debug

    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
