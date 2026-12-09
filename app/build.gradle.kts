plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.radio_timer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.radio_timer"
        minSdk = 24
        targetSdk = 35
        // Sürümleme (Tur 5-b R6): her doğrulanmış tur küçük sürümü artırır; Faz A = 1.1.0, Tur 5 = 1.2.0.
        versionCode = 11
        versionName = "1.8.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        javaCompileOptions {
            annotationProcessorOptions {
                arguments["room.schemaLocation"] = "$projectDir/schemas"
            }
        }
    }

    buildTypes {
        release {
            // Tur 5 T10: R8 küçültme + kaynak budama. Release debug anahtarıyla imzalanır: aynı imza
            // `adb install -r` ile dinleme geçmişini (Room) korur; başka anahtarla kurulum geçmişi siler.
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.common)
    implementation(libs.media3.session)

    implementation(libs.room.runtime)
    annotationProcessor(libs.room.compiler)

    implementation(libs.recyclerview)
    implementation(libs.cardview)
    implementation(libs.core.splashscreen)

    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    testImplementation(libs.junit)
    // Tur 6: android.jar'daki org.json JVM testlerinde çalışmaz (stub); testlerde gerçek uygulama
    testImplementation(libs.org.json)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}
