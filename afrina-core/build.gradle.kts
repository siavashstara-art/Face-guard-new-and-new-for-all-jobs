plugins {
    id("org.jetbrains.kotlin.jvm")
    id("maven-publish")
}

group = "com.afrina.sdk"
version = "1.0.0"

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
    withSourcesJar()
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.okhttp)
    implementation(libs.moshi.kotlin)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

publishing {
    publications {
        create<MavenPublication>("afrinaCore") {
            from(components["java"])
            groupId = "com.afrina.sdk"
            artifactId = "afrina-core"
            version = "1.0.0"
        }
    }
}
