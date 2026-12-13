plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.geckolens"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.geckolens"
        minSdk = 26
        targetSdk = 37
        versionCode = 4
        versionName = "1.2.0"
        val hostedUrl = "https://geckolens-production.up.railway.app"
        val proxyBaseUrl = providers.gradleProperty("proxyBaseUrl").getOrElse(hostedUrl)
        val verifier = if (proxyBaseUrl.startsWith("https://")) proxyBaseUrl.trimEnd('/') else hostedUrl
        buildConfigField("String", "RECEIPT_URL", "\"$verifier/receipt.html\"")
        buildConfigField("String", "PROXY_BASE_URL", "\"${proxyBaseUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val storePath = providers.environmentVariable("GECKOLENS_STORE_FILE").orNull
    if (storePath != null) signingConfigs.create("production") {
        storeFile = file(storePath)
        storePassword = providers.environmentVariable("GECKOLENS_STORE_PASSWORD").get()
        keyAlias = "geckolens"
        keyPassword = storePassword
    }
    buildTypes {
        release {
            if (storePath != null) signingConfig = signingConfigs.getByName("production")
            isMinifyEnabled = true
            isShrinkResources = true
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
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.multimult)
    implementation(libs.seeker.connect)
    implementation(libs.seeker.connect.compose)
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    testImplementation("org.json:json:20240303")
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
