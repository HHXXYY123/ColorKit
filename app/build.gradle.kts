plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.colorkit.module"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    buildFeatures { compose = true }
    defaultConfig {
        applicationId = "com.colorkit.module"
        ndk { abiFilters += "arm64-v8a" }
        minSdk = 33
        targetSdk = 37
        versionCode = 110
        versionName = "0.14.0-alpha08"
        testInstrumentationRunner = "com.colorkit.module.SideBarInstrumentation"
    }
    sourceSets.getByName("androidTest").java.directories.add(rootProject.file("tests/com/colorkit/module").absolutePath)
    sourceSets.getByName("main").assets.directories.add(layout.buildDirectory.dir("generated/legalAssets").get().asFile.absolutePath)
    packaging {
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols.add("**/libwetype_jni.so")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    val signingFile = providers.environmentVariable("COLORKIT_STORE_FILE").orNull
    if (signingFile != null) {
        signingConfigs.create("distribution") {
            storeFile = file(signingFile)
            storePassword = providers.environmentVariable("COLORKIT_STORE_PASSWORD").get()
            keyAlias = "colorkit"
            keyPassword = storePassword
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (signingFile != null) signingConfig = signingConfigs.getByName("distribution")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}
dependencies {
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.compose.foundation:foundation:1.13.1")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("io.github.suqi8.coui.kmp:coui-ui:2.3.0")
    implementation("top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc07")
    implementation("top.yukonga.miuix.kmp:miuix-glass:0.9.5-rc07")
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")
    compileOnly("androidx.annotation:annotation:1.9.1")
}


val requireWorker by tasks.registering {
    doLast {
        check(file("src/main/jniLibs/arm64-v8a/libwetype_jni.so").isFile) {
            "请先运行 build-worker.sh --release 构建 ARM64 库"
        }
    }
}
val syncLegalNotices by tasks.registering(Sync::class) {
    from(rootProject.layout.projectDirectory.dir("legal/kwikpaste")) {
        include("LICENSE", "THIRD_PARTY_NOTICES.md", "licenses/**")
    }
    into(layout.buildDirectory.dir("generated/legalAssets/legal"))
}
tasks.named("preBuild").configure { dependsOn(requireWorker, syncLegalNotices) }

// 仅测试变体依赖 Robolectric，Release APK 不包含测试运行时。
android.testOptions.unitTests.isIncludeAndroidResources = true
dependencies {
    testImplementation("androidx.compose.ui:ui-test-junit4:1.13.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
}
tasks.withType<Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    maxHeapSize = "2g"
}
