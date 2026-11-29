/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
 * Copyright (c) 2019 Perol_Notsfsssf
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 */

import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
    kotlin("plugin.serialization")
    id("org.jmailen.kotlinter")
    id("com.mikepenz.aboutlibraries.plugin")
}

val releaseSigningProperties = rootProject.file("keystore.properties")
    .takeIf { it.isFile }
    ?.inputStream()
    ?.use { input -> Properties().apply { load(input) } }

android {
    namespace = "com.perol.asdpl.pixivez"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.perol.asdpl.play.pixivez"
        minSdk = 21
        //noinspection ExpiredTargetSdkVersion
        targetSdk = 35
        versionCode = 230
        versionName = "2.3.0"
        multiDexEnabled = true
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ksp {
            arg("room.schemaLocation", "$projectDir/schemas")
            arg("room.incremental", "true")
            arg("room.expandProjection", "true")
        }
    }

    val releaseSigning = releaseSigningProperties?.let { properties ->
        signingConfigs.create("release") {
            keyAlias = properties.getProperty("keyAlias")
            keyPassword = properties.getProperty("keyPassword")
            storeFile = file(properties.getProperty("storeFile"))
            storePassword = properties.getProperty("storePassword")
        }
    }
    flavorDimensions += "version"
    productFlavors {
        create("git") {
            dimension = "version"
            signingConfig = releaseSigning
        }
        create("play") {
            dimension = "version"
            signingConfig = releaseSigning
        }
        create("libre") {
            dimension = "version"
            applicationIdSuffix = ".libre"
        }
    }
    splits {
        // 不分 ABI:只构建单个全 ABI 整包(等价于 universal),不产出 per-ABI 分包。
        abi {
            isEnable = false
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        getByName("debug") {
            isMinifyEnabled = false
            isShrinkResources = false
            isDebuggable = true
        }
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    lint {
        abortOnError = false
    }
}

base {
    archivesName.set("PixEzViewer-${android.defaultConfig.versionName}")
}

aboutLibraries {
    android.registerAndroidTasks = true
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":ketch"))
    implementation(project(":BRVAH"))
    implementation(libs.kotlin.stdlib)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.parcelable)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.preference.ktx)
    implementation(libs.androidx.appcompat)

    implementation(libs.androidx.vectordrawable)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.viewpager2)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.cardview)
    implementation(libs.androidx.webkit)
    implementation(libs.flexbox)
    implementation(libs.material)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // Pin: ECH policy and ClientHello are verified by Android instrumentation tests.
    implementation(libs.conscrypt.android)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.common.java8)

    implementation(libs.aboutlibraries)
    implementation(libs.aboutlibraries.core)

    implementation(libs.markwon.core)
    implementation(libs.jsoup)
    implementation(libs.zip4j)
    implementation(libs.androidndkgif)

    implementation(libs.subsampling.scale.image.view.androidx)
    implementation(libs.colorPicker)

    implementation(libs.fastadapter)
    implementation(libs.fastadapter.extensions.binding)
    implementation(libs.fastadapter.extensions.drag)
    implementation(libs.fastadapter.extensions.utils)

    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.okhttp.dnsoverhttps)

    implementation(libs.glide)
    implementation(libs.glide.annotations)
    implementation(libs.glide.okhttp3.integration)
    ksp(libs.glide.ksp)
    implementation(libs.glide.transformations)
    implementation(libs.gpuimage)
    implementation(libs.retrofit)

    implementation(libs.material.dialogs.core)
    implementation(libs.material.dialogs.bottomsheets)
    implementation(libs.material.dialogs.lifecycle)
    implementation(libs.material.dialogs.input)
    implementation(libs.drag.select.recyclerview)

    implementation(libs.fastkv.java)
    implementation(libs.roaringBitmap)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.room.testing)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
