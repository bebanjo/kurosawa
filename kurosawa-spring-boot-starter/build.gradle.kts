plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-library`
    `maven-publish`
}

group = rootProject.group
version = rootProject.version

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(21)
    compilerOptions.jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    withSourcesJar()
}

dependencies {
    api(project(":"))
    api(libs.spring.boot.autoconfigure)
    implementation(kotlin("reflect"))
    compileOnly(libs.jackson3.databind)
    testImplementation(libs.jackson2.databind)
    testImplementation(libs.jackson2.time)
    testImplementation(libs.jackson3.databind)
    testImplementation(libs.spring.boot.test)
    testImplementation(kotlin("test-junit5"))
    testImplementation(libs.coroutines.core)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.test {
    useJUnitPlatform()
}

publishing {
    publications {
        create<MavenPublication>("kurosawaSpringBoot") {
            from(components["java"])
            pom {
                name = "Kurosawa Spring Boot Starter"
                description = "Spring Boot configuration and tenant client registry for Kurosawa"
                licenses {
                    license {
                        name = "Apache License, Version 2.0"
                        url = "https://www.apache.org/licenses/LICENSE-2.0.txt"
                        distribution = "repo"
                    }
                }
            }
        }
    }
}
